package com.zendov.core.contracts;

import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.controllers.EventoController;
import com.zendov.modulos.eventos.services.EventoService;
import com.zendov.modulos.formularios.controllers.FormularioCampoController;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.modulos.pagos.controllers.AccountPayController;
import com.zendov.modulos.pagos.dtos.PaginaMovimientosArqueoDTO;
import com.zendov.modulos.pagos.dtos.ResumenArqueoDTO;
import com.zendov.modulos.pagos.enums.MacroTipoCanalArqueoEnum;
import com.zendov.modulos.pagos.services.PayService;
import com.zendov.modulos.usuarios.controllers.UserController;
import com.zendov.modulos.usuarios.services.UserService;
import com.zendov.shared.services.AlmacenamientoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ApiContractsValidationTest {

    @Mock
    private UserService userService;
    @Mock
    private AlmacenamientoService almacenamientoService;
    @Mock
    private SecurityHelper securityHelper;
    @Mock
    private RateLimitingService rateLimitingService;
    @Mock
    private PayService payService;
    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;
    @Mock
    private FormularioCampoService formularioCampoService;
    @Mock
    private EventoService eventoService;

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("UserController PUT y PATCH rechazan email inválido con 400 mediante @Valid")
    void testUserControllerRejectsInvalidEmailOnPutAndPatch() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                        new UserController(userService, almacenamientoService, securityHelper, rateLimitingService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        UUID userId = UUID.randomUUID();
        String invalidBody = "{\"email\":\"correo-invalido\"}";

        mvc.perform(put("/api/v1/usuarios/{id}", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest());

        mvc.perform(patch("/api/v1/usuarios/{id}", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("AccountPayController valida MacroTipoCanalArqueoEnum tipado en /movimientos")
    void testAccountPayControllerValidatesMacroTipoCanalEnum() throws Exception {
        TenantContext.setCurrentTenant("test-tenant");
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AccountPayController(payService, tenantOwnershipGuard))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(
                        new AuthenticationPrincipalArgumentResolver(),
                        new PageableHandlerMethodArgumentResolver()
                )
                .build();

        mvc.perform(get("/api/v1/pagos/movimientos").param("tipoCanal", "INVALIDO"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(payService);

        PaginaMovimientosArqueoDTO emptyPage = new PaginaMovimientosArqueoDTO(
                List.of(), 0, 20, 0L, 0,
                new ResumenArqueoDTO(0L, 0L, 0L, Map.of(), Map.of())
        );
        when(payService.obtenerMovimientosArqueo(
                isNull(), eq(MacroTipoCanalArqueoEnum.EFECTIVO), isNull(), isNull(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(emptyPage);

        mvc.perform(get("/api/v1/pagos/movimientos").param("tipoCanal", "EFECTIVO"))
                .andExpect(status().isOk());

        verify(tenantOwnershipGuard).assertCurrentUserOwnsTenant("test-tenant");
        verify(payService).obtenerMovimientosArqueo(
                isNull(), eq(MacroTipoCanalArqueoEnum.EFECTIVO), isNull(), isNull(), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("FormularioCampoController POST /reorder valida ReorderCamposRequestDTO tipado")
    void testFormularioCampoReorderContract() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new FormularioCampoController(formularioCampoService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(post("/api/v1/formularios/campos/reorder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/formularios/campos/reorder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[\"\", \"   \"]}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(formularioCampoService);

        mvc.perform(post("/api/v1/formularios/campos/reorder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[\"campo_1\",\"campo_2\"]}"))
                .andExpect(status().isOk());

        verify(formularioCampoService).reordenarCamposPorString(List.of("campo_1", "campo_2"));
    }

    @Test
    @DisplayName("EventoController PUT /form-config rechaza payload vacío o logoUrl > 500 y acepta config válido")
    void testEventoControllerFormConfigContract() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new EventoController(eventoService, tenantOwnershipGuard))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        UUID eventoId = UUID.randomUUID();

        mvc.perform(put("/api/v1/eventos/{id}/form-config", eventoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("La configuración visual no puede estar vacía")));

        String oversizedUrl = "https://cdn.ozar.com/" + "a".repeat(490);
        mvc.perform(put("/api/v1/eventos/{id}/form-config", eventoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"logoUrl\":\"" + oversizedUrl + "\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(eventoService);

        mvc.perform(put("/api/v1/eventos/{id}/form-config", eventoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"config\":{\"theme\":\"light\"}}"))
                .andExpect(status().isNoContent());

        verify(eventoService).actualizarFormConfig(eq(eventoId), any());
    }

    @Test
    @DisplayName("EventoController POST /api/v1/eventos acepta tanto JSON como multipart/form-data (evento + banner)")
    void testEventoControllerCreateJsonAndMultipart() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new EventoController(eventoService, tenantOwnershipGuard))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        com.zendov.modulos.eventos.dtos.EventoResponseDTO dtoResp = new com.zendov.modulos.eventos.dtos.EventoResponseDTO();
        dtoResp.setId(UUID.randomUUID());
        dtoResp.setNombre("Evento Multipart");
        dtoResp.setSlug("evento-multipart");

        when(eventoService.crearEvento(any())).thenReturn(dtoResp);
        when(eventoService.crearEvento(any(), any())).thenReturn(dtoResp);

        mvc.perform(post("/api/v1/eventos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Evento JSON\",\"slug\":\"evento-json\"}"))
                .andExpect(status().isCreated());
        verify(eventoService).crearEvento(any());

        MockMultipartFile eventoPart = new MockMultipartFile(
                "evento",
                "",
                MediaType.APPLICATION_JSON_VALUE,
                "{\"nombre\":\"Evento Multipart\",\"slug\":\"evento-multipart\"}".getBytes(StandardCharsets.UTF_8)
        );
        MockMultipartFile bannerPart = new MockMultipartFile(
                "banner",
                "banner.png",
                "image/png",
                new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47}
        );

        mvc.perform(multipart("/api/v1/eventos")
                        .file(eventoPart)
                        .file(bannerPart))
                .andExpect(status().isCreated());
        verify(eventoService).crearEvento(any(), eq(bannerPart));
    }
}
