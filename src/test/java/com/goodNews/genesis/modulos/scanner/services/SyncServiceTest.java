package com.goodNews.genesis.modulos.scanner.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.goodNews.genesis.core.multitenancy.TenantRunner;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.scanner.dtos.*;
import com.goodNews.genesis.modulos.scanner.entities.BeneficioEntity;
import com.goodNews.genesis.modulos.scanner.entities.EscaneoEntity;
import com.goodNews.genesis.modulos.scanner.entities.StaffEntity;
import com.goodNews.genesis.modulos.scanner.repositories.BeneficioRepository;
import com.goodNews.genesis.modulos.scanner.repositories.EscaneoRepository;
import com.goodNews.genesis.modulos.scanner.repositories.StaffRepository;

@ExtendWith(MockitoExtension.class)
class SyncServiceTest {

    @Mock
    private BeneficioRepository beneficioRepository;

    @Mock
    private EscaneoRepository escaneoRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private StaffRepository staffRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private TenantRunner tenantRunner;

    @InjectMocks
    private SyncService syncService;

    private UUID eventoId;
    private UUID beneficioId;
    private UUID participanteId;
    private EventoEntity evento;
    private BeneficioEntity beneficio;
    private ParticipantsEntity participante;
    private StaffEntity staff;

    @BeforeEach
    void setUp() {
        eventoId = UUID.randomUUID();
        beneficioId = UUID.randomUUID();
        participanteId = UUID.randomUUID();

        evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setNombre("Tech Summit 2026");
        evento.setTenantId("tenant_test");

        beneficio = new BeneficioEntity();
        beneficio.setId(beneficioId);
        beneficio.setNombre("Kit de Bienvenida");
        beneficio.setEvento(evento);
        beneficio.setEstado(true);

        participante = new ParticipantsEntity();
        participante.setId(participanteId);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Carlos");
        respuestas.put("apellidos", "Mendoza");
        respuestas.put("nroDocumento", "12345678");
        participante.setRespuestasDinamicas(respuestas);

        staff = new StaffEntity();
        staff.setId(UUID.randomUUID());
        staff.setNombreCompleto("Luis Staff");
        staff.setDocumentoIdentidad("12345678");
        staff.setEvento(evento);
        staff.setEstadoActivo(true);

        lenient().when(tenantRunner.runInTenantContext(eq("tenant_test"), any(Supplier.class))).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(1);
            return supplier.get();
        });
    }

    @Test
    @DisplayName("Debe procesar exitosamente un lote de escaneos sin conflictos previos")
    void testProcesarLoteExitoso() {
        when(beneficioRepository.findById(beneficioId)).thenReturn(Optional.of(beneficio));
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participanteId, beneficioId)).thenReturn(Optional.empty());

        long scanTime = System.currentTimeMillis();
        EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                participanteId.toString(),
                scanTime,
                beneficioId,
                staff.getId().toString(),
                "device_pixel_8"
        );

        SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_pixel_8");

        SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request, "12345678");

        assertNotNull(response);
        assertEquals(1, response.confirmados());
        assertEquals(0, response.rechazados());
        assertEquals(1, response.resultados().size());
        assertTrue(response.resultados().get(0).validado());
        verify(escaneoRepository).save(any(EscaneoEntity.class));
    }

    @Test
    @DisplayName("Resolucion de conflicto: Menor timestamp gana y actualiza escaneo previo")
    void testResolucionDeConflicto_MenorTimestampGana() {
        LocalDateTime fechaPreviaServidor = LocalDateTime.now().minusMinutes(5);
        EscaneoEntity escaneoPrevio = new EscaneoEntity();
        escaneoPrevio.setId(UUID.randomUUID());
        escaneoPrevio.setParticipanteId(participanteId);
        escaneoPrevio.setBeneficio(beneficio);
        escaneoPrevio.setFechaEscaneo(fechaPreviaServidor);
        escaneoPrevio.setEstado(true);

        when(beneficioRepository.findById(beneficioId)).thenReturn(Optional.of(beneficio));
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participanteId, beneficioId)).thenReturn(Optional.of(escaneoPrevio));

        long scanTimeOfflineMasAntiguo = System.currentTimeMillis() - (15 * 60 * 1000L);
        EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                participanteId.toString(),
                scanTimeOfflineMasAntiguo,
                beneficioId,
                staff.getId().toString(),
                "device_pixel_8"
        );

        SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_pixel_8");

        SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request, "12345678");

        assertNotNull(response);
        assertEquals(1, response.confirmados(), "El escaneo mas antiguo debe ganar el conflicto");
        assertEquals(0, response.rechazados());
        assertTrue(response.resultados().get(0).validado());
        verify(escaneoRepository).save(escaneoPrevio);
    }

    @Test
    @DisplayName("Resolucion de conflicto: Mayor timestamp pierde y es rechazado")
    void testResolucionDeConflicto_MayorTimestampPierde() {
        LocalDateTime fechaPreviaServidor = LocalDateTime.now().minusMinutes(30);
        EscaneoEntity escaneoPrevio = new EscaneoEntity();
        escaneoPrevio.setId(UUID.randomUUID());
        escaneoPrevio.setParticipanteId(participanteId);
        escaneoPrevio.setBeneficio(beneficio);
        escaneoPrevio.setFechaEscaneo(fechaPreviaServidor);
        escaneoPrevio.setEstado(true);

        when(beneficioRepository.findById(beneficioId)).thenReturn(Optional.of(beneficio));
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participanteId, beneficioId)).thenReturn(Optional.of(escaneoPrevio));

        long scanTimeMasReciente = System.currentTimeMillis() - (5 * 60 * 1000L);
        EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                participanteId.toString(),
                scanTimeMasReciente,
                beneficioId,
                staff.getId().toString(),
                "device_pixel_8"
        );

        SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_pixel_8");

        SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request, "12345678");

        assertNotNull(response);
        assertEquals(0, response.confirmados());
        assertEquals(1, response.rechazados(), "El escaneo posterior debe ser rechazado por doble entrega");
        assertFalse(response.resultados().get(0).validado());
        assertTrue(response.resultados().get(0).mensaje().contains("ya fue escaneado previamente"));
    }

    @Test
    @DisplayName("Debe rechazar escaneo si participante no existe en el padron")
    void testParticipanteNoEncontrado() {
        when(beneficioRepository.findById(beneficioId)).thenReturn(Optional.of(beneficio));
        when(participantRepository.findById(any())).thenReturn(Optional.empty());

        EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                UUID.randomUUID().toString(),
                System.currentTimeMillis(),
                beneficioId,
                null,
                null
        );

        SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_test");

        SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request, null);

        assertNotNull(response);
        assertEquals(0, response.confirmados());
        assertEquals(1, response.rechazados());
        assertFalse(response.resultados().get(0).validado());
        assertTrue(response.resultados().get(0).mensaje().contains("no encontrado"));
    }
}
