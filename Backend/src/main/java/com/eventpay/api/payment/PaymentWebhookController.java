package com.eventpay.api.payment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/payments")
public class PaymentWebhookController {

	private final PaymentService paymentService;
	private final String webhookSecret;

	public PaymentWebhookController(
			PaymentService paymentService,
			@Value("${eventpay.payment.webhook.secret:}") String webhookSecret) {
		this.paymentService = paymentService;
		this.webhookSecret = webhookSecret;
	}

	@PostMapping("/webhook")
	public PaymentController.PaymentResponse processWebhook(
			@RequestHeader(name = "X-Webhook-Secret", required = false) String providedSecret,
			@Valid @RequestBody PaymentWebhookRequest request) {
		if (webhookSecret.isBlank()) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"A chave de autenticacao do webhook nao esta configurada.");
		}

		if (providedSecret == null || !MessageDigest.isEqual(
				webhookSecret.getBytes(StandardCharsets.UTF_8),
				providedSecret.getBytes(StandardCharsets.UTF_8))) {
			throw new ResponseStatusException(
					HttpStatus.UNAUTHORIZED,
					"Chave de autenticacao do webhook invalida.");
		}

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
