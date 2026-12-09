package com.eventpay.api.payment;

import com.eventpay.api.email.PaymentApprovedEvent;
import com.eventpay.api.customer.CardType;
import com.eventpay.api.customer.PaymentCard;
import com.eventpay.api.customer.PaymentCardRepository;
import com.eventpay.api.reservation.Reservation;
import com.eventpay.api.reservation.ReservationRepository;
import com.eventpay.api.reservation.ReservationStatus;
import com.eventpay.api.wallet.Wallet;
import com.eventpay.api.wallet.WalletRepository;
import com.eventpay.shared.error.InvalidBusinessRequestException;
import com.eventpay.shared.error.ResourceConflictException;
import com.eventpay.shared.error.ResourceNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

@Service
public class PaymentService {

	private static final BigDecimal DEBIT_FEE_RATE = new BigDecimal("0.02");
	private static final BigDecimal CREDIT_RATE_PER_ADDITIONAL_INSTALLMENT = new BigDecimal("0.015");
	private static final int MAX_INSTALLMENTS = 12;

	private final PaymentRepository paymentRepository;
	private final ReservationRepository reservationRepository;
	private final WalletRepository walletRepository;
	private final PaymentCardRepository paymentCardRepository;
	private final ApplicationEventPublisher eventPublisher;

	public PaymentService(
			PaymentRepository paymentRepository,
			ReservationRepository reservationRepository,
			WalletRepository walletRepository,
			PaymentCardRepository paymentCardRepository,
			ApplicationEventPublisher eventPublisher) {
		this.paymentRepository = paymentRepository;
		this.reservationRepository = reservationRepository;
		this.walletRepository = walletRepository;
		this.paymentCardRepository = paymentCardRepository;
		this.eventPublisher = eventPublisher;
	}

	@Transactional
	public Payment pay(
			Long customerId,
			Long reservationId,
			PaymentMethod method,
			Long cardId,
			Integer requestedInstallments) {
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
			releaseExpiredPaymentHolds(now);
			reservationRepository.cancelExpiredPendingReservations(now);
		Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
				.orElseThrow(() -> new ResourceNotFoundException("Reserva nao encontrada."));
		if (!reservation.getCustomer().getId().equals(customerId)) {
			throw new ResourceNotFoundException("Reserva nao encontrada.");
		}
		if (paymentRepository.existsByReservationId(reservationId)) {
			throw new ResourceConflictException("Esta reserva ja possui um pagamento.");
		}
		if (reservation.getStatus() != ReservationStatus.PENDENTE_PAGAMENTO) {
			throw new InvalidBusinessRequestException("Somente reservas pendentes podem ser pagas.");
		}

		int installments = requestedInstallments == null ? 1 : requestedInstallments;
		validateInstallments(method, installments);
		PaymentCard card = loadCreditCard(customerId, method, cardId);
		BigDecimal principal = reservation.getTotalPrice();
		BigDecimal fee = calculateFee(method, principal, installments);
		BigDecimal total = principal.add(fee);

		if (method == PaymentMethod.CREDITO) {
			if (card.getAvailableLimit().compareTo(total) < 0) {
				throw new ResourceConflictException("O limite disponivel do cartao e insuficiente.");
			}
			card.useCredit(total);
		} else {
			Wallet wallet = walletRepository.findByCustomerIdForUpdate(customerId)
					.orElseThrow(() -> new IllegalStateException("A carteira do cliente nao foi encontrada."));
			if (wallet.getBalance().compareTo(total) < 0) {
				throw new ResourceConflictException("O saldo da carteira e insuficiente.");
			}
			wallet.subtractFromBalance(total);
		}

		Payment payment = paymentRepository.save(new Payment(
				reservation,
				method,
				principal,
				fee,
				total,
				installments,
				card,
				now));
		return payment;
	}

