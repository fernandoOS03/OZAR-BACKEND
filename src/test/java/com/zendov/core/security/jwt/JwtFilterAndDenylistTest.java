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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JwtFilterAndDenylistTest {

    private JwtUtil jwtUtil;
    private JwtDenylistService jwtDenylistService;
    private UserSessionService mockUserSessionService;
    private JwtFilter jwtFilter;
    private JdbcTemplate mockJdbcTemplate;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "CLAVE_SECRETA", "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        ReflectionTestUtils.setField(jwtUtil, "expirationMs", 86400000L);
        jwtUtil.init();

        mockJdbcTemplate = mock(JdbcTemplate.class);
        jwtDenylistService = new JwtDenylistService(mockJdbcTemplate);

        mockUserSessionService = mock(UserSessionService.class);
        when(mockUserSessionService.isTokenVersionValid(any(UUID.class), any())).thenReturn(true);
        lenient().when(mockUserSessionService.isStaffTokenVersionValid(any(UUID.class), any())).thenReturn(true);

        jwtFilter = new JwtFilter();
        ReflectionTestUtils.setField(jwtFilter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(jwtFilter, "jwtDenylistService", jwtDenylistService);
        ReflectionTestUtils.setField(jwtFilter, "userSessionService", mockUserSessionService);

        filterChain = mock(FilterChain.class);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("JwtDenylistService: No cachea FALSE de 10 min y cachea TRUE para evitar inconsistencia multinodo (M-16)")
    void testDenylistCache() {
        String jti = UUID.randomUUID().toString();
        when(mockJdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(jti))).thenReturn(Boolean.FALSE);

        // Primer consulta -> ejecuta query (retorna false)
        assertFalse(jwtDenylistService.isRevoked(jti));
        verify(mockJdbcTemplate, times(1)).queryForObject(anyString(), eq(Boolean.class), eq(jti));

        // Segunda consulta -> no cachea false para permitir revocaciones en otras réplicas (M-16)
        assertFalse(jwtDenylistService.isRevoked(jti));
        verify(mockJdbcTemplate, times(2)).queryForObject(anyString(), eq(Boolean.class), eq(jti));

        // Revocar token -> actualiza caché en memoria con TRUE
        jwtDenylistService.revoke(jti, System.currentTimeMillis() + 60000);
        assertTrue(jwtDenylistService.isRevoked(jti));
        // No debe haber consultado a la BD de nuevo porque el valor en caché fue puesto a TRUE
        verify(mockJdbcTemplate, times(2)).queryForObject(anyString(), eq(Boolean.class), eq(jti));

        // Consulta de token ya revocado en BD -> almacena TRUE en caché y la siguiente llamada usa caché
        String jtiRevocadoBd = UUID.randomUUID().toString();
        when(mockJdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(jtiRevocadoBd))).thenReturn(Boolean.TRUE);
        assertTrue(jwtDenylistService.isRevoked(jtiRevocadoBd));
        assertTrue(jwtDenylistService.isRevoked(jtiRevocadoBd));
        verify(mockJdbcTemplate, times(1)).queryForObject(anyString(), eq(Boolean.class), eq(jtiRevocadoBd));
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
    @DisplayName("JwtFilter: Token revocado deja contexto anónimo y continúa cadena para rutas permitAll (B-01, M-16)")
    void testRevokedTokenAllowsChainAsAnonymous() throws Exception {
        String token = jwtUtil.generarToken("test@example.com", Map.of());
        String jti = jwtUtil.obtenerDatos(token).getId();

        when(mockJdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(jti))).thenReturn(Boolean.TRUE);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilter(request, response, filterChain);

        // B-01: Continúa la cadena como anónimo (Spring Security decidirá según permitAll o authenticated)
        verify(filterChain, times(1)).doFilter(request, response);
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "JwtFilter no debe establecer autenticación para un token revocado");
    }

    @Test
    @DisplayName("JwtFilter: JwtException deja contexto anónimo y continúa cadena (B-01)")
    void testInvalidTokenAllowsChainAsAnonymous() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer token-invalido-corrupto");
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilter(request, response, filterChain);

        // B-01: Continúa la cadena como anónimo
        verify(filterChain, times(1)).doFilter(request, response);
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "JwtFilter no debe establecer autenticación para un token malformado");
    }

    @Test
    @DisplayName("JwtFilter: Token expirado deja contexto anónimo y continúa cadena para rutas permitAll (B-01)")
    void testExpiredTokenAllowsChainAsAnonymous() throws Exception {
        JwtUtil expiredJwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(expiredJwtUtil, "CLAVE_SECRETA", "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        ReflectionTestUtils.setField(expiredJwtUtil, "expirationMs", -10000L);
        expiredJwtUtil.init();

        String expiredToken = expiredJwtUtil.generarToken("user@test.com", Map.of());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + expiredToken);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilter(request, response, filterChain);

        // B-01: Continúa la cadena como anónimo sin cortar con 401
        verify(filterChain, times(1)).doFilter(request, response);
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "JwtFilter no debe establecer autenticación para un token expirado");
    }

    @Test
    @DisplayName("JwtFilter: Token con token_version obsoleto es rechazado (M-16)")
    void testObsoleteTokenVersionRejected() throws Exception {
        UUID userId = UUID.randomUUID();
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId.toString());
        claims.put("token_type", "USER");
        claims.put("tv", 1); // Versión 1 en el token

        String token = jwtUtil.generarToken("user@test.com", claims);

        // Usuario cambió de contraseña -> versión activa en BD es 2
        when(mockUserSessionService.isTokenVersionValid(eq(userId), eq(1))).thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilter(request, response, filterChain);

        verify(filterChain, times(1)).doFilter(request, response);
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "No debe autenticarse un token con token_version anterior al actual");
    }

    @Test
    @DisplayName("JwtFilter: Token de staff con versión obsoleta o desactivado es rechazado (P-07)")
    void testObsoleteStaffTokenVersionRejected() throws Exception {
        UUID staffId = UUID.randomUUID();
        Map<String, Object> claims = new HashMap<>();
        claims.put("token_type", "STAFF");
        claims.put("evento_id", UUID.randomUUID().toString());
        claims.put("tenant_id", "evt_test");
        claims.put("sv", 1);

        String token = jwtUtil.generarToken(staffId.toString(), claims);

        when(mockUserSessionService.isStaffTokenVersionValid(eq(staffId), eq(1))).thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilter(request, response, filterChain);

        verify(filterChain, times(1)).doFilter(request, response);
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "No debe autenticarse un token de staff con versión obsoleta o dado de baja");
    }

    @Test
    @DisplayName("JwtFilter: Fallo JDBC al validar token devuelve 503 DATABASE_UNAVAILABLE y Retry-After")
    void testDatabaseFailureReturns503() throws Exception {
        String token = jwtUtil.generarToken("test@example.com", Map.of());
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

    @Test
    @DisplayName("JwtFilter: Registra ATTR_AUTH_SOURCE como BEARER o COOKIE según origen del token (S-01)")
    void testRecordsAuthSourceAttribute() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = jwtUtil.generarToken("user@test.com", Map.of("userId", userId.toString(), "token_type", "USER"));

        // 1. Bearer puro
        MockHttpServletRequest bearerRequest = new MockHttpServletRequest();
        bearerRequest.addHeader("Authorization", "Bearer " + token);
        jwtFilter.doFilter(bearerRequest, new MockHttpServletResponse(), filterChain);
        assertEquals(JwtFilter.AUTH_SOURCE_BEARER, bearerRequest.getAttribute(JwtFilter.ATTR_AUTH_SOURCE));

        SecurityContextHolder.clearContext();

        // 2. Cookie HttpOnly
        MockHttpServletRequest cookieRequest = new MockHttpServletRequest();
        cookieRequest.setCookies(new jakarta.servlet.http.Cookie("zendov_token", token));
        jwtFilter.doFilter(cookieRequest, new MockHttpServletResponse(), filterChain);
        assertEquals(JwtFilter.AUTH_SOURCE_COOKIE, cookieRequest.getAttribute(JwtFilter.ATTR_AUTH_SOURCE));

        SecurityContextHolder.clearContext();

        // 3. Bearer tiene precedencia sobre cookie
        MockHttpServletRequest mixedRequest = new MockHttpServletRequest();
        mixedRequest.addHeader("Authorization", "Bearer " + token);
        mixedRequest.setCookies(new jakarta.servlet.http.Cookie("zendov_token", "otro.token.ignorado"));
        jwtFilter.doFilter(mixedRequest, new MockHttpServletResponse(), filterChain);
        assertEquals(JwtFilter.AUTH_SOURCE_BEARER, mixedRequest.getAttribute(JwtFilter.ATTR_AUTH_SOURCE));
    }
}
