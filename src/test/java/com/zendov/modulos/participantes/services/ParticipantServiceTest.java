package com.zendov.modulos.participantes.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.participantes.dtos.ParticipanteAdminDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteResponseDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteSinGrupoDTO;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.modulos.viajes.services.ViajeService;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.services.CatalogoService;
import com.zendov.shared.services.CatalogoService.TipoDocumento;
import com.zendov.shared.utils.TimeBoundedCharSequence;

@ExtendWith(MockitoExtension.class)
class ParticipantServiceTest {

    @Mock
    private ParticipantRepository participantRepository;
    @Mock
    private ViajeService viajeService;
    @Mock
    private SecurityHelper securityHelper;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private FormularioCampoRepository formularioCampoRepository;
    @Mock
    private ParticipantStateContextService participantStateContextService;
    @Mock
    private CatalogoService catalogoService;
    @Mock
    private TenantMigrationService tenantMigrationService;
    @Mock
    private AccountPayRepository accountPayRepository;
    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;
    @Mock
    private ReportesService reportesService;

    private ParticipantService service;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new ParticipantService(
                participantRepository,
                viajeService,
                securityHelper,
                applicationEventPublisher,
                eventoRepository,
                formularioCampoRepository,
                participantStateContextService,
                catalogoService,
                tenantMigrationService,
                accountPayRepository);
    }

    @AfterEach
    void clearTenant() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TenantContext.clear();
    }

    private FormularioCampoEntity campo(String llave, TipoCampoEnum tipo, boolean requerido,
            List<String> opciones, String reglasJson) throws Exception {
        FormularioCampoEntity entity = new FormularioCampoEntity();
        entity.setLlave(llave);
        entity.setEtiqueta(llave);
        entity.setTipo(tipo);
        entity.setRequerido(requerido);
        entity.setOpciones(opciones == null ? List.of() : opciones);
        entity.setReglasValidacion(reglasJson == null ? null : objectMapper.readTree(reglasJson));
        return entity;
    }

    private void validar(Map<String, Object> respuestas, FormularioCampoEntity... campos) {
        lenient().when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(campos));
        ReflectionTestUtils.invokeMethod(service, "validarRespuestasDinamicas", respuestas);
    }

    // ==========================================================
    // Validación dinámica de respuestas
    // ==========================================================

    @Test
    @DisplayName("Género case-insensitive, requerido y documento contra catálogo")
    void validacionBasicaGeneroRequeridoYDocumento() throws Exception {
        FormularioCampoEntity genero = campo("genero", TipoCampoEnum.SELECT, true,
                List.of("FEMENINO", "MASCULINO", "PREFIERO_NO_DECIRLO"), null);
        assertDoesNotThrow(() -> validar(new HashMap<>(Map.of("genero", "femenino")), genero));
        assertThrows(BadRequestException.class, () -> validar(new HashMap<>(Map.of("genero", "OTRO")), genero));

        FormularioCampoEntity nombres = campo("nombres", TipoCampoEnum.TEXT, true, null, null);
        assertThrows(BadRequestException.class, () -> validar(Map.of(), nombres));

        FormularioCampoEntity documento = campo("documento", TipoCampoEnum.DOCUMENTO, true, null, null);
        when(catalogoService.tipoDocumentoPorCodigo("DNI"))
                .thenReturn(Optional.of(new TipoDocumento("DNI", "DNI", "^[0-9]{8}$", 8, 8,
                        "El DNI debe contener exactamente 8 dígitos numéricos.")));
        assertDoesNotThrow(() -> validar(new HashMap<>(Map.of("tipoDocumento", "DNI", "nroDocumento", "12345678")), documento));
        assertTrue(assertThrows(BadRequestException.class,
                () -> validar(new HashMap<>(Map.of("tipoDocumento", "DNI", "nroDocumento", "123")), documento))
                .getMessage().contains("8 dígitos"));
        assertThrows(BadRequestException.class,
                () -> validar(new HashMap<>(Map.of("nroDocumento", "12345678")), documento));
    }

    @Test
    @DisplayName("País, email, fecha de nacimiento, datetime, rango de fechas y regex")
    void validacionCatalogosFechasYRegex() throws Exception {
        FormularioCampoEntity pais = campo("pais", TipoCampoEnum.SELECT, true, List.of(), "{\"dataSource\": \"COUNTRIES\"}");
        when(catalogoService.esPaisValido("PE")).thenReturn(true);
        assertDoesNotThrow(() -> validar(Map.of("pais", "PE"), pais));
        when(catalogoService.esPaisValido("ZZ")).thenReturn(false);
        assertThrows(BadRequestException.class, () -> validar(Map.of("pais", "ZZ"), pais));

        FormularioCampoEntity email = campo("email", TipoCampoEnum.EMAIL, true, null, null);
        assertThrows(BadRequestException.class, () -> validar(Map.of("email", "no-es-un-email"), email));

        FormularioCampoEntity fecha = campo("fechaNacimiento", TipoCampoEnum.DATE, true, null, null);
        assertThrows(BadRequestException.class, () -> validar(Map.of("fechaNacimiento", "2999-01-01"), fecha));

        FormularioCampoEntity dt = campo("fecha_llegada", TipoCampoEnum.DATETIME, true, null, null);
        assertDoesNotThrow(() -> validar(Map.of("fecha_llegada", "2026-11-01T14:30"), dt));
        assertThrows(BadRequestException.class, () -> validar(Map.of("fecha_llegada", "invalida"), dt));

        FormularioCampoEntity rango = campo("rango_viaje", TipoCampoEnum.DATE_RANGE, true, null, null);
        assertDoesNotThrow(() -> validar(Map.of("rango_viaje", Map.of("inicio", "2026-11-01", "fin", "2026-11-05")), rango));
        assertThrows(BadRequestException.class,
                () -> validar(Map.of("rango_viaje", Map.of("inicio", "2026-11-05", "fin", "2026-11-01")), rango));

        FormularioCampoEntity regex = campo("codigo_postal", TipoCampoEnum.TEXT, true, null,
                "{\"regex\": \"^[0-9]{5}$\", \"errorMessage\": \"Debe tener 5 dígitos\"}");
        assertDoesNotThrow(() -> validar(Map.of("codigo_postal", "15001"), regex));
        assertTrue(assertThrows(BadRequestException.class,
                () -> validar(Map.of("codigo_postal", "ABC"), regex)).getMessage().contains("Debe tener 5 dígitos"));
    }

    @Test
    @DisplayName("Opciones label/value y preguntas condicionales EQUALS / CONTAINS / sub-preguntas por opción")
    void validacionCondicionalesYOpcionesCompuestas() throws Exception {
        JsonNode opcionesJson = objectMapper.readTree("[{\"label\":\"Opción A\",\"value\":\"A\"},{\"label\":\"Opción B\",\"value\":\"B\"}]");
        FormularioCampoEntity campoSelect = new FormularioCampoEntity();
        campoSelect.setLlave("preferencia");
        campoSelect.setEtiqueta("Preferencia");
        campoSelect.setTipo(TipoCampoEnum.SELECT);
        campoSelect.setRequerido(true);
        campoSelect.setOpciones(opcionesJson);
        assertDoesNotThrow(() -> validar(Map.of("preferencia", "A"), campoSelect));
        assertDoesNotThrow(() -> validar(Map.of("preferencia", "Opción B"), campoSelect));

        FormularioCampoEntity padre = campo("tiene_discapacidad", TipoCampoEnum.RADIO, true, List.of("Sí", "No"), null);
        padre.setOrden(1);
        FormularioCampoEntity hijo = campo("detalle_discapacidad", TipoCampoEnum.TEXT, true, null,
                "{\"condicion\":{\"campoPadreLlave\":\"tiene_discapacidad\",\"operador\":\"EQUALS\",\"valorEsperado\":\"Sí\"}}");
        hijo.setOrden(2);

        Map<String, Object> respOculta = new HashMap<>(Map.of("tiene_discapacidad", "No", "detalle_discapacidad", "Residual"));
        assertDoesNotThrow(() -> validar(respOculta, padre, hijo));
        assertFalse(respOculta.containsKey("detalle_discapacidad"));

        assertThrows(BadRequestException.class,
                () -> validar(new HashMap<>(Map.of("tiene_discapacidad", "Sí")), padre, hijo));
        assertDoesNotThrow(() -> validar(
                new HashMap<>(Map.of("tiene_discapacidad", "si", "detalle_discapacidad", "Leve")), padre, hijo));

        FormularioCampoEntity intereses = campo("intereses", TipoCampoEnum.CHECKBOX, true, List.of("MUSICA", "DEPORTES"), null);
        intereses.setOrden(1);
        FormularioCampoEntity deporte = campo("deporte_favorito", TipoCampoEnum.TEXT, true, null,
                "{\"condicion\":{\"campoPadreLlave\":\"intereses\",\"operador\":\"CONTAINS\",\"valorEsperado\":\"DEPORTES\"}}");
        deporte.setOrden(2);
        assertDoesNotThrow(() -> validar(
                new HashMap<>(Map.of("intereses", List.of("MUSICA", "DEPORTES"), "deporte_favorito", "Fútbol")),
                intereses, deporte));
    }

    @Test
    @DisplayName("Seguridad en payload: anti-ReDoS, tipos estrictos, profundidad, longitud y URLs FILE en R2")
    void validacionSeguridadLimitesYArchivos() throws Exception {
        TimeBoundedCharSequence seq = new TimeBoundedCharSequence("cadena-prueba", 1);
        Thread.sleep(10);
        assertThrows(TimeBoundedCharSequence.RegexTimeoutException.class, () -> seq.charAt(0));

        FormularioCampoEntity campoRegex = campo("texto_regex", TipoCampoEnum.TEXT, true, null, "{\"pattern\":\"^[0-9]+$\"}");
        assertTrue(assertThrows(BadRequestException.class,
                () -> validar(Map.of("texto_regex", "1".repeat(501)), campoRegex)).getMessage().contains("500 caracteres"));

        FormularioCampoEntity campoDoc = campo("doc", TipoCampoEnum.DOCUMENTO, true, null, null);
        lenient().when(catalogoService.tipoDocumentoPorCodigo("DNI"))
                .thenReturn(Optional.of(new TipoDocumento("DNI", "DNI", "\\d{8}", 8, 8, "Error")));
        assertEquals("nroDocumento debe ser texto", assertThrows(BadRequestException.class,
                () -> validar(Map.of("tipoDocumento", "DNI", "nroDocumento", 12345678), campoDoc)).getMessage());
        assertEquals("tipoDocumento debe ser texto", assertThrows(BadRequestException.class,
                () -> validar(Map.of("tipoDocumento", 1, "nroDocumento", "12345678"), campoDoc)).getMessage());

        FormularioCampoEntity campo1 = campo("campo1", TipoCampoEnum.TEXT, false, null, null);
        assertTrue(assertThrows(BadRequestException.class,
                () -> validar(Map.of("campo1", Map.of("medio", Map.of("profundo", "valor"))), campo1))
                .getMessage().contains("profundidad"));
        assertTrue(assertThrows(BadRequestException.class,
                () -> validar(Map.of("campo1", "a".repeat(2001)), campo1))
                .getMessage().contains("longitud máxima"));

        Map<String, Object> muchas = new HashMap<>();
        for (int i = 0; i <= 100; i++) {
            muchas.put("campo_" + i, "valor");
        }
        assertTrue(assertThrows(BadRequestException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validarRespuestasDinamicas", muchas))
                .getMessage().contains("excede el límite permitido"));

        ReflectionTestUtils.setField(service, "storagePublicUrl", "https://cdn.zendovevents.com");
        FormularioCampoEntity campoFile = campo("comprobante", TipoCampoEnum.FILE, true, null, null);
        assertThrows(BadRequestException.class,
                () -> validar(Map.of("comprobante", "https://res.cloudinary.com/demo/image/upload/sample.pdf"), campoFile));
        assertDoesNotThrow(() -> validar(
                Map.of("comprobante", "https://cdn.zendovevents.com/u-123/comprobantes/archivo.pdf"), campoFile));
    }

    // ==========================================================
    // Eliminación lógica y protección contable
    // ==========================================================

    @Test
    @DisplayName("Eliminación lógica rechaza fuera de tenant o con abonos activos y marca deletedAt sin delete físico")
    void eliminacionLogicaYProtecciones() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        assertThrows(BadRequestException.class, () -> service.eliminarParticipante(UUID.randomUUID()));

        UUID id = UUID.randomUUID();
        TenantContext.setCurrentTenant("evt_test");
        when(eventoRepository.findByTenantId("evt_test")).thenReturn(Optional.of(new EventoEntity()));

        ParticipantsEntity conAbono = new ParticipantsEntity();
        conAbono.setId(id);
        AccountPayEntity account = new AccountPayEntity();
        account.setTotalAbonado(new BigDecimal("50.00"));
        conAbono.setAccountPay(account);
        when(participantRepository.findById(id)).thenReturn(Optional.of(conAbono));
        assertTrue(assertThrows(BadRequestException.class, () -> service.eliminarParticipante(id))
                .getMessage().contains("abonos activos"));

        ParticipantsEntity limpio = new ParticipantsEntity();
        limpio.setId(id);
        when(participantRepository.findById(id)).thenReturn(Optional.of(limpio));
        when(participantRepository.existsAsGroupMaster(id)).thenReturn(false);
        when(participantRepository.existsWithPaidTransactions(id)).thenReturn(false);

        service.eliminarParticipante(id);

        assertNotNull(limpio.getDeletedAt());
        verify(participantRepository).save(limpio);
        verify(participantRepository, never()).delete(limpio);
    }

    // ==========================================================
    // Paginación, sanitización de Sort y listados filtrados en BD
    // ==========================================================

    @Test
    @DisplayName("Listados sin grupo, sin habitación y paginados filtran en BD, sanitizan Sort y acotan a 100")
    @SuppressWarnings("unchecked")
    void listadosPaginacionYSanitizacionSort() {
        TenantContext.setCurrentTenant("evt_listados");

        when(participantRepository.findByGrupoIsNullAndEstadoGeneralInWithRelations(any())).thenReturn(List.of());
        List<ParticipanteSinGrupoDTO> sinGrupo = service.listarSinGrupo();
        assertNotNull(sinGrupo);
        ArgumentCaptor<List<EstadoGeneralEnum>> capGrupo = ArgumentCaptor.forClass(List.class);
        verify(participantRepository).findByGrupoIsNullAndEstadoGeneralInWithRelations(capGrupo.capture());
        assertTrue(capGrupo.getValue().containsAll(List.of(EstadoGeneralEnum.CONFIRMADO, EstadoGeneralEnum.COMPLETADO)));

        when(participantRepository.findByHabitacionIsNullAndEstadoGeneralInWithRelations(any())).thenReturn(List.of());
        assertNotNull(service.listarSinHabitacion());
        ArgumentCaptor<List<EstadoGeneralEnum>> capHab = ArgumentCaptor.forClass(List.class);
        verify(participantRepository).findByHabitacionIsNullAndEstadoGeneralInWithRelations(capHab.capture());
        assertTrue(capHab.getValue().containsAll(List.of(EstadoGeneralEnum.CONFIRMADO, EstadoGeneralEnum.COMPLETADO)));

        Pageable invalidPageable = PageRequest.of(0, 200, Sort.by(Sort.Direction.DESC, "campoInexistente"));
        when(participantRepository.findAllWithRelations(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        service.listarTodosPaginado(invalidPageable);

        ArgumentCaptor<Pageable> capPage = ArgumentCaptor.forClass(Pageable.class);
        verify(participantRepository).findAllWithRelations(capPage.capture());
        assertEquals(100, capPage.getValue().getPageSize());
        assertNotNull(capPage.getValue().getSort().getOrderFor("createdAt"));
        assertEquals(Sort.Direction.ASC, capPage.getValue().getSort().getOrderFor("createdAt").getDirection());

        List<ParticipantsEntity> lista150 = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            ParticipantsEntity p = new ParticipantsEntity();
            p.setId(UUID.randomUUID());
            lista150.add(p);
        }
        when(participantRepository.findAllWithRelations(any(Pageable.class))).thenReturn(null);
        when(participantRepository.findAllWithRelations()).thenReturn(lista150);
        List<ParticipanteAdminDTO> acotados = service.listarTodos();
        assertEquals(100, acotados.size());
    }

    // ==========================================================
    // S-02: Registro con origenAdmin=true (anti-staff & ownership)
    // ==========================================================

    @Test
    @DisplayName("S-02: origenAdmin=true rechaza usuario nulo, staff y accesos cross-tenant")
    void registrarParticipante_origenAdmin_validaStaffYOwnership() throws Exception {
        FormularioCampoEntity nombresCampo = campo("nombres", TipoCampoEnum.TEXT, true, null, null);
        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(nombresCampo));
        ReflectionTestUtils.setField(service, "tenantOwnershipGuard", tenantOwnershipGuard);

        ParticipanteRegistroDTO dto = new ParticipanteRegistroDTO(Map.of("nombres", "Ana"), null, true);

        // 1. Usuario nulo
        when(securityHelper.getCurrentUser()).thenReturn(null);
        assertThrows(BadRequestException.class, () -> service.registrarParticipante(dto));

        // 2. Token STAFF rechazado con AccessDeniedException
        CustomUserDetails staffUser = new CustomUserDetails(
                UUID.randomUUID(), "47891234", CustomUserDetails.TOKEN_TYPE_STAFF, UUID.randomUUID(), "evt_a");
        when(securityHelper.getCurrentUser()).thenReturn(staffUser);
        assertThrows(AccessDeniedException.class, () -> service.registrarParticipante(dto));

        // 3. Usuario regular sin tenant activo rechazado
        CustomUserDetails regularUser = new CustomUserDetails(
                UUID.randomUUID(), "owner@zendov.com", CustomUserDetails.TOKEN_TYPE_USER);
        when(securityHelper.getCurrentUser()).thenReturn(regularUser);
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        assertThrows(BadRequestException.class, () -> service.registrarParticipante(dto));

        // 4. Usuario regular en tenant ajeno rechazado por assertOwnership
        TenantContext.setCurrentTenant("evt_ajeno");
        doThrow(new AccessDeniedException("Tenant inválido o no autorizado"))
                .when(tenantOwnershipGuard).assertCurrentUserOwnsTenant("evt_ajeno");
        assertThrows(AccessDeniedException.class, () -> service.registrarParticipante(dto));
        verify(participantRepository, never()).saveAndFlush(any());

        // 5. Usuario regular propietario del tenant registra exitosamente
        TenantContext.setCurrentTenant("evt_propio");
        EventoEntity eventoPropio = new EventoEntity();
        eventoPropio.setId(UUID.randomUUID());
        eventoPropio.setTenantId("evt_propio");
        when(eventoRepository.findByTenantId("evt_propio")).thenReturn(Optional.of(eventoPropio));
        when(participantRepository.saveAndFlush(any(ParticipantsEntity.class))).thenAnswer(inv -> {
            ParticipantsEntity p = inv.getArgument(0);
            if (p.getId() == null) {
                p.setId(UUID.randomUUID());
            }
            return p;
        });

        ParticipanteResponseDTO res = service.registrarParticipante(dto);
        assertNotNull(res.id());
        verify(tenantOwnershipGuard).assertCurrentUserOwnsTenant("evt_propio");
    }

    // ==========================================================
    // A-06: Lock pesimista en eliminarParticipante e invalidación AFTER_COMMIT
    // ==========================================================

    @Test
    @DisplayName("A-06: eliminarParticipante adquiere lock de cuenta primero e invalida caché en AFTER_COMMIT")
    void eliminarParticipante_lockCuentaPrimeroYCacheAfterCommit() {
        ReflectionTestUtils.setField(service, "reportesService", reportesService);
        TenantContext.setCurrentTenant("evt_a06");
        UUID eventoId = UUID.randomUUID();
        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId("evt_a06");
        when(eventoRepository.findByTenantId("evt_a06")).thenReturn(Optional.of(evento));

        UUID partIdConAbono = UUID.randomUUID();
        AccountPayEntity lockedWithBalance = new AccountPayEntity();
        lockedWithBalance.setTotalAbonado(new BigDecimal("100.00"));
        when(accountPayRepository.findByParticipanteIdForUpdate(partIdConAbono)).thenReturn(Optional.of(lockedWithBalance));
        ParticipantsEntity partConAbono = new ParticipantsEntity();
        partConAbono.setId(partIdConAbono);
        when(participantRepository.findById(partIdConAbono)).thenReturn(Optional.of(partConAbono));

        assertThrows(BadRequestException.class, () -> service.eliminarParticipante(partIdConAbono));
        InOrder inOrder = inOrder(accountPayRepository, participantRepository);
        inOrder.verify(accountPayRepository).findByParticipanteIdForUpdate(partIdConAbono);
        inOrder.verify(participantRepository).findById(partIdConAbono);

        UUID partIdLimpio = UUID.randomUUID();
        AccountPayEntity lockedZero = new AccountPayEntity();
        lockedZero.setTotalAbonado(BigDecimal.ZERO);
        when(accountPayRepository.findByParticipanteIdForUpdate(partIdLimpio)).thenReturn(Optional.of(lockedZero));
        ParticipantsEntity partLimpio = new ParticipantsEntity();
        partLimpio.setId(partIdLimpio);
        when(participantRepository.findById(partIdLimpio)).thenReturn(Optional.of(partLimpio));
        when(participantRepository.existsAsGroupMaster(partIdLimpio)).thenReturn(false);
        when(participantRepository.existsWithPaidTransactions(partIdLimpio)).thenReturn(false);

        doThrow(new RuntimeException("Cache eviction error")).when(reportesService).invalidarCacheEvento(eventoId);

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.eliminarParticipante(partIdLimpio);
            verify(reportesService, never()).invalidarCacheEvento(any());

            List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
            assertEquals(1, syncs.size());
            assertDoesNotThrow(() -> syncs.get(0).afterCommit());
            verify(reportesService, times(1)).invalidarCacheEvento(eventoId);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("A-06: Constructor legado de 9 argumentos mantiene compatibilidad")
    void constructorLegado9Args_compatible() {
        ParticipantService legacy = new ParticipantService(
                participantRepository,
                viajeService,
                securityHelper,
                applicationEventPublisher,
                eventoRepository,
                formularioCampoRepository,
                participantStateContextService,
                catalogoService,
                tenantMigrationService);
        assertNotNull(legacy);
    }
}
