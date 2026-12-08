package com.eventpay.api.payment;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

	boolean existsByReservationId(Long reservationId);

	@EntityGraph(attributePaths = "reservation")
	Optional<Payment> findByReservationId(Long reservationId);
}
