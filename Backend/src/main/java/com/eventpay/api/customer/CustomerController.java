package com.eventpay.api.customer;

import com.eventpay.api.wallet.WalletRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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
@RequestMapping("/api/customers")
public class CustomerController {

	private final CustomerService customerService;
	private final WalletRepository walletRepository;

	public CustomerController(CustomerService customerService, WalletRepository walletRepository) {
		this.customerService = customerService;
		this.walletRepository = walletRepository;
	}

	@PostMapping
	public ResponseEntity<CustomerResponse> create(@Valid @RequestBody CreateCustomerRequest request) {
		Customer customer = customerService.create(request.name(), request.email(), request.phone());
		return ResponseEntity.created(URI.create("/api/customers/" + customer.getId()))
				.body(toResponse(customer));
	}

	@GetMapping("/{id}")
	public CustomerResponse getById(@PathVariable Long id) {
		return toResponse(customerService.getById(id));
	}

	@GetMapping
	public List<CustomerResponse> getAll() {
		return customerService.getAll().stream()
				.map(this::toResponse)
				.toList();
	}

	private CustomerResponse toResponse(Customer customer) {
		BigDecimal balance = walletRepository.findByCustomerId(customer.getId())
				.orElseThrow(() -> new IllegalStateException("A carteira do cliente nao foi encontrada."))
				.getBalance();
		return new CustomerResponse(
				customer.getId(),
				customer.getName(),
				customer.getEmail(),
				customer.getPhone(),
				customer.getPixKey(),
				balance);
	}

	public record CreateCustomerRequest(
			@NotBlank @Size(max = 120) String name,
			@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(max = 25)
			@Pattern(regexp = "\\+?[0-9() .-]{8,25}", message = "Informe um telefone valido.") String phone) {
	}

	public record CustomerResponse(
			Long id,
			String name,
			String email,
			String phone,
			String pixKey,
			BigDecimal walletBalance) {
	}
}
