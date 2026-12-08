package com.eventpay.api.reservation;

import com.eventpay.api.customer.Customer;
import com.eventpay.api.event.Event;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "reservations")
public class Reservation {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "customer_id", nullable = false)
	private Customer customer;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "event_id", nullable = false)
	private Event event;

	@Enumerated(EnumType.STRING)
	@Column(name = "ticket_type", nullable = false, length = 20)
	private TicketType ticketType;

	@Column(nullable = false)
	private int quantity;

	@Column(name = "scheduled_at", nullable = false)
	private OffsetDateTime scheduledAt;

	@Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
	private BigDecimal unitPrice;

	@Column(name = "total_price", nullable = false, precision = 12, scale = 2)
	private BigDecimal totalPrice;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private ReservationStatus status;

	@Column(name = "created_at", nullable = false)
	private OffsetDateTime createdAt;

	@Column(name = "expires_at", nullable = false)
	private OffsetDateTime expiresAt;

	@Column(name = "cancelled_at")
	private OffsetDateTime cancelledAt;

	@Column(name = "cancellation_reason", length = 40)
	private String cancellationReason;

	protected Reservation() {
	}

	public Reservation(
			Customer customer,
			Event event,
			TicketType ticketType,
			int quantity,
			OffsetDateTime scheduledAt,
			BigDecimal unitPrice,
			OffsetDateTime createdAt,
			OffsetDateTime expiresAt) {
		this.customer = customer;
		this.event = event;
		this.ticketType = ticketType;
		this.quantity = quantity;
		this.scheduledAt = scheduledAt;
		this.unitPrice = unitPrice;
		this.totalPrice = unitPrice.multiply(BigDecimal.valueOf(quantity));
		this.status = ReservationStatus.PENDENTE_PAGAMENTO;
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}

	public void cancel(String reason, OffsetDateTime cancelledAt) {
		this.status = ReservationStatus.CANCELADO;
		this.cancellationReason = reason;
		this.cancelledAt = cancelledAt;
	}

	public void confirmPayment() {
		this.status = ReservationStatus.CONFIRMADO;
	}

	public Long getId() {
		return id;
	}

	public Customer getCustomer() {
		return customer;
	}

	public Event getEvent() {
		return event;
	}

	public TicketType getTicketType() {
		return ticketType;
	}

	public int getQuantity() {
		return quantity;
	}

	public OffsetDateTime getScheduledAt() {
		return scheduledAt;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public BigDecimal getTotalPrice() {
		return totalPrice;
	}

	public ReservationStatus getStatus() {
		return status;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public OffsetDateTime getExpiresAt() {
		return expiresAt;
	}

	public OffsetDateTime getCancelledAt() {
		return cancelledAt;
	}

	public String getCancellationReason() {
		return cancellationReason;
	}
}
