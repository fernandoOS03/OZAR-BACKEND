package com.zendov.core.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.core.security.jwt.UserSessionService;
import com.zendov.modulos.auth.dtos.LoginAdminRequestDTO;
import com.zendov.modulos.usuarios.dtos.UserRegisterRequest;
import com.zendov.modulos.usuarios.dtos.UserUpdateRequest;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.enums.EstadoUsuario;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.modulos.usuarios.services.UserService;
import com.zendov.support.AbstractPostgresIntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("S-01 & S-05: Protección CSRF para JWT en cookie y bloqueo de /actuator/**")
class CsrfAndActuatorSecurityIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Environment environment;

    @Autowired
    private UserService userService;

    @Autowired
    private UserSessionService userSessionService;

    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (UUID userId : createdUserIds) {
            try {
                userRepository.deleteById(userId);
            } catch (Exception ignored) {
            }
        }
        createdUserIds.clear();
        try {
            jdbcTemplate.execute("DELETE FROM public.auth_login_rate_limits");
            jdbcTemplate.execute("DELETE FROM public.jwt_denylist");
        } catch (Exception ignored) {
        }
    }

    private UsersEntity seedUser(String emailPrefix, String rawPassword) {
        String email = emailPrefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@zendov.test";
        UsersEntity user = UsersEntity.builder()
                .nombre("Seguridad")
                .apellidos("Test")
                .email(email)
                .password(passwordEncoder.encode(rawPassword))
                .estado(1)
                .rol("ORGANIZADOR")
                .tokenVersion(1)
                .build();
        UsersEntity saved = userRepository.saveAndFlush(user);
        createdUserIds.add(saved.getUserId());
        return saved;
    }

    private String generarBearerUser(UsersEntity user) {
        return jwtUtil.generarToken(user.getEmail(), Map.of(
                "userId", user.getUserId().toString(),
                "token_type", "USER",
                "tv", user.getTokenVersion()
        ));
    }

    @Test
    @DisplayName("S-01: GET /api/v1/auth/csrf emite cookie XSRF-TOKEN legible por JS y retorna token en JSON")
    void csrfEndpointEmitsCookieAndJsonToken() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
                .andExpect(jsonPath("$.parameterName").value("_csrf"))
                .andReturn();

        Cookie xsrfCookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(xsrfCookie, "GET /api/v1/auth/csrf debe emitir la cookie XSRF-TOKEN");
        assertFalse(xsrfCookie.isHttpOnly(), "XSRF-TOKEN debe ser legible por el cliente SPA (HttpOnly=false)");
        assertEquals("/", xsrfCookie.getPath());

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(xsrfCookie.getValue(), json.get("token").asText());
    }

    @Test
    @DisplayName("S-01: POST /api/v1/auth/login sin CSRF ni cookie funciona y refresca cookies zendov_token y XSRF-TOKEN")
    void loginWithoutAuthCookieExemptsCsrfAndSetsBothCookies() throws Exception {
        String password = "Password123!";
        UsersEntity user = seedUser("login-csrf", password);

        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginAdminRequestDTO(user.getEmail(), password))))
                .andExpect(status().isOk())
                .andReturn();

        Cookie authCookie = result.getResponse().getCookie("zendov_token");
        Cookie xsrfCookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(authCookie, "Login debe emitir cookie HttpOnly zendov_token");
        assertTrue(authCookie.isHttpOnly());
        assertNotNull(xsrfCookie, "Login debe emitir/refrescar cookie XSRF-TOKEN");
        assertFalse(xsrfCookie.isHttpOnly());
    }

    @Test
    @DisplayName("S-01: Mutaciones autenticadas por cookie sin X-XSRF-TOKEN o con token inválido son rechazadas con 403")
    void cookieAuthenticatedMutationsRequireValidCsrfToken() throws Exception {
        String password = "Password123!";
        UsersEntity user = seedUser("cookie-csrf", password);

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginAdminRequestDTO(user.getEmail(), password))))
                .andExpect(status().isOk())
                .andReturn();

        Cookie authCookie = loginRes.getResponse().getCookie("zendov_token");
        Cookie xsrfCookie = loginRes.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(authCookie);
        assertNotNull(xsrfCookie);

        UserUpdateRequest updateReq = new UserUpdateRequest("Nuevo", "Apellido", user.getEmail());
        String updateJson = objectMapper.writeValueAsString(updateReq);

        // 1. PUT /api/v1/usuarios/{id} sin X-XSRF-TOKEN -> 403 FORBIDDEN
        mockMvc.perform(put("/api/v1/usuarios/" + user.getUserId())
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // 2. PUT /api/v1/usuarios/{id} con X-XSRF-TOKEN incorrecto -> 403 FORBIDDEN
        mockMvc.perform(put("/api/v1/usuarios/" + user.getUserId())
                        .cookie(authCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", "token-manipulado")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // 3. POST /api/v1/auth/logout con cookie y sin X-XSRF-TOKEN -> 403 FORBIDDEN
        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(authCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // 4. PATCH /api/v1/auth/password con cookie y sin X-XSRF-TOKEN -> 403 FORBIDDEN
        mockMvc.perform(patch("/api/v1/auth/password")
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Password123!\",\"newPassword\":\"NewPassword123!\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // 5. PUT /api/v1/usuarios/{id} con XSRF-TOKEN + header X-XSRF-TOKEN coincidente -> 200 OK
        mockMvc.perform(put("/api/v1/usuarios/" + user.getUserId())
                        .cookie(authCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Nuevo"));

        // 6. POST /api/v1/auth/logout con XSRF-TOKEN + header coincidente -> 200 OK
        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(authCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    @DisplayName("S-01: POST /api/v1/participantes exige CSRF cuando la cookie de sesión está presente y lo exime si es anónimo")
    void participantsEndpointRequiresCsrfOnlyWhenAuthCookiePresent() throws Exception {
        UsersEntity user = seedUser("part-csrf", "Password123!");
        String bearer = generarBearerUser(user);
        Cookie authCookie = new Cookie("zendov_token", bearer);

        // Con cookie de autenticación presente y sin CSRF -> CsrfFilter bloquea con 403 FORBIDDEN JSON
        mockMvc.perform(post("/api/v1/participantes")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", "evt_inexistente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // Sin cookie de autenticación (registro público anónimo) -> CsrfFilter permite avanzar hasta TenantFilter
        mockMvc.perform(post("/api/v1/participantes")
                        .header("X-Tenant-ID", "evt_inexistente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Tenant inválido o no autorizado"))
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    @DisplayName("S-01: Peticiones con Authorization: Bearer puro están exentas de CSRF")
    void pureBearerRequestsAreExemptFromCsrf() throws Exception {
        UsersEntity user = seedUser("bearer-csrf", "Password123!");
        String bearer = generarBearerUser(user);
        UserUpdateRequest updateReq = new UserUpdateRequest("BearerOk", "User", user.getEmail());

        mockMvc.perform(put("/api/v1/usuarios/" + user.getUserId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("BearerOk"));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("S-05: /actuator/** está bloqueado para SCOPE_USER y anónimos; /api/v1/health sigue accesible y management en loopback:9090")
    void actuatorEndpointsAreDeniedAndManagementBoundToLoopback() throws Exception {
        assertEquals("9090", environment.getProperty("management.server.port"));
        assertEquals("127.0.0.1", environment.getProperty("management.server.address"));

        // Anónimo -> 401 Unauthorized en /actuator/**
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());

        // Usuario autenticado SCOPE_USER (cookie y Bearer) -> 403 Forbidden en /actuator/**
        UsersEntity user = seedUser("actuator-user", "Password123!");
        String bearer = generarBearerUser(user);

        mockMvc.perform(get("/actuator/health")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/actuator/metrics")
                        .cookie(new Cookie("zendov_token", bearer)))
                .andExpect(status().isForbidden());

        // /api/v1/health sigue público para healthchecks del contenedor
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("S-01 Probe: Cookie + Authorization: Bearer malformado/vacío no permite bypass CSRF ni autenticación por cookie")
    void csrfBypassProbesWithMixedCookieAndMalformedOrBlankBearer() throws Exception {
        String password = "Password123!";
        UsersEntity user = seedUser("csrf-bypass", password);

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginAdminRequestDTO(user.getEmail(), password))))
                .andExpect(status().isOk())
                .andReturn();

        Cookie authCookie = loginRes.getResponse().getCookie("zendov_token");
        Cookie xsrfCookie = loginRes.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(authCookie);
        assertNotNull(xsrfCookie);

        String updateJson = objectMapper.writeValueAsString(
                new UserUpdateRequest("HackAttempt", "User", user.getEmail()));

        // 1. Cookie válida + Authorization: Bearer malformado -> JwtFilter prioriza Bearer, falla firma -> 401 (nunca autentica por cookie)
        mockMvc.perform(put("/api/v1/usuarios/" + user.getUserId())
                        .cookie(authCookie)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer malformed.jwt.token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isUnauthorized());

        // 2. Cookie válida + Authorization: Bearer vacío/espacios sin CSRF -> csrfRequestMatcher exige CSRF -> 403 FORBIDDEN
        mockMvc.perform(put("/api/v1/usuarios/" + user.getUserId())
                        .cookie(authCookie)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer    ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // 3. Cookie válida + Authorization: Bearer vacío/espacios CON CSRF -> JwtFilter rechaza Bearer vacío -> 401
        mockMvc.perform(put("/api/v1/usuarios/" + user.getUserId())
                        .cookie(authCookie, xsrfCookie)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer    ")
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isUnauthorized());

        // 4. POST /api/v1/participantes con cookie + Bearer vacío sin CSRF -> 403 FORBIDDEN
        mockMvc.perform(post("/api/v1/participantes")
                        .cookie(authCookie)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer   ")
                        .header("X-Tenant-ID", "evt_inexistente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // 5. POST /api/v1/auth/logout sin cookie y sin CSRF -> 403 FORBIDDEN
        mockMvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // 6. Trailing slash en endpoint público de login sin CSRF -> no exime CSRF -> 403 FORBIDDEN
        mockMvc.perform(post("/api/v1/auth/login/")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("S-03 Probe (PostgreSQL real): Desactivar/bloquear/poner pendiente usuario revoca JWT inmediatamente")
    void userDeactivationRevokesJwtImmediatelyInPostgres() throws Exception {
        String password = "Password123!";
        UsersEntity user = seedUser("revoke-pg", password);

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginAdminRequestDTO(user.getEmail(), password))))
                .andExpect(status().isOk())
                .andReturn();

        Cookie authCookie = loginRes.getResponse().getCookie("zendov_token");
        Cookie xsrfCookie = loginRes.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(authCookie);
        assertNotNull(xsrfCookie);

        // Sesión activa antes de desactivar -> 200 OK
        mockMvc.perform(get("/api/v1/auth/me").cookie(authCookie))
                .andExpect(status().isOk());

        // Desactivar vía HTTP usando código numérico "0" (INACTIVO)
        mockMvc.perform(patch("/api/v1/usuarios/" + user.getUserId() + "/estado")
                        .cookie(authCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .param("estado", "0"))
                .andExpect(status().isOk());

        // El mismo JWT debe ser rechazado inmediatamente con 401 Unauthorized
        mockMvc.perform(get("/api/v1/auth/me").cookie(authCookie))
                .andExpect(status().isUnauthorized());

        assertTrue(userRepository.findTokenVersionByUserId(user.getUserId()).isEmpty(),
                "Usuario INACTIVO no debe retornar tokenVersion activo en JPQL");

        // Verificar BLOQUEADO y PENDIENTE en BD real también fallan cerrado
        for (EstadoUsuario estadoInvalido : List.of(EstadoUsuario.BLOQUEADO, EstadoUsuario.PENDIENTE)) {
            jdbcTemplate.update("UPDATE public.usuarios SET estado = ? WHERE user_id = ?",
                    estadoInvalido.getCodigo(), user.getUserId());
            userSessionService.invalidate(user.getUserId());
            assertTrue(userRepository.findTokenVersionByUserId(user.getUserId()).isEmpty());
            assertFalse(userSessionService.isTokenVersionValid(user.getUserId(), 2));
        }
    }

    @Test
    @DisplayName("S-06 Probe (PostgreSQL real): Registro con mayúsculas/espacios y colisión concurrente devuelve 202 idéntico sin error 409/500")
    void publicRegistrationCaseMixedWhitespaceAndConcurrentDuplicatesInPostgres() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String canonicalEmail = "enum-probe-" + suffix + "@zendov.test";
        String mixedCaseEmail = "EnUm-PrObE-" + suffix.toUpperCase() + "@ZENDOV.TEST";
        String paddedExistingEmail = "  " + canonicalEmail + "  ";
        String paddedMissingEmail = "  missing-" + suffix + "@zendov.test  ";

        try {
            // 1. Primer registro con mayúsculas mixtas -> 202 Accepted
            UserRegisterRequest req1 = new UserRegisterRequest(
                    "Probe", "User", null, null, mixedCaseEmail, "StrongPass123!");
            MvcResult res1 = mockMvc.perform(post("/api/v1/usuarios")
                            .header("X-Forwarded-For", "198.51.100.10")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req1)))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.message").value(UserService.REGISTRATION_ACCEPTED_MESSAGE))
                    .andExpect(jsonPath("$.userId").doesNotExist())
                    .andReturn();

            // 2. Segundo registro con minúsculas exactas -> exactamente el mismo 202 y payload
            UserRegisterRequest req2 = new UserRegisterRequest(
                    "Probe", "User", null, null, canonicalEmail, "StrongPass123!");
            MvcResult res2 = mockMvc.perform(post("/api/v1/usuarios")
                            .header("X-Forwarded-For", "198.51.100.11")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req2)))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.message").value(UserService.REGISTRATION_ACCEPTED_MESSAGE))
                    .andExpect(jsonPath("$.userId").doesNotExist())
                    .andReturn();

            assertEquals(res1.getResponse().getContentAsString(), res2.getResponse().getContentAsString());

            // 3. Con espacios al inicio/fin, @Email rechaza uniformemente con 400 exista o no el correo (sin oráculo)
            mockMvc.perform(post("/api/v1/usuarios")
                            .header("X-Forwarded-For", "198.51.100.12")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UserRegisterRequest(
                                    "Probe", "User", null, null, paddedExistingEmail, "StrongPass123!"))))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(post("/api/v1/usuarios")
                            .header("X-Forwarded-For", "198.51.100.13")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UserRegisterRequest(
                                    "Probe", "User", null, null, paddedMissingEmail, "StrongPass123!"))))
                    .andExpect(status().isBadRequest());

            // 4. Colisión concurrente real en PostgreSQL (incluyendo espacios y mayúsculas mixtas en servicio)
            String raceEmail = "race-probe-" + suffix + "@zendov.test";
            ExecutorService executor = Executors.newFixedThreadPool(4);
            CountDownLatch ready = new CountDownLatch(4);
            CountDownLatch start = new CountDownLatch(1);
            List<Callable<String>> tasks = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                final String emailVariant = (i % 2 == 0) ? raceEmail : " " + raceEmail.toUpperCase() + " ";
                tasks.add(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    return userService.registrarUsuarioPublico(
                            new UserRegisterRequest("Race", "Test", null, null, emailVariant, "StrongPass123!")
                    ).message();
                });
            }
            List<Future<String>> futures = new ArrayList<>();
            for (Callable<String> t : tasks) {
                futures.add(executor.submit(t));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            for (Future<String> f : futures) {
                assertEquals(UserService.REGISTRATION_ACCEPTED_MESSAGE, f.get(15, TimeUnit.SECONDS));
            }
            executor.shutdownNow();

            Integer countCanonical = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM public.usuarios WHERE email = ?", Integer.class, canonicalEmail);
            Integer countRace = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM public.usuarios WHERE email = ?", Integer.class, raceEmail);
            assertEquals(1, countCanonical);
            assertEquals(1, countRace);
        } finally {
            jdbcTemplate.update("DELETE FROM public.usuarios WHERE email IN (?, ?)", canonicalEmail,
                    "race-probe-" + suffix + "@zendov.test");
        }
    }
}
