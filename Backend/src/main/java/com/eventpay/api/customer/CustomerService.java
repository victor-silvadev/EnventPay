package com.eventpay.api.customer;

import com.eventpay.api.wallet.Wallet;
import com.eventpay.shared.error.ResourceConflictException;
import com.eventpay.shared.error.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class CustomerService {

	private final CustomerRepository customerRepository;

	public CustomerService(CustomerRepository customerRepository) {
		this.customerRepository = customerRepository;
	}

	@Transactional
	public Customer create(String name, String email, String phone) {
		String normalizedEmail = email.trim().toLowerCase();
		if (customerRepository.existsByEmail(normalizedEmail)) {
			throw new ResourceConflictException("Ja existe um cliente com este e-mail.");
		}

		Customer customer = new Customer(
				name.trim(),
				normalizedEmail,
				phone.trim(),
				"ep-" + UUID.randomUUID());
		customer.setWallet(new Wallet(customer, BigDecimal.ZERO.setScale(2)));
		return customerRepository.save(customer);
	}

	@Transactional(readOnly = true)
	public Customer getById(Long id) {
		return customerRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Cliente nao encontrado."));
	}

	@Transactional(readOnly = true)
	public List<Customer> getAll() {
		return customerRepository.findAllByOrderByIdAsc();
	}
}
