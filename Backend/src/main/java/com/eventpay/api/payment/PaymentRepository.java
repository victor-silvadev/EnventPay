package com.eventpay.api.payment;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.time.OffsetDateTime;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

	boolean existsByReservationId(Long reservationId);

	@EntityGraph(attributePaths = "reservation")
	Optional<Payment> findByReservationId(Long reservationId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@EntityGraph(attributePaths = {"reservation", "reservation.customer", "paymentCard"})
	@Query("select payment from Payment payment where payment.id = :id")
	Optional<Payment> findByIdForUpdate(@Param("id") Long id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@EntityGraph(attributePaths = {"reservation", "reservation.customer", "paymentCard"})
	@Query("select payment from Payment payment where payment.reservation.id = :reservationId")
	Optional<Payment> findByReservationIdForUpdate(@Param("reservationId") Long reservationId);

	@Query("""
			select payment.id
			from Payment payment
			where payment.status = com.eventpay.api.payment.PaymentStatus.PENDENTE
			  and payment.reservation.expiresAt <= :now
			""")
	List<Long> findExpiredPendingPaymentIds(@Param("now") OffsetDateTime now);

	boolean existsByProviderEventId(String providerEventId);
}
