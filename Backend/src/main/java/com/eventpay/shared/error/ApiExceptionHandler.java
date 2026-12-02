package com.eventpay.shared.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.converter.HttpMessageNotReadableException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.TreeMap;

@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(InvalidBusinessRequestException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidBusinessRequest(
			InvalidBusinessRequestException exception,
			HttpServletRequest request) {
		return createResponse(
				HttpStatus.BAD_REQUEST,
				exception.getMessage(),
				request,
				Map.of());
	}

	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleResourceNotFound(
			ResourceNotFoundException exception,
			HttpServletRequest request) {
		return createResponse(HttpStatus.NOT_FOUND, exception.getMessage(), request, Map.of());
	}

	@ExceptionHandler({ResourceConflictException.class, DataIntegrityViolationException.class})
	public ResponseEntity<ApiErrorResponse> handleResourceConflict(
			Exception exception,
			HttpServletRequest request) {
		String message = exception instanceof ResourceConflictException
				? exception.getMessage()
				: "Os dados informados conflitam com um registro existente.";
		return createResponse(HttpStatus.CONFLICT, message, request, Map.of());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidArguments(
			MethodArgumentNotValidException exception,
			HttpServletRequest request) {
		Map<String, String> details = new TreeMap<>();
		for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
			details.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
		}

		return createResponse(HttpStatus.BAD_REQUEST, "Requisicao invalida.", request, details);
	}

	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<ApiErrorResponse> handleConstraintViolation(
			ConstraintViolationException exception,
			HttpServletRequest request) {
		Map<String, String> details = new TreeMap<>();
		exception.getConstraintViolations().forEach(violation ->
				details.putIfAbsent(violation.getPropertyPath().toString(), violation.getMessage()));

		return createResponse(HttpStatus.BAD_REQUEST, "Requisicao invalida.", request, details);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiErrorResponse> handleUnreadableMessage(
			HttpMessageNotReadableException exception,
			HttpServletRequest request) {
		return createResponse(HttpStatus.BAD_REQUEST, "O corpo da requisicao e invalido.", request, Map.of());
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiErrorResponse> handleUnexpectedError(
			Exception exception,
			HttpServletRequest request) {
		if (exception instanceof ErrorResponse springError) {
			HttpStatusCode status = springError.getStatusCode();
			String message;
			if (status.is5xxServerError()) {
				log.error("Erro HTTP inesperado ao processar {} {}", request.getMethod(), request.getRequestURI(), exception);
				message = "Ocorreu um erro interno.";
			} else if (status.value() == HttpStatus.NOT_FOUND.value()) {
				message = "Recurso nao encontrado.";
			} else if (status.value() == HttpStatus.METHOD_NOT_ALLOWED.value()) {
				message = "Metodo HTTP nao permitido.";
			} else if (status.is4xxClientError()) {
				message = "A requisicao nao pode ser processada.";
			} else {
				message = status.toString();
			}
			return createResponse(status, message, request, Map.of());
		}

		log.error("Erro inesperado ao processar {} {}", request.getMethod(), request.getRequestURI(), exception);
		return createResponse(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"Ocorreu um erro interno.",
				request,
				Map.of());
	}

	private ResponseEntity<ApiErrorResponse> createResponse(
			HttpStatusCode status,
			String message,
			HttpServletRequest request,
			Map<String, String> details) {
		HttpStatus resolvedStatus = HttpStatus.resolve(status.value());
		String error = resolvedStatus == null ? status.toString() : resolvedStatus.getReasonPhrase();
		ApiErrorResponse body = new ApiErrorResponse(
				OffsetDateTime.now(ZoneOffset.UTC),
				status.value(),
				error,
				message,
				request.getRequestURI(),
				details);
		return ResponseEntity.status(status).body(body);
	}
}
