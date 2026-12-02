package com.eventpay.api.event;

import com.eventpay.api.organizer.Organizer;
import com.eventpay.api.organizer.OrganizerRepository;
import com.eventpay.shared.error.InvalidBusinessRequestException;
import com.eventpay.shared.error.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class EventService {

	private final EventRepository eventRepository;
	private final OrganizerRepository organizerRepository;

	public EventService(EventRepository eventRepository, OrganizerRepository organizerRepository) {
		this.eventRepository = eventRepository;
		this.organizerRepository = organizerRepository;
	}

	@Transactional
	public Event create(
			Long organizerId,
			String name,
			String description,
			Integer durationMinutes,
			Integer capacity,
			EventStatus status,
			BigDecimal basePrice,
			BigDecimal promotionalPrice,
			BigDecimal vipPrice) {
		Organizer organizer = organizerRepository.findById(organizerId)
				.orElseThrow(() -> new ResourceNotFoundException("Organizador nao encontrado."));

		if (durationMinutes == null && capacity == null) {
			throw new InvalidBusinessRequestException("Informe a duracao ou a capacidade do evento.");
		}
		if (promotionalPrice != null && promotionalPrice.compareTo(basePrice) >= 0) {
			throw new InvalidBusinessRequestException("O preco promocional deve ser menor que o preco base.");
		}
		if (vipPrice != null && vipPrice.compareTo(basePrice) <= 0) {
			throw new InvalidBusinessRequestException("O preco VIP deve ser maior que o preco base.");
		}

		Event event = new Event(
				organizer,
				name,
				description,
				durationMinutes,
				capacity,
				status == null ? EventStatus.ATIVO : status,
				basePrice,
				promotionalPrice,
				vipPrice);
		return eventRepository.save(event);
	}

	@Transactional(readOnly = true)
	public Event getById(Long id) {
		return eventRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Evento ou servico nao encontrado."));
	}

	@Transactional(readOnly = true)
	public List<Event> getAll() {
		return eventRepository.findAllByOrderByIdAsc();
	}
}
