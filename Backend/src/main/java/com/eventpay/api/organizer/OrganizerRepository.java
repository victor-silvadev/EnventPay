package com.eventpay.api.organizer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrganizerRepository extends JpaRepository<Organizer, Long> {

	boolean existsByDocument(String document);

	List<Organizer> findAllByOrderByIdAsc();
}
