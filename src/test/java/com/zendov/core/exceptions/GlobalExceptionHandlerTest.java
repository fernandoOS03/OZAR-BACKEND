package com.zendov.core.exceptions;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.data.util.TypeInformation;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zendov.core.exceptions.dto.ErrorResponse;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.pagos.entities.AccountPayEntity;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler exceptionHandler;
    private ObjectMapper objectMapper;
    private WebRequest mockWebRequest;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler();
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        mockWebRequest = mock(WebRequest.class);
    }

    @Test
    @DisplayName("handleGlobalException debe ocultar SQL y paquetes com.zendov generando un traceId seguro")
    void testHandleGlobalException_HidesSqlAndPackageInternals() throws Exception {
        RuntimeException ex = new RuntimeException("SELECT * FROM secret_table WHERE api_key = 'super_secret'");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleGlobalException(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());

        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(500, body.status());
        assertEquals(ErrorCode.INTERNAL_SERVER_ERROR, body.code());
        assertEquals("Internal Server Error", body.error());
        assertTrue(body.mensaje().startsWith("Ocurrió un error interno en el servidor. Código de referencia: "));

        // Serializar a JSON para verificar que ningún campo del payload filtre datos sensibles
        String json = objectMapper.writeValueAsString(body);

        assertFalse(json.contains("secret_table"), "El JSON de respuesta no debe contener 'secret_table'");
        assertFalse(json.contains("super_secret"), "El JSON de respuesta no debe contener secretos");
        assertFalse(json.contains("com.zendov"), "El JSON de respuesta no debe exponer paquetes com.zendov");
        assertFalse(json.contains("RuntimeException"), "El JSON de respuesta no debe exponer nombres de excepción internos");
    }

    @Test
    @DisplayName("handleHttpMessageNotReadable debe devolver mensaje seguro sin filtrar clases de Jackson ni paquetes")
    void testHandleHttpMessageNotReadable_SafeMessage() throws Exception {
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "JSON parse error: Cannot deserialize instance of `com.zendov.modulos.usuario.dto.UserDTO` out of START_ARRAY");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleHttpMessageNotReadable(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());

        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(400, body.status());
        assertEquals("El formato del cuerpo de la solicitud es inválido o contiene valores no reconocidos", body.mensaje());

        String json = objectMapper.writeValueAsString(body);
        assertFalse(json.contains("com.zendov"), "No debe filtrar el paquete del DTO com.zendov");
        assertFalse(json.contains("Cannot deserialize"), "No debe filtrar mensajes internos de Jackson");
    }

    @Test
    @DisplayName("handleDataIntegrityViolation debe devolver 409 Conflict con mensaje de negocio seguro")
    void testHandleDataIntegrityViolation_SafeMessage() throws Exception {
        DataIntegrityViolationException ex = new DataIntegrityViolationException(
                "ERROR: duplicate key value violates unique constraint \"uq_participante_email_secret_table\"");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleDataIntegrityViolation(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());

        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(409, body.status());
        assertEquals(ErrorCode.DATA_INTEGRITY_VIOLATION, body.code());
        assertEquals("Conflict", body.error());
        assertEquals("El registro viola una restricción de unicidad o integridad", body.mensaje());

        String json = objectMapper.writeValueAsString(body);
        assertFalse(json.contains("secret_table"), "No debe filtrar nombres de tablas o constraints internas");
        assertFalse(json.contains("duplicate key value"), "No debe filtrar errores nativos de PostgreSQL");
    }

    @Test
    @DisplayName("handleConnectionPoolExhaustion debe devolver 503 Service Unavailable y cabecera Retry-After: 3")
    void testHandleConnectionPoolExhaustion_Returns503WithRetryAfter() {
        org.springframework.transaction.CannotCreateTransactionException ex =
                new org.springframework.transaction.CannotCreateTransactionException("Could not open JPA EntityManager for transaction",
                        new java.sql.SQLTransientConnectionException("HikariPool-1 - Connection is not available, request timed out after 30000ms."));

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleConnectionPoolExhaustion(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("3", response.getHeaders().getFirst(org.springframework.http.HttpHeaders.RETRY_AFTER));

        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(503, body.status());
        assertEquals("Service Unavailable", body.error());
        assertTrue(body.mensaje().contains("El servidor se encuentra temporalmente ocupado procesando solicitudes"));
        assertTrue(body.mensaje().contains("Código de referencia: "));
    }

    @Test
    @DisplayName("handleAsyncRequestNotUsable no debe lanzar error ni intentar escribir respuesta cuando el cliente aborta")
    void testHandleAsyncRequestNotUsable_SilencesGracefully() {
        org.springframework.web.context.request.async.AsyncRequestNotUsableException ex =
                new org.springframework.web.context.request.async.AsyncRequestNotUsableException("ServletOutputStream failed to flush: java.io.IOException: Broken pipe");

        assertDoesNotThrow(() -> exceptionHandler.handleAsyncRequestNotUsable(ex));
    }

    @Test
    @DisplayName("handleIOException debe ignorar silenciosamente Broken pipe retornando null")
    void testHandleIOException_BrokenPipeReturnsNull() {
        java.io.IOException ex = new java.io.IOException("Broken pipe");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleIOException(ex);

        assertNull(response, "Broken pipe no debe generar cuerpo de respuesta porque el socket está cerrado");
    }

    @Test
    @DisplayName("handleIOException debe retornar 500 para IOExceptions reales no relacionadas con desconexión")
    void testHandleIOException_GenericReturns500() {
        java.io.IOException ex = new java.io.IOException("Disk read error");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleIOException(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals(500, response.getBody().status());
    }

    // ==========================================================
    // NUEVAS PRUEBAS M-05: Errores de cliente y conflictos
    // ==========================================================

    @Test
    @DisplayName("M-05: OptimisticLockingFailureException debe devolver HTTP 409 Conflict con mensaje amigable")
    void testHandleOptimisticLocking_DaoException() {
        OptimisticLockingFailureException ex = new OptimisticLockingFailureException("Fila modificada concurrentemente");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleOptimisticLocking(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(409, body.status());
        assertEquals(ErrorCode.OPTIMISTIC_LOCK_CONFLICT, body.code());
        assertEquals("Conflict", body.error());
        assertEquals("Otro usuario modificó el recurso; recarga e inténtalo de nuevo", body.mensaje());
    }

    @Test
    @DisplayName("M-05: ObjectOptimisticLockingFailureException debe devolver HTTP 409 Conflict")
    void testHandleOptimisticLocking_OrmException() {
        ObjectOptimisticLockingFailureException ex =
                new ObjectOptimisticLockingFailureException(AccountPayEntity.class, "id-123");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleOptimisticLocking(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(409, response.getBody().status());
        assertEquals("Otro usuario modificó el recurso; recarga e inténtalo de nuevo", response.getBody().mensaje());
    }

    @Test
    @DisplayName("M-05: ConstraintViolationException de Jakarta Validation debe devolver HTTP 400 Bad Request")
    void testHandleConstraintViolation_Returns400() {
        ConstraintViolation<?> violation = mock(ConstraintViolation.class);
        Path path = mock(Path.class);
        when(path.toString()).thenReturn("monto");
        when(violation.getPropertyPath()).thenReturn(path);
        when(violation.getMessage()).thenReturn("debe ser mayor a 0");

        ConstraintViolationException ex = new ConstraintViolationException(Set.of(violation));

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleConstraintViolation(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(400, body.status());
        assertEquals("Bad Request", body.error());
        assertTrue(body.mensaje().contains("monto: debe ser mayor a 0"));
    }

    @Test
    @DisplayName("M-05: PropertyReferenceException de Spring Data debe devolver HTTP 400 Bad Request")
    void testHandlePropertyReferenceException_Returns400() {
        PropertyReferenceException ex = new PropertyReferenceException(
                "campoInexistente", TypeInformation.of(EventoEntity.class), List.of());

        ResponseEntity<ErrorResponse> response = exceptionHandler.handlePropertyReferenceException(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(400, body.status());
        assertEquals("Bad Request", body.error());
        assertTrue(body.mensaje().contains("campoInexistente"));
    }

    @Test
    @DisplayName("M-05: HttpRequestMethodNotSupportedException de Spring MVC debe devolver HTTP 405 Method Not Allowed")
    void testHandleHttpRequestMethodNotSupported_Returns405() {
        HttpRequestMethodNotSupportedException ex =
                new HttpRequestMethodNotSupportedException("POST", List.of("GET", "PUT"));

        ResponseEntity<Object> response = exceptionHandler.handleHttpRequestMethodNotSupported(
                ex, new HttpHeaders(), HttpStatus.METHOD_NOT_ALLOWED, mockWebRequest);

        assertNotNull(response);
        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
        assertTrue(response.getBody() instanceof ErrorResponse);
        ErrorResponse body = (ErrorResponse) response.getBody();
        assertEquals(405, body.status());
        assertEquals("Method Not Allowed", body.error());
        assertTrue(body.mensaje().contains("POST"));
    }

    @Test
    @DisplayName("M-05: HttpMediaTypeNotSupportedException de Spring MVC debe devolver HTTP 415 Unsupported Media Type")
    void testHandleHttpMediaTypeNotSupported_Returns415() {
        HttpMediaTypeNotSupportedException ex =
                new HttpMediaTypeNotSupportedException(MediaType.APPLICATION_XML, List.of(MediaType.APPLICATION_JSON));

        ResponseEntity<Object> response = exceptionHandler.handleHttpMediaTypeNotSupported(
                ex, new HttpHeaders(), HttpStatus.UNSUPPORTED_MEDIA_TYPE, mockWebRequest);

        assertNotNull(response);
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, response.getStatusCode());
        assertTrue(response.getBody() instanceof ErrorResponse);
        ErrorResponse body = (ErrorResponse) response.getBody();
        assertEquals(415, body.status());
        assertEquals("Unsupported Media Type", body.error());
    }

    @Test
    @DisplayName("M-05: MissingServletRequestParameterException debe devolver HTTP 400 Bad Request")
    void testHandleMissingServletRequestParameter_Returns400() {
        MissingServletRequestParameterException ex =
                new MissingServletRequestParameterException("slug", "String");

        ResponseEntity<Object> response = exceptionHandler.handleMissingServletRequestParameter(
                ex, new HttpHeaders(), HttpStatus.BAD_REQUEST, mockWebRequest);

        assertNotNull(response);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertTrue(response.getBody() instanceof ErrorResponse);
        ErrorResponse body = (ErrorResponse) response.getBody();
        assertEquals(400, body.status());
        assertTrue(body.mensaje().contains("slug"));
    }

    @Test
    @DisplayName("M-05: NoResourceFoundException de Spring MVC debe devolver HTTP 404 Not Found")
    void testHandleNoResourceFoundException_Returns404() {
        NoResourceFoundException ex =
                new NoResourceFoundException(HttpMethod.GET, "static/unknown.css");

        ResponseEntity<Object> response = exceptionHandler.handleNoResourceFoundException(
                ex, new HttpHeaders(), HttpStatus.NOT_FOUND, mockWebRequest);

        assertNotNull(response);
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertTrue(response.getBody() instanceof ErrorResponse);
        ErrorResponse body = (ErrorResponse) response.getBody();
        assertEquals(404, body.status());
        assertFalse(body.mensaje().contains("static/unknown.css"));
        assertEquals("El recurso solicitado no fue encontrado.", body.mensaje());
    }

    @Test
    @DisplayName("ResponseStatusException 503 debe devolver HTTP 503 Service Unavailable con ErrorCode.SERVICE_UNAVAILABLE")
    void testHandleErrorResponseException_ServiceUnavailable_Returns503() {
        ResponseStatusException ex = new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "No se pudo verificar la cuota de almacenamiento en este momento; por favor reintente.");

        ResponseEntity<Object> response = exceptionHandler.handleErrorResponseException(
                ex, new HttpHeaders(), HttpStatus.SERVICE_UNAVAILABLE, mockWebRequest);

        assertNotNull(response);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertTrue(response.getBody() instanceof ErrorResponse);
        ErrorResponse body = (ErrorResponse) response.getBody();
        assertEquals(503, body.status());
        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, body.code());
        assertEquals("No se pudo verificar la cuota de almacenamiento en este momento; por favor reintente.", body.mensaje());
    }

    @Test
    @DisplayName("M-05: MaxUploadSizeExceededException de Spring MVC debe devolver HTTP 413 Payload Too Large")
    void testHandleMaxUploadSizeExceededException_Returns413() {
        MaxUploadSizeExceededException ex = new MaxUploadSizeExceededException(10485760L);

        ResponseEntity<Object> response = exceptionHandler.handleMaxUploadSizeExceededException(
                ex, new HttpHeaders(), HttpStatus.PAYLOAD_TOO_LARGE, mockWebRequest);

        assertNotNull(response);
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, response.getStatusCode());
        assertTrue(response.getBody() instanceof ErrorResponse);
        ErrorResponse body = (ErrorResponse) response.getBody();
        assertEquals(413, body.status());
        assertEquals("Payload Too Large", body.error());
        assertEquals("El archivo supera el tamaño máximo permitido", body.mensaje());
    }

    @Test
    @DisplayName("B-02: BadCredentialsException debe devolver HTTP 401 Unauthorized con formato ErrorResponse estándar")
    void testHandleBadCredentialsException_Returns401() {
        org.springframework.security.authentication.BadCredentialsException ex =
                new org.springframework.security.authentication.BadCredentialsException("Usuario o contraseña incorrectos");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleAuthenticationException(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(401, response.getBody().status());
        assertEquals(ErrorCode.INVALID_CREDENTIALS, response.getBody().code());
        assertEquals("Unauthorized", response.getBody().error());
        assertEquals("Usuario o contraseña incorrectos", response.getBody().mensaje());
    }

    @Test
    @DisplayName("AuthenticationCredentialsNotFoundException debe devolver HTTP 401 con código AUTHENTICATION_REQUIRED")
    void testHandleAuthenticationCredentialsNotFound_Returns401WithCode() {
        org.springframework.security.authentication.AuthenticationCredentialsNotFoundException ex =
                new org.springframework.security.authentication.AuthenticationCredentialsNotFoundException("Token requerido");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleAuthenticationException(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(401, response.getBody().status());
        assertEquals(ErrorCode.AUTHENTICATION_REQUIRED, response.getBody().code());
        assertEquals("Unauthorized", response.getBody().error());
        assertEquals("Token requerido", response.getBody().mensaje());
    }

    @Test
    @DisplayName("EventFinishedException debe devolver HTTP 403 Forbidden con código EVENT_FINISHED")
    void testHandleEventFinished_Returns403WithEventFinishedCode() throws Exception {
        EventFinishedException ex = new EventFinishedException("El evento ha finalizado");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleEventFinished(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(403, body.status());
        assertEquals(ErrorCode.EVENT_FINISHED, body.code());
        assertEquals("Forbidden", body.error());
        assertEquals("El evento ha finalizado", body.mensaje());

        String json = objectMapper.writeValueAsString(body);
        assertTrue(json.contains("\"code\":\"EVENT_FINISHED\""));
        assertTrue(json.contains("\"message\":\"El evento ha finalizado\""));
    }

    @Test
    @DisplayName("ModuleDisabledException debe devolver HTTP 403 Forbidden con código MODULE_DISABLED")
    void testHandleModuleDisabled_Returns403WithModuleDisabledCode() {
        ModuleDisabledException ex = new ModuleDisabledException("Módulo deshabilitado");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleModuleDisabled(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(403, body.status());
        assertEquals(ErrorCode.MODULE_DISABLED, body.code());
        assertEquals("Forbidden", body.error());
        assertEquals("Módulo deshabilitado", body.mensaje());
    }

    @Test
    @DisplayName("ResourceNotFoundException debe devolver HTTP 404 Not Found con código RESOURCE_NOT_FOUND")
    void testHandleResourceNotFound_Returns404WithCode() {
        ResourceNotFoundException ex = new ResourceNotFoundException("Evento no encontrado");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleResourceNotFound(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        ErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(404, body.status());
        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, body.code());
        assertEquals("Not Found", body.error());
        assertEquals("Evento no encontrado", body.mensaje());
    }

    @Test
    @DisplayName("A-08: handleExceptionInternal nunca filtra ex.getMessage() crudo al cliente y devuelve errorTitle seguro")
    void testHandleExceptionInternal_NeverLeaksRawExceptionMessage() throws Exception {
        Exception ex = new RuntimeException("Internal DB error: SELECT * FROM com.zendov.SecretTable WHERE token='abc'");

        ResponseEntity<Object> response = exceptionHandler.handleExceptionInternal(
                ex, null, new HttpHeaders(), HttpStatus.BAD_REQUEST, mockWebRequest);

        assertNotNull(response);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertInstanceOf(ErrorResponse.class, response.getBody());

        ErrorResponse body = (ErrorResponse) response.getBody();
        assertEquals(400, body.status());
        assertEquals("Bad Request", body.error());
        assertEquals("Bad Request", body.mensaje());

        String json = objectMapper.writeValueAsString(body);
        assertFalse(json.contains("SecretTable"));
        assertFalse(json.contains("com.zendov"));
        assertFalse(json.contains("SELECT *"));
    }

    @Test
    @DisplayName("A-08: handleExceptionInternal preserva un body que ya sea ErrorResponse")
    void testHandleExceptionInternal_PreservesExistingErrorResponse() {
        ErrorResponse existing = new ErrorResponse(422, "Unprocessable Entity", "Validación segura", java.time.LocalDateTime.now());

        ResponseEntity<Object> response = exceptionHandler.handleExceptionInternal(
                new RuntimeException("raw internal detail"), existing, new HttpHeaders(), HttpStatus.UNPROCESSABLE_ENTITY, mockWebRequest);

        assertNotNull(response);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertSame(existing, response.getBody());
    }
}
