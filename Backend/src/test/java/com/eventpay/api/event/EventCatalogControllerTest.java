package com.eventpay.api.event;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.ThreadLocalRandom;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EventCatalogControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void createsAndReadsOrganizer() throws Exception {
		MvcResult creation = createOrganizer();

		mockMvc.perform(get(creation.getResponse().getHeader("Location")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Organizador de teste"));
	}

	@Test
	void rejectsDuplicateOrganizerDocument() throws Exception {
		String request = organizerRequest();
		mockMvc.perform(post("/api/organizers")
						.contentType(MediaType.APPLICATION_JSON)
						.content(request))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/organizers")
						.contentType(MediaType.APPLICATION_JSON)
						.content(request))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Ja existe um organizador com este documento."));
	}

	@Test
	void rejectsOrganizerWithInvalidDocument() throws Exception {
		mockMvc.perform(post("/api/organizers")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "Organizador invalido",
								  "document": "abc",
								  "email": "teste@example.com",
								  "phone": "+5511999999999"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details.document").exists());
	}

	@Test
	void createsAndReadsEventWithDefaultActiveStatus() throws Exception {
		MvcResult organizerCreation = createOrganizer();
		String organizerLocation = organizerCreation.getResponse().getHeader("Location");
		long organizerId = Long.parseLong(organizerLocation.substring(organizerLocation.lastIndexOf('/') + 1));
		String eventRequest = """
				{
				  "organizerId": %d,
				  "name": "Festival de teste",
				  "description": "Evento criado durante os testes",
				  "capacity": 100,
				  "basePrice": 80.00,
				  "promotionalPrice": 60.00,
				  "vipPrice": 120.00
				}
				""".formatted(organizerId);

		MvcResult eventCreation = mockMvc.perform(post("/api/events")
						.contentType(MediaType.APPLICATION_JSON)
						.content(eventRequest))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.status").value("ATIVO"))
				.andExpect(jsonPath("$.organizerId").value(organizerId))
				.andReturn();

		mockMvc.perform(get(eventCreation.getResponse().getHeader("Location")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Festival de teste"))
				.andExpect(jsonPath("$.capacity").value(100))
				.andExpect(jsonPath("$.promotionalPrice").value(60.00))
				.andExpect(jsonPath("$.vipPrice").value(120.00));
	}

	@Test
	void rejectsEventWithoutDurationOrCapacityAndInvalidPrices() throws Exception {
		MvcResult organizerCreation = createOrganizer();
		String organizerLocation = organizerCreation.getResponse().getHeader("Location");
		long organizerId = Long.parseLong(organizerLocation.substring(organizerLocation.lastIndexOf('/') + 1));
		String baseRequest = """
				{
				  "organizerId": %d,
				  "name": "Servico de teste",
				  "description": "Servico sem duracao ou capacidade",
				  "basePrice": 80.00
				}
				""".formatted(organizerId);

		mockMvc.perform(post("/api/events")
						.contentType(MediaType.APPLICATION_JSON)
						.content(baseRequest))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Informe a duracao ou a capacidade do evento."));

		String invalidPriceRequest = baseRequest.replace(
				"\"description\": \"Servico sem duracao ou capacidade\",",
				"\"description\": \"Servico com preco invalido\",\n  \"durationMinutes\": 60,\n  \"promotionalPrice\": 80.00,");
		mockMvc.perform(post("/api/events")
						.contentType(MediaType.APPLICATION_JSON)
						.content(invalidPriceRequest))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("O preco promocional deve ser menor que o preco base."));
	}

	@Test
	void returnsNotFoundWhenEventReferencesMissingOrganizer() throws Exception {
		mockMvc.perform(post("/api/events")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "organizerId": 999999999,
								  "name": "Evento sem organizador",
								  "description": "Organizador inexistente",
								  "capacity": 10,
								  "basePrice": 50.00
								}
								"""))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Organizador nao encontrado."));
	}

	private MvcResult createOrganizer() throws Exception {
		return mockMvc.perform(post("/api/organizers")
						.contentType(MediaType.APPLICATION_JSON)
						.content(organizerRequest()))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andReturn();
	}

	private String organizerRequest() {
		String document = String.format("%014d", ThreadLocalRandom.current().nextLong(100_000_000_000_000L));
		return """
				{
				  "name": "Organizador de teste",
				  "document": "%s",
				  "email": "teste@example.com",
				  "phone": "+5511999999999"
				}
				""".formatted(document);
	}
}
