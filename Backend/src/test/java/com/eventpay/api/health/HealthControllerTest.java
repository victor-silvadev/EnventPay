package com.eventpay.api.health;

import com.eventpay.shared.error.ApiExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
		HealthController.class,
		ValidationProbeController.class
})
@Import(ApiExceptionHandler.class)
class HealthControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void returnsUpWhenApiIsAvailable() throws Exception {
		mockMvc.perform(get("/api/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	@Test
	void returnsConsistentErrorWhenRequestValidationFails() throws Exception {
		mockMvc.perform(post("/test-validation")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\" \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.error").value("Bad Request"))
				.andExpect(jsonPath("$.path").value("/test-validation"))
				.andExpect(jsonPath("$.details.name").exists());
	}

	@Test
	void acceptsRequestWhenValidationPasses() throws Exception {
		mockMvc.perform(post("/test-validation")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"EventPay\"}"))
				.andExpect(status().isNoContent());
	}

	@Test
	void returnsConsistentErrorWhenRequestBodyIsMalformed() throws Exception {
		mockMvc.perform(post("/test-validation")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.message").value("O corpo da requisicao e invalido."));
	}

	@Test
	void returnsConsistentNotFoundErrorForUnknownRoute() throws Exception {
		mockMvc.perform(get("/api/route-que-nao-existe"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404))
				.andExpect(jsonPath("$.message").value("Recurso nao encontrado."))
				.andExpect(jsonPath("$.path").value("/api/route-que-nao-existe"));
	}
}
