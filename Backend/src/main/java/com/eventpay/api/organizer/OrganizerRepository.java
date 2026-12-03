package com.eventpay.api.organizer;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrganizerRepository extends JpaRepository<Organizer, Long> {

	boolean existsByDocument(String document);

	List<Organizer> findAllByOrderByIdAsc();

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select organizer from Organizer organizer where organizer.id = :id")
	Optional<Organizer> findByIdForUpdate(@Param("id") Long id);
}