	@Transactional
	public Payment processWebhook(Long paymentId, String eventId, PaymentOutcome outcome) {
		Payment payment = paymentRepository.findByIdForUpdate(paymentId)
				.orElseThrow(() -> new ResourceNotFoundException("Pagamento nao encontrado."));
		if (payment.getProviderEventId() != null) {
			if (payment.isWebhookReplay(eventId, outcome)) {
				return payment;
			}
			throw new ResourceConflictException("O pagamento ja foi processado por outra notificacao.");
		}
		if (paymentRepository.existsByProviderEventId(eventId)) {
			throw new ResourceConflictException("O identificador desta notificacao ja foi utilizado.");
		}
		if (payment.getStatus() != PaymentStatus.PENDENTE) {
			if (payment.getStatus() == PaymentStatus.RECUSADO && payment.getProviderEventId() == null) {
				payment.recordWebhookAfterRejection(eventId, outcome);
				return payment;
			}
			throw new ResourceConflictException("O pagamento nao esta mais pendente.");
		}

		Reservation reservation = reservationRepository.findByIdForUpdate(payment.getReservation().getId())
				.orElseThrow(() -> new ResourceNotFoundException("Reserva nao encontrada."));
		boolean reservationIsPayable = reservation.getStatus() == ReservationStatus.PENDENTE_PAGAMENTO
				&& reservation.getExpiresAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC));
		if (outcome == PaymentOutcome.APROVADO && reservationIsPayable) {
			reservation.confirmPayment();
			payment.approve(eventId);
			eventPublisher.publishEvent(new PaymentApprovedEvent(
					reservation.getCustomer().getName(),
					reservation.getCustomer().getEmail(),
					reservation.getCustomer().getId(),
					reservation.getId(),
					reservation.getEvent().getName(),
					reservation.getTicketType(),
					reservation.getQuantity(),
					reservation.getScheduledAt(),
					payment.getMethod(),
					payment.getInstallments(),
					payment.getPrincipalAmount(),
					payment.getFeeAmount(),
					payment.getTotalAmount()));
			return payment;
		}

		refund(payment, reservation.getCustomer().getId());
		if (reservation.getStatus() == ReservationStatus.PENDENTE_PAGAMENTO) {
			reservation.cancel(
					outcome == PaymentOutcome.RECUSADO ? "PAGAMENTO_RECUSADO" : "RESERVA_INDISPONIVEL",
					OffsetDateTime.now(ZoneOffset.UTC));
		}
		payment.reject(
				eventId,
				outcome,
				outcome == PaymentOutcome.RECUSADO ? "PAGAMENTO_RECUSADO" : "RESERVA_INDISPONIVEL");
		return payment;
	}

	@Transactional
	public Reservation cancelPendingPayment(Long customerId, Long reservationId) {
		Payment payment = paymentRepository.findByReservationIdForUpdate(reservationId).orElse(null);
		if (payment == null || payment.getStatus() != PaymentStatus.PENDENTE) {
			return null;
		}
		if (!payment.getReservation().getCustomer().getId().equals(customerId)) {
			throw new ResourceNotFoundException("Reserva nao encontrada.");
		}
		Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
				.orElseThrow(() -> new ResourceNotFoundException("Reserva nao encontrada."));
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		refund(payment, customerId);
		payment.rejectAsExpired("CANCELAMENTO_CLIENTE");
		if (reservation.getStatus() == ReservationStatus.PENDENTE_PAGAMENTO) {
			reservation.cancel("CANCELAMENTO_CLIENTE", now);
		}
		return reservation;
	}

	@Transactional
	public void releaseExpiredPaymentHolds(OffsetDateTime now) {
		List<Long> expiredPaymentIds = paymentRepository.findExpiredPendingPaymentIds(now);
		for (Long paymentId : expiredPaymentIds) {
			Payment payment = paymentRepository.findByIdForUpdate(paymentId).orElse(null);
			if (payment == null || payment.getStatus() != PaymentStatus.PENDENTE) {
				continue;
			}
			Reservation reservation = reservationRepository.findByIdForUpdate(payment.getReservation().getId())
					.orElseThrow(() -> new ResourceNotFoundException("Reserva nao encontrada."));
			if (reservation.getExpiresAt().isAfter(now)) {
				continue;
			}
			refund(payment, reservation.getCustomer().getId());
			payment.rejectAsExpired("EXPIRACAO_PAGAMENTO");
			if (reservation.getStatus() == ReservationStatus.PENDENTE_PAGAMENTO) {
				reservation.cancel("EXPIRACAO_PAGAMENTO", now);
			}
		}
	}

	@Transactional(readOnly = true)
	public Payment getByReservation(Long customerId, Long reservationId) {
		Payment payment = paymentRepository.findByReservationId(reservationId)
				.orElseThrow(() -> new ResourceNotFoundException("Pagamento nao encontrado."));
		if (!payment.getReservation().getCustomer().getId().equals(customerId)) {
			throw new ResourceNotFoundException("Pagamento nao encontrado.");
		}
		return payment;
	}

	private PaymentCard loadCreditCard(Long customerId, PaymentMethod method, Long cardId) {
		if (method != PaymentMethod.CREDITO) {
			if (cardId != null) {
				throw new InvalidBusinessRequestException("Cartao so pode ser informado para pagamento no credito.");
			}
			return null;
		}
		if (cardId == null) {
			throw new InvalidBusinessRequestException("Informe um cartao de credito para pagar.");
		}
		PaymentCard card = paymentCardRepository.findByIdAndCustomerIdForUpdate(cardId, customerId)
				.orElseThrow(() -> new ResourceNotFoundException("Cartao de credito nao encontrado."));
		if (card.getType() != CardType.CREDITO) {
			throw new InvalidBusinessRequestException("O cartao informado nao e de credito.");
		}
		if (YearMonth.of(card.getExpirationYear(), card.getExpirationMonth()).isBefore(YearMonth.now())) {
			throw new InvalidBusinessRequestException("O cartao simulado ja esta vencido.");
		}
		return card;
	}

	private void refund(Payment payment, Long customerId) {
		if (payment.getMethod() == PaymentMethod.CREDITO) {
			PaymentCard card = paymentCardRepository.findByIdForUpdate(payment.getPaymentCard().getId())
					.orElseThrow(() -> new ResourceNotFoundException("Cartao de credito nao encontrado."));
			card.refundCredit(payment.getTotalAmount());
			return;
		}
		Wallet wallet = walletRepository.findByCustomerIdForUpdate(customerId)
				.orElseThrow(() -> new IllegalStateException("A carteira do cliente nao foi encontrada."));
		wallet.refund(payment.getTotalAmount());
	}

	private void validateInstallments(PaymentMethod method, int installments) {
		if (installments < 1 || installments > MAX_INSTALLMENTS) {
			throw new InvalidBusinessRequestException("O pagamento deve ser dividido em ate 12 parcelas.");
		}
		if (method != PaymentMethod.CREDITO && installments != 1) {
			throw new InvalidBusinessRequestException("PIX e debito devem ser pagos em uma unica parcela.");
		}
	}

	private BigDecimal calculateFee(PaymentMethod method, BigDecimal principal, int installments) {
		return switch (method) {
			case PIX -> BigDecimal.ZERO.setScale(2);
			case DEBITO -> principal.multiply(DEBIT_FEE_RATE).setScale(2, RoundingMode.HALF_UP);
			case CREDITO -> principal.multiply(CREDIT_RATE_PER_ADDITIONAL_INSTALLMENT)
					.multiply(BigDecimal.valueOf(installments - 1))
					.setScale(2, RoundingMode.HALF_UP);
		};
	}
}
