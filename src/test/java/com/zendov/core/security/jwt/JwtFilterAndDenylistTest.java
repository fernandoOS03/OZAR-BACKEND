package com.zendov.core.security.jwt;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JwtFilterAndDenylistTest {

    private JwtUtil jwtUtil;
    private JwtDenylistService jwtDenylistService;
    private JwtFilter jwtFilter;
    private JdbcTemplate mockJdbcTemplate;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "CLAVE_SECRETA", "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        ReflectionTestUtils.setField(jwtUtil, "expirationMs", 3600000L);
        jwtUtil.init();

        mockJdbcTemplate = mock(JdbcTemplate.class);
        jwtDenylistService = new JwtDenylistService(mockJdbcTemplate);

        jwtFilter = new JwtFilter();
        ReflectionTestUtils.setField(jwtFilter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(jwtFilter, "jwtDenylistService", jwtDenylistService);

        filterChain = mock(FilterChain.class);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("JwtDenylistService: Cachea resultado de DB y actualiza en revoke")
    void testDenylistCache() {
        String jti = UUID.randomUUID().toString();
        when(mockJdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(jti))).thenReturn(Boolean.FALSE);

        // Primer consulta -> ejecuta query
        assertFalse(jwtDenylistService.isRevoked(jti));
        verify(mockJdbcTemplate, times(1)).queryForObject(anyString(), eq(Boolean.class), eq(jti));

        // Segunda consulta -> responde de caché de Caffeine
        assertFalse(jwtDenylistService.isRevoked(jti));
        verify(mockJdbcTemplate, times(1)).queryForObject(anyString(), eq(Boolean.class), eq(jti));

        // Revocar token -> actualiza caché en memoria
        jwtDenylistService.revoke(jti, System.currentTimeMillis() + 60000);
        assertTrue(jwtDenylistService.isRevoked(jti));
        // No debe haber consultado a la BD de nuevo porque el valor en caché fue puesto a TRUE
        verify(mockJdbcTemplate, times(1)).queryForObject(anyString(), eq(Boolean.class), eq(jti));
    }

    @Test
    @DisplayName("JwtDenylistService: Propaga DataAccessException hacia quien lo invoque")
    void testDenylistPropagatesDataAccessException() {
        String jti = UUID.randomUUID().toString();
        when(mockJdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(jti)))
                .thenThrow(new CannotGetJdbcConnectionException("Failed to obtain JDBC Connection"));

        assertThrows(CannotGetJdbcConnectionException.class, () -> jwtDenylistService.isRevoked(jti));
    }

    @Test
    @DisplayName("JwtFilter: Petición anónima continúa la cadena normalmente")
    void testAnonymousRequestContinuesChain() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilter(request, response, filterChain);

        verify(filterChain, times(1)).doFilter(request, response);
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("JwtFilter: Token revocado devuelve 401 SESSION_EXPIRED y corta la cadena")
    void testRevokedTokenReturns401() throws Exception {
        String token = jwtUtil.generarToken("test@example.com");
        String jti = jwtUtil.obtenerDatos(token).getId();

        when(mockJdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(jti))).thenReturn(Boolean.TRUE);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilter(request, response, filterChain);

        verify(filterChain, never()).doFilter(any(), any());
        assertEquals(401, response.getStatus());
        assertEquals("application/json;charset=UTF-8", response.getContentType());
        assertTrue(response.getContentAsString().contains("SESSION_EXPIRED"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("JwtFilter: JwtException devuelve 401 SESSION_EXPIRED y corta la cadena")
    void testInvalidTokenReturns401() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer token-invalido-corrupto");
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilter(request, response, filterChain);

        verify(filterChain, never()).doFilter(any(), any());
        assertEquals(401, response.getStatus());
        assertEquals("application/json;charset=UTF-8", response.getContentType());
        assertTrue(response.getContentAsString().contains("SESSION_EXPIRED"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("JwtFilter: Fallo JDBC al validar token devuelve 503 DATABASE_UNAVAILABLE y Retry-After")
    void testDatabaseFailureReturns503() throws Exception {
        String token = jwtUtil.generarToken("test@example.com");
        String jti = jwtUtil.obtenerDatos(token).getId();

        when(mockJdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(jti)))
                .thenThrow(new CannotGetJdbcConnectionException("DB offline"));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilter(request, response, filterChain);

        verify(filterChain, never()).doFilter(any(), any());
        assertEquals(503, response.getStatus());
        assertEquals("3", response.getHeader("Retry-After"));
        assertEquals("application/json;charset=UTF-8", response.getContentType());
        assertTrue(response.getContentAsString().contains("DATABASE_UNAVAILABLE"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
