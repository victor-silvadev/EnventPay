package com.eventpay.api.payment;

import com.eventpay.shared.error.InvalidBusinessRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class PaymentSimulationService {

	private final PaymentService paymentService;
	private final boolean enabled;

	public PaymentSimulationService(
			PaymentService paymentService,
			@Value("${eventpay.payment.simulator.enabled:false}") boolean enabled) {
		this.paymentService = paymentService;
		this.enabled = enabled;
	}

	@Transactional
	public Payment simulate(
			Long customerId,
			Long reservationId,
			PaymentMethod method,
			Long cardId,
			Integer installments) {
		if (!enabled) {
			throw new InvalidBusinessRequestException(
					"O simulador de pagamento esta desativado neste ambiente.");
		}

		Payment payment = paymentService.pay(customerId, reservationId, method, cardId, installments);
		return paymentService.processWebhook(
				payment.getId(),
				"sim-" + UUID.randomUUID(),
				PaymentOutcome.APROVADO);
	}
}
