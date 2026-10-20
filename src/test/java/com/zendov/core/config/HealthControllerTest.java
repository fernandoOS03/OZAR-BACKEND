package com.zendov.core.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class HealthControllerTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private HealthController healthController;

    @BeforeEach
    void setUp() {
        healthController = new HealthController(jdbcTemplate);
    }

    @Test
    @DisplayName("checkHealth debe retornar 200 con status UP cuando la conexión a BD es exitosa")
    void testCheckHealth_Success() {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).thenReturn(1);

        ResponseEntity<Map<String, String>> response = healthController.checkHealth();

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("UP", response.getBody().get("status"));
        assertEquals(1, response.getBody().size(), "No debe incluir campos adicionales");
    }

    @Test
    @DisplayName("checkHealth debe retornar 503 con status DOWN y sin filtrar excepciones internas cuando la BD falla")
    void testCheckHealth_DatabaseFailure() {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class))
                .thenThrow(new DataAccessResourceFailureException("HikariPool-1 - Connection is not available, request timed out"));

        ResponseEntity<Map<String, String>> response = healthController.checkHealth();

        assertNotNull(response);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("DOWN", response.getBody().get("status"));
        assertEquals(1, response.getBody().size(), "No debe fugar mensajes de error de Hikari/SQL");
        assertFalse(response.getBody().containsKey("error"));
    }
}
