package com.eventpay.api.reservation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

	@Query("""
			select coalesce(sum(reservation.quantity), 0)
			from Reservation reservation
			where reservation.event.id = :eventId
			  and reservation.scheduledAt = :scheduledAt
			  and (
			    reservation.status = com.eventpay.api.reservation.ReservationStatus.CONFIRMADO
			    or (
			      reservation.status = com.eventpay.api.reservation.ReservationStatus.PENDENTE_PAGAMENTO
			      and reservation.expiresAt > :now
			    )
			  )
			""")
	long sumActiveQuantityForEventAndTime(
			@Param("eventId") Long eventId,
			@Param("scheduledAt") OffsetDateTime scheduledAt,
			@Param("now") OffsetDateTime now);

	@Query("""
			select reservation
			from Reservation reservation
			join fetch reservation.event event
			where event.organizer.id = :organizerId
			  and (
			    reservation.status = com.eventpay.api.reservation.ReservationStatus.CONFIRMADO
			    or (
			      reservation.status = com.eventpay.api.reservation.ReservationStatus.PENDENTE_PAGAMENTO
			      and reservation.expiresAt > :now
			    )
			  )
			""")
	List<Reservation> findActiveForOrganizer(
			@Param("organizerId") Long organizerId,
			@Param("now") OffsetDateTime now);

	@EntityGraph(attributePaths = {"customer", "event"})
	List<Reservation> findAllByCustomerIdOrderByCreatedAtDesc(Long customerId);

	@EntityGraph(attributePaths = {"customer", "event"})
	Optional<Reservation> findByIdAndCustomerId(Long id, Long customerId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@EntityGraph(attributePaths = {"customer", "event"})
	@Query("select reservation from Reservation reservation where reservation.id = :id")
	Optional<Reservation> findByIdForUpdate(@Param("id") Long id);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update Reservation reservation
			set reservation.status = com.eventpay.api.reservation.ReservationStatus.CANCELADO,
			    reservation.cancelledAt = :now,
			    reservation.cancellationReason = 'EXPIRACAO_PAGAMENTO'
			where reservation.status = com.eventpay.api.reservation.ReservationStatus.PENDENTE_PAGAMENTO
			  and reservation.expiresAt <= :now
			""")
	int cancelExpiredPendingReservations(@Param("now") OffsetDateTime now);
}
