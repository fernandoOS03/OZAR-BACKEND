package com.zendov.modulos.auth.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.jwt.JwtDenylistService;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.modulos.auth.dtos.AuthResultDTO;
import com.zendov.modulos.auth.dtos.ChangePasswordRequest;
import com.zendov.modulos.auth.dtos.LoginAdminRequestDTO;
import com.zendov.modulos.auth.dtos.UserResponse;
import com.zendov.modulos.auth.services.AuthService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Date;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    private AuthService authService;
    @Mock
    private RateLimitingService rateLimitingService;
    @Mock
    private JwtDenylistService jwtDenylistService;
    @Mock
    private JwtUtil jwtUtil;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        AuthController controller = new AuthController(authService, rateLimitingService, jwtDenylistService, jwtUtil);
        ReflectionTestUtils.setField(controller, "cookieName", "zendov_token");
        ReflectionTestUtils.setField(controller, "cookieSecure", false);
        ReflectionTestUtils.setField(controller, "cookieSameSite", "Lax");
        ReflectionTestUtils.setField(controller, "cookiePath", "/");
        ReflectionTestUtils.setField(controller, "expirationMs", 3600_000L);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("POST /api/v1/auth/login emite cookie HttpOnly y retorna datos del usuario")
    void loginExitosoEmiteCookieHttpOnly() throws Exception {
        UUID userId = UUID.randomUUID();
        UserResponse user = new UserResponse(userId, "Admin", "admin@zendov.com", 1);
        when(rateLimitingService.resolveClientIp(any())).thenReturn("127.0.0.1");
        when(authService.login(any(LoginAdminRequestDTO.class), eq("127.0.0.1")))
                .thenReturn(new AuthResultDTO("jwt.token.valido", user));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginAdminRequestDTO("admin@zendov.com", "Secret123456!"))))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("zendov_token=jwt.token.valido")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("HttpOnly")))
                .andExpect(jsonPath("$.user.email").value("admin@zendov.com"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/login rechaza payload inválido con 400")
    void loginPayloadInvalidoRetorna400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"no-email\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("GET /api/v1/auth/me retorna 401 sin sesión y 200 con sesión autenticada")
    void meRetorna401O200SegunSesion() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());

        UUID userId = UUID.randomUUID();
        CustomUserDetails principal = new CustomUserDetails(userId, "admin@zendov.com");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        when(authService.getUserById(userId))
                .thenReturn(new UserResponse(userId, "Admin", "admin@zendov.com", 1));

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("admin@zendov.com"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/logout revoca el JWT actual y limpia la cookie")
    void logoutRevocaTokenYLimpiaCookie() throws Exception {
        Claims claims = mock(Claims.class);
        Date exp = new Date(System.currentTimeMillis() + 60_000L);
        when(claims.getId()).thenReturn("jti-123");
        when(claims.getExpiration()).thenReturn(exp);
        when(jwtUtil.obtenerDatos("jwt.activo")).thenReturn(claims);

        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(new Cookie("zendov_token", "jwt.activo")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        verify(jwtDenylistService).revoke("jti-123", exp.getTime());
    }

    @Test
    @DisplayName("PATCH /api/v1/auth/password aplica rate limit, cambia password, revoca token y limpia cookie")
    void cambiarPasswordExitoso() throws Exception {
        UUID userId = UUID.randomUUID();
        CustomUserDetails principal = new CustomUserDetails(userId, "admin@zendov.com");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        when(rateLimitingService.resolveClientIp(any())).thenReturn("10.0.0.1");
        Claims claims = mock(Claims.class);
        Date exp = new Date(System.currentTimeMillis() + 60_000L);
        when(claims.getId()).thenReturn("jti-pw");
        when(claims.getExpiration()).thenReturn(exp);
        when(jwtUtil.obtenerDatos("jwt.pw")).thenReturn(claims);

        ChangePasswordRequest body = new ChangePasswordRequest("ActualPass123!", "NuevaPass1234!");

        mockMvc.perform(patch("/api/v1/auth/password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer jwt.pw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        verify(rateLimitingService).checkAllowed("change-password:10.0.0.1:" + userId, 5);
        verify(authService).cambiarPassword(eq(userId), any(ChangePasswordRequest.class));
        verify(rateLimitingService).reset("change-password:10.0.0.1:" + userId);
        verify(jwtDenylistService).revoke("jti-pw", exp.getTime());
    }

    @Test
    @DisplayName("GET /api/v1/auth/csrf retorna metadata y token CSRF cuando el filtro lo expone en request attributes")
    void csrfRetornaTokenYMetadata() throws Exception {
        CsrfToken csrfToken = new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "csrf-token-123");
        mockMvc.perform(get("/api/v1/auth/csrf")
                        .requestAttr(CsrfToken.class.getName(), csrfToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.token").value("csrf-token-123"))
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
                .andExpect(jsonPath("$.parameterName").value("_csrf"));

        mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
                .andExpect(jsonPath("$.parameterName").value("_csrf"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/login materializa CsrfToken cuando está presente en request attributes")
    void loginMaterializaCsrfToken() throws Exception {
        UUID userId = UUID.randomUUID();
        UserResponse user = new UserResponse(userId, "Admin", "admin@zendov.com", 1);
        when(rateLimitingService.resolveClientIp(any())).thenReturn("127.0.0.1");
        when(authService.login(any(LoginAdminRequestDTO.class), eq("127.0.0.1")))
                .thenReturn(new AuthResultDTO("jwt.token.valido", user));

        CsrfToken csrfToken = mock(CsrfToken.class);
        when(csrfToken.getToken()).thenReturn("csrf-refreshed");

        mockMvc.perform(post("/api/v1/auth/login")
                        .requestAttr(CsrfToken.class.getName(), csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginAdminRequestDTO("admin@zendov.com", "Secret123456!"))))
                .andExpect(status().isOk());

        verify(csrfToken).getToken();
    }
}
