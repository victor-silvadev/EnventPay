package com.eventpay.api.payment;

import com.eventpay.shared.error.InvalidBusinessRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class PaymentSimulationServiceTest {

	@Test
	void disabledSimulatorDoesNotStartPayment() {
		PaymentService paymentService = mock(PaymentService.class);
		PaymentSimulationService simulationService = new PaymentSimulationService(paymentService, false);

		assertThrows(
				InvalidBusinessRequestException.class,
				() -> simulationService.simulate(1L, 1L, PaymentMethod.PIX, null, 1));
		verifyNoInteractions(paymentService);
	}
}
