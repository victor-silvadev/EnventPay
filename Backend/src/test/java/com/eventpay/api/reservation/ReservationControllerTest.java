package com.eventpay.api.reservation;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.OffsetDateTime;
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
class ReservationControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@AfterEach
	void cleanUpTestData() {
		jdbcTemplate.update("""
				DELETE FROM reservations
				WHERE customer_id IN (
				    SELECT id FROM customers WHERE email LIKE 'reservation-%@example.com'
				)
				OR event_id IN (
				    SELECT event.id
				    FROM events event
				    JOIN organizers organizer ON organizer.id = event.organizer_id
				    WHERE organizer.email LIKE 'organizer-%@example.com'
				)
				""");
		jdbcTemplate.update("""
				DELETE FROM events
				WHERE organizer_id IN (
				    SELECT id FROM organizers WHERE email LIKE 'organizer-%@example.com'
				)
				""");
		jdbcTemplate.update("""
				DELETE FROM organizers WHERE email LIKE 'organizer-%@example.com'
				""");
		jdbcTemplate.update("""
				DELETE FROM wallet_deposits
				WHERE wallet_id IN (
				    SELECT wallet.id
				    FROM wallets wallet
				    JOIN customers customer ON customer.id = wallet.customer_id
				    WHERE customer.email LIKE 'reservation-%@example.com'
				)
				""");
		jdbcTemplate.update("""
				DELETE FROM wallets
				WHERE customer_id IN (
				    SELECT id FROM customers WHERE email LIKE 'reservation-%@example.com'
				)
				""");
		jdbcTemplate.update("""
				DELETE FROM customers WHERE email LIKE 'reservation-%@example.com'
				""");
	}

	@Test
	void createsPendingReservationWithPriceSnapshotAndTenMinutePaymentWindow() throws Exception {
		long customerId = createCustomer();
		long eventId = createEvent(createOrganizer(), 60, 10, "ATIVO", true);
		OffsetDateTime scheduledAt = futureSchedule();

		MvcResult creation = createReservation(customerId, eventId, "PADRAO", 2, scheduledAt)
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.status").value("PENDENTE_PAGAMENTO"))
				.andExpect(jsonPath("$.ticketType").value("PADRAO"))
				.andExpect(jsonPath("$.quantity").value(2))
				.andExpect(jsonPath("$.unitPrice").value(80.00))
				.andExpect(jsonPath("$.totalPrice").value(160.00))
				.andReturn();

		OffsetDateTime createdAt = OffsetDateTime.parse(
				JsonPath.read(creation.getResponse().getContentAsString(), "$.createdAt"));
		OffsetDateTime expiresAt = OffsetDateTime.parse(
				JsonPath.read(creation.getResponse().getContentAsString(), "$.expiresAt"));
		assertEquals(10, Duration.between(createdAt, expiresAt).toMinutes());

		String location = creation.getResponse().getHeader("Location");
		mockMvc.perform(get(location))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.eventId").value(eventId))
				.andExpect(jsonPath("$.status").value("PENDENTE_PAGAMENTO"));
	}

	@Test
	void rejectsReservationWhenEventCapacityWouldBeExceeded() throws Exception {
		long customerId = createCustomer();
		long eventId = createEvent(createOrganizer(), null, 2, "ATIVO", true);
		OffsetDateTime scheduledAt = futureSchedule();

		createReservation(customerId, eventId, "PADRAO", 2, scheduledAt)
				.andExpect(status().isCreated());

		createReservation(customerId, eventId, "PADRAO", 1, scheduledAt)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Nao ha vagas suficientes para essa reserva."));
	}

	@Test
	void preventsOverlappingServiceBookingsForTheSameOrganizer() throws Exception {
		long customerId = createCustomer();
		long organizerId = createOrganizer();
		long firstService = createEvent(organizerId, 60, null, "ATIVO", true);
		long secondService = createEvent(organizerId, 30, null, "ATIVO", true);
		OffsetDateTime scheduledAt = futureSchedule();

		createReservation(customerId, firstService, "PADRAO", 1, scheduledAt)
				.andExpect(status().isCreated());

		createReservation(customerId, secondService, "PADRAO", 1, scheduledAt.plusMinutes(30))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("O organizador ja possui uma reserva nesse horario."));
	}

	@Test
	void cancellationReleasesCapacityForAnotherReservation() throws Exception {
		long customerId = createCustomer();
		long eventId = createEvent(createOrganizer(), null, 1, "ATIVO", true);
		OffsetDateTime scheduledAt = futureSchedule();
		MvcResult reservation = createReservation(customerId, eventId, "PADRAO", 1, scheduledAt)
				.andExpect(status().isCreated())
				.andReturn();
		long reservationId = reservationId(reservation);

		mockMvc.perform(post("/api/customers/" + customerId + "/reservations/" + reservationId + "/cancel"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELADO"))
				.andExpect(jsonPath("$.cancellationReason").value("CANCELAMENTO_CLIENTE"));

		createReservation(customerId, eventId, "PADRAO", 1, scheduledAt)
				.andExpect(status().isCreated());
	}

	@Test
	void expiredReservationIsCancelledAndItsCapacityCanBeReservedAgain() throws Exception {
		long customerId = createCustomer();
		long eventId = createEvent(createOrganizer(), null, 1, "ATIVO", true);
		OffsetDateTime scheduledAt = futureSchedule();
		MvcResult creation = createReservation(customerId, eventId, "PADRAO", 1, scheduledAt)
				.andExpect(status().isCreated())
				.andReturn();
		long reservationId = reservationId(creation);
		String reservationPath = creation.getResponse().getHeader("Location");

		OffsetDateTime expiredAt = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1);
		jdbcTemplate.update(
				"UPDATE reservations SET created_at = ?, expires_at = ? WHERE id = ?",
				expiredAt.minusMinutes(20),
				expiredAt,
				reservationId);

		mockMvc.perform(get(reservationPath))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELADO"))
				.andExpect(jsonPath("$.cancellationReason").value("EXPIRACAO_PAGAMENTO"));

		createReservation(customerId, eventId, "PADRAO", 1, scheduledAt)
				.andExpect(status().isCreated());
	}

	@Test
	void rejectsInactiveEventAndUnavailableTicketType() throws Exception {
		long customerId = createCustomer();
		long inactiveEvent = createEvent(createOrganizer(), null, 10, "INATIVO", true);
		long eventWithoutPromotionalPrice = createEvent(createOrganizer(), null, 10, "ATIVO", false);
		OffsetDateTime scheduledAt = futureSchedule();

		createReservation(customerId, inactiveEvent, "PADRAO", 1, scheduledAt)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Somente eventos ou servicos ativos aceitam reservas."));

		createReservation(customerId, eventWithoutPromotionalPrice, "PROMOCIONAL", 1, scheduledAt)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("O tipo de ingresso escolhido nao esta disponivel."));
	}

	@Test
	void rejectsReservationForUnknownCustomer() throws Exception {
		long eventId = createEvent(createOrganizer(), null, 10, "ATIVO", true);
		createReservation(999999999L, eventId, "PADRAO", 1, futureSchedule())
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Cliente nao encontrado."));
	}

	@Test
	void concurrentReservationsCannotExceedEventCapacity() throws Exception {
		long firstCustomerId = createCustomer();
		long secondCustomerId = createCustomer();
		long eventId = createEvent(createOrganizer(), null, 1, "ATIVO", true);
		OffsetDateTime scheduledAt = futureSchedule();
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Integer> firstRequest = executor.submit(() -> {
				start.await();
				return createReservation(firstCustomerId, eventId, "PADRAO", 1, scheduledAt)
						.andReturn().getResponse().getStatus();
			});
			Future<Integer> secondRequest = executor.submit(() -> {
				start.await();
				return createReservation(secondCustomerId, eventId, "PADRAO", 1, scheduledAt)
						.andReturn().getResponse().getStatus();
			});
			start.countDown();

			Set<Integer> responseStatuses = Set.of(firstRequest.get(), secondRequest.get());
			assertEquals(Set.of(201, 409), responseStatuses);
		} finally {
			executor.shutdownNow();
		}
	}

	private ResultActions createReservation(
			long customerId,
			long eventId,
			String ticketType,
			int quantity,
			OffsetDateTime scheduledAt) throws Exception {
		return mockMvc.perform(post("/api/reservations")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "customerId": %d,
						  "eventId": %d,
						  "ticketType": "%s",
						  "quantity": %d,
						  "scheduledAt": "%s"
						}
						""".formatted(customerId, eventId, ticketType, quantity, scheduledAt)));
	}

	private long createCustomer() throws Exception {
		MvcResult result = mockMvc.perform(post("/api/customers")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "Cliente de reserva",
								  "email": "reservation-%s@example.com",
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
								  "name": "Organizador de reserva",
								  "document": "%014d",
								  "email": "organizer-%s@example.com",
								  "phone": "+5511999999999"
								}
								""".formatted(
								ThreadLocalRandom.current().nextLong(100_000_000_000_000L),
								UUID.randomUUID())))
				.andExpect(status().isCreated())
				.andReturn();
		return idFromLocation(result);
	}

	private long createEvent(
			long organizerId,
			Integer durationMinutes,
			Integer capacity,
			String eventStatus,
			boolean includePromotionalPrice) throws Exception {
		String optionalFields = (durationMinutes == null ? "" : "\"durationMinutes\": " + durationMinutes + ",")
				+ (capacity == null ? "" : "\"capacity\": " + capacity + ",")
				+ (includePromotionalPrice ? "\"promotionalPrice\": 60.00," : "");
		MvcResult result = mockMvc.perform(post("/api/events")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "organizerId": %d,
								  "name": "Evento de reserva",
								  "description": "Evento para testes de reserva",
								  %s
								  "status": "%s",
								  "basePrice": 80.00,
								  "vipPrice": 120.00
								}
								""".formatted(organizerId, optionalFields, eventStatus)))
				.andExpect(status().isCreated())
				.andReturn();
		return idFromLocation(result);
	}

	private long reservationId(MvcResult result) {
		return idFromLocation(result);
	}

	private long idFromLocation(MvcResult result) {
		String location = result.getResponse().getHeader("Location");
		return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
	}

	private OffsetDateTime futureSchedule() {
		return OffsetDateTime.now(ZoneOffset.UTC).plusDays(2).withSecond(0).withNano(0);
	}
}
