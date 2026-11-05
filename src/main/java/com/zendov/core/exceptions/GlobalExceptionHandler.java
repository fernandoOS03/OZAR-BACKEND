package com.zendov.core.exceptions;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.zendov.core.exceptions.dto.ErrorResponse;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

	// ========== ERROR 400 (BAD REQUEST) ==========
	@ExceptionHandler(BadRequestException.class)
	public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				ex.getMessage(),
				LocalDateTime.now());

		return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERROR 401 (NO AUTENTICADO - AUTH-16) ==========
	@ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
	public ResponseEntity<ErrorResponse> handleAuthenticationCredentialsNotFound(AuthenticationCredentialsNotFoundException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.UNAUTHORIZED.value(),
				"Unauthorized",
				ex.getMessage() != null ? ex.getMessage() : "Credenciales de autenticación no encontradas",
				LocalDateTime.now());

		return new ResponseEntity<>(error, HttpStatus.UNAUTHORIZED);
	}

	// ========== ERROR 403 (ACCESO DENEGADO / OWNER-ONLY - AUTH-01, AUTH-11a) ==========
	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.FORBIDDEN.value(),
				"Forbidden",
				ex.getMessage() != null ? ex.getMessage() : "Acceso denegado: permisos insuficientes para la operación",
				LocalDateTime.now());

		return new ResponseEntity<>(error, HttpStatus.FORBIDDEN);
	}

	// ========== ERROR 403 (MÓDULO DESHABILITADO) ==========
	@ExceptionHandler(ModuleDisabledException.class)
	public ResponseEntity<ErrorResponse> handleModuleDisabled(ModuleDisabledException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.FORBIDDEN.value(),
				"Forbidden",
				ex.getMessage(),
				LocalDateTime.now());

		return new ResponseEntity<>(error, HttpStatus.FORBIDDEN);
	}

	// ========== ERROR 404 (NO ENCONTRADO) ==========
	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<ErrorResponse> handleResourceNotFound(ResourceNotFoundException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.NOT_FOUND.value(),
				"Not Found",
				ex.getMessage(),
				LocalDateTime.now());

		return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
	}

	// ========== ERROR 422 (UNPROCESSABLE ENTITY) ==========
	@ExceptionHandler(UnprocessableEntityException.class)
	public ResponseEntity<ErrorResponse> handleUnprocessableEntity(UnprocessableEntityException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.UNPROCESSABLE_ENTITY.value(),
				"Unprocessable Entity",
				ex.getMessage(),
				LocalDateTime.now());

		return new ResponseEntity<>(error, HttpStatus.UNPROCESSABLE_ENTITY);
	}

	// ========== ERROR 429 (RATE LIMIT EXCEEDED - AUTH-05, AUTH-07) ==========
	@ExceptionHandler(RateLimitExceededException.class)
	public ResponseEntity<ErrorResponse> handleRateLimitExceeded(RateLimitExceededException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.TOO_MANY_REQUESTS.value(),
				"Too Many Requests",
				ex.getMessage(),
				LocalDateTime.now());

		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
				.body(error);
	}

	// ========== ERROR DE VALIDACIÓN (400) ==========
	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
		String mensajeDetallado = ex.getBindingResult().getFieldErrors().stream()
				.map(error -> error.getField() + ": " + error.getDefaultMessage())
				.collect(Collectors.joining(", "));

		ErrorResponse error = new ErrorResponse(
				HttpStatus.BAD_REQUEST.value(),
				"Validation Error",
				mensajeDetallado,
				LocalDateTime.now());

		return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERROR 409 (CONFLICTO DE INTEGRIDAD) ==========
	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
		log.warn("Violación de integridad de datos en base de datos: {}", ex.getMessage(), ex);
		ErrorResponse error = new ErrorResponse(
				HttpStatus.CONFLICT.value(),
				"Conflict",
				"El registro viola una restricción de unicidad o integridad",
				LocalDateTime.now());
		return new ResponseEntity<>(error, HttpStatus.CONFLICT);
	}

	// ========== ERROR 400 (CUERPO NO LEGIBLE O INVÁLIDO) ==========
	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
		log.warn("Cuerpo de solicitud HTTP no legible o inválido: {}", ex.getMessage());
		ErrorResponse error = new ErrorResponse(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				"El formato del cuerpo de la solicitud es inválido o contiene valores no reconocidos",
				LocalDateTime.now());
		return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERROR 400 (TIPO DE PARÁMETROS) ==========
	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ErrorResponse> handleTypeMismatchException(MethodArgumentTypeMismatchException ex) {
		log.warn("Error en el formato o tipo de los parámetros: {}", ex.getMessage());
		ErrorResponse error = new ErrorResponse(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				"El formato o tipo de los parámetros enviados es inválido",
				LocalDateTime.now());
		return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERRORES INESPERADOS BUGS, 500 (LEAK-01) ==========
	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleGlobalException(Exception ex) {
		String traceId = UUID.randomUUID().toString().substring(0, 8);
		MDC.put("traceId", traceId);
		try {
			log.error("[traceId={}] Error interno no controlado", traceId, ex);
		} finally {
			MDC.remove("traceId");
		}
		ErrorResponse error = new ErrorResponse(
				HttpStatus.INTERNAL_SERVER_ERROR.value(),
				"Internal Server Error",
				"Ocurrió un error interno en el servidor. Código de referencia: " + traceId,
				LocalDateTime.now());
		return new ResponseEntity<>(error, HttpStatus.INTERNAL_SERVER_ERROR);
	}
}
