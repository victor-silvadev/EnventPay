package com.eventpay.api.reservation;

import com.eventpay.api.customer.Customer;
import com.eventpay.api.customer.CustomerRepository;
import com.eventpay.api.event.Event;
import com.eventpay.api.event.EventRepository;
import com.eventpay.api.event.EventStatus;
import com.eventpay.api.organizer.OrganizerRepository;
import com.eventpay.api.payment.PaymentService;
import com.eventpay.shared.error.InvalidBusinessRequestException;
import com.eventpay.shared.error.ResourceConflictException;
import com.eventpay.shared.error.ResourceNotFoundException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
public class ReservationService {

	private static final int PAYMENT_WINDOW_MINUTES = 10;

	private final ReservationRepository reservationRepository;
	private final CustomerRepository customerRepository;
	private final EventRepository eventRepository;
	private final OrganizerRepository organizerRepository;
	private final PaymentService paymentService;

	public ReservationService(
			ReservationRepository reservationRepository,
			CustomerRepository customerRepository,
			EventRepository eventRepository,
			OrganizerRepository organizerRepository,
			PaymentService paymentService) {
		this.reservationRepository = reservationRepository;
		this.customerRepository = customerRepository;
		this.eventRepository = eventRepository;
		this.organizerRepository = organizerRepository;
		this.paymentService = paymentService;
	}

	@Transactional
	public Reservation create(
			Long customerId,
			Long eventId,
			TicketType ticketType,
			int quantity,
			OffsetDateTime scheduledAt) {
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		cancelExpiredReservations(now);
		Customer customer = customerRepository.findById(customerId)
				.orElseThrow(() -> new ResourceNotFoundException("Cliente nao encontrado."));
		Event requestedEvent = eventRepository.findById(eventId)
				.orElseThrow(() -> new ResourceNotFoundException("Evento ou servico nao encontrado."));

		organizerRepository.findByIdForUpdate(requestedEvent.getOrganizer().getId())
				.orElseThrow(() -> new ResourceNotFoundException("Organizador nao encontrado."));
		Event event = eventRepository.findById(eventId)
				.orElseThrow(() -> new ResourceNotFoundException("Evento ou servico nao encontrado."));
		if (event.getStatus() != EventStatus.ATIVO) {
			throw new InvalidBusinessRequestException("Somente eventos ou servicos ativos aceitam reservas.");
		}

		BigDecimal unitPrice = getUnitPrice(event, ticketType);
		validateCapacity(event, scheduledAt, quantity, now);
		validateScheduleConflicts(event, scheduledAt, now);

		return reservationRepository.save(new Reservation(
				customer,
				event,
				ticketType,
				quantity,
				scheduledAt.withOffsetSameInstant(ZoneOffset.UTC),
				unitPrice,
				now,
				now.plusMinutes(PAYMENT_WINDOW_MINUTES)));
	}

	@Transactional
	public Reservation getById(Long customerId, Long reservationId) {
		cancelExpiredReservations(OffsetDateTime.now(ZoneOffset.UTC));
		return reservationRepository.findByIdAndCustomerId(reservationId, customerId)
				.orElseThrow(() -> new ResourceNotFoundException("Reserva nao encontrada."));
	}

	@Transactional
	public Reservation cancel(Long customerId, Long reservationId) {
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		cancelExpiredReservations(now);
		Reservation paymentReservation = paymentService.cancelPendingPayment(customerId, reservationId);
		if (paymentReservation != null) {
			return paymentReservation;
		}
		Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
				.orElseThrow(() -> new ResourceNotFoundException("Reserva nao encontrada."));
		if (!reservation.getCustomer().getId().equals(customerId)) {
			throw new ResourceNotFoundException("Reserva nao encontrada.");
		}
		if (reservation.getStatus() != ReservationStatus.PENDENTE_PAGAMENTO) {
			throw new InvalidBusinessRequestException("Somente reservas pendentes podem ser canceladas.");
		}

		reservation.cancel("CANCELAMENTO_CLIENTE", now);
		return reservation;
	}

	@Transactional
	public List<Reservation> getAllForCustomer(Long customerId) {
		cancelExpiredReservations(OffsetDateTime.now(ZoneOffset.UTC));
		if (!customerRepository.existsById(customerId)) {
			throw new ResourceNotFoundException("Cliente nao encontrado.");
		}
		return reservationRepository.findAllByCustomerIdOrderByCreatedAtDesc(customerId);
	}

	@Scheduled(fixedDelay = 60_000)
	@Transactional
	public void expirePendingReservations() {
		cancelExpiredReservations(OffsetDateTime.now(ZoneOffset.UTC));
	}

	private void cancelExpiredReservations(OffsetDateTime now) {
		paymentService.releaseExpiredPaymentHolds(now);
		reservationRepository.cancelExpiredPendingReservations(now);
	}

	private BigDecimal getUnitPrice(Event event, TicketType ticketType) {
		BigDecimal price = switch (ticketType) {
			case PADRAO -> event.getBasePrice();
			case PROMOCIONAL -> event.getPromotionalPrice();
			case VIP -> event.getVipPrice();
		};
		if (price == null) {
			throw new InvalidBusinessRequestException("O tipo de ingresso escolhido nao esta disponivel.");
		}
		return price;
	}

	private void validateCapacity(Event event, OffsetDateTime scheduledAt, int quantity, OffsetDateTime now) {
		if (event.getCapacity() == null) {
			return;
		}
		long reservedQuantity = reservationRepository.sumActiveQuantityForEventAndTime(
				event.getId(),
				scheduledAt.withOffsetSameInstant(ZoneOffset.UTC),
				now);
		if (reservedQuantity + quantity > event.getCapacity()) {
			throw new ResourceConflictException("Nao ha vagas suficientes para essa reserva.");
		}
	}

	private void validateScheduleConflicts(Event event, OffsetDateTime scheduledAt, OffsetDateTime now) {
		OffsetDateTime requestedStart = scheduledAt.withOffsetSameInstant(ZoneOffset.UTC);
		for (Reservation existing : reservationRepository.findActiveForOrganizer(
				event.getOrganizer().getId(),
				now)) {
			if (existing.getEvent().getId().equals(event.getId())
					&& existing.getScheduledAt().equals(requestedStart)
					&& (event.getCapacity() != null
							|| (event.getDurationMinutes() == null
							&& existing.getEvent().getDurationMinutes() == null))) {
				continue;
			}
			if (event.getDurationMinutes() == null
					&& existing.getEvent().getDurationMinutes() == null) {
				if (existing.getEvent().getId().equals(event.getId())
						|| !existing.getScheduledAt().equals(requestedStart)) {
					continue;
				}
				throw new ResourceConflictException("O organizador ja possui uma reserva nesse horario.");
			}
			OffsetDateTime requestedEnd = requestedStart.plusMinutes(
					event.getDurationMinutes() == null ? 1 : event.getDurationMinutes());
			Integer existingDuration = existing.getEvent().getDurationMinutes();
			OffsetDateTime existingStart = existing.getScheduledAt();
			OffsetDateTime existingEnd = existingStart.plusMinutes(existingDuration == null ? 1 : existingDuration);
			if (requestedStart.isBefore(existingEnd) && existingStart.isBefore(requestedEnd)) {
				throw new ResourceConflictException("O organizador ja possui uma reserva nesse horario.");
			}
		}
	}
}
