package com.eventpay.api.event;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/events")
public class EventController {

	private final EventService eventService;

	public EventController(EventService eventService) {
		this.eventService = eventService;
	}

	@PostMapping
	public ResponseEntity<EventResponse> create(@Valid @RequestBody CreateEventRequest request) {
		Event event = eventService.create(
				request.organizerId(),
				request.name(),
				request.description(),
				request.durationMinutes(),
				request.capacity(),
				request.status(),
				request.basePrice(),
				request.promotionalPrice(),
				request.vipPrice());
		EventResponse response = EventResponse.from(event);
		return ResponseEntity.created(URI.create("/api/events/" + event.getId())).body(response);
	}

	@GetMapping("/{id}")
	public EventResponse getById(@PathVariable Long id) {
		return EventResponse.from(eventService.getById(id));
	}

	@GetMapping
	public List<EventResponse> getAll() {
		return eventService.getAll().stream()
				.map(EventResponse::from)
				.toList();
	}

	public record CreateEventRequest(
			@NotNull @Positive Long organizerId,
			@NotBlank @Size(max = 150) String name,
			@NotBlank @Size(max = 2000) String description,
			@Positive Integer durationMinutes,
			@Positive Integer capacity,
			EventStatus status,
			@NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal basePrice,
			@DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal promotionalPrice,
			@DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal vipPrice) {
	}

	public record EventResponse(
			Long id,
			Long organizerId,
			String name,
			String description,
			Integer durationMinutes,
			Integer capacity,
			EventStatus status,
			BigDecimal basePrice,
			BigDecimal promotionalPrice,
			BigDecimal vipPrice) {

		private static EventResponse from(Event event) {
			return new EventResponse(
					event.getId(),
					event.getOrganizer().getId(),
					event.getName(),
					event.getDescription(),
					event.getDurationMinutes(),
					event.getCapacity(),
					event.getStatus(),
					event.getBasePrice(),
					event.getPromotionalPrice(),
					event.getVipPrice());
		}
	}
}
