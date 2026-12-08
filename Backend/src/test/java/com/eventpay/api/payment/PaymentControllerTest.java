package com.eventpay.api.payment;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@AfterEach
	void cleanUpTestData() {
		jdbcTemplate.update("""
				DELETE FROM payments
				WHERE reservation_id IN (
				    SELECT reservation.id
				    FROM reservations reservation
				    JOIN customers customer ON customer.id = reservation.customer_id
				    WHERE customer.email LIKE 'payment-%@example.com'
				)
				""");
		jdbcTemplate.update("""
				DELETE FROM reservations
				WHERE customer_id IN (SELECT id FROM customers WHERE email LIKE 'payment-%@example.com')
				""");
		jdbcTemplate.update("""
				DELETE FROM events
				WHERE organizer_id IN (
				    SELECT id FROM organizers WHERE email LIKE 'payment-organizer-%@example.com'
				)
				""");
		jdbcTemplate.update("DELETE FROM organizers WHERE email LIKE 'payment-organizer-%@example.com'");
		jdbcTemplate.update("""
				DELETE FROM wallet_deposits
				WHERE wallet_id IN (
				    SELECT wallet.id FROM wallets wallet
				    JOIN customers customer ON customer.id = wallet.customer_id
				    WHERE customer.email LIKE 'payment-%@example.com'
				)
				""");
		jdbcTemplate.update("""
				DELETE FROM payment_cards
				WHERE customer_id IN (SELECT id FROM customers WHERE email LIKE 'payment-%@example.com')
				""");
		jdbcTemplate.update("""
				DELETE FROM wallets
				WHERE customer_id IN (SELECT id FROM customers WHERE email LIKE 'payment-%@example.com')
				""");
		jdbcTemplate.update("DELETE FROM customers WHERE email LIKE 'payment-%@example.com'");
	}

	@Test
	void pixPaymentDebitsWalletAndConfirmsReservationOnlyOnce() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "200.00");

		MvcResult payment = pay(data, "{\"method\":\"PIX\"}")
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.method").value("PIX"))
				.andExpect(jsonPath("$.principalAmount").value(160.00))
				.andExpect(jsonPath("$.feeAmount").value(0.00))
				.andExpect(jsonPath("$.totalAmount").value(160.00))
				.andExpect(jsonPath("$.status").value("APROVADO"))
				.andReturn();

		mockMvc.perform(get("/api/customers/" + data.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(40.00));
		mockMvc.perform(get(data.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMADO"));
		mockMvc.perform(get("/api/customers/" + data.customerId()
						+ "/reservations/" + data.reservationId() + "/payments"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(160.00));

		pay(data, "{\"method\":\"PIX\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Esta reserva ja possui um pagamento."));
	}

	@Test
	void debitPaymentAddsTwoPercentFeeToWalletCharge() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "200.00");

		pay(data, "{\"method\":\"DEBITO\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.principalAmount").value(160.00))
				.andExpect(jsonPath("$.feeAmount").value(3.20))
				.andExpect(jsonPath("$.totalAmount").value(163.20));

		mockMvc.perform(get("/api/customers/" + data.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(36.80));
	}

	@Test
	void creditPaymentAddsProgressiveInterestAndReducesAvailableLimit() throws Exception {
		TestData data = createTestData();
		long cardId = createCreditCard(data.customerId(), "200.00");

		pay(data, "{\"method\":\"CREDITO\",\"cardId\":" + cardId + ",\"installments\":3}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.principalAmount").value(160.00))
				.andExpect(jsonPath("$.feeAmount").value(4.80))
				.andExpect(jsonPath("$.totalAmount").value(164.80))
				.andExpect(jsonPath("$.installments").value(3))
				.andExpect(jsonPath("$.installmentAmounts[0]").value(54.94))
				.andExpect(jsonPath("$.installmentAmounts[1]").value(54.93))
				.andExpect(jsonPath("$.installmentAmounts[2]").value(54.93));

		mockMvc.perform(get("/api/customers/" + data.customerId() + "/cards/" + cardId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.availableLimit").value(35.20));
	}

	@Test
	void rejectsPaymentWhenWalletBalanceIsInsufficientWithoutChangingReservation() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "100.00");

		pay(data, "{\"method\":\"PIX\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("O saldo da carteira e insuficiente."));

		mockMvc.perform(get(data.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDENTE_PAGAMENTO"));
		mockMvc.perform(get("/api/customers/" + data.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(100.00));
	}

	@Test
	void rejectsCreditPaymentWhenLimitIsInsufficient() throws Exception {
		TestData data = createTestData();
		long cardId = createCreditCard(data.customerId(), "100.00");

		pay(data, "{\"method\":\"CREDITO\",\"cardId\":" + cardId + "}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("O limite disponivel do cartao e insuficiente."));
		mockMvc.perform(get("/api/customers/" + data.customerId() + "/cards/" + cardId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.availableLimit").value(100.00));
	}

	@Test
	void validatesCreditCardOwnershipAndInstallmentRules() throws Exception {
		TestData data = createTestData();
		long cardId = createCreditCard(data.customerId(), "300.00");

		pay(data, "{\"method\":\"CREDITO\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Informe um cartao de credito para pagar."));
		pay(data, "{\"method\":\"PIX\",\"installments\":2}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("PIX e debito devem ser pagos em uma unica parcela."));
		pay(data, "{\"method\":\"CREDITO\",\"cardId\":" + cardId + ",\"installments\":13}")
				.andExpect(status().isBadRequest());
	}

	@Test
	void concurrentPaymentRequestsCannotChargeTheSameReservationTwice() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "200.00");
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Integer> firstRequest = executor.submit(() -> {
				start.await();
				return pay(data, "{\"method\":\"PIX\"}").andReturn().getResponse().getStatus();
			});
			Future<Integer> secondRequest = executor.submit(() -> {
				start.await();
				return pay(data, "{\"method\":\"PIX\"}").andReturn().getResponse().getStatus();
			});
			start.countDown();

			assertEquals(Set.of(201, 409), Set.of(firstRequest.get(), secondRequest.get()));
			mockMvc.perform(get("/api/customers/" + data.customerId()))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.walletBalance").value(40.00));
		} finally {
			executor.shutdownNow();
		}
	}

	private org.springframework.test.web.servlet.ResultActions pay(TestData data, String body) throws Exception {
		return mockMvc.perform(post("/api/customers/" + data.customerId()
						+ "/reservations/" + data.reservationId() + "/payments")
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private TestData createTestData() throws Exception {
		long customerId = createCustomer();
		long organizerId = createOrganizer();
		long eventId = createEvent(organizerId);
		MvcResult reservation = mockMvc.perform(post("/api/reservations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "customerId": %d,
								  "eventId": %d,
								  "ticketType": "PADRAO",
								  "quantity": 2,
								  "scheduledAt": "%s"
								}
								""".formatted(customerId, eventId, futureSchedule())))
				.andExpect(status().isCreated())
				.andReturn();
		long reservationId = idFromLocation(reservation);
		return new TestData(customerId, reservationId, reservation.getResponse().getHeader("Location"));
	}

	private long createCustomer() throws Exception {
		MvcResult result = mockMvc.perform(post("/api/customers")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "Cliente de pagamento",
								  "email": "payment-%s@example.com",
								  "phone": "+5511999999999"
								}
								""".formatted(UUID.randomUUID())))
				.andExpect(status().isCreated())
				.andReturn();
		return idFromLocation(result);
	}

	private long createOrganizer() throws Exception {
		MvcResult result = mockMvc.perform(post("/api/organizers")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "Organizador de pagamento",
								  "document": "%014d",
								  "email": "payment-organizer-%s@example.com",
								  "phone": "+5511999999999"
								}
								""".formatted(
								ThreadLocalRandom.current().nextLong(100_000_000_000_000L),
								UUID.randomUUID())))
				.andExpect(status().isCreated())
				.andReturn();
		return idFromLocation(result);
	}

	private long createEvent(long organizerId) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/events")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "organizerId": %d,
								  "name": "Evento de pagamento",
								  "description": "Evento para testes de pagamento",
								  "capacity": 10,
								  "status": "ATIVO",
								  "basePrice": 80.00
								}
								""".formatted(organizerId)))
				.andExpect(status().isCreated())
				.andReturn();
		return idFromLocation(result);
	}

	private void deposit(long customerId, String amount) throws Exception {
		mockMvc.perform(post("/api/customers/" + customerId + "/wallet/deposits")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"amount\":" + amount + "}"))
				.andExpect(status().isCreated());
	}

	private long createCreditCard(long customerId, String creditLimit) throws Exception {
		YearMonth expiration = YearMonth.now().plusMonths(12);
		MvcResult result = mockMvc.perform(post("/api/customers/" + customerId + "/cards")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "type": "CREDITO",
								  "brand": "VISA",
								  "lastFour": "1234",
								  "expirationMonth": %d,
								  "expirationYear": %d,
								  "creditLimit": %s
								}
								""".formatted(
								expiration.getMonthValue(),
								expiration.getYear(),
								creditLimit)))
				.andExpect(status().isCreated())
				.andReturn();
		return idFromLocation(result);
	}

	private long idFromLocation(MvcResult result) {
		String location = result.getResponse().getHeader("Location");
		return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
	}

	private OffsetDateTime futureSchedule() {
		return OffsetDateTime.now(ZoneOffset.UTC).plusDays(2).withSecond(0).withNano(0);
	}

	private record TestData(long customerId, long reservationId, String reservationLocation) {
	}
}
