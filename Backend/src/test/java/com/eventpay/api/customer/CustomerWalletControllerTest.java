package com.eventpay.api.customer;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerWalletControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void createsCustomerWithUniquePixKeyAndEmptyWallet() throws Exception {
		String email = testEmail();
		MvcResult creation = createCustomer(email);

		mockMvc.perform(get(creation.getResponse().getHeader("Location")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value(email))
				.andExpect(jsonPath("$.pixKey").isNotEmpty())
				.andExpect(jsonPath("$.walletBalance").value(0.00));
	}

	@Test
	void generatesDifferentPixKeysForDifferentCustomers() throws Exception {
		MvcResult first = createCustomer(testEmail());
		MvcResult second = createCustomer(testEmail());
		String firstPixKey = JsonPath.read(first.getResponse().getContentAsString(), "$.pixKey");
		String secondPixKey = JsonPath.read(second.getResponse().getContentAsString(), "$.pixKey");

		assertNotEquals(firstPixKey, secondPixKey);
	}

	@Test
	void rejectsDuplicateCustomerEmailIgnoringCase() throws Exception {
		String email = "customer-" + UUID.randomUUID() + "@example.com";
		String request = customerRequest(email);
		mockMvc.perform(post("/api/customers")
						.contentType(MediaType.APPLICATION_JSON)
						.content(request))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/customers")
						.contentType(MediaType.APPLICATION_JSON)
						.content(customerRequest(email.toUpperCase())))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Ja existe um cliente com este e-mail."));
	}

	@Test
	void simulatedDepositsIncreaseWalletAndAreRecorded() throws Exception {
		long customerId = customerId(createCustomer(testEmail()));
		String walletPath = "/api/customers/" + customerId + "/wallet/deposits";

		mockMvc.perform(post(walletPath)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"amount\": 100.00}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.amount").value(100.00))
				.andExpect(jsonPath("$.balanceAfter").value(100.00));

		mockMvc.perform(post(walletPath)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"amount\": 25.50}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.balanceAfter").value(125.50));

		mockMvc.perform(get("/api/customers/" + customerId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.walletBalance").value(125.50));
		mockMvc.perform(get(walletPath))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].amount").value(100.00))
				.andExpect(jsonPath("$[1].amount").value(25.50));
	}

	@Test
	void rejectsInvalidDepositAmountAndUnknownCustomer() throws Exception {
		long customerId = customerId(createCustomer(testEmail()));

		mockMvc.perform(post("/api/customers/" + customerId + "/wallet/deposits")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"amount\": 0}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details.amount").exists());

		mockMvc.perform(post("/api/customers/999999999/wallet/deposits")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"amount\": 10.00}"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Cliente nao encontrado."));
	}

	@Test
	void registersFictionalCreditCardWithoutFullNumberOrCvv() throws Exception {
		long customerId = customerId(createCustomer(testEmail()));
		YearMonth expiration = YearMonth.now().plusMonths(12);
		String request = """
				{
				  "type": "CREDITO",
				  "brand": "VISA",
				  "lastFour": "1234",
				  "expirationMonth": %d,
				  "expirationYear": %d,
				  "creditLimit": 1500.00
				}
				""".formatted(expiration.getMonthValue(), expiration.getYear());

		MvcResult response = mockMvc.perform(post("/api/customers/" + customerId + "/cards")
						.contentType(MediaType.APPLICATION_JSON)
						.content(request))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.type").value("CREDITO"))
				.andExpect(jsonPath("$.maskedNumber").value("**** **** **** 1234"))
				.andExpect(jsonPath("$.creditLimit").value(1500.00))
				.andExpect(jsonPath("$.availableLimit").value(1500.00))
				.andExpect(jsonPath("$.cvv").doesNotExist())
				.andReturn();

		mockMvc.perform(get(response.getResponse().getHeader("Location")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.maskedNumber").value("**** **** **** 1234"))
				.andExpect(jsonPath("$.creditLimit").value(1500.00));
	}

	@Test
	void requiresCreditLimitOnlyForCreditCards() throws Exception {
		long customerId = customerId(createCustomer(testEmail()));
		YearMonth expiration = YearMonth.now().plusMonths(12);
		String cardWithoutCreditLimit = """
				{
				  "type": "CREDITO",
				  "brand": "MASTERCARD",
				  "lastFour": "9876",
				  "expirationMonth": %d,
				  "expirationYear": %d
				}
				""".formatted(expiration.getMonthValue(), expiration.getYear());

		mockMvc.perform(post("/api/customers/" + customerId + "/cards")
						.contentType(MediaType.APPLICATION_JSON)
						.content(cardWithoutCreditLimit))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Informe o limite ficticio para o cartao de credito."));
	}

	@Test
	void registersFictionalDebitCardWithoutCreditLimit() throws Exception {
		long customerId = customerId(createCustomer(testEmail()));
		YearMonth expiration = YearMonth.now().plusMonths(12);
		String debitCard = """
				{
				  "type": "DEBITO",
				  "brand": "ELO",
				  "lastFour": "4321",
				  "expirationMonth": %d,
				  "expirationYear": %d
				}
				""".formatted(expiration.getMonthValue(), expiration.getYear());

		mockMvc.perform(post("/api/customers/" + customerId + "/cards")
						.contentType(MediaType.APPLICATION_JSON)
						.content(debitCard))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.type").value("DEBITO"))
				.andExpect(jsonPath("$.maskedNumber").value("**** **** **** 4321"))
				.andExpect(jsonPath("$.creditLimit").doesNotExist())
				.andExpect(jsonPath("$.availableLimit").doesNotExist());
	}

	private MvcResult createCustomer(String email) throws Exception {
		return mockMvc.perform(post("/api/customers")
						.contentType(MediaType.APPLICATION_JSON)
						.content(customerRequest(email)))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andReturn();
	}

	private String testEmail() {
		return "customer-" + UUID.randomUUID() + "@example.com";
	}

	private long customerId(MvcResult creation) {
		String location = creation.getResponse().getHeader("Location");
		return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
	}

	private String customerRequest(String email) {
		return """
				{
				  "name": "Cliente de teste",
				  "email": "%s",
				  "phone": "+5511999999999"
				}
				""".formatted(email);
	}
}
