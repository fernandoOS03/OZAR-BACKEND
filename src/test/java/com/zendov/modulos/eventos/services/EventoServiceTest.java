package com.zendov.modulos.eventos.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.dtos.EventoFormConfigRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.dtos.FormConfigRequestDTO;
import com.zendov.modulos.eventos.dtos.FormularioPublicoResponseDTO;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.events.EventoActualizadoEvent;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.dtos.FormularioCampoBulkItemDTO;
import com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.modulos.pagos.services.CanalPagoService;
import com.zendov.modulos.reportes.dtos.DashboardResumen;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.services.AlmacenamientoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EventoServiceTest {

    private static final String SLUG = "congreso-2026";
    private static final String TENANT = "evt_congreso_2026";

    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private EventConfigurationRepository eventConfigurationRepository;
    @Mock
    private TenantMigrationService tenantMigrationService;
    @Mock
    private FormularioCampoRepository formularioCampoRepository;
    @Mock
    private FormularioCampoService formularioCampoService;
    @Mock
    private ReportesService reportesService;
    @Mock
    private DataSource dataSource;
    @Mock
    private TenantRunner tenantRunner;
    @Mock
    private SecurityHelper securityHelper;
    @Mock
    private SafeAssetUrlValidator safeAssetUrlValidator;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private EventoParticipantesSyncService eventoParticipantesSyncService;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private AlmacenamientoService almacenamientoService;
    @Mock
    private CanalPagoService canalPagoService;

    @InjectMocks
    private EventoService eventoService;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private UUID organizadorId;
    private MockMultipartFile bannerFile;

    @BeforeEach
    void setUp() {
        organizadorId = UUID.randomUUID();
        when(securityHelper.getCurrentUserOrNull())
                .thenReturn(new CustomUserDetails(organizadorId, "admin@zendov.com"));
        bannerFile = new MockMultipartFile(
                "banner",
                "banner.png",
                "image/png",
                new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}
        );
        when(tenantRunner.runInTenantContext(anyString(), any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        when(formularioCampoService.listarCampos()).thenReturn(List.of());
    }

    private EventoRequestDTO buildRequestConCampos() {
        EventoRequestDTO dto = new EventoRequestDTO();
        dto.setNombre("Evento Atomico 2026");
        dto.setSlug("evento-atomico-2026");
        dto.setCamposIniciales(List.of(
                new FormularioCampoBulkItemDTO("tmp_1", "nombre", "Nombre", TipoCampoEnum.TEXT, true, null, 1, false, null)
        ));
        return dto;
    }

    private EventoEntity eventoActivo() {
        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        evento.setSlug(SLUG);
        evento.setNombre("Congreso 2026");
        evento.setTenantId(TENANT);
        evento.setActivo(true);
        return evento;
    }

    private FormularioCampoEntity campo(String llave, int orden) {
        FormularioCampoEntity c = new FormularioCampoEntity();
        c.setId(UUID.randomUUID());
        c.setLlave(llave);
        c.setEtiqueta(llave.replace('_', ' '));
        c.setTipo(TipoCampoEnum.TEXT);
        c.setRequerido(true);
        c.setOrden(orden);
        return c;
    }

    // ==========================================================
    // Creación atómica y validaciones previas
    // ==========================================================

    @Test
    @DisplayName("crearEvento(dto, banner) valida, sube banner, provisiona esquema en 1 tx sin sembrar pagos si pagos=false")
    void crearEventoConBannerExitoso() {
        EventoRequestDTO request = buildRequestConCampos();
        String bannerUrl = "https://cdn.zendovevents.com/org/banners/abc.png";
        UUID eventoId = UUID.randomUUID();

        when(eventoRepository.existsBySlugOrTenantId("evento-atomico-2026", "evt_evento_atomico_2026")).thenReturn(false);
        when(almacenamientoService.subirBannerNuevoEvento(bannerFile, organizadorId)).thenReturn(bannerUrl);
        when(eventoRepository.saveAndFlush(any(EventoEntity.class))).thenAnswer(inv -> {
            EventoEntity entity = inv.getArgument(0);
            entity.setId(eventoId);
            return entity;
        });

        EventoResponseDTO response = eventoService.crearEvento(request, bannerFile);

        assertEquals(bannerUrl, response.getBannerUrl());
        assertFalse(response.isRequiereCheckin());
        assertFalse(response.isRequiereCorreos());
        assertFalse(response.isRequierePagos());
        assertFalse(response.getModulosHabilitados().containsKey("checkin"));
        assertFalse(response.getModulosHabilitados().containsKey("correos"));

        verify(formularioCampoService).validarLoteInicialEnMemoria(request.getCamposIniciales());
        verify(almacenamientoService).subirBannerNuevoEvento(bannerFile, organizadorId);
        verify(tenantMigrationService).provisionarEsquemaNuevo("evt_evento_atomico_2026");
        verify(formularioCampoService).insertarCamposInicialesEnEsquema("evt_evento_atomico_2026", request.getCamposIniciales());
        verify(canalPagoService, never()).sembrarCanalesInicialesEnEsquema(anyString());
        verify(tenantMigrationService).marcarTenantMigrado("evt_evento_atomico_2026");
        verify(reportesService).inicializarCacheEventoVacio(eventoId, "evt_evento_atomico_2026");
        verifyNoInteractions(tenantRunner);
    }

    @Test
    @DisplayName("crearEvento con requierePagos=true siembra canales de pago dentro de la transacción")
    void crearEventoConPagosActivoSiembraCanalesEnEsquema() {
        EventoRequestDTO request = buildRequestConCampos();
        request.setRequierePagos(true);
        UUID eventoId = UUID.randomUUID();

        when(eventoRepository.existsBySlugOrTenantId("evento-atomico-2026", "evt_evento_atomico_2026")).thenReturn(false);
        when(eventoRepository.saveAndFlush(any(EventoEntity.class))).thenAnswer(inv -> {
            EventoEntity entity = inv.getArgument(0);
            entity.setId(eventoId);
            return entity;
        });

        EventoResponseDTO response = eventoService.crearEvento(request);

        assertTrue(response.isRequierePagos());
        verify(canalPagoService).sembrarCanalesInicialesEnEsquema("evt_evento_atomico_2026");
    }

    @Test
    @DisplayName("Si falla la subida del banner en R2, nunca persiste evento ni aprovisiona esquema")
    void falloSubidaBannerNoCreaEventoNiEsquema() {
        EventoRequestDTO request = buildRequestConCampos();
        when(eventoRepository.existsBySlugOrTenantId("evento-atomico-2026", "evt_evento_atomico_2026")).thenReturn(false);
        when(almacenamientoService.subirBannerNuevoEvento(bannerFile, organizadorId))
                .thenThrow(new BadRequestException("Error en el servicio de almacenamiento Cloudflare R2"));

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> eventoService.crearEvento(request, bannerFile));

        assertTrue(ex.getMessage().contains("Cloudflare R2"));
        verify(eventoRepository, never()).saveAndFlush(any());
        verify(tenantMigrationService, never()).provisionarEsquemaNuevo(anyString());
        verify(formularioCampoService, never()).insertarCamposInicialesEnEsquema(anyString(), anyList());
    }

    @Test
    @DisplayName("Si falla provisionarEsquemaNuevo tras subir banner, limpia caché y borra banner en R2")
    void falloProvisionEsquemaHaceRollbackCompleto() {
        EventoRequestDTO request = buildRequestConCampos();
        String bannerUrl = "https://cdn.zendovevents.com/org/banners/abc.png";

        when(eventoRepository.existsBySlugOrTenantId("evento-atomico-2026", "evt_evento_atomico_2026")).thenReturn(false);
        when(almacenamientoService.subirBannerNuevoEvento(bannerFile, organizadorId)).thenReturn(bannerUrl);
        when(eventoRepository.saveAndFlush(any(EventoEntity.class))).thenAnswer(inv -> {
            EventoEntity entity = inv.getArgument(0);
            entity.setId(UUID.randomUUID());
            return entity;
        });
        doThrow(new IllegalStateException("DDL failure"))
                .when(tenantMigrationService).provisionarEsquemaNuevo("evt_evento_atomico_2026");

        assertThrows(IllegalStateException.class, () -> eventoService.crearEvento(request, bannerFile));

        verify(tenantMigrationService).evictTenant("evt_evento_atomico_2026");
        verify(tenantMigrationService, never()).marcarTenantMigrado(anyString());
        verify(almacenamientoService).eliminarArchivoPorUrl(bannerUrl, organizadorId);
        verify(reportesService, never()).inicializarCacheEventoVacio(any(), anyString());
    }

    @Test
    @DisplayName("Si falla inserción batch de campos, evicta tenant y elimina banner en R2")
    void falloCamposInicialesHaceRollbackCompleto() {
        EventoRequestDTO request = buildRequestConCampos();
        String bannerUrl = "https://cdn.zendovevents.com/org/banners/abc.png";

        when(eventoRepository.existsBySlugOrTenantId("evento-atomico-2026", "evt_evento_atomico_2026")).thenReturn(false);
        when(almacenamientoService.subirBannerNuevoEvento(bannerFile, organizadorId)).thenReturn(bannerUrl);
        when(eventoRepository.saveAndFlush(any(EventoEntity.class))).thenAnswer(inv -> {
            EventoEntity entity = inv.getArgument(0);
            entity.setId(UUID.randomUUID());
            return entity;
        });
        doThrow(new BadRequestException("Error en campos iniciales"))
                .when(formularioCampoService).insertarCamposInicialesEnEsquema(eq("evt_evento_atomico_2026"), anyList());

        assertThrows(BadRequestException.class, () -> eventoService.crearEvento(request, bannerFile));

        verify(tenantMigrationService).evictTenant("evt_evento_atomico_2026");
        verify(almacenamientoService).eliminarArchivoPorUrl(bannerUrl, organizadorId);
        verify(reportesService, never()).inicializarCacheEventoVacio(any(), anyString());
    }

    @Test
    @DisplayName("Campos iniciales inválidos se rechazan en memoria antes de subir banner a R2")
    void camposInicialesInvalidosRechazadosAntesDeSubirBanner() {
        EventoRequestDTO request = buildRequestConCampos();
        doThrow(new BadRequestException("Llave duplicada"))
                .when(formularioCampoService).validarLoteInicialEnMemoria(request.getCamposIniciales());

        assertThrows(BadRequestException.class, () -> eventoService.crearEvento(request, bannerFile));

        verify(almacenamientoService, never()).subirBannerNuevoEvento(any(), any());
        verify(eventoRepository, never()).saveAndFlush(any());
        verify(tenantMigrationService, never()).provisionarEsquemaNuevo(anyString());
    }

    @Test
    @DisplayName("Rechaza slugs inválidos, colisión slug/tenantId y fechas incoherentes antes de subir banner")
    void validacionesPreviasRechazanAntesDeSubirBanner() throws Exception {
        for (String slugInvalido : List.of("Mi-Evento", "mi_evento", "ab")) {
            EventoRequestDTO request = buildRequestConCampos();
            request.setSlug(slugInvalido);
            assertThrows(BadRequestException.class, () -> eventoService.crearEvento(request, bannerFile));
        }

        EventoRequestDTO colision = buildRequestConCampos();
        when(eventoRepository.existsBySlugOrTenantId("evento-atomico-2026", "evt_evento_atomico_2026")).thenReturn(true);
        assertThrows(BadRequestException.class, () -> eventoService.crearEvento(colision, bannerFile));

        EventoRequestDTO fechasMal = buildRequestConCampos();
        fechasMal.setSlug("evento-fechas-mal");
        var configNode = objectMapper.readTree("{\"eventMetadata\":{\"fechaInicio\":\"2026-10-10\",\"fechaFin\":\"2026-10-01\"}}");
        fechasMal.setConfiguracion(new FormConfigRequestDTO(configNode));
        assertThrows(BadRequestException.class, () -> eventoService.crearEvento(fechasMal, bannerFile));

        verify(almacenamientoService, never()).subirBannerNuevoEvento(any(), any());
        verify(tenantMigrationService, never()).provisionarEsquemaNuevo(anyString());
    }

    // ==========================================================
    // Listado por organizador y edición transaccional de módulos
    // ==========================================================

    @Test
    @DisplayName("obtenerTodosLosEventos filtra por organizador en BD cuando no es SUPER_ADMIN")
    void obtenerTodosLosEventos_filtraPorOrganizadorEnBD() {
        EventoEntity evento = eventoActivo();
        evento.setOrganizadorId(organizadorId);
        evento.setConfiguration(EventConfiguration.defaultForEvento(evento));
        when(eventoRepository.findActivosByOrganizador(organizadorId)).thenReturn(List.of(evento));

        List<EventoResponseDTO> eventos = eventoService.obtenerTodosLosEventos();

        assertEquals(1, eventos.size());
        assertEquals("Congreso 2026", eventos.get(0).getNombre());
        verify(eventoRepository).findActivosByOrganizador(organizadorId);
    }

    @Test
    @DisplayName("editarEvento persiste en transacción, siembra canales al activar pagos y recalcula fuera de transacción")
    void editarEvento_transaccionYRecalculoPostCommit() {
        AtomicBoolean enTransaccion = new AtomicBoolean(false);
        AtomicBoolean saveEnTransaccion = new AtomicBoolean(false);
        AtomicBoolean recalculoEnTransaccion = new AtomicBoolean(true);
        AtomicBoolean metricasEnTransaccion = new AtomicBoolean(true);

        when(transactionManager.getTransaction(any())).thenAnswer(inv -> {
            enTransaccion.set(true);
            return new SimpleTransactionStatus();
        });
        doAnswer(inv -> {
            enTransaccion.set(false);
            return null;
        }).when(transactionManager).commit(any());
        doAnswer(inv -> {
            enTransaccion.set(false);
            return null;
        }).when(transactionManager).rollback(any());

        EventoEntity entidad = eventoActivo();
        EventConfiguration config = EventConfiguration.builder()
                .evento(entidad)
                .pagosActivo(false)
                .gruposActivo(true)
                .hotelesActivo(true)
                .viajesActivo(true)
                .boletosActivo(true)
                .notificacionesActivo(true)
                .fotochecksActivo(true)
                .build();
        entidad.setConfiguration(config);

        when(eventoRepository.findById(entidad.getId())).thenReturn(Optional.of(entidad));
        when(eventoRepository.save(any(EventoEntity.class))).thenAnswer(inv -> {
            saveEnTransaccion.set(enTransaccion.get());
            return inv.getArgument(0);
        });
        doAnswer(inv -> {
            recalculoEnTransaccion.set(enTransaccion.get());
            return null;
        }).when(eventoParticipantesSyncService).recalcularEstadosParticipantes(
                any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean());
        when(reportesService.obtenerResumen(entidad.getId())).thenAnswer(inv -> {
            metricasEnTransaccion.set(enTransaccion.get());
            return null;
        });

        EventoRequestDTO request = new EventoRequestDTO();
        request.setNombre("Congreso 2026 (editado)");
        request.setSlug(SLUG);
        request.setRequierePagos(true);
        request.setRequiereGrupos(true);
        request.setRequiereHoteles(true);
        request.setRequiereViajes(true);
        request.setRequiereBoletos(true);
        request.setRequiereCorreos(true);
        request.setRequiereFotochecks(true);

        EventoResponseDTO resultado = eventoService.editarEvento(entidad.getId(), request);

        assertTrue(saveEnTransaccion.get());
        assertFalse(recalculoEnTransaccion.get());
        assertFalse(metricasEnTransaccion.get());
        assertFalse(enTransaccion.get());
        assertTrue(resultado.isRequierePagos());
        assertEquals("Congreso 2026 (editado)", resultado.getNombre());

        verify(canalPagoService).sembrarCanalesInicialesEnEsquema(TENANT);
        verify(eventoParticipantesSyncService).recalcularEstadosParticipantes(
                same(entidad), eq(false), eq(true), eq(true), eq(true), eq(true));
    }

    @Test
    @DisplayName("editarEvento sin cambios de módulos no invoca recálculo ni siembra canales")
    void editarEvento_sinCambiosDeModulos_noRecalcula() throws Exception {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        EventoEntity entidad = eventoActivo();
        entidad.setConfiguration(EventConfiguration.defaultForEvento(entidad));
        when(eventoRepository.findById(entidad.getId())).thenReturn(Optional.of(entidad));
        when(eventoRepository.save(any(EventoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        EventoRequestDTO request = new EventoRequestDTO();
        request.setNombre("Congreso Editado");
        request.setSlug(SLUG);

        eventoService.editarEvento(entidad.getId(), request);

        verifyNoInteractions(eventoParticipantesSyncService);
        verifyNoInteractions(canalPagoService);

        request.setConfiguracion(new FormConfigRequestDTO(
                objectMapper.readTree("{\"eventMetadata\":{\"fechaInicio\":\"2026-10-10\",\"fechaFin\":\"2026-10-01\"}}")));
        assertThrows(BadRequestException.class, () -> eventoService.editarEvento(entidad.getId(), request));
        verify(transactionManager, times(1)).rollback(any());
    }

    // ==========================================================
    // Banner y Fotocheck DTO/flags
    // ==========================================================

    @Test
    @DisplayName("actualizarBanner valida URL segura, permite limpiar con null y falla 404 si no existe")
    void actualizarBanner_casosCompletos() {
        UUID eventoId = UUID.randomUUID();
        String bannerUrl = "https://cdn.zendovevents.com/user/banners/abc-123.webp";
        EventoEntity entidad = eventoActivo();
        entidad.setId(eventoId);
        entidad.setConfiguration(new EventConfiguration());

        when(safeAssetUrlValidator.isValid(bannerUrl)).thenReturn(true);
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(entidad));
        when(eventoRepository.save(any(EventoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        EventoResponseDTO actualizado = eventoService.actualizarBanner(eventoId, bannerUrl);
        assertEquals(bannerUrl, actualizado.getBannerUrl());

        EventoResponseDTO eliminado = eventoService.actualizarBanner(eventoId, null);
        assertNull(eliminado.getBannerUrl());

        String invalidUrl = "http://malicious.com/banner.png";
        when(safeAssetUrlValidator.isValid(invalidUrl)).thenReturn(false);
        assertThrows(BadRequestException.class, () -> eventoService.actualizarBanner(eventoId, invalidUrl));

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> eventoService.actualizarBanner(eventoId, bannerUrl));
    }

    @Test
    @DisplayName("Serialización/deserialización de DTO y capacidades de módulos (fotochecks y opt-in)")
    void dtoSerializacionYCapacidadesModulos() throws Exception {
        EventoRequestDTO dtoDefault = objectMapper.readValue(
                "{\"nombre\":\"Evento Opt-In\",\"slug\":\"evento-opt-in\"}".getBytes(StandardCharsets.UTF_8),
                EventoRequestDTO.class);
        assertFalse(dtoDefault.isRequierePagos());
        assertFalse(dtoDefault.isRequiereFotochecks());
        assertFalse(dtoDefault.isRequiereCheckin());

        EventoRequestDTO dtoSnake = objectMapper.readValue(
                "{\"nombre\":\"C\",\"slug\":\"c-2026\",\"requiere_fotochecks\":true}", EventoRequestDTO.class);
        assertTrue(dtoSnake.isRequiereFotochecks());

        EventoResponseDTO res = new EventoResponseDTO();
        res.setId(UUID.randomUUID());
        res.setNombre("Retiro 2026");
        res.setRequiereFotochecks(true);
        JsonNode node = objectMapper.readTree(objectMapper.writeValueAsString(res));
        assertTrue(node.get("requiereFotochecks").asBoolean());
        assertTrue(node.get("requiere_fotochecks").asBoolean());

        EventoEntity entidad = eventoActivo();
        entidad.setRequiereFotochecks(true);
        when(eventoRepository.findById(entidad.getId())).thenReturn(Optional.of(entidad));
        EventoResponseDTO mapped = eventoService.obtenerEventoPorId(entidad.getId());
        assertTrue(mapped.getModulosHabilitados().containsKey("fotochecks"));

        EventModuleCapabilityService capabilityService = new EventModuleCapabilityService(eventoRepository);
        assertTrue(capabilityService.isModuleEnabledForEntity(entidad, ModuloEnum.FOTOCHECKS));
    }

    // ==========================================================
    // Formulario público y configuración visual (form_config)
    // ==========================================================

    @Test
    @DisplayName("obtenerFormularioPublico cruza al tenant del evento, devuelve campos y maneja inactivo/404/sin tenant")
    void obtenerFormularioPublico_casosCompletos() throws Exception {
        EventoEntity evento = eventoActivo();
        JsonNode config = objectMapper.readTree("{\"schema\":{\"settings\":{\"navigationMode\":\"conversacional\"}}}");
        evento.setFormConfig(config);

        FormularioCampoEntity c1 = campo("nombre", 0);
        FormularioCampoEntity c2 = campo("email", 1);
        when(eventoRepository.findBySlug(SLUG)).thenReturn(Optional.of(evento));
        when(formularioCampoService.listarCampos()).thenReturn(
                List.of(new FormularioCampoResponseDTO(c1), new FormularioCampoResponseDTO(c2)));

        FormularioPublicoResponseDTO res = eventoService.obtenerFormularioPublico(SLUG);
        assertEquals(evento.getId(), res.eventoId());
        assertEquals(2, res.campos().size());
        assertEquals(config, res.config());
        verify(tenantRunner).runInTenantContext(eq(TENANT), any(Supplier.class));

        evento.setActivo(false);
        assertThrows(ResourceNotFoundException.class, () -> eventoService.obtenerFormularioPublico(SLUG));

        evento.setActivo(true);
        evento.setTenantId(null);
        FormularioPublicoResponseDTO sinTenant = eventoService.obtenerFormularioPublico(SLUG);
        assertTrue(sinTenant.campos().isEmpty());

        when(eventoRepository.findBySlug("desconocido")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> eventoService.obtenerFormularioPublico("desconocido"));
    }

    @Test
    @DisplayName("actualizarFormConfig desenvuelve wrapper config, valida fechas/JSON y rechaza inválidos")
    void actualizarFormConfig_casosCompletos() throws Exception {
        EventoEntity evento = eventoActivo();
        when(eventoRepository.findById(evento.getId())).thenReturn(Optional.of(evento));

        JsonNode payload = objectMapper.readTree(
                "{\"config\":{\"schema\":{\"settings\":{\"theme\":\"dark\"},\"storyboard\":{\"questions\":[\"q_1\"]}}}}");
        eventoService.actualizarFormConfig(evento.getId(), payload);

        ArgumentCaptor<EventoEntity> captor = ArgumentCaptor.forClass(EventoEntity.class);
        verify(eventoRepository).save(captor.capture());
        assertEquals(payload.get("config"), captor.getValue().getFormConfig());

        assertThrows(BadRequestException.class, () -> eventoService.actualizarFormConfig(evento.getId(), null));
        assertThrows(BadRequestException.class,
                () -> eventoService.actualizarFormConfig(evento.getId(), objectMapper.readTree("[1,2,3]")));
        assertThrows(BadRequestException.class,
                () -> eventoService.actualizarFormConfig(evento.getId(),
                        objectMapper.readTree("{\"eventMetadata\":{\"fechaInicio\":\"2026-10-10\",\"fechaFin\":\"2026-10-01\"}}")));

        UUID faltante = UUID.randomUUID();
        when(eventoRepository.findById(faltante)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> eventoService.actualizarFormConfig(faltante, objectMapper.createObjectNode()));
    }

    @Test
    @DisplayName("S-04: crearEvento rechaza logoUrl y fondoUrl inválidos en formConfig antes de subir banner o crear esquema")
    void crearEvento_rechazaUrlsInvalidasEnFormConfigAntesDeR2YBd() throws Exception {
        String evilLogo = "http://169.254.169.254/latest/meta-data/";
        String evilFondo = "https://attacker.example/fondo.png";
        when(safeAssetUrlValidator.isValid(evilLogo)).thenReturn(false);
        when(safeAssetUrlValidator.isValid(evilFondo)).thenReturn(false);

        EventoRequestDTO reqLogo = buildRequestConCampos();
        reqLogo.setConfiguracion(new FormConfigRequestDTO(
                objectMapper.readTree("{\"logoUrl\":\"" + evilLogo + "\"}")));
        assertThrows(BadRequestException.class, () -> eventoService.crearEvento(reqLogo, bannerFile));

        EventoRequestDTO reqNestedLogo = buildRequestConCampos();
        reqNestedLogo.setConfiguracion(new FormConfigRequestDTO(
                objectMapper.readTree("{\"config\":{\"logoUrl\":\"http://127.0.0.1/logo.png\"}}")));
        when(safeAssetUrlValidator.isValid("http://127.0.0.1/logo.png")).thenReturn(false);
        assertThrows(BadRequestException.class, () -> eventoService.crearEvento(reqNestedLogo, bannerFile));

        EventoRequestDTO reqFondo = buildRequestConCampos();
        reqFondo.setConfiguracion(new FormConfigRequestDTO(
                objectMapper.readTree("{\"config\":{\"fondoUrl\":\"" + evilFondo + "\"}}")));
        assertThrows(BadRequestException.class, () -> eventoService.crearEvento(reqFondo, bannerFile));

        verify(almacenamientoService, never()).subirBannerNuevoEvento(any(), any());
        verify(eventoRepository, never()).saveAndFlush(any());
        verify(tenantMigrationService, never()).provisionarEsquemaNuevo(anyString());
    }

    @Test
    @DisplayName("S-04: editarEvento (aplicarCambiosEvento) rechaza bannerUrl y logoUrl/fondoUrl inválidos")
    void editarEvento_rechazaBannerYFormConfigUrlsInvalidas() throws Exception {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        EventoEntity entidad = eventoActivo();
        entidad.setConfiguration(EventConfiguration.defaultForEvento(entidad));
        when(eventoRepository.findById(entidad.getId())).thenReturn(Optional.of(entidad));

        String invalidBanner = "https://evil.example/banner.png";
        when(safeAssetUrlValidator.isValid(invalidBanner)).thenReturn(false);
        EventoRequestDTO reqBanner = new EventoRequestDTO();
        reqBanner.setNombre("Congreso");
        reqBanner.setSlug(SLUG);
        reqBanner.setBannerUrl(invalidBanner);
        assertThrows(BadRequestException.class, () -> eventoService.editarEvento(entidad.getId(), reqBanner));

        String invalidLogo = "http://localhost:8080/logo.png";
        when(safeAssetUrlValidator.isValid(invalidLogo)).thenReturn(false);
        EventoRequestDTO reqForm = new EventoRequestDTO();
        reqForm.setNombre("Congreso");
        reqForm.setSlug(SLUG);
        reqForm.setConfiguracion(new FormConfigRequestDTO(
                objectMapper.readTree("{\"logoUrl\":\"" + invalidLogo + "\"}")));
        assertThrows(BadRequestException.class, () -> eventoService.editarEvento(entidad.getId(), reqForm));

        String nestedEvilLogo = "http://127.0.0.1/nested-logo.png";
        String nestedEvilFondo = "http://127.0.0.1/nested-fondo.png";
        when(safeAssetUrlValidator.isValid(nestedEvilLogo)).thenReturn(false);
        when(safeAssetUrlValidator.isValid(nestedEvilFondo)).thenReturn(false);
        EventoRequestDTO reqNestedForm = new EventoRequestDTO();
        reqNestedForm.setNombre("Congreso");
        reqNestedForm.setSlug(SLUG);
        reqNestedForm.setConfiguracion(new FormConfigRequestDTO(
                objectMapper.readTree("{\"config\":{\"logoUrl\":\"" + nestedEvilLogo + "\",\"fondoUrl\":\"" + nestedEvilFondo + "\"}}")));
        assertThrows(BadRequestException.class, () -> eventoService.editarEvento(entidad.getId(), reqNestedForm));

        verify(eventoRepository, never()).save(any());
        verify(transactionManager, times(3)).rollback(any());
    }

    @Test
    @DisplayName("S-04: actualizarFormConfig rechaza logoUrl y fondoUrl inválidos")
    void actualizarFormConfig_rechazaUrlsInvalidas() throws Exception {
        String invalidLogo = "https://evil.example/logo.png";
        when(safeAssetUrlValidator.isValid(invalidLogo)).thenReturn(false);

        assertThrows(BadRequestException.class, () -> eventoService.actualizarFormConfig(
                UUID.randomUUID(),
                objectMapper.readTree("{\"config\":{\"logoUrl\":\"" + invalidLogo + "\"}}")));

        verify(eventoRepository, never()).save(any());
    }

    @Test
    @DisplayName("A-01 & A-03: actualizarBanner no tiene @Transactional, publica EventoActualizadoEvent en tx y ejecuta mapToDTO post-commit")
    void actualizarBanner_transaccionYEventoPostCommit() throws NoSuchMethodException {
        assertFalse(EventoService.class.getMethod("actualizarBanner", UUID.class, String.class)
                        .isAnnotationPresent(Transactional.class),
                "actualizarBanner no debe tener @Transactional alrededor de mapToDTO");

        AtomicBoolean enTransaccion = new AtomicBoolean(false);
        AtomicBoolean saveEnTransaccion = new AtomicBoolean(false);
        AtomicBoolean eventEnTransaccion = new AtomicBoolean(false);
        AtomicBoolean metricasEnTransaccion = new AtomicBoolean(true);

        when(transactionManager.getTransaction(any())).thenAnswer(inv -> {
            enTransaccion.set(true);
            return new SimpleTransactionStatus();
        });
        doAnswer(inv -> {
            enTransaccion.set(false);
            return null;
        }).when(transactionManager).commit(any());
        doAnswer(inv -> {
            enTransaccion.set(false);
            return null;
        }).when(transactionManager).rollback(any());

        EventoEntity entidad = eventoActivo();
        entidad.setConfiguration(EventConfiguration.defaultForEvento(entidad));
        String bannerUrl = "https://cdn.zendovevents.com/user/banners/nuevo.webp";

        when(safeAssetUrlValidator.isValid(bannerUrl)).thenReturn(true);
        when(eventoRepository.findById(entidad.getId())).thenReturn(Optional.of(entidad));
        when(eventoRepository.save(any(EventoEntity.class))).thenAnswer(inv -> {
            saveEnTransaccion.set(enTransaccion.get());
            return inv.getArgument(0);
        });
        doAnswer(inv -> {
            eventEnTransaccion.set(enTransaccion.get());
            return null;
        }).when(applicationEventPublisher).publishEvent(any(EventoActualizadoEvent.class));
        when(reportesService.obtenerResumen(entidad.getId())).thenAnswer(inv -> {
            metricasEnTransaccion.set(enTransaccion.get());
            return new DashboardResumen(12, 8, 4, new BigDecimal("1250.50"), 66.67);
        });

        EventoResponseDTO response = eventoService.actualizarBanner(entidad.getId(), bannerUrl);

        assertTrue(saveEnTransaccion.get());
        assertTrue(eventEnTransaccion.get());
        assertFalse(metricasEnTransaccion.get());
        assertFalse(enTransaccion.get());
        assertEquals(bannerUrl, response.getBannerUrl());
        assertEquals("$1,250.50", response.getRevenue());
        assertEquals(12, response.getParticipantsCount());

        ArgumentCaptor<EventoActualizadoEvent> eventCaptor = ArgumentCaptor.forClass(EventoActualizadoEvent.class);
        verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
        assertEquals(entidad.getId(), eventCaptor.getValue().eventoId());
        assertEquals(TENANT, eventCaptor.getValue().tenantId());

        when(reportesService.obtenerResumen(entidad.getId()))
                .thenReturn(new DashboardResumen(3, 1, 2, null, 33.33));
        EventoResponseDTO responseNullIngresos = eventoService.actualizarBanner(entidad.getId(), bannerUrl);
        assertEquals("$0.00", responseNullIngresos.getRevenue());
    }

    @Test
    @DisplayName("A-07: EventoFormConfigRequestDTO usa JsonNode tipado sin Map<String, Object>")
    void eventoFormConfigRequestDto_usaJsonNodeTipado() throws Exception {
        EventoFormConfigRequestDTO empty = objectMapper.readValue("{}", EventoFormConfigRequestDTO.class);
        assertTrue(empty.isEmptyPayload());

        EventoFormConfigRequestDTO dto = objectMapper.readValue(
                "{\"config\":{\"theme\":\"dark\"},\"logoUrl\":\"https://cdn.zendovevents.com/logo.png\",\"customFlag\":true}",
                EventoFormConfigRequestDTO.class);
        assertFalse(dto.isEmptyPayload());
        assertEquals("dark", dto.getConfig().get("theme").asText());
        assertTrue(dto.getProperties().get("customFlag").asBoolean());

        JsonNode tree = dto.toJsonNode();
        assertEquals("dark", tree.get("config").get("theme").asText());
        assertEquals("https://cdn.zendovevents.com/logo.png", tree.get("logoUrl").asText());
        assertTrue(tree.get("customFlag").asBoolean());
    }
}
