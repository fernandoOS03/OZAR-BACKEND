package com.zendov.modulos.viajes.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.viajes.dtos.ViajeAdminDTO;
import org.springframework.security.access.AccessDeniedException;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.modulos.viajes.dtos.VerificacionResponseDTO;
import com.zendov.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.modulos.viajes.entities.TravelInformationEntity;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.modulos.viajes.repositories.TravelInformationRepository;
import com.zendov.modulos.viajes.strategies.ValidadorTransporteStrategy;
import com.zendov.shared.enums.EstadoTransporteEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import static org.mockito.Mockito.lenient;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ViajeServiceTest {

    @Mock
    private TravelInformationRepository travelInformationRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private ParticipantStateContextService participantStateContextService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private ValidadorTransporteStrategy validadorTransporteStrategy;

    @Mock
    private SafeAssetUrlValidator safeAssetUrlValidator;

    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    @Spy
    private List<ValidadorTransporteStrategy> validadoresTransporte = new ArrayList<>();

    @InjectMocks
    private ViajeService viajeService;

    @BeforeEach
    void setUp() {
        validadoresTransporte.add(validadorTransporteStrategy);
    }

    @Test
    @DisplayName("Verificación exitosa con código de viaje y documento")
    void testVerificarCodigoViaje_Exitoso() {
        UUID partId = UUID.randomUUID();
        ParticipantsEntity participant = new ParticipantsEntity();
        participant.setId(partId);
        participant.setCodigoViaje("VIAJE123");
        participant.getRespuestasDinamicas().put("nroDocumento", "12345678");
        participant.getRespuestasDinamicas().put("nombres", "Juan");
        participant.setCodigoViaje("VIAJE123");

        when(participantRepository.findByNroDocumentoAndCodigoViaje("12345678", "VIAJE-123"))
                .thenReturn(Optional.of(participant));

        VerificarViajeDTO dto = new VerificarViajeDTO("12345678", "VIAJE-123");
        VerificacionResponseDTO response = viajeService.verificarCodigoViaje(dto);

        assertNotNull(response);
        assertEquals(partId, response.participanteId());
        assertEquals("Juan", response.nombres());
    }

    @Test
    @DisplayName("Verificación falla si no coincide el documento")
    void testVerificarCodigoViaje_DocumentoInvalido() {
        when(participantRepository.findByNroDocumentoAndCodigoViaje("12345678", "VIAJE-123"))
                .thenReturn(Optional.empty());

        VerificarViajeDTO dto = new VerificarViajeDTO("12345678", "VIAJE-123");
        assertThrows(BadRequestException.class, () -> viajeService.verificarCodigoViaje(dto));
    }

    @Test
    @DisplayName("Actualizar viaje para participante existente con boletoUrl válido")
    void testActualizarViaje_Exitoso() {
        when(validadorTransporteStrategy.aplicarPara(MedTransporteEnum.AEREO)).thenReturn(true);
        when(safeAssetUrlValidator.isValid(anyString())).thenReturn(true);

        UUID partId = UUID.randomUUID();
        ParticipantsEntity participant = new ParticipantsEntity();
        participant.setId(partId);
        participant.setCodigoViaje("VIAJE123");
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Juan");
        respuestas.put("nroDocumento", "12345678");
        participant.setRespuestasDinamicas(respuestas);

        when(participantRepository.findById(partId)).thenReturn(Optional.of(participant));
        when(travelInformationRepository.findByParticipanteId(partId)).thenReturn(Optional.empty());

        TravelInformationEntity savedEntity = new TravelInformationEntity();
        savedEntity.setId(UUID.randomUUID());
        savedEntity.setTipoTransporte(MedTransporteEnum.AEREO);
        savedEntity.setEmpresaTransporte("Latam");
        savedEntity.setNroVuelo("LA123");

        when(travelInformationRepository.save(any(TravelInformationEntity.class))).thenReturn(savedEntity);

        ActualizarViajeDTO request = new ActualizarViajeDTO(
                "12345678",
                "VIAJE123",
                MedTransporteEnum.AEREO,
                "Latam",
                "LA123",
                LocalDateTime.now().plusDays(1),
                LocalDateTime.now().plusDays(5),
                "https://res.cloudinary.com/test/boleto.pdf",
                "Lima");

        ActualizarViajeDTO result = viajeService.actualizarViajeParticipante(request, partId);

        assertNotNull(result);
        assertEquals(MedTransporteEnum.AEREO, result.tipoTransporte());
        assertEquals("Latam", result.empresaTransporte());
        verify(participantRepository).save(participant);
        assertEquals(EstadoTransporteEnum.ASIGNADO, participant.getEstadoTransporte());
    }

    @Test
    @DisplayName("Actualizar viaje falla si boletoUrl no es seguro o autorizado (C-03)")
    void testActualizarViaje_BoletoUrlInvalido_LanzaBadRequestException() {
        when(safeAssetUrlValidator.isValid("http://malicious-site.com/ticket.pdf")).thenReturn(false);

        UUID partId = UUID.randomUUID();
        ActualizarViajeDTO request = new ActualizarViajeDTO(
                "12345678",
                "VIAJE123",
                MedTransporteEnum.AEREO,
                "Latam",
                "LA123",
                LocalDateTime.now().plusDays(1),
                LocalDateTime.now().plusDays(5),
                "http://malicious-site.com/ticket.pdf",
                "Lima");

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> viajeService.actualizarViajeParticipante(request, partId));

        assertTrue(ex.getMessage().contains("URL del boleto no es válida"));
        verify(participantRepository, never()).findById(any());
    }

    @Test
    @DisplayName("listarViajes invoca verificación de ownership en TenantOwnershipGuard (C-02)")
    void testListarViajes_VerificaOwnershipExitoso() {
        TenantContext.setCurrentTenant("evt_test");
        when(participantRepository.findAllWithRelations()).thenReturn(Collections.emptyList());

        List<ViajeAdminDTO> resultado = viajeService.listarViajes();

        assertNotNull(resultado);
        verify(tenantOwnershipGuard).assertCurrentUserOwnsTenant("evt_test");
        TenantContext.clear();
    }

    @Test
    @DisplayName("listarViajes lanza AccessDeniedException si TenantOwnershipGuard rechaza el tenant (C-02)")
    void testListarViajes_FallaOwnershipLanzaAccessDenied() {
        TenantContext.setCurrentTenant("evt_ajeno");
        doThrow(new AccessDeniedException("Tenant inválido o no autorizado"))
                .when(tenantOwnershipGuard).assertCurrentUserOwnsTenant("evt_ajeno");

        assertThrows(AccessDeniedException.class, () -> viajeService.listarViajes());

        verify(participantRepository, never()).findAllWithRelations();
        TenantContext.clear();
    }

    @Test
    @DisplayName("listarViajesPaginado sanitiza Sort desconocido y acota size a máximo 100")
    void testListarViajesPaginado_AcotaYSanitizaSort() {
        TenantContext.setCurrentTenant("evt_test");
        Pageable pageable = PageRequest.of(0, 500, Sort.by(Sort.Direction.DESC, "hackProperty"));
        when(participantRepository.findAllWithTravelInformation(any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList()));

        Page<ViajeAdminDTO> pagina = viajeService.listarViajesPaginado(pageable);

        assertNotNull(pagina);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(participantRepository).findAllWithTravelInformation(captor.capture());
        assertEquals(100, captor.getValue().getPageSize());
        assertNotNull(captor.getValue().getSort().getOrderFor("createdAt"));
        TenantContext.clear();
    }

    @Test
    @DisplayName("listarViajes sin paginar acota a máximo 100 registros")
    void testListarViajes_AcotaAMaximo100() {
        TenantContext.setCurrentTenant("evt_test");
        List<ParticipantsEntity> lista130 = new ArrayList<>();
        for (int i = 0; i < 130; i++) {
            ParticipantsEntity p = new ParticipantsEntity();
            p.setId(UUID.randomUUID());
            lista130.add(p);
        }
        when(participantRepository.findAllWithRelations()).thenReturn(lista130);

        List<ViajeAdminDTO> resultado = viajeService.listarViajes();

        assertEquals(100, resultado.size());
        TenantContext.clear();
    }
}