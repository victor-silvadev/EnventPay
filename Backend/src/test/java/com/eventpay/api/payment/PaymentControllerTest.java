package com.eventpay.api.payment;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.jayway.jsonpath.JsonPath;
import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentControllerTest {

	private static final Logger logger = LoggerFactory.getLogger(PaymentControllerTest.class);
	private static final GreenMail GREEN_MAIL = startGreenMail();
	private static final String WEBHOOK_SECRET = "test-webhook-secret-with-sufficient-length";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@DynamicPropertySource
	static void configureMail(DynamicPropertyRegistry registry) {
		registry.add("spring.mail.host", () -> "127.0.0.1");
		registry.add("spring.mail.port", () -> GREEN_MAIL.getSmtp().getPort());
		registry.add("eventpay.payment.simulator.enabled", () -> true);
		registry.add("eventpay.payment.webhook.secret", () -> WEBHOOK_SECRET);
	}

	@BeforeEach
	void clearReceivedEmails() throws Exception {
		GREEN_MAIL.purgeEmailFromAllMailboxes();
	}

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

	@AfterAll
	static void stopGreenMail() {
		GREEN_MAIL.stop();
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
				.andExpect(jsonPath("$.status").value("PENDENTE"))
				.andReturn();

		String eventId = "pix-approved-" + UUID.randomUUID();
		processWebhook(payment, eventId, "APROVADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APROVADO"));
		processWebhook(payment, eventId, "APROVADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APROVADO"));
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
	void webhookRejectsRequestsWithoutValidSecret() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "200.00");
		MvcResult payment = pay(data, "{\"method\":\"PIX\"}")
				.andExpect(status().isCreated())
				.andReturn();
		long paymentId = ((Number) JsonPath.read(
				payment.getResponse().getContentAsString(),
				"$.id")).longValue();
		String requestBody = """
				{
				  "paymentId": %d,
				  "eventId": "unauthorized-event-%s",
				  "outcome": "APROVADO"
				}
				""".formatted(paymentId, UUID.randomUUID());

		mockMvc.perform(post("/api/payments/webhook")
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/payments/webhook")
						.header("X-Webhook-Secret", "incorrect-secret")
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/customers/" + data.customerId()
						+ "/reservations/" + data.reservationId() + "/payments"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDENTE"));
		mockMvc.perform(get(data.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDENTE_PAGAMENTO"));
	}

	@Test
	void approvedPaymentSendsConfirmationEmailOnlyOnce() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "200.00");
		MvcResult payment = pay(data, "{\"method\":\"PIX\"}")
				.andExpect(status().isCreated())
				.andReturn();
		String eventId = "email-approved-" + UUID.randomUUID();

		processWebhook(payment, eventId, "APROVADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APROVADO"));
		processWebhook(payment, eventId, "APROVADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APROVADO"));

		assertTrue(GREEN_MAIL.waitForIncomingEmail(5_000, 1));
		MimeMessage[] receivedMessages = GREEN_MAIL.getReceivedMessages();
		assertEquals(1, receivedMessages.length);
		assertEquals("Pagamento confirmado - EventPay", receivedMessages[0].getSubject());
		String customerEmail = JsonPath.read(
				mockMvc.perform(get("/api/customers/" + data.customerId()))
						.andReturn().getResponse().getContentAsString(),
				"$.email");
		assertEquals(
				customerEmail,
				((InternetAddress) receivedMessages[0].getRecipients(Message.RecipientType.TO)[0]).getAddress());
		String messageBody = receivedMessages[0].getContent().toString();
		assertTrue(messageBody.contains("Evento/servico: Evento de pagamento"));
		assertTrue(messageBody.contains("Ingresso: 2 x PADRAO"));
		assertTrue(messageBody.contains("Valor da reserva:"));
		assertTrue(messageBody.contains("Taxas e juros:"));
		assertTrue(messageBody.contains("Valor total pago:"));
		assertTrue(messageBody.contains("160,00"));
		assertTrue(messageBody.contains("0,00"));
		assertTrue(messageBody.contains("Codigo de confirmacao: EVP-" + data.reservationId()));
		assertTrue(messageBody.contains("Link da reserva: http://localhost:8080"
				+ "/api/customers/" + data.customerId() + "/reservations/" + data.reservationId()));
	}

	@Test
	void simulatedPaymentIsApprovedAndSendsConfirmationEmail() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "200.00");

		mockMvc.perform(post("/api/customers/" + data.customerId()
						+ "/reservations/" + data.reservationId() + "/payments/simulate")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"method\":\"PIX\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("APROVADO"))
				.andExpect(jsonPath("$.webhookOutcome").value("APROVADO"))
				.andExpect(jsonPath("$.providerEventId").value(org.hamcrest.Matchers.startsWith("sim-")));

		mockMvc.perform(get("/api/customers/" + data.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(40.00));
		mockMvc.perform(get(data.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMADO"));
		assertTrue(GREEN_MAIL.waitForIncomingEmail(5_000, 1));
		assertEquals(1, GREEN_MAIL.getReceivedMessages().length);
		assertEquals("Pagamento confirmado - EventPay", GREEN_MAIL.getReceivedMessages()[0].getSubject());
	}

	@Test
	void simulatedPaymentValidationFailureDoesNotCreatePaymentOrSendEmail() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "100.00");

		mockMvc.perform(post("/api/customers/" + data.customerId()
						+ "/reservations/" + data.reservationId() + "/payments/simulate")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"method\":\"PIX\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("O saldo da carteira e insuficiente."));

		mockMvc.perform(get("/api/customers/" + data.customerId()
						+ "/reservations/" + data.reservationId() + "/payments"))
				.andExpect(status().isNotFound());
		mockMvc.perform(get(data.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDENTE_PAGAMENTO"));
		mockMvc.perform(get("/api/customers/" + data.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(100.00));
		assertEquals(0, GREEN_MAIL.getReceivedMessages().length);
	}

	@Test
	void debitPaymentAddsTwoPercentFeeToWalletCharge() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "200.00");

		MvcResult payment = pay(data, "{\"method\":\"DEBITO\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.principalAmount").value(160.00))
				.andExpect(jsonPath("$.feeAmount").value(3.20))
				.andExpect(jsonPath("$.totalAmount").value(163.20))
				.andReturn();

		processWebhook(payment, "debit-approved-" + UUID.randomUUID(), "APROVADO")
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/customers/" + data.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(36.80));
	}

	@Test
	void creditPaymentAddsProgressiveInterestAndReducesAvailableLimit() throws Exception {
		TestData data = createTestData();
		long cardId = createCreditCard(data.customerId(), "200.00");

		MvcResult payment = pay(data, "{\"method\":\"CREDITO\",\"cardId\":" + cardId + ",\"installments\":3}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.principalAmount").value(160.00))
				.andExpect(jsonPath("$.feeAmount").value(4.80))
				.andExpect(jsonPath("$.totalAmount").value(164.80))
				.andExpect(jsonPath("$.installments").value(3))
				.andExpect(jsonPath("$.installmentAmounts[0]").value(54.94))
				.andExpect(jsonPath("$.installmentAmounts[1]").value(54.93))
				.andExpect(jsonPath("$.installmentAmounts[2]").value(54.93))
				.andReturn();

		processWebhook(payment, "credit-approved-" + UUID.randomUUID(), "APROVADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APROVADO"));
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
	void rejectedWebhookCancelsReservationAndRefundsWalletOnce() throws Exception {
		TestData data = createTestData();
		deposit(data.customerId(), "200.00");
		MvcResult payment = pay(data, "{\"method\":\"PIX\"}")
				.andExpect(status().isCreated())
				.andReturn();
		String eventId = "pix-rejected-" + UUID.randomUUID();

		processWebhook(payment, eventId, "RECUSADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RECUSADO"))
				.andExpect(jsonPath("$.rejectionReason").value("PAGAMENTO_RECUSADO"));
		processWebhook(payment, eventId, "RECUSADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RECUSADO"));
		processWebhook(payment, eventId, "APROVADO")
				.andExpect(status().isConflict());

		mockMvc.perform(get("/api/customers/" + data.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(200.00));
		mockMvc.perform(get(data.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELADO"))
				.andExpect(jsonPath("$.cancellationReason").value("PAGAMENTO_RECUSADO"));
		assertEquals(0, GREEN_MAIL.getReceivedMessages().length);
	}

	@Test
	void rejectedCreditWebhookRestoresAvailableCardLimit() throws Exception {
		TestData data = createTestData();
		long cardId = createCreditCard(data.customerId(), "200.00");
		MvcResult payment = pay(data, "{\"method\":\"CREDITO\",\"cardId\":" + cardId + ",\"installments\":3}")
				.andExpect(status().isCreated())
				.andReturn();
		String eventId = "credit-rejected-" + UUID.randomUUID();

		mockMvc.perform(get("/api/customers/" + data.customerId() + "/cards/" + cardId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.availableLimit").value(35.20));
		processWebhook(payment, eventId, "RECUSADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RECUSADO"));
		processWebhook(payment, eventId, "RECUSADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RECUSADO"));

		mockMvc.perform(get("/api/customers/" + data.customerId() + "/cards/" + cardId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.availableLimit").value(200.00));
		mockMvc.perform(get(data.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELADO"));
	}

	@Test
	void cancellingOrExpiringReservationRefundsPendingPayment() throws Exception {
		TestData cancelledData = createTestData();
		deposit(cancelledData.customerId(), "200.00");
		MvcResult cancelledPayment = pay(cancelledData, "{\"method\":\"PIX\"}")
				.andExpect(status().isCreated())
				.andReturn();

		mockMvc.perform(post("/api/customers/" + cancelledData.customerId()
						+ "/reservations/" + cancelledData.reservationId() + "/cancel"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELADO"));
		mockMvc.perform(get("/api/customers/" + cancelledData.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(200.00));
		processWebhook(cancelledPayment, "late-cancelled-" + UUID.randomUUID(), "APROVADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RECUSADO"));

		TestData expiredData = createTestData();
		deposit(expiredData.customerId(), "200.00");
		MvcResult expiredPayment = pay(expiredData, "{\"method\":\"PIX\"}")
				.andExpect(status().isCreated())
				.andReturn();
		OffsetDateTime expiredAt = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1);
		jdbcTemplate.update(
				"UPDATE reservations SET created_at = ?, expires_at = ? WHERE id = ?",
				expiredAt.minusMinutes(20),
				expiredAt,
				expiredData.reservationId());

		mockMvc.perform(get(expiredData.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELADO"))
				.andExpect(jsonPath("$.cancellationReason").value("EXPIRACAO_PAGAMENTO"));
		mockMvc.perform(get("/api/customers/" + expiredData.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(200.00));
		processWebhook(expiredPayment, "late-expired-" + UUID.randomUUID(), "APROVADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RECUSADO"));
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

	@Test
	void concurrentPaymentsForDifferentReservationsAreProcessedSeparately() throws Exception {
		TestData firstReservation = createTestData();
		TestData secondReservation = createTestData();
		deposit(firstReservation.customerId(), "200.00");
		deposit(secondReservation.customerId(), "200.00");

		CountDownLatch paymentStart = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			long batchStartedAt = System.nanoTime();
			Future<TimedPayment> firstPayment = executor.submit(() -> {
				paymentStart.await();
				long requestStartedAt = System.nanoTime();
				MvcResult result = pay(firstReservation, "{\"method\":\"PIX\"}").andReturn();
				return new TimedPayment(
						result,
						result.getResponse().getStatus(),
						elapsedMillis(requestStartedAt));
			});
			Future<TimedPayment> secondPayment = executor.submit(() -> {
				paymentStart.await();
				long requestStartedAt = System.nanoTime();
				MvcResult result = pay(secondReservation, "{\"method\":\"PIX\"}").andReturn();
				return new TimedPayment(
						result,
						result.getResponse().getStatus(),
						elapsedMillis(requestStartedAt));
			});
			paymentStart.countDown();

			TimedPayment firstResult = firstPayment.get();
			TimedPayment secondResult = secondPayment.get();
			assertEquals(201, firstResult.status());
			assertEquals(201, secondResult.status());
			logger.info(
					"Dois pagamentos simultaneos: respostas individuais {} ms e {} ms; lote total {} ms.",
					firstResult.elapsedMillis(),
					secondResult.elapsedMillis(),
					elapsedMillis(batchStartedAt));

			MvcResult firstPaymentResult = firstResult.result();
			MvcResult secondPaymentResult = secondResult.result();
			CountDownLatch webhookStart = new CountDownLatch(1);
			long webhookBatchStartedAt = System.nanoTime();
			Future<TimedResponse> firstWebhook = executor.submit(() -> {
				webhookStart.await();
				long requestStartedAt = System.nanoTime();
				int responseStatus = processWebhook(
						firstPaymentResult,
						"parallel-approved-" + UUID.randomUUID(),
						"APROVADO").andReturn().getResponse().getStatus();
				return new TimedResponse(responseStatus, elapsedMillis(requestStartedAt));
			});
			Future<TimedResponse> secondWebhook = executor.submit(() -> {
				webhookStart.await();
				long requestStartedAt = System.nanoTime();
				int responseStatus = processWebhook(
						secondPaymentResult,
						"parallel-approved-" + UUID.randomUUID(),
						"APROVADO").andReturn().getResponse().getStatus();
				return new TimedResponse(responseStatus, elapsedMillis(requestStartedAt));
			});
			webhookStart.countDown();

			TimedResponse firstWebhookResult = firstWebhook.get();
			TimedResponse secondWebhookResult = secondWebhook.get();
			assertEquals(200, firstWebhookResult.status());
			assertEquals(200, secondWebhookResult.status());
			logger.info(
					"Dois webhooks simultaneos: respostas individuais {} ms e {} ms; lote total {} ms.",
					firstWebhookResult.elapsedMillis(),
					secondWebhookResult.elapsedMillis(),
					elapsedMillis(webhookBatchStartedAt));
		} finally {
			executor.shutdownNow();
		}

		mockMvc.perform(get("/api/customers/" + firstReservation.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(40.00));
		mockMvc.perform(get("/api/customers/" + secondReservation.customerId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(40.00));
		mockMvc.perform(get("/api/customers/" + firstReservation.customerId()
						+ "/reservations/" + firstReservation.reservationId() + "/payments"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.method").value("PIX"))
				.andExpect(jsonPath("$.totalAmount").value(160.00))
				.andExpect(jsonPath("$.status").value("APROVADO"));
		mockMvc.perform(get("/api/customers/" + secondReservation.customerId()
						+ "/reservations/" + secondReservation.reservationId() + "/payments"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.method").value("PIX"))
				.andExpect(jsonPath("$.totalAmount").value(160.00))
				.andExpect(jsonPath("$.status").value("APROVADO"));
		mockMvc.perform(get(firstReservation.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMADO"));
		mockMvc.perform(get(secondReservation.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMADO"));
	}

	@Test
	void concurrentPaymentsForDifferentReservationsCannotOverspendSharedWallet() throws Exception {
		long customerId = createCustomer();
		long firstEvent = createEvent(createOrganizer(), "Show de 100 reais", "100.00");
		long secondEvent = createEvent(createOrganizer(), "Show de 90 reais", "90.00");
		TestData firstReservation = createReservation(customerId, firstEvent, 1);
		TestData secondReservation = createReservation(customerId, secondEvent, 1);
		deposit(customerId, "150.00");

		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		ConcurrentPaymentAttempt firstAttempt;
		ConcurrentPaymentAttempt secondAttempt;
		try {
			Future<ConcurrentPaymentAttempt> firstRequest = executor.submit(() -> {
				start.await();
				MvcResult result = pay(firstReservation, "{\"method\":\"PIX\"}").andReturn();
				return new ConcurrentPaymentAttempt(result, result.getResponse().getStatus());
			});
			Future<ConcurrentPaymentAttempt> secondRequest = executor.submit(() -> {
				start.await();
				MvcResult result = pay(secondReservation, "{\"method\":\"PIX\"}").andReturn();
				return new ConcurrentPaymentAttempt(result, result.getResponse().getStatus());
			});
			start.countDown();
			firstAttempt = firstRequest.get();
			secondAttempt = secondRequest.get();
		} finally {
			executor.shutdownNow();
		}

		assertEquals(
				1,
				(firstAttempt.status() == 201 ? 1 : 0) + (secondAttempt.status() == 201 ? 1 : 0),
				"Somente um pagamento deve ser criado com saldo compartilhado insuficiente.");
		assertEquals(
				1,
				(firstAttempt.status() == 409 ? 1 : 0) + (secondAttempt.status() == 409 ? 1 : 0),
				"A outra compra deve ser recusada por falta de saldo.");
		TestData successfulReservation = firstAttempt.status() == 201 ? firstReservation : secondReservation;
		TestData rejectedReservation = firstAttempt.status() == 409 ? firstReservation : secondReservation;
		double successfulAmount = successfulReservation == firstReservation ? 100.00 : 90.00;

		assertEquals(
				"O saldo da carteira e insuficiente.",
				JsonPath.read(secondAttempt.status() == 409
						? secondAttempt.result().getResponse().getContentAsString()
						: firstAttempt.result().getResponse().getContentAsString(), "$.message"));
		MvcResult pendingPayment = mockMvc.perform(get("/api/customers/" + successfulReservation.customerId()
						+ "/reservations/" + successfulReservation.reservationId() + "/payments"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(successfulAmount))
				.andExpect(jsonPath("$.status").value("PENDENTE"))
				.andReturn();
		mockMvc.perform(get("/api/customers/" + rejectedReservation.customerId()
						+ "/reservations/" + rejectedReservation.reservationId() + "/payments"))
				.andExpect(status().isNotFound());

		double remainingBalance = ((Number) JsonPath.read(
				mockMvc.perform(get("/api/customers/" + customerId))
						.andReturn().getResponse().getContentAsString(),
				"$.walletBalance")).doubleValue();
		assertTrue(remainingBalance == 50.00 || remainingBalance == 60.00);
		mockMvc.perform(get(successfulReservation.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDENTE_PAGAMENTO"));
		mockMvc.perform(get(rejectedReservation.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDENTE_PAGAMENTO"));

		processWebhook(pendingPayment, "shared-wallet-approved-" + UUID.randomUUID(), "APROVADO")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APROVADO"));
		mockMvc.perform(get(successfulReservation.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMADO"));
		mockMvc.perform(get(rejectedReservation.reservationLocation()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDENTE_PAGAMENTO"));
	}

	private org.springframework.test.web.servlet.ResultActions pay(TestData data, String body) throws Exception {
		return mockMvc.perform(post("/api/customers/" + data.customerId()
						+ "/reservations/" + data.reservationId() + "/payments")
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private org.springframework.test.web.servlet.ResultActions processWebhook(
			MvcResult payment,
			String eventId,
			String outcome) throws Exception {
		long paymentId = ((Number) JsonPath.read(payment.getResponse().getContentAsString(), "$.id")).longValue();
		return mockMvc.perform(post("/api/payments/webhook")
				.header("X-Webhook-Secret", WEBHOOK_SECRET)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "paymentId": %d,
						  "eventId": "%s",
						  "outcome": "%s"
						}
						""".formatted(paymentId, eventId, outcome)));
	}

	private TestData createTestData() throws Exception {
		long customerId = createCustomer();
		long organizerId = createOrganizer();
		long eventId = createEvent(organizerId);
		return createReservation(customerId, eventId);
	}

	private TestData createReservation(long customerId, long eventId) throws Exception {
		return createReservation(customerId, eventId, 2);
	}

	private TestData createReservation(long customerId, long eventId, int quantity) throws Exception {
		MvcResult reservation = mockMvc.perform(post("/api/reservations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "customerId": %d,
								  "eventId": %d,
								  "ticketType": "PADRAO",
								  "quantity": %d,
								  "scheduledAt": "%s"
								}
								""".formatted(customerId, eventId, quantity, futureSchedule())))
				.andExpect(status().isCreated())
				.andReturn();
		long reservationId = idFromLocation(reservation);
		return new TestData(
				customerId,
				eventId,
				reservationId,
				reservation.getResponse().getHeader("Location"));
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
		return createEvent(organizerId, "Evento de pagamento", "80.00");
	}

	private long createEvent(long organizerId, String eventName, String basePrice) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/events")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "organizerId": %d,
								  "name": "%s",
								  "description": "Evento para testes de pagamento",
								  "capacity": 10,
								  "status": "ATIVO",
								  "basePrice": %s
								}
								""".formatted(organizerId, eventName, basePrice)))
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

	private long elapsedMillis(long startedAt) {
		return java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
	}

	private static GreenMail startGreenMail() {
		GreenMail greenMail = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));
		greenMail.start();
		return greenMail;
	}

	private OffsetDateTime futureSchedule() {
		return OffsetDateTime.now(ZoneOffset.UTC).plusDays(2).withSecond(0).withNano(0);
	}

	private record TestData(long customerId, long eventId, long reservationId, String reservationLocation) {
	}

	private record TimedPayment(MvcResult result, int status, long elapsedMillis) {
	}

	private record TimedResponse(int status, long elapsedMillis) {
	}

	private record ConcurrentPaymentAttempt(MvcResult result, int status) {
	}
}
