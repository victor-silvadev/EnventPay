package com.eventpay.api.payment;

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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;

@Service
public class PaymentService {

	private static final BigDecimal DEBIT_FEE_RATE = new BigDecimal("0.02");
	private static final BigDecimal CREDIT_RATE_PER_ADDITIONAL_INSTALLMENT = new BigDecimal("0.015");
	private static final int MAX_INSTALLMENTS = 12;

	private final PaymentRepository paymentRepository;
	private final ReservationRepository reservationRepository;
	private final WalletRepository walletRepository;
	private final PaymentCardRepository paymentCardRepository;

	public PaymentService(
			PaymentRepository paymentRepository,
			ReservationRepository reservationRepository,
			WalletRepository walletRepository,
			PaymentCardRepository paymentCardRepository) {
		this.paymentRepository = paymentRepository;
		this.reservationRepository = reservationRepository;
		this.walletRepository = walletRepository;
		this.paymentCardRepository = paymentCardRepository;
	}

	@Transactional
	public Payment pay(
			Long customerId,
			Long reservationId,
			PaymentMethod method,
			Long cardId,
			Integer requestedInstallments) {
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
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
		reservation.confirmPayment();
		return payment;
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
