package com.eventpay.api.customer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/customers/{customerId}/cards")
public class PaymentCardController {

	private final PaymentCardService paymentCardService;

	public PaymentCardController(PaymentCardService paymentCardService) {
		this.paymentCardService = paymentCardService;
	}

	@PostMapping
	public ResponseEntity<PaymentCardResponse> create(
			@PathVariable Long customerId,
			@Valid @RequestBody CreatePaymentCardRequest request) {
		PaymentCard card = paymentCardService.create(
				customerId,
				request.type(),
				request.brand(),
				request.lastFour(),
				request.expirationMonth(),
				request.expirationYear(),
				request.creditLimit());
		return ResponseEntity.created(URI.create(
						"/api/customers/" + customerId + "/cards/" + card.getId()))
				.body(PaymentCardResponse.from(card));
	}

	@GetMapping
	public List<PaymentCardResponse> getAll(@PathVariable Long customerId) {
		return paymentCardService.getAllForCustomer(customerId).stream()
				.map(PaymentCardResponse::from)
				.toList();
	}

	@GetMapping("/{cardId}")
	public PaymentCardResponse getById(@PathVariable Long customerId, @PathVariable Long cardId) {
		return PaymentCardResponse.from(paymentCardService.getById(customerId, cardId));
	}

	public record CreatePaymentCardRequest(
			@NotNull CardType type,
			@NotNull CardBrand brand,
			@NotBlank @Pattern(regexp = "\\d{4}", message = "Informe somente os ultimos 4 digitos ficticios.") String lastFour,
			@Min(1) @Max(12) int expirationMonth,
			@Min(2000) @Max(9999) int expirationYear,
			@DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal creditLimit) {
	}

	public record PaymentCardResponse(
			Long id,
			CardType type,
			CardBrand brand,
			String maskedNumber,
			int expirationMonth,
			int expirationYear,
			BigDecimal creditLimit,
			BigDecimal availableLimit) {

		private static PaymentCardResponse from(PaymentCard card) {
			return new PaymentCardResponse(
					card.getId(),
					card.getType(),
					card.getBrand(),
					"**** **** **** " + card.getLastFour(),
					card.getExpirationMonth(),
					card.getExpirationYear(),
					card.getCreditLimit(),
					card.getAvailableLimit());
		}
	}
}
