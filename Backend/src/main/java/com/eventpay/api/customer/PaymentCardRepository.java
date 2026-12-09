package com.eventpay.api.customer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface PaymentCardRepository extends JpaRepository<PaymentCard, Long> {

	List<PaymentCard> findAllByCustomerIdOrderByIdAsc(Long customerId);

	Optional<PaymentCard> findByIdAndCustomerId(Long id, Long customerId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@EntityGraph(attributePaths = "customer")
	@Query("select card from PaymentCard card where card.id = :cardId and card.customer.id = :customerId")
	Optional<PaymentCard> findByIdAndCustomerIdForUpdate(
			@Param("cardId") Long cardId,
			@Param("customerId") Long customerId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select card from PaymentCard card where card.id = :cardId")
	Optional<PaymentCard> findByIdForUpdate(@Param("cardId") Long cardId);
}
