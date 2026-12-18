package com.zendov.core.exceptions;

import java.io.IOException;
import java.sql.SQLTransientConnectionException;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.MDC;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.Nullable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.validation.ConstraintViolationException;

import com.zendov.core.exceptions.dto.ErrorResponse;

import lombok.extern.slf4j.Slf4j;

/**
 * Manejador global de excepciones para el API REST.
 * Extiende ResponseEntityExceptionHandler (M-05) para respetar los estados HTTP nativos
 * de errores de cliente (400, 404, 405, 413, 415), evitando que caigan en HTTP 500 generico.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private ErrorResponse buildError(HttpStatusCode status, ErrorCode code, String errorTitle, String mensaje) {
		return new ErrorResponse(status.value(), code, errorTitle, mensaje, LocalDateTime.now());
	}

	// ==========================================================
	// 1. SOBRESCRITURA DE MÉTODOS DE SPRING MVC (ResponseEntityExceptionHandler)
	// ==========================================================

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(
			MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		ErrorResponse error = construirErrorValidacion(ex, status);
		return new ResponseEntity<>(error, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleHttpMessageNotReadable(
			HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		log.warn("Cuerpo de solicitud HTTP no legible o inválido: {}", ex.getMessage());
		ErrorResponse error = construirErrorNoLegible(status);
		return new ResponseEntity<>(error, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleTypeMismatch(
			TypeMismatchException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		log.warn("Error en el formato o tipo de los parámetros: {}", ex.getMessage());
		ErrorResponse error = construirErrorTypeMismatch(status);
		return new ResponseEntity<>(error, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleHttpRequestMethodNotSupported(
			HttpRequestMethodNotSupportedException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		log.warn("Método HTTP no soportado: {}", ex.getMethod());
		ErrorResponse error = buildError(
				status,
				ErrorCode.METHOD_NOT_ALLOWED,
				"Method Not Allowed",
				"El método HTTP '" + ex.getMethod() + "' no está permitido para este endpoint");
		return new ResponseEntity<>(error, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleHttpMediaTypeNotSupported(
			HttpMediaTypeNotSupportedException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		log.warn("Tipo de contenido no soportado: {}", ex.getContentType());
		ErrorResponse error = buildError(
				status,
				ErrorCode.UNSUPPORTED_MEDIA_TYPE,
				"Unsupported Media Type",
				"El tipo de contenido enviado no es soportado");
		return new ResponseEntity<>(error, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleMissingServletRequestParameter(
			MissingServletRequestParameterException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		log.warn("Parámetro requerido ausente: {}", ex.getParameterName());
		ErrorResponse error = buildError(
				status,
				ErrorCode.MISSING_PARAMETER,
				"Bad Request",
				"El parámetro requerido '" + ex.getParameterName() + "' no fue proporcionado");
		return new ResponseEntity<>(error, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleNoResourceFoundException(
			NoResourceFoundException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		log.warn("Recurso estático o endpoint no encontrado: {}", ex.getResourcePath());
		ErrorResponse error = buildError(
				status,
				ErrorCode.ENDPOINT_NOT_FOUND,
				"Not Found",
				"El recurso solicitado no fue encontrado.");
		return new ResponseEntity<>(error, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleErrorResponseException(
			ErrorResponseException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		HttpStatus resolved = HttpStatus.resolve(status.value());
		String errorTitle = resolved != null ? resolved.getReasonPhrase() : "Error";
		String detail = ex instanceof ResponseStatusException rse && rse.getReason() != null
				? rse.getReason()
				: (ex.getBody().getDetail() != null ? ex.getBody().getDetail() : errorTitle);
		ErrorCode code = status.value() == HttpStatus.SERVICE_UNAVAILABLE.value()
				? ErrorCode.SERVICE_UNAVAILABLE
				: ErrorCode.HTTP_ERROR;
		ErrorResponse error = buildError(status, code, errorTitle, detail);
		return new ResponseEntity<>(error, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
			MaxUploadSizeExceededException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		log.warn("Tamaño de archivo excedido: {}", ex.getMessage());
		ErrorResponse error = buildError(
				status,
				ErrorCode.PAYLOAD_TOO_LARGE,
				"Payload Too Large",
				"El archivo supera el tamaño máximo permitido");
		return new ResponseEntity<>(error, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleExceptionInternal(
			Exception ex, @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
		if (body instanceof ErrorResponse) {
			return new ResponseEntity<>(body, headers, statusCode);
		}
		if (ex != null) {
			log.warn("Error HTTP {} manejado internamente: {}", statusCode.value(), ex.getMessage());
		}
		HttpStatus resolved = HttpStatus.resolve(statusCode.value());
		String errorTitle = resolved != null ? resolved.getReasonPhrase() : "Error";
		ErrorResponse error = buildError(statusCode, ErrorCode.HTTP_ERROR, errorTitle, errorTitle);
		return new ResponseEntity<>(error, headers, statusCode);
	}

	// Métodos auxiliares y de compatibilidad para llamadas directas/tests unitarios
	public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
		return new ResponseEntity<>(construirErrorValidacion(ex, HttpStatus.BAD_REQUEST), HttpStatus.BAD_REQUEST);
	}

	public ResponseEntity<ErrorResponse> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
		log.warn("Cuerpo de solicitud HTTP no legible o inválido: {}", ex.getMessage());
		return new ResponseEntity<>(construirErrorNoLegible(HttpStatus.BAD_REQUEST), HttpStatus.BAD_REQUEST);
	}

	public ResponseEntity<ErrorResponse> handleTypeMismatchException(MethodArgumentTypeMismatchException ex) {
		log.warn("Error en el formato o tipo de los parámetros: {}", ex.getMessage());
		return new ResponseEntity<>(construirErrorTypeMismatch(HttpStatus.BAD_REQUEST), HttpStatus.BAD_REQUEST);
	}

	private ErrorResponse construirErrorValidacion(MethodArgumentNotValidException ex, HttpStatusCode status) {
		String mensajeDetallado = ex.getBindingResult().getFieldErrors().stream()
				.map(error -> error.getField() + ": " + error.getDefaultMessage())
				.collect(Collectors.joining(", "));
		return buildError(status, ErrorCode.VALIDATION_ERROR, "Validation Error", mensajeDetallado);
	}

	private ErrorResponse construirErrorNoLegible(HttpStatusCode status) {
		return buildError(
				status,
				ErrorCode.INVALID_REQUEST_BODY,
				"Bad Request",
				"El formato del cuerpo de la solicitud es inválido o contiene valores no reconocidos");
	}

	private ErrorResponse construirErrorTypeMismatch(HttpStatusCode status) {
		return buildError(
				status,
				ErrorCode.INVALID_PARAMETER_TYPE,
				"Bad Request",
				"El formato o tipo de los parámetros enviados es inválido");
	}

	// ==========================================================
	// 2. EXCEPCIONES ESPECÍFICAS DE DOMINIO Y CONFLICTOS
	// ==========================================================

	// ========== ERROR 400 (BAD REQUEST DE DOMINIO) ==========
	@ExceptionHandler(BadRequestException.class)
	public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex) {
		ErrorResponse error = buildError(HttpStatus.BAD_REQUEST, ErrorCode.BAD_REQUEST, "Bad Request", ex.getMessage());
		return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERROR 400 (CONSTRAINT VIOLATION - JAKARTA VALIDATION) ==========
	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {
		log.warn("Violación de restricciones de validación: {}", ex.getMessage());
		String mensaje = ex.getConstraintViolations().stream()
				.map(v -> v.getPropertyPath() + ": " + v.getMessage())
				.collect(Collectors.joining(", "));
		if (mensaje == null || mensaje.isBlank()) {
			mensaje = ex.getMessage();
		}
		ErrorResponse error = buildError(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Bad Request", mensaje);
		return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERROR 400 (PROPERTY REFERENCE EXCEPTION - SORT INVÁLIDO) ==========
	@ExceptionHandler(PropertyReferenceException.class)
	public ResponseEntity<ErrorResponse> handlePropertyReferenceException(PropertyReferenceException ex) {
		log.warn("Referencia de propiedad de ordenamiento o filtrado inválida: {}", ex.getMessage());
		ErrorResponse error = buildError(
				HttpStatus.BAD_REQUEST,
				ErrorCode.INVALID_SORT_PROPERTY,
				"Bad Request",
				"El campo especificado para ordenamiento o búsqueda no es válido: " + ex.getPropertyName());
		return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERROR 401 (NO AUTENTICADO - AUTH-16) ==========
	@ExceptionHandler({
			AuthenticationCredentialsNotFoundException.class,
			BadCredentialsException.class
	})
	public ResponseEntity<ErrorResponse> handleAuthenticationException(Exception ex) {
		ErrorCode code = ex instanceof BadCredentialsException
				? ErrorCode.INVALID_CREDENTIALS
				: ErrorCode.AUTHENTICATION_REQUIRED;
		ErrorResponse error = buildError(
				HttpStatus.UNAUTHORIZED,
				code,
				"Unauthorized",
				ex.getMessage() != null ? ex.getMessage() : "Credenciales de autenticación no encontradas");
		return new ResponseEntity<>(error, HttpStatus.UNAUTHORIZED);
	}

	public ResponseEntity<ErrorResponse> handleAuthenticationCredentialsNotFound(AuthenticationCredentialsNotFoundException ex) {
		return handleAuthenticationException(ex);
	}

	// ========== ERROR 403 (ACCESO DENEGADO / OWNER-ONLY - AUTH-01, AUTH-11a) ==========
	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
		ErrorResponse error = buildError(
				HttpStatus.FORBIDDEN,
				ErrorCode.ACCESS_DENIED,
				"Forbidden",
				ex.getMessage() != null ? ex.getMessage() : "Acceso denegado: permisos insuficientes para la operación");
		return new ResponseEntity<>(error, HttpStatus.FORBIDDEN);
	}

	// ========== ERROR 403 (EVENTO FINALIZADO) ==========
	@ExceptionHandler(EventFinishedException.class)
	public ResponseEntity<ErrorResponse> handleEventFinished(EventFinishedException ex) {
		ErrorResponse error = buildError(
				HttpStatus.FORBIDDEN,
				ErrorCode.EVENT_FINISHED,
				"Forbidden",
				ex.getMessage());
		return new ResponseEntity<>(error, HttpStatus.FORBIDDEN);
	}

	// ========== ERROR 403 (MÓDULO DESHABILITADO) ==========
	@ExceptionHandler(ModuleDisabledException.class)
	public ResponseEntity<ErrorResponse> handleModuleDisabled(ModuleDisabledException ex) {
		ErrorResponse error = buildError(
				HttpStatus.FORBIDDEN,
				ErrorCode.MODULE_DISABLED,
				"Forbidden",
				ex.getMessage());
		return new ResponseEntity<>(error, HttpStatus.FORBIDDEN);
	}

	// ========== ERROR 404 (NO ENCONTRADO) ==========
	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<ErrorResponse> handleResourceNotFound(ResourceNotFoundException ex) {
		ErrorResponse error = buildError(
				HttpStatus.NOT_FOUND,
				ErrorCode.RESOURCE_NOT_FOUND,
				"Not Found",
				ex.getMessage());
		return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
	}

	// ========== ERROR 409 (CONFLICTO DE CONCURRENCIA OPTIMISTA - M-05) ==========
	@ExceptionHandler({
			ObjectOptimisticLockingFailureException.class,
			OptimisticLockingFailureException.class
	})
	public ResponseEntity<ErrorResponse> handleOptimisticLocking(Exception ex) {
		log.warn("Conflicto de concurrencia optimista: {}", ex.getMessage());
		ErrorResponse error = buildError(
				HttpStatus.CONFLICT,
				ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
				"Conflict",
				"Otro usuario modificó el recurso; recarga e inténtalo de nuevo");
		return new ResponseEntity<>(error, HttpStatus.CONFLICT);
	}

	// ========== ERROR 409 (CONFLICTO DE NEGOCIO) ==========
	@ExceptionHandler(ConflictException.class)
	public ResponseEntity<ErrorResponse> handleConflict(ConflictException ex) {
		ErrorResponse error = buildError(
				HttpStatus.CONFLICT,
				ErrorCode.BUSINESS_CONFLICT,
				"Conflict",
				ex.getMessage());
		return new ResponseEntity<>(error, HttpStatus.CONFLICT);
	}

	// ========== ERROR 409 (CONFLICTO DE INTEGRIDAD) ==========
	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
		log.warn("Violación de integridad de datos en base de datos: {}", ex.getMessage(), ex);
		ErrorResponse error = buildError(
				HttpStatus.CONFLICT,
				ErrorCode.DATA_INTEGRITY_VIOLATION,
				"Conflict",
				"El registro viola una restricción de unicidad o integridad");
		return new ResponseEntity<>(error, HttpStatus.CONFLICT);
	}

	// ========== ERROR 422 (UNPROCESSABLE ENTITY) ==========
	@ExceptionHandler(UnprocessableEntityException.class)
	public ResponseEntity<ErrorResponse> handleUnprocessableEntity(UnprocessableEntityException ex) {
		ErrorResponse error = buildError(
				HttpStatus.UNPROCESSABLE_ENTITY,
				ErrorCode.UNPROCESSABLE_ENTITY,
				"Unprocessable Entity",
				ex.getMessage());
		return new ResponseEntity<>(error, HttpStatus.UNPROCESSABLE_ENTITY);
	}

	// ========== ERROR 429 (RATE LIMIT EXCEEDED - AUTH-05, AUTH-07) ==========
	@ExceptionHandler(RateLimitExceededException.class)
	public ResponseEntity<ErrorResponse> handleRateLimitExceeded(RateLimitExceededException ex) {
		ErrorResponse error = buildError(
				HttpStatus.TOO_MANY_REQUESTS,
				ErrorCode.RATE_LIMIT_EXCEEDED,
				"Too Many Requests",
				ex.getMessage());
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
				.body(error);
	}

	// ========== ERROR 503 (CONEXIONES SATURADAS O INDISPONIBILIDAD TEMPORAL) ==========
	@ExceptionHandler({
			CannotCreateTransactionException.class,
			SQLTransientConnectionException.class
	})
	public ResponseEntity<ErrorResponse> handleConnectionPoolExhaustion(Exception ex) {
		String traceId = UUID.randomUUID().toString().substring(0, 8);
		MDC.put("traceId", traceId);
		try {
			log.error("[traceId={}] Saturación temporal de conexiones o indisponibilidad de base de datos: {}",
					traceId, ex.getMessage(), ex);
		} finally {
			MDC.remove("traceId");
		}
		ErrorResponse error = buildError(
				HttpStatus.SERVICE_UNAVAILABLE,
				ErrorCode.SERVICE_UNAVAILABLE,
				"Service Unavailable",
				"El servidor se encuentra temporalmente ocupado procesando solicitudes. Por favor, reintente en unos instantes. Código de referencia: "
						+ traceId);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.header(HttpHeaders.RETRY_AFTER, "3")
				.body(error);
	}

	// ========== DESCONEXIÓN PREMATURA DEL CLIENTE (BROKEN PIPE / CLIENT ABORT) ==========
	@Override
	@Nullable
	protected ResponseEntity<Object> handleAsyncRequestNotUsableException(
			AsyncRequestNotUsableException ex, WebRequest request) {
		handleAsyncRequestNotUsable(ex);
		return null;
	}

	public void handleAsyncRequestNotUsable(AsyncRequestNotUsableException ex) {
		log.debug("[ClientAbort] El cliente cerró la conexión HTTP asíncrona antes de completar la transferencia: {}", ex.getMessage());
	}

	@ExceptionHandler(IOException.class)
	public ResponseEntity<ErrorResponse> handleIOException(IOException ex) {
		String msg = ex.getMessage() != null ? ex.getMessage() : "";
		Throwable rootCause = NestedExceptionUtils.getMostSpecificCause(ex);
		String rootMsg = rootCause != null && rootCause.getMessage() != null ? rootCause.getMessage() : "";

		if (msg.contains("Broken pipe") || rootMsg.contains("Broken pipe")
				|| msg.contains("Connection reset") || rootMsg.contains("Connection reset")
				|| msg.contains("connection was aborted") || rootMsg.contains("connection was aborted")) {
			log.debug("[ClientAbort] El socket HTTP fue cerrado por el cliente: {}", rootMsg);
			return null;
		}

		String traceId = UUID.randomUUID().toString().substring(0, 8);
		log.error("[traceId={}] Error de E/S no controlado", traceId, ex);
		ErrorResponse error = buildError(
				HttpStatus.INTERNAL_SERVER_ERROR,
				ErrorCode.INTERNAL_SERVER_ERROR,
				"Internal Server Error",
				"Error de comunicación de datos. Código de referencia: " + traceId);
		return new ResponseEntity<>(error, HttpStatus.INTERNAL_SERVER_ERROR);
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
		ErrorResponse error = buildError(
				HttpStatus.INTERNAL_SERVER_ERROR,
				ErrorCode.INTERNAL_SERVER_ERROR,
				"Internal Server Error",
				"Ocurrió un error interno en el servidor. Código de referencia: " + traceId);
		return new ResponseEntity<>(error, HttpStatus.INTERNAL_SERVER_ERROR);
	}
}
