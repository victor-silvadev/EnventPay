package com.eventpay.api.payment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/customers/{customerId}/reservations/{reservationId}/payments")
public class PaymentController {

	private final PaymentService paymentService;
	private final PaymentSimulationService paymentSimulationService;

	public PaymentController(PaymentService paymentService, PaymentSimulationService paymentSimulationService) {
		this.paymentService = paymentService;
		this.paymentSimulationService = paymentSimulationService;
	}

	@PostMapping
	public ResponseEntity<PaymentResponse> pay(
			@PathVariable @Positive Long customerId,
			@PathVariable @Positive Long reservationId,
			@Valid @RequestBody CreatePaymentRequest request) {
		Payment payment = paymentService.pay(
				customerId,
				reservationId,
				request.method(),
				request.cardId(),
				request.installments());
		return ResponseEntity.created(URI.create(
						"/api/customers/" + customerId
								+ "/reservations/" + reservationId
								+ "/payments"))
				.body(PaymentResponse.from(payment));
	}

	@PostMapping("/simulate")
	public ResponseEntity<PaymentResponse> simulatePayment(
			@PathVariable @Positive Long customerId,
			@PathVariable @Positive Long reservationId,
			@Valid @RequestBody CreatePaymentRequest request) {
		Payment payment = paymentSimulationService.simulate(
				customerId,
				reservationId,
				request.method(),
				request.cardId(),
				request.installments());
		return ResponseEntity.created(URI.create(
						"/api/customers/" + customerId
								+ "/reservations/" + reservationId
								+ "/payments"))
				.body(PaymentResponse.from(payment));
	}

	@GetMapping
	public PaymentResponse getByReservation(
			@PathVariable @Positive Long customerId,
			@PathVariable @Positive Long reservationId) {
		return PaymentResponse.from(paymentService.getByReservation(customerId, reservationId));
	}

	public record CreatePaymentRequest(
			@NotNull PaymentMethod method,
			@Positive Long cardId,
			@Min(1) @Max(12) Integer installments) {
	}

	public record PaymentResponse(
			Long id,
			Long reservationId,
			PaymentMethod method,
			BigDecimal principalAmount,
			BigDecimal feeAmount,
			BigDecimal totalAmount,
			int installments,
			List<BigDecimal> installmentAmounts,
			PaymentStatus status,
			String providerEventId,
			PaymentOutcome webhookOutcome,
			String rejectionReason,
			java.time.OffsetDateTime createdAt) {

		static PaymentResponse from(Payment payment) {
			return new PaymentResponse(
					payment.getId(),
					payment.getReservation().getId(),
					payment.getMethod(),
					payment.getPrincipalAmount(),
					payment.getFeeAmount(),
					payment.getTotalAmount(),
					payment.getInstallments(),
					splitAmount(payment.getTotalAmount(), payment.getInstallments()),
					payment.getStatus(),
					payment.getProviderEventId(),
					payment.getWebhookOutcome(),
					payment.getRejectionReason(),
					payment.getCreatedAt());
		}

		private static List<BigDecimal> splitAmount(BigDecimal total, int installments) {
			BigDecimal base = total.divide(BigDecimal.valueOf(installments), 2, RoundingMode.DOWN);
			int extraCents = total.subtract(base.multiply(BigDecimal.valueOf(installments)))
					.movePointRight(2)
					.intValueExact();
			List<BigDecimal> amounts = new ArrayList<>(installments);
			for (int installment = 0; installment < installments; installment++) {
				amounts.add(base.add(installment < extraCents
						? new BigDecimal("0.01")
						: BigDecimal.ZERO));
			}
			return List.copyOf(amounts);
		}
	}
}
