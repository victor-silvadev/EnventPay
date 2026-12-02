package com.eventpay.api.customer;

import com.eventpay.shared.error.InvalidBusinessRequestException;
import com.eventpay.shared.error.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

@Service
public class PaymentCardService {

	private final CustomerRepository customerRepository;
	private final PaymentCardRepository paymentCardRepository;

	public PaymentCardService(CustomerRepository customerRepository, PaymentCardRepository paymentCardRepository) {
		this.customerRepository = customerRepository;
		this.paymentCardRepository = paymentCardRepository;
	}

	@Transactional
	public PaymentCard create(
			Long customerId,
			CardType type,
			CardBrand brand,
			String lastFour,
			int expirationMonth,
			int expirationYear,
			BigDecimal creditLimit) {
		Customer customer = customerRepository.findById(customerId)
				.orElseThrow(() -> new ResourceNotFoundException("Cliente nao encontrado."));
		if (YearMonth.of(expirationYear, expirationMonth).isBefore(YearMonth.now())) {
			throw new InvalidBusinessRequestException("O cartao simulado ja esta vencido.");
		}
		if (type == CardType.CREDITO && creditLimit == null) {
			throw new InvalidBusinessRequestException("Informe o limite ficticio para o cartao de credito.");
		}
		if (type == CardType.DEBITO && creditLimit != null) {
			throw new InvalidBusinessRequestException("Cartao de debito nao possui limite de credito.");
		}

		return paymentCardRepository.save(new PaymentCard(
				customer,
				type,
				brand,
				lastFour,
				expirationMonth,
				expirationYear,
				creditLimit));
	}

	@Transactional(readOnly = true)
	public List<PaymentCard> getAllForCustomer(Long customerId) {
		if (!customerRepository.existsById(customerId)) {
			throw new ResourceNotFoundException("Cliente nao encontrado.");
		}
		return paymentCardRepository.findAllByCustomerIdOrderByIdAsc(customerId);
	}

	@Transactional(readOnly = true)
	public PaymentCard getById(Long customerId, Long cardId) {
		return paymentCardRepository.findByIdAndCustomerId(cardId, customerId)
				.orElseThrow(() -> new ResourceNotFoundException("Cartao nao encontrado."));
	}
}
