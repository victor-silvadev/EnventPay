package com.eventpay.api.payment;

import com.eventpay.api.customer.PaymentCard;
import com.eventpay.api.reservation.Reservation;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Objects;

@Entity
@Table(name = "payments")
public class Payment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "reservation_id", nullable = false, unique = true)
	private Reservation reservation;

	@Enumerated(EnumType.STRING)
	@Column(name = "payment_method", nullable = false, length = 10)
	private PaymentMethod method;

	@Column(name = "principal_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal principalAmount;

	@Column(name = "fee_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal feeAmount;

	@Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal totalAmount;

	@Column(nullable = false)
	private int installments;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "payment_card_id")
	private PaymentCard paymentCard;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private PaymentStatus status;

	@Column(name = "provider_event_id", length = 120, unique = true)
	private String providerEventId;

	@Enumerated(EnumType.STRING)
	@Column(name = "webhook_outcome", length = 20)
	private PaymentOutcome webhookOutcome;

	@Column(name = "rejection_reason", length = 40)
	private String rejectionReason;

	@Column(name = "created_at", nullable = false)
	private OffsetDateTime createdAt;

	protected Payment() {
	}

	public Payment(
			Reservation reservation,
			PaymentMethod method,
			BigDecimal principalAmount,
			BigDecimal feeAmount,
			BigDecimal totalAmount,
			int installments,
			PaymentCard paymentCard,
			OffsetDateTime createdAt) {
		this.reservation = reservation;
		this.method = method;
		this.principalAmount = principalAmount;
		this.feeAmount = feeAmount;
		this.totalAmount = totalAmount;
		this.installments = installments;
		this.paymentCard = paymentCard;
		this.status = PaymentStatus.PENDENTE;
		this.createdAt = createdAt;
	}

	public void approve(String eventId) {
		this.status = PaymentStatus.APROVADO;
		this.providerEventId = eventId;
		this.webhookOutcome = PaymentOutcome.APROVADO;
		this.rejectionReason = null;
	}

	public void reject(String eventId, PaymentOutcome outcome, String reason) {
		this.status = PaymentStatus.RECUSADO;
		this.providerEventId = eventId;
		this.webhookOutcome = outcome;
		this.rejectionReason = reason;
	}

	public void rejectAsExpired(String reason) {
		this.status = PaymentStatus.RECUSADO;
		this.rejectionReason = reason;
	}

	public void recordWebhookAfterRejection(String eventId, PaymentOutcome outcome) {
		this.providerEventId = eventId;
		this.webhookOutcome = outcome;
	}

	public void rejectWithoutWebhook(String reason) {
		this.status = PaymentStatus.RECUSADO;
		this.rejectionReason = reason;
	}

	public boolean isWebhookReplay(String eventId, PaymentOutcome outcome) {
		return Objects.equals(providerEventId, eventId) && webhookOutcome == outcome;
	}

	public Long getId() {
		return id;
	}

	public Reservation getReservation() {
		return reservation;
	}

	public PaymentMethod getMethod() {
		return method;
	}

	public BigDecimal getPrincipalAmount() {
		return principalAmount;
	}

	public BigDecimal getFeeAmount() {
		return feeAmount;
	}

	public BigDecimal getTotalAmount() {
		return totalAmount;
	}

	public int getInstallments() {
		return installments;
	}

	public PaymentCard getPaymentCard() {
		return paymentCard;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public PaymentStatus getStatus() {
		return status;
	}

	public String getProviderEventId() {
		return providerEventId;
	}

	public PaymentOutcome getWebhookOutcome() {
		return webhookOutcome;
	}

	public String getRejectionReason() {
		return rejectionReason;
	}
}
