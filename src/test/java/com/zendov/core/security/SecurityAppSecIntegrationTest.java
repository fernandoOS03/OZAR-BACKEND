package com.zendov.core.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.multitenancy.SystemMigrationController;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.security.jwt.JwtDenylistService;
import com.zendov.core.security.jwt.JwtFilter;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.modulos.auth.controllers.AuthController;
import com.zendov.modulos.auth.dtos.ChangePasswordRequest;
import com.zendov.modulos.auth.dtos.LoginAdminRequestDTO;
import com.zendov.modulos.auth.services.AuthService;
import com.zendov.modulos.usuarios.controllers.UserController;
import com.zendov.modulos.usuarios.dtos.UserUpdateRequest;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.modulos.usuarios.services.UserService;
import com.zendov.modulos.viajes.controllers.ViajeController;
import com.zendov.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.modulos.viajes.services.ViajeService;
import com.zendov.shared.services.AlmacenamientoService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Suite de Pruebas de Integración y Seguridad AppSec (com.zendov).
 * Verifica los 4 requerimientos obligatorios de seguridad más protecciones adicionales de infraestructura.
 */
@ExtendWith(MockitoExtension.class)
class SecurityAppSecIntegrationTest {

    private ObjectMapper objectMapper;
    private JwtUtil jwtUtil;
    private JwtDenylistService jwtDenylistService;
    private RateLimitingService rateLimitingService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AlmacenamientoService almacenamientoService;

    @Mock
    private TenantMigrationService tenantMigrationService;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private ViajeService viajeService;

    private UserService userService;
    private SecurityHelper securityHelper;
    private UserController userController;
    private AuthController authController;
    private AuthService authService;
    private SystemMigrationController migrationController;
    private ViajeController viajeController;

