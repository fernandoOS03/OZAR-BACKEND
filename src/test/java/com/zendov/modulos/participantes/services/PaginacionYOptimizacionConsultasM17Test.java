package com.zendov.modulos.participantes.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantFilter;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.eventos.services.EventoService;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.modulos.pagos.services.TarifaConfigService;
import com.zendov.modulos.participantes.dtos.ParticipanteAdminDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteSinGrupoDTO;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.modulos.scanner.repositories.EscaneoRepository;
import com.zendov.modulos.scanner.services.HistorialEscaneoService;
import com.zendov.modulos.viajes.dtos.ViajeAdminDTO;
import com.zendov.modulos.viajes.repositories.TravelInformationRepository;
import com.zendov.modulos.viajes.services.ViajeService;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.services.CatalogoService;

import javax.sql.DataSource;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PaginacionYOptimizacionConsultasM17Test {

    @Mock
    ParticipantRepository participantRepository;
    @Mock
    ViajeService mockViajeService;
    @Mock
    SecurityHelper securityHelper;
    @Mock
    ApplicationEventPublisher applicationEventPublisher;
    @Mock
    EventoRepository eventoRepository;
    @Mock
    EventConfigurationRepository eventConfigurationRepository;
    @Mock
    FormularioCampoRepository formularioCampoRepository;
    @Mock
    FormularioCampoService formularioCampoService;
    @Mock
    ParticipantStateContextService participantStateContextService;
    @Mock
    ReportesService reportesService;
    @Mock
    DataSource dataSource;
    @Mock
    TenantRunner tenantRunner;
    @Mock
    EventModuleCapabilityService eventModuleCapabilityService;
    @Mock
    TenantFilter tenantFilter;
    @Mock
    TarifaConfigService tarifaConfigService;
    @Mock
    CatalogoService catalogoService;
    @Mock
    TenantMigrationService tenantMigrationService;
    @Mock
    TravelInformationRepository travelInformationRepository;
    @Mock
    TenantOwnershipGuard tenantOwnershipGuard;
    @Mock
    SafeAssetUrlValidator safeAssetUrlValidator;
    @Mock
    EscaneoRepository escaneoRepository;
    @Mock
    BeneficioRepository beneficioRepository;

    @InjectMocks
    private EventoService eventoService;

    private ParticipantService participantService;
    private ViajeService realViajeService;
    private HistorialEscaneoService historialEscaneoService;

    private final String tenantTest = "evt_m17_test";
    private final UUID organizadorId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant(tenantTest);

        participantService = new ParticipantService(participantRepository, mockViajeService, securityHelper,
                applicationEventPublisher, eventoRepository, formularioCampoRepository,
                participantStateContextService, catalogoService, tenantMigrationService);

        realViajeService = new ViajeService(
                travelInformationRepository,
                participantRepository,
                eventoRepository,
                Collections.emptyList(),
                participantStateContextService,
                applicationEventPublisher,
                safeAssetUrlValidator,
                tenantOwnershipGuard
        );

        when(tenantRunner.runInTenantContext(any(), any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());

        historialEscaneoService = new HistorialEscaneoService(
                eventoRepository,
                escaneoRepository,
                tenantRunner,
                participantRepository,
                beneficioRepository
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("1. EventoService.obtenerTodosLosEventos filtra por organizador en BD y no en memoria")
    void testEventoService_FiltraPorOrganizadorEnBaseDeDatos() {
        CustomUserDetails userDetails = mock(CustomUserDetails.class);
        when(userDetails.isSuperAdmin()).thenReturn(false);
        when(userDetails.getUserId()).thenReturn(organizadorId);
        when(securityHelper.getCurrentUserOrNull()).thenReturn(userDetails);

        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        evento.setNombre("Evento del Organizador");
        evento.setOrganizadorId(organizadorId);
        evento.setActivo(true);
        evento.setFechaInicio(LocalDate.now());
        evento.setFechaFin(LocalDate.now().plusDays(2));
        evento.setTenantId(tenantTest);
        evento.setConfiguration(EventConfiguration.defaultForEvento(evento));

        when(eventoRepository.findActivosByOrganizador(organizadorId)).thenReturn(List.of(evento));

        var eventos = eventoService.obtenerTodosLosEventos();

        assertNotNull(eventos);
        assertEquals(1, eventos.size());
        assertEquals("Evento del Organizador", eventos.get(0).getNombre());
        verify(eventoRepository).findActivosByOrganizador(organizadorId);
    }

    @Test
    @DisplayName("2. ParticipantService.listarSinGrupo aplica filtro de estado en la consulta BD")
    void testParticipantService_ListarSinGrupo_AplicaFiltroEnBD() {
        when(participantRepository.findByGrupoIsNullAndEstadoGeneralInWithRelations(any()))
                .thenReturn(Collections.emptyList());

        List<ParticipanteSinGrupoDTO> resultado = participantService.listarSinGrupo();

        assertNotNull(resultado);
        ArgumentCaptor<List<EstadoGeneralEnum>> captor = ArgumentCaptor.forClass(List.class);
        verify(participantRepository).findByGrupoIsNullAndEstadoGeneralInWithRelations(captor.capture());
        assertTrue(captor.getValue().contains(EstadoGeneralEnum.CONFIRMADO));
        assertTrue(captor.getValue().contains(EstadoGeneralEnum.COMPLETADO));
    }

    @Test
    @DisplayName("3. ParticipantService.listarSinHabitacion aplica filtro de estado en la consulta BD")
    void testParticipantService_ListarSinHabitacion_AplicaFiltroEnBD() {
        when(participantRepository.findByHabitacionIsNullAndEstadoGeneralInWithRelations(any()))
                .thenReturn(Collections.emptyList());

        List<ParticipanteAdminDTO> resultado = participantService.listarSinHabitacion();

        assertNotNull(resultado);
        ArgumentCaptor<List<EstadoGeneralEnum>> captor = ArgumentCaptor.forClass(List.class);
        verify(participantRepository).findByHabitacionIsNullAndEstadoGeneralInWithRelations(captor.capture());
        assertTrue(captor.getValue().contains(EstadoGeneralEnum.CONFIRMADO));
        assertTrue(captor.getValue().contains(EstadoGeneralEnum.COMPLETADO));
    }

    @Test
    @DisplayName("4. ParticipantService.listarTodosPaginado sanitiza Sort desconocido a createdAt ASC y acota size <= 100")
    void testParticipantService_ListarTodosPaginado_SanitizaSortYAcotaTamano() {
        Pageable invalidPageable = PageRequest.of(0, 200, Sort.by(Sort.Direction.DESC, "campoInexistenteInyeccion"));
        when(participantRepository.findAllWithRelations(any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList()));

        participantService.listarTodosPaginado(invalidPageable);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(participantRepository).findAllWithRelations(captor.capture());
        Pageable pageableEnviado = captor.getValue();

        assertEquals(100, pageableEnviado.getPageSize(), "El tamaño de página debe acotarse a 100");
        Sort sort = pageableEnviado.getSort();
        assertNotNull(sort.getOrderFor("createdAt"), "Sort desconocido debe sanearse a createdAt ASC");
        assertEquals(Sort.Direction.ASC, sort.getOrderFor("createdAt").getDirection());
    }

    @Test
    @DisplayName("5. ParticipantService.listarTodos limita la respuesta a máximo 100 participantes (anti-OOM)")
    void testParticipantService_ListarTodos_AcotaAMaximo100() {
        List<ParticipantsEntity> listaLarga = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            ParticipantsEntity p = new ParticipantsEntity();
            p.setId(UUID.randomUUID());
            listaLarga.add(p);
        }
        when(participantRepository.findAllWithRelations()).thenReturn(listaLarga);

        List<ParticipanteAdminDTO> resultado = participantService.listarTodos();

        assertEquals(100, resultado.size(), "Listado no paginado debe acotarse a máximo 100 registros");
    }

    @Test
    @DisplayName("6. ViajeService.listarViajesPaginado acota size <= 100 y sanitiza Sort desconocido")
    void testViajeService_ListarViajesPaginado_AcotaYFiltra() {
        Pageable pageable = PageRequest.of(0, 500, Sort.by(Sort.Direction.DESC, "hackProperty"));
        when(participantRepository.findAllWithTravelInformation(any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList()));

        Page<ViajeAdminDTO> pagina = realViajeService.listarViajesPaginado(pageable);

        assertNotNull(pagina);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(participantRepository).findAllWithTravelInformation(captor.capture());
        Pageable capturado = captor.getValue();

        assertEquals(100, capturado.getPageSize());
        assertNotNull(capturado.getSort().getOrderFor("createdAt"));
    }

    @Test
    @DisplayName("7. ViajeService.listarViajes limita a máximo 100 participantes (anti-OOM)")
    void testViajeService_ListarViajes_AcotaAMaximo100() {
        List<ParticipantsEntity> listaLarga = new ArrayList<>();
        for (int i = 0; i < 130; i++) {
            ParticipantsEntity p = new ParticipantsEntity();
            p.setId(UUID.randomUUID());
            listaLarga.add(p);
        }
        when(participantRepository.findAllWithRelations()).thenReturn(listaLarga);

        List<ViajeAdminDTO> resultado = realViajeService.listarViajes();

        assertEquals(100, resultado.size());
    }

    @Test
    @DisplayName("8. HistorialEscaneoService.obtenerHistorialEventos acota a máximo 100 participantes")
    void testHistorialEscaneoService_ObtenerHistorialEventos_AcotaAMaximo100() {
        UUID eventoId = UUID.randomUUID();
        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(tenantTest);
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));

        List<ParticipantsEntity> lista150 = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            ParticipantsEntity p = new ParticipantsEntity();
            p.setId(UUID.randomUUID());
            lista150.add(p);
        }
        when(participantRepository.findConfirmadosParaScannerPaginado(any(), any(Pageable.class)))
                .thenAnswer(inv -> {
                    Pageable p = inv.getArgument(1);
                    int limit = Math.min(lista150.size(), p.getPageSize());
                    return new PageImpl<>(lista150.subList(0, limit), p, lista150.size());
                });
        when(participantRepository.findAllActiveOrderByCreatedAtAsc()).thenReturn(lista150);
        when(beneficioRepository.findByEstadoTrueOrderByOrdenAsc()).thenReturn(Collections.emptyList());

        var historial = historialEscaneoService.obtenerHistorialEventos(eventoId);

        assertNotNull(historial);
        assertEquals(100, historial.size(), "Historial no paginado debe acotar a un máximo de 100 participantes");
    }
}
