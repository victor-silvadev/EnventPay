package com.eventpay.api.health;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/test-validation")
public class ValidationProbeController {

	@PostMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void validate(@Valid @RequestBody TestRequest request) {
	}

	public record TestRequest(@NotBlank String name) {
	}
}
