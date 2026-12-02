package com.zendov.core.contracts;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.config.EstadoUsuarioConverter;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.boletos.controllers.BoletoController;
import com.zendov.modulos.boletos.services.BoletoService;
import com.zendov.modulos.eventos.controllers.EventoController;
import com.zendov.modulos.eventos.dtos.EventoFormConfigRequestDTO;
import com.zendov.modulos.eventos.services.EventoService;
import com.zendov.modulos.formularios.controllers.FormularioCampoController;
import com.zendov.modulos.formularios.controllers.PlantillaCampoController;
import com.zendov.modulos.formularios.enums.PlantillaModuloEnum;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.modulos.formularios.services.PlantillaCampoService;
import com.zendov.modulos.pagos.controllers.AccountPayController;
import com.zendov.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.modulos.pagos.dtos.AbonoResponseDTO;
import com.zendov.modulos.pagos.dtos.PaginaMovimientosArqueoDTO;
import com.zendov.modulos.pagos.dtos.ResumenArqueoDTO;
import com.zendov.modulos.pagos.enums.MacroTipoCanalArqueoEnum;
import com.zendov.modulos.pagos.services.PayService;
import com.zendov.modulos.reportes.dtos.DashboardResumen;
import com.zendov.modulos.reportes.dtos.MetodoPagoDTO;
import com.zendov.modulos.usuarios.controllers.UserController;
import com.zendov.modulos.usuarios.dtos.UserRegistrationResponse;
import com.zendov.modulos.usuarios.enums.EstadoUsuario;
import com.zendov.modulos.usuarios.services.UserService;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.services.AlmacenamientoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
    @Mock
    private PlantillaCampoService plantillaCampoService;
    @Mock
    private BoletoService boletoService;

    private final ObjectMapper objectMapper = new ObjectMapper();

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

    @Test
    @DisplayName("S-06: UserController POST /api/v1/usuarios retorna 202 Accepted con UserRegistrationResponse genérico")
    void testUserControllerRegisterReturns202GenericResponse() throws Exception {
        when(rateLimitingService.resolveClientIp(any())).thenReturn("127.0.0.1");
        when(userService.registrarUsuarioPublico(any()))
                .thenReturn(new UserRegistrationResponse("Si el correo es válido y no estaba registrado, tu cuenta ha sido procesada."));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                        new UserController(userService, almacenamientoService, securityHelper, rateLimitingService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        String body = "{\"nombre\":\"Ana\",\"apellidos\":\"Perez\",\"email\":\"ana@zendov.test\",\"password\":\"StrongPass2026!\"}";
        mvc.perform(post("/api/v1/usuarios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.estado").doesNotExist());

        verify(userService).registrarUsuarioPublico(any());
    }

    @Test
    @DisplayName("A-05: UserController PATCH /estado acepta códigos numéricos y nombres via EstadoUsuarioConverter y rechaza inválidos con 400")
    void testUserControllerEstadoConverterContract() throws Exception {
        DefaultFormattingConversionService conversionService = new DefaultFormattingConversionService();
        conversionService.addConverter(new EstadoUsuarioConverter());

        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                        new UserController(userService, almacenamientoService, securityHelper, rateLimitingService))
                .setConversionService(conversionService)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        UUID userId = UUID.randomUUID();
        when(securityHelper.getCurrentUserId()).thenReturn(userId);

        mvc.perform(patch("/api/v1/usuarios/{id}/estado", userId).param("estado", "0"))
                .andExpect(status().isOk());
        verify(userService).cambiarEstado(userId, EstadoUsuario.INACTIVO);

        mvc.perform(patch("/api/v1/usuarios/{id}/estado", userId).param("estado", "ACTIVO"))
                .andExpect(status().isOk());
        verify(userService).cambiarEstado(userId, EstadoUsuario.ACTIVO);

        mvc.perform(patch("/api/v1/usuarios/{id}/estado", userId).param("estado", "99"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/usuarios/{id}/estado", userId).param("estado", "INVALIDO"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A-05: AccountPayController rechaza tipoMoneda inválido con 400 y serializa EstadoPagoEnum")
    void testAccountPayControllerMonedaAndEstadoEnumContract() throws Exception {
        TenantContext.setCurrentTenant("test-tenant");
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AccountPayController(payService, tenantOwnershipGuard))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        UUID cuentaId = UUID.randomUUID();
        String invalidMonedaBody = """
                {
                  "cuentaId": "%s",
                  "montoIngresado": 50.00,
                  "tipoMoneda": "INVALID_CURRENCY",
                  "metodoPago": "EFECTIVO"
                }
                """.formatted(cuentaId);

        mvc.perform(post("/api/v1/pagos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidMonedaBody))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(payService);

        when(payService.registrarNuevoAbono(any(AbonoRequestDTO.class)))
                .thenReturn(new AbonoResponseDTO(EstadoPagoEnum.PARCIAL, new BigDecimal("50.00"), new BigDecimal("100.00"), 50.0));

        String validBody = """
                {
                  "cuentaId": "%s",
                  "montoIngresado": 50.00,
                  "tipoMoneda": "PEN",
                  "metodoPago": "EFECTIVO"
                }
                """.formatted(cuentaId);

        mvc.perform(post("/api/v1/pagos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PARCIAL"))
                .andExpect(jsonPath("$.montoActual").value(50.0));
    }

    @Test
    @DisplayName("A-05: PlantillaCampoController valida PlantillaModuloEnum tipado")
    void testPlantillaCampoControllerModuloEnumContract() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new PlantillaCampoController(plantillaCampoService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(get("/api/v1/plantillas-campo").param("modulo", "NO_EXISTE"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(plantillaCampoService);

        when(plantillaCampoService.obtenerPorModulo(PlantillaModuloEnum.GENERAL)).thenReturn(List.of());
        mvc.perform(get("/api/v1/plantillas-campo").param("modulo", "GENERAL"))
                .andExpect(status().isOk());
        verify(plantillaCampoService).obtenerPorModulo(PlantillaModuloEnum.GENERAL);
    }

    @Test
    @DisplayName("A-03: DashboardResumen y MetodoPagoDTO serializan montos BigDecimal como números JSON")
    void testReportesBigDecimalSerializationContract() throws Exception {
        DashboardResumen resumen = new DashboardResumen(10, 8, 2, new BigDecimal("1250.50"), 80.0);
        MetodoPagoDTO metodo = new MetodoPagoDTO("EFECTIVO", 3L, new BigDecimal("450.25"));

        JsonNode resumenNode = objectMapper.readTree(objectMapper.writeValueAsString(resumen));
        assertTrue(resumenNode.get("ingresos").isNumber());
        assertEquals(0, new BigDecimal("1250.50").compareTo(resumenNode.get("ingresos").decimalValue()));

        JsonNode metodoNode = objectMapper.readTree(objectMapper.writeValueAsString(metodo));
        assertTrue(metodoNode.get("montoTotal").isNumber());
        assertEquals(0, new BigDecimal("450.25").compareTo(metodoNode.get("montoTotal").decimalValue()));
    }

    @Test
    @DisplayName("A-07: BoletoController retorna BoletoEmisionResponseDTO y EventoFormConfigRequestDTO preserva JsonNode tipado")
    void testBoletoAndFormConfigJsonNodeContracts() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new BoletoController(boletoService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        UUID participanteId = UUID.randomUUID();
        when(boletoService.enviarBoletoIndividual(participanteId)).thenReturn(new byte[]{1, 2, 3});

        mvc.perform(post("/api/v1/boletos/enviar/{id}", participanteId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participanteId").value(participanteId.toString()))
                .andExpect(jsonPath("$.mensaje").isNotEmpty());

        EventoFormConfigRequestDTO formConfigDto = objectMapper.readValue(
                "{\"logoUrl\":\"https://cdn.zendov.test/logo.png\",\"theme\":\"dark\"}",
                EventoFormConfigRequestDTO.class);
        assertFalse(formConfigDto.isEmptyPayload());
        JsonNode asJson = formConfigDto.toJsonNode();
        assertEquals("https://cdn.zendov.test/logo.png", asJson.get("logoUrl").asText());
        assertEquals("dark", asJson.get("theme").asText());
    }
}
