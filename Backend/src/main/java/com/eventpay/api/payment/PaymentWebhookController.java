package com.eventpay.api.payment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
public class PaymentWebhookController {

	private final PaymentService paymentService;

	public PaymentWebhookController(PaymentService paymentService) {
		this.paymentService = paymentService;
	}

	@PostMapping("/webhook")
	public PaymentController.PaymentResponse processWebhook(@Valid @RequestBody PaymentWebhookRequest request) {
		return PaymentController.PaymentResponse.from(paymentService.processWebhook(
				request.paymentId(),
				request.eventId(),
				request.outcome()));
	}

	public record PaymentWebhookRequest(
			@Positive long paymentId,
			@NotBlank @Size(max = 120) String eventId,
			@NotNull PaymentOutcome outcome) {
	}
}
