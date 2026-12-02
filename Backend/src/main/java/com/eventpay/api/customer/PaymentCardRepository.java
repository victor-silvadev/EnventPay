package com.eventpay.api.customer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentCardRepository extends JpaRepository<PaymentCard, Long> {

	List<PaymentCard> findAllByCustomerIdOrderByIdAsc(Long customerId);

	Optional<PaymentCard> findByIdAndCustomerId(Long id, Long customerId);
}
