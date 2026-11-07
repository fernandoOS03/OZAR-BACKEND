package com.zendov.core.exceptions;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zendov.core.exceptions.dto.ErrorResponse;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler exceptionHandler;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler();
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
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
}
