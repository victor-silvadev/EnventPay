package com.eventpay.api.organizer;

import com.eventpay.shared.error.ResourceConflictException;
import com.eventpay.shared.error.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class OrganizerService {

	private final OrganizerRepository organizerRepository;

	public OrganizerService(OrganizerRepository organizerRepository) {
		this.organizerRepository = organizerRepository;
	}

	@Transactional
	public Organizer create(String name, String document, String email, String phone) {
		if (organizerRepository.existsByDocument(document)) {
			throw new ResourceConflictException("Ja existe um organizador com este documento.");
		}

		return organizerRepository.save(new Organizer(name, document, email, phone));
	}

	@Transactional(readOnly = true)
	public Organizer getById(Long id) {
		return organizerRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Organizador nao encontrado."));
	}

	@Transactional(readOnly = true)
	public List<Organizer> getAll() {
		return organizerRepository.findAllByOrderByIdAsc();
	}
}