    private final String secretKey = "testSecretKeyForAppSecTestingPurposesMustBeLongEnough1234567890";

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "CLAVE_SECRETA", secretKey);
        ReflectionTestUtils.setField(jwtUtil, "expirationMs", 3600000L);
        jwtUtil.init();

        jwtDenylistService = new JwtDenylistService(jdbcTemplate);
        rateLimitingService = new RateLimitingService();
        securityHelper = new SecurityHelper();

        userService = new UserService(userRepository, passwordEncoder, securityHelper);
        userController = new UserController(userService, almacenamientoService, securityHelper, rateLimitingService);

        authService = new AuthService(userRepository, passwordEncoder, jwtUtil, rateLimitingService);
        authController = new AuthController(authService, rateLimitingService, jwtDenylistService, jwtUtil);

        migrationController = new SystemMigrationController(tenantMigrationService, "my-super-secret-migration-key");
        viajeController = new ViajeController(viajeService, rateLimitingService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // =========================================================================
    // REQUISITO 1: Token SCOPE_STAFF recibe 403 Forbidden en rutas de usuario
    // =========================================================================
    @Test
    @DisplayName("1. Token SCOPE_STAFF no posee SCOPE_USER y es rechazado en endpoints de usuarios/participantes")
    void testStaffTokenHasNoScopeUserAuthority() throws Exception {
        UUID staffId = UUID.randomUUID();
        Map<String, Object> claims = new HashMap<>();
        claims.put("token_type", "STAFF");
        claims.put("evento_id", UUID.randomUUID().toString());
        claims.put("tenant_id", "evento_tenant");

        String staffToken = jwtUtil.generarToken(staffId.toString(), claims);

        // Instanciar filtro JWT
        JwtFilter jwtFilter = new JwtFilter();
        ReflectionTestUtils.setField(jwtFilter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(jwtFilter, "jwtDenylistService", jwtDenylistService);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + staffToken);
        request.setRequestURI("/api/v1/participantes");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        jwtFilter.doFilter(request, response, chain);

        // Verificar el SecurityContext configurado por JwtFilter
        assertNotNull(SecurityContextHolder.getContext().getAuthentication(), "Debe existir autenticación");
        CustomUserDetails userDetails = (CustomUserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal();

        assertTrue(userDetails.isStaff(), "El principal debe ser identificado como STAFF");
        assertFalse(userDetails.isUser(), "El principal NO debe ser identificado como USER");

        // Comprobar que únicamente tiene autoridad SCOPE_STAFF y NO SCOPE_USER
        assertTrue(userDetails.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("SCOPE_STAFF")),
                "Debe poseer SCOPE_STAFF");
        assertFalse(userDetails.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("SCOPE_USER")),
                "NUNCA debe poseer SCOPE_USER");
    }

    // =========================================================================
    // REQUISITO 2: Usuario A recibe 403 Forbidden al operar sobre id de Usuario B (IDOR)
    // =========================================================================
    @Test
    @DisplayName("2a. Usuario A recibe 403 Forbidden al intentar GET /api/v1/usuarios/{idUsuarioB}")
    void testUserCannotGetOtherUserAccount() throws Exception {
        UUID userAId = UUID.randomUUID();
        UUID userBId = UUID.randomUUID();

        // Autenticar Usuario A en SecurityContext
        CustomUserDetails userADetails = new CustomUserDetails(userAId, "userA@test.com", "USER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userADetails, null, userADetails.getAuthorities()));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(userController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mockMvc.perform(get("/api/v1/usuarios/" + userBId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Acceso denegado")));
    }

    @Test
    @DisplayName("2b. Usuario A recibe 403 Forbidden al intentar PUT /api/v1/usuarios/{idUsuarioB}")
    void testUserCannotUpdateOtherUserAccount() throws Exception {
        UUID userAId = UUID.randomUUID();
        UUID userBId = UUID.randomUUID();

        // Autenticar Usuario A en SecurityContext
        CustomUserDetails userADetails = new CustomUserDetails(userAId, "userA@test.com", "USER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userADetails, null, userADetails.getAuthorities()));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(userController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        UserUpdateRequest updateReq = new UserUpdateRequest("HackedName", "HackedLastname", "hacked@test.com");

        mockMvc.perform(put("/api/v1/usuarios/" + userBId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Acceso denegado")));
    }

    // =========================================================================
    // REQUISITO 3: Tras /logout, el mismo token JWT es rechazado con 401 Unauthorized
    // =========================================================================
    @Test
    @DisplayName("3. Tras invocar /logout, el token JWT previo es revocado y JwtFilter rechaza la autenticación")
    void testTokenRevokedAfterLogoutReturnsUnauthorized() throws Exception {
        UUID userId = UUID.randomUUID();
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId.toString());
        claims.put("token_type", "USER");

        String token = jwtUtil.generarToken("user@test.com", claims);
        Claims datos = jwtUtil.obtenerDatos(token);
        String jti = datos.getId();
        assertNotNull(jti, "El token debe incluir claim jti");

        // Verificar que el token es válido inicialmente
        assertFalse(jwtDenylistService.isRevoked(jti), "Inicialmente el token no debe estar revocado");

        // Ejecutar logout
        MockHttpServletRequest logoutReq = new MockHttpServletRequest();
        logoutReq.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse logoutResp = new MockHttpServletResponse();
        ResponseEntity<Void> logoutResult = authController.logout(logoutReq, logoutResp);

        assertEquals(HttpStatus.OK, logoutResult.getStatusCode());
        // Verificar que el token ahora está revocado en la denylist
        assertTrue(jwtDenylistService.isRevoked(jti), "Tras logout el jti debe figurar en la denylist");
        String logoutCookie = logoutResp.getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(logoutCookie, "Logout debe enviar Set-Cookie para eliminar la cookie");
        assertTrue(logoutCookie.startsWith("zendov_token="), "Logout debe limpiar la cookie de autenticación");
        assertTrue(logoutCookie.contains("Max-Age=0"), "La cookie debe expirar inmediatamente");
        assertTrue(logoutCookie.contains("Path=/"), "La cookie debe eliminarse en la misma ruta donde fue creada");

        // Procesar petición subsiguiente con el mismo token a través de JwtFilter
        JwtFilter jwtFilter = new JwtFilter();
        ReflectionTestUtils.setField(jwtFilter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(jwtFilter, "jwtDenylistService", jwtDenylistService);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        request.setRequestURI("/api/v1/auth/me");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        jwtFilter.doFilter(request, response, chain);

        // Al estar revocado, JwtFilter no debe autenticar el SecurityContext
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "JwtFilter no debe establecer autenticación para un token revocado");
    }

    @Test
    @DisplayName("3b. Cambio de contraseña actualiza el hash, revoca el token actual y limpia la cookie")
    void testPasswordChangeUpdatesHashAndRevokesCurrentToken() {
        UUID userId = UUID.randomUUID();
        String contrasenaActual = "Actual123456!";
        String contrasenaNueva = "Nueva123456!";
        String hashActual = "hash-actual";

        UsersEntity usuario = UsersEntity.builder()
                .userId(userId)
                .email("user@test.com")
                .password(hashActual)
                .build();
        when(userRepository.findById(userId)).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches(contrasenaActual, hashActual)).thenReturn(true);
        when(passwordEncoder.matches(contrasenaNueva, hashActual)).thenReturn(false);
        when(passwordEncoder.encode(contrasenaNueva)).thenReturn("hash-nuevo");

        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId.toString());
        claims.put("token_type", "USER");
        String token = jwtUtil.generarToken("user@test.com", claims);
        String jti = jwtUtil.obtenerDatos(token).getId();

        CustomUserDetails userDetails = new CustomUserDetails(userId, "user@test.com", CustomUserDetails.TOKEN_TYPE_USER);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities()));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseEntity<Void> resultado = authController.cambiarPassword(
                userDetails,
                new ChangePasswordRequest(contrasenaActual, contrasenaNueva),
                request,
                response);

        assertEquals(HttpStatus.NO_CONTENT, resultado.getStatusCode());
        assertEquals("hash-nuevo", usuario.getPassword());
        assertEquals(2, usuario.getTokenVersion(), "tokenVersion debe incrementarse para revocar sesiones previas");
        verify(userRepository).save(usuario);
        assertTrue(jwtDenylistService.isRevoked(jti), "El token usado para el cambio debe quedar revocado");
        String cookie = response.getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(cookie, "Debe enviarse Set-Cookie para limpiar la sesión");
        assertTrue(cookie.contains("Max-Age=0"), "La cookie debe expirar inmediatamente");
    }

    // =========================================================================
    // REQUISITO 4: Al sexto intento consecutivo fallido de login retorna 429 Too Many Requests
    // =========================================================================
    @Test
    @DisplayName("4. Sexto intento fallido de login consecutivo desde la misma IP+cuenta retorna HTTP 429")
    void testSixthFailedLoginAttemptReturnsTooManyRequests() throws Exception {
        String testEmail = "target@user.com";
        String clientIp = "192.168.1.50";

        UsersEntity targetUser = new UsersEntity();
        targetUser.setUserId(UUID.randomUUID());
        targetUser.setEmail(testEmail);
        targetUser.setPassword("$2a$10$7EqJtq98hPqEX7fNZaFWoOHi9m3k6fQ2k0n0b1k9k8y6bJ0Y0vC1S");
        targetUser.setEstado(1);
        when(userRepository.findByEmail(testEmail)).thenReturn(Optional.of(targetUser));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(authController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        LoginAdminRequestDTO badRequest = new LoginAdminRequestDTO(testEmail, "WrongPassword123!");
        String requestJson = objectMapper.writeValueAsString(badRequest);

        // Intentos 1 a 5 deben retornar 401 Unauthorized con mensaje genérico
        for (int i = 1; i <= 5; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .header("X-Forwarded-For", clientIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Usuario o contraseña incorrectos"));
        }

        // Intento 6 debe ser bloqueado por Rate Limiting retornando 429 Too Many Requests
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", clientIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Demasiados intentos")));
    }

    // =========================================================================
    // PRUEBAS ADICIONALES: Migraciones y Verificación de Viaje
    // =========================================================================
    @Test
    @DisplayName("5. SystemMigrationController rechaza con 403 Forbidden sin X-Internal-Migration-Key válida")
    void testMigrationEndpointRejectsWithoutValidKey() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(migrationController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        // Sin cabecera
        mockMvc.perform(post("/api/v1/admin/migrations/sync-tenants"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Acceso denegado")));

        // Con cabecera inválida
        mockMvc.perform(post("/api/v1/admin/migrations/sync-tenants")
                        .header("X-Internal-Migration-Key", "wrong-key"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Acceso denegado")));
    }

    @Test
    @DisplayName("6. SystemMigrationController ejecuta migraciones cuando X-Internal-Migration-Key coincide")
    void testMigrationEndpointExecutesWithValidKey() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(migrationController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mockMvc.perform(post("/api/v1/admin/migrations/sync-tenants")
                        .header("X-Internal-Migration-Key", "my-super-secret-migration-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("completada exitosamente")));

        verify(tenantMigrationService, times(1)).migrateAllTenants();
    }

    @Test
    @DisplayName("7. ViajeController PATCH exige nroDocumento + codigoViaje válidos")
    void testViajePatchRejectsMismatch() throws Exception {
        UUID participanteId = UUID.randomUUID();

        when(viajeService.actualizarViajeParticipante(any(), eq(participanteId)))
                .thenThrow(new AccessDeniedException("Acceso denegado: credenciales de viaje inválidas para el participante indicado"));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(viajeController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        ActualizarViajeDTO dto = new ActualizarViajeDTO(
                "12345678",
                "WRONG_CODE",
                MedTransporteEnum.AEREO,
                "Latam",
                "LA101",
                null,
                null,
                null,
                "Lima");

        mockMvc.perform(patch("/api/v1/participantes/viaje/" + participanteId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("credenciales de viaje inválidas")));
    }
}
