package com.eventpay.api.organizer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/organizers")
public class OrganizerController {

	private final OrganizerService organizerService;

	public OrganizerController(OrganizerService organizerService) {
		this.organizerService = organizerService;
	}

	@PostMapping
	public ResponseEntity<OrganizerResponse> create(@Valid @RequestBody CreateOrganizerRequest request) {
		Organizer organizer = organizerService.create(
				request.name(),
				request.document(),
				request.email(),
				request.phone());
		OrganizerResponse response = OrganizerResponse.from(organizer);
		return ResponseEntity.created(URI.create("/api/organizers/" + organizer.getId())).body(response);
	}

	@GetMapping("/{id}")
	public OrganizerResponse getById(@PathVariable Long id) {
		return OrganizerResponse.from(organizerService.getById(id));
	}

	@GetMapping
	public List<OrganizerResponse> getAll() {
		return organizerService.getAll().stream()
				.map(OrganizerResponse::from)
				.toList();
	}

	public record CreateOrganizerRequest(
			@NotBlank @Size(max = 120) String name,
			@NotBlank @Pattern(regexp = "\\d{11}|\\d{14}", message = "Informe CPF ou CNPJ com apenas numeros.") String document,
			@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(max = 25)
			@Pattern(regexp = "\\+?[0-9() .-]{8,25}", message = "Informe um telefone valido.") String phone) {
	}

	public record OrganizerResponse(Long id, String name, String document, String email, String phone) {

		private static OrganizerResponse from(Organizer organizer) {
			return new OrganizerResponse(
					organizer.getId(),
					organizer.getName(),
					organizer.getDocument(),
					organizer.getEmail(),
					organizer.getPhone());
		}
	}
}
