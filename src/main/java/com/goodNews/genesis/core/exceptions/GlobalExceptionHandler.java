package com.goodNews.genesis.core.exceptions;

import java.time.LocalDateTime;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.goodNews.genesis.core.exceptions.dto.ErrorResponse;

@RestControllerAdvice
public class GlobalExceptionHandler {

	// ========== ERROR 400 ==========
	@ExceptionHandler(BadRequestException.class)
	public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				ex.getMessage(),
				LocalDateTime.now());

		return new ResponseEntity<ErrorResponse>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERROR 422 (UNPROCESSABLE ENTITY) ==========
	@ExceptionHandler(UnprocessableEntityException.class)
	public ResponseEntity<ErrorResponse> handleUnprocessableEntity(UnprocessableEntityException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.UNPROCESSABLE_ENTITY.value(),
				"Unprocessable Entity",
				ex.getMessage(),
				LocalDateTime.now());

		return new ResponseEntity<ErrorResponse>(error, HttpStatus.UNPROCESSABLE_ENTITY);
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

		return new ResponseEntity<ErrorResponse>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERROR 404 ==========
	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<ErrorResponse> handleResourceNotFound(ResourceNotFoundException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.NOT_FOUND.value(),
				"No Encontrado",
				ex.getMessage(),
				LocalDateTime.now());

		return new ResponseEntity<ErrorResponse>(error, HttpStatus.NOT_FOUND);
	}

	// ========== ERROR 403 (MÓDULO DESHABILITADO) ==========
	@ExceptionHandler(ModuleDisabledException.class)
	public ResponseEntity<ErrorResponse> handleModuleDisabled(ModuleDisabledException ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.FORBIDDEN.value(),
				"Módulo Deshabilitado",
				ex.getMessage(),
				LocalDateTime.now());

		return new ResponseEntity<ErrorResponse>(error, HttpStatus.FORBIDDEN);
	}

	// ========== ERROR DE FORMATO / TIPO DE PARÁMETROS (400) ==========
	@ExceptionHandler({MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
	public ResponseEntity<ErrorResponse> handleTypeMismatchException(Exception ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				"Error en el formato o tipo de los parámetros enviados: " + ex.getMessage(),
				LocalDateTime.now());
		return new ResponseEntity<ErrorResponse>(error, HttpStatus.BAD_REQUEST);
	}

	// ========== ERRORES INESPERADOS BUGS, 500 ==========
	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleGlobalException(Exception ex) {
		ErrorResponse error = new ErrorResponse(
				HttpStatus.INTERNAL_SERVER_ERROR.value(),
				"Internal Server Error",
				"Ocurrió un error inesperado: " + ex.getMessage(),
				LocalDateTime.now());
		return new ResponseEntity<>(error, HttpStatus.INTERNAL_SERVER_ERROR);
	}

}




