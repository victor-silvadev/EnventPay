package com.eventpay.api.reservation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api")
public class ReservationController {

	private final ReservationService reservationService;

	public ReservationController(ReservationService reservationService) {
		this.reservationService = reservationService;
	}

	@PostMapping("/reservations")
	public ResponseEntity<ReservationResponse> create(@Valid @RequestBody CreateReservationRequest request) {
		Reservation reservation = reservationService.create(
				request.customerId(),
				request.eventId(),
				request.ticketType(),
				request.quantity(),
				request.scheduledAt());
		return ResponseEntity.created(URI.create(
						"/api/customers/" + reservation.getCustomer().getId()
								+ "/reservations/" + reservation.getId()))
				.body(ReservationResponse.from(reservation));
	}

	@GetMapping("/customers/{customerId}/reservations")
	public List<ReservationResponse> getAllForCustomer(@PathVariable Long customerId) {
		return reservationService.getAllForCustomer(customerId).stream()
				.map(ReservationResponse::from)
				.toList();
	}

	@GetMapping("/customers/{customerId}/reservations/{reservationId}")
	public ReservationResponse getById(
			@PathVariable Long customerId,
			@PathVariable Long reservationId) {
		return ReservationResponse.from(reservationService.getById(customerId, reservationId));
	}

	@PostMapping("/customers/{customerId}/reservations/{reservationId}/cancel")
	public ReservationResponse cancel(
			@PathVariable Long customerId,
			@PathVariable Long reservationId) {
		return ReservationResponse.from(reservationService.cancel(customerId, reservationId));
	}

	public record CreateReservationRequest(
			@NotNull @Positive Long customerId,
			@NotNull @Positive Long eventId,
			@NotNull TicketType ticketType,
			@Min(1) int quantity,
			@NotNull @Future OffsetDateTime scheduledAt) {
	}

	public record ReservationResponse(
			Long id,
			Long customerId,
			Long eventId,
			String eventName,
			TicketType ticketType,
			int quantity,
			OffsetDateTime scheduledAt,
			BigDecimal unitPrice,
			BigDecimal totalPrice,
			ReservationStatus status,
			OffsetDateTime createdAt,
			OffsetDateTime expiresAt,
			OffsetDateTime cancelledAt,
			String cancellationReason) {

		private static ReservationResponse from(Reservation reservation) {
			return new ReservationResponse(
					reservation.getId(),
					reservation.getCustomer().getId(),
					reservation.getEvent().getId(),
					reservation.getEvent().getName(),
					reservation.getTicketType(),
					reservation.getQuantity(),
					reservation.getScheduledAt(),
					reservation.getUnitPrice(),
					reservation.getTotalPrice(),
					reservation.getStatus(),
					reservation.getCreatedAt(),
					reservation.getExpiresAt(),
					reservation.getCancelledAt(),
					reservation.getCancellationReason());
		}
	}
}
