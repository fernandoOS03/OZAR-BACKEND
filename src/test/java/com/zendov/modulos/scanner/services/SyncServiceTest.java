package com.zendov.modulos.scanner.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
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

import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.scanner.dtos.*;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.entities.EscaneoEntity;
import com.zendov.modulos.scanner.entities.StaffEntity;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.modulos.scanner.repositories.EscaneoRepository;
import com.zendov.modulos.scanner.repositories.StaffRepository;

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

        @Mock
        private SecurityHelper securityHelper;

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
                staff.setEstadoActivo(true);
                lenient().when(staffRepository.findById(staff.getId())).thenReturn(Optional.of(staff));

                CustomUserDetails cud = new CustomUserDetails(staff.getId(), "12345678", CustomUserDetails.TOKEN_TYPE_STAFF);
                lenient().when(securityHelper.getCurrentUser()).thenReturn(cud);
                lenient().when(staffRepository.findById(staff.getId())).thenReturn(Optional.of(staff));

                lenient().when(tenantRunner.runInTenantContext(eq("tenant_test"), any(Supplier.class)))
                                .thenAnswer(invocation -> {
                                        Supplier<?> supplier = invocation.getArgument(1);
                                        return supplier.get();
                                });
        }

        @Test
        @DisplayName("Debe procesar exitosamente un lote de escaneos sin conflictos previos y atribuir staff autenticado")
        void testProcesarLoteExitoso() {
                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findByParticipanteIdIn(any())).thenReturn(Collections.emptyList());

                long scanTime = System.currentTimeMillis();
                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                participanteId.toString(),
                                scanTime,
                                beneficioId,
                                staff.getId().toString(),
                                "device_pixel_8");

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_pixel_8");

                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);

                assertNotNull(response);
                assertEquals(1, response.confirmados());
                assertEquals(0, response.rechazados());
                assertEquals(1, response.resultados().size());
                assertTrue(response.resultados().get(0).validado());
                verify(escaneoRepository).saveAll(argThat(list -> {
                        for (EscaneoEntity e : list) {
                                if (e.getStaff() != null && e.getStaff().getId().equals(staff.getId())) {
                                        return true;
                                }
                        }
                        return false;
                }));
        }

        @Test
        @DisplayName("Debe procesar exitosamente lote de escaneos con staffId explícito por UUID")
        void testProcesarLoteConStaffIdExplicito() {
                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findByParticipanteIdIn(any())).thenReturn(Collections.emptyList());

                long scanTime = System.currentTimeMillis();
                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                participanteId.toString(),
                                scanTime,
                                beneficioId,
                                staff.getId().toString(),
                                "device_pixel_8");

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_pixel_8");

                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request, staff.getId());

                assertNotNull(response);
                assertEquals(1, response.confirmados());
                assertEquals(0, response.rechazados());
        }

        @Test
        @DisplayName("Resolucion de conflicto: Menor timestamp gana y actualiza escaneo previo")
        void testResolucionDeConflicto_MenorTimestampGana() {
                LocalDateTime fechaPreviaServidor = LocalDateTime.now().minusMinutes(5);
                EscaneoEntity escaneoPrevio = new EscaneoEntity();
                escaneoPrevio.setId(UUID.randomUUID());
                escaneoPrevio.setParticipante(participante);
                escaneoPrevio.setBeneficio(beneficio);
                escaneoPrevio.setFechaEscaneo(fechaPreviaServidor);
                escaneoPrevio.setEstado(true);

                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findByParticipanteIdIn(any())).thenReturn(List.of(escaneoPrevio));

                long scanTimeOfflineMasAntiguo = System.currentTimeMillis() - (15 * 60 * 1000L);
                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                participanteId.toString(),
                                scanTimeOfflineMasAntiguo,
                                beneficioId,
                                staff.getId().toString(),
                                "device_pixel_8");

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_pixel_8");

                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);

                assertNotNull(response);
                assertEquals(1, response.confirmados(), "El escaneo mas antiguo debe ganar el conflicto");
                assertEquals(0, response.rechazados());
                assertTrue(response.resultados().get(0).validado());
                verify(escaneoRepository).saveAll(argThat(list -> {
                        for (EscaneoEntity e : list) {
                                if (e == escaneoPrevio) return true;
                        }
                        return false;
                }));
        }

        @Test
        @DisplayName("Resolucion de conflicto: Mayor timestamp pierde y es rechazado")
        void testResolucionDeConflicto_MayorTimestampPierde() {
                LocalDateTime fechaPreviaServidor = LocalDateTime.now().minusMinutes(30);
                EscaneoEntity escaneoPrevio = new EscaneoEntity();
                escaneoPrevio.setId(UUID.randomUUID());
                escaneoPrevio.setParticipante(participante);
                escaneoPrevio.setBeneficio(beneficio);
                escaneoPrevio.setFechaEscaneo(fechaPreviaServidor);
                escaneoPrevio.setEstado(true);

                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findByParticipanteIdIn(any())).thenReturn(List.of(escaneoPrevio));

                long scanTimeMasReciente = System.currentTimeMillis() - (5 * 60 * 1000L);
                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                participanteId.toString(),
                                scanTimeMasReciente,
                                beneficioId,
                                staff.getId().toString(),
                                "device_pixel_8");

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_pixel_8");

                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);

                assertNotNull(response);
                assertEquals(0, response.confirmados());
                assertEquals(1, response.rechazados(), "El escaneo posterior debe ser rechazado por doble entrega");
                assertFalse(response.resultados().get(0).validado());
                assertTrue(response.resultados().get(0).mensaje().contains("ya fue escaneado previamente"));
        }

        @Test
        @DisplayName("Debe rechazar escaneo si participante no existe en el padron")
        void testParticipanteNoEncontrado() {
                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(Collections.emptyList());

                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                UUID.randomUUID().toString(),
                                System.currentTimeMillis(),
                                beneficioId,
                                null,
                                null);

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_test");

                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);

                assertNotNull(response);
                assertEquals(0, response.confirmados());
                assertEquals(1, response.rechazados());
                assertFalse(response.resultados().get(0).validado());
                assertTrue(response.resultados().get(0).mensaje().contains("no encontrado"));
        }

        @Test
        @DisplayName("SCANNER-01: Debe rechazar escaneo si beneficioId es null (sin fallback a primer beneficio)")
        void testRechazarEscaneoSinBeneficioId() {
                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                participanteId.toString(),
                                System.currentTimeMillis(),
                                null, // beneficioId nulo
                                staff.getId().toString(),
                                "device_test");

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_test");
                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);

                assertNotNull(response);
                assertEquals(0, response.confirmados());
                assertEquals(1, response.rechazados());
                assertFalse(response.resultados().get(0).validado());
                assertTrue(response.resultados().get(0).mensaje().contains("El ID del beneficio es obligatorio"));
                verify(escaneoRepository, never()).saveAll(any());
        }

        @Test
        @DisplayName("SCANNER-01: No permitir que un sync offline sobrescriba el staff de un escaneo ya registrado")
        void testNoSobrescribirStaffEnConflicto() {
                StaffEntity staffOriginal = new StaffEntity();
                staffOriginal.setId(UUID.randomUUID());
                staffOriginal.setNombreCompleto("Staff Original");

                LocalDateTime fechaPreviaServidor = LocalDateTime.now().minusMinutes(5);
                EscaneoEntity escaneoPrevio = new EscaneoEntity();
                escaneoPrevio.setId(UUID.randomUUID());
                escaneoPrevio.setParticipante(participante);
                escaneoPrevio.setBeneficio(beneficio);
                escaneoPrevio.setFechaEscaneo(fechaPreviaServidor);
                escaneoPrevio.setStaff(staffOriginal); // Ya tiene staff registrado
                escaneoPrevio.setEstado(true);

                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findByParticipanteIdIn(any())).thenReturn(List.of(escaneoPrevio));

                // Escaneo offline con timestamp más antiguo enviado por otro staff
                long scanTimeOfflineMasAntiguo = System.currentTimeMillis() - (15 * 60 * 1000L);
                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                participanteId.toString(),
                                scanTimeOfflineMasAntiguo,
                                beneficioId,
                                staff.getId().toString(),
                                "device_pixel_8");

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_pixel_8");
                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);

                assertNotNull(response);
                assertEquals(1, response.confirmados());
                // El staff no debió sobrescribirse
                assertEquals(staffOriginal, escaneoPrevio.getStaff(), "El staff no debe ser alterado por un sync offline posterior");
        }

        @Test
        @DisplayName("SCANNER-01: Acotar timestamp en el futuro respecto al reloj del servidor")
        void testAcotarTimestampEnElFuturo() {
                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findByParticipanteIdIn(any())).thenReturn(Collections.emptyList());

                // Timestamp 1 día en el futuro
                long futureTimestamp = System.currentTimeMillis() + (24 * 60 * 60 * 1000L);
                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                participanteId.toString(),
                                futureTimestamp,
                                beneficioId,
                                staff.getId().toString(),
                                "device_pixel_8");

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(List.of(item), "device_pixel_8");
                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);

                assertNotNull(response);
                assertEquals(1, response.confirmados());
                verify(escaneoRepository).saveAll(argThat(list -> {
                        for (EscaneoEntity entity : list) {
                                if (!entity.getFechaEscaneo().isBefore(LocalDateTime.now().plusSeconds(10))) {
                                        return false;
                                }
                        }
                        return true;
                }));
        }

        @Test
        @DisplayName("PERF-02: Debe procesar un lote de 50 escaneos invocando repositories por lote y no 50 veces en bucle")
        void testProcesarLote50Escaneos_InvocacionPorLote() {
                List<EscaneoSyncItemDTO> items = new ArrayList<>();
                List<ParticipantsEntity> participantsList = new ArrayList<>();

                for (int i = 0; i < 50; i++) {
                        UUID pId = UUID.randomUUID();
                        ParticipantsEntity p = new ParticipantsEntity();
                        p.setId(pId);
                        p.setRespuestasDinamicas(Map.of("nroDocumento", "DNI" + i));
                        participantsList.add(p);

                        items.add(new EscaneoSyncItemDTO(
                                        pId.toString(),
                                        System.currentTimeMillis() - 1000,
                                        beneficioId,
                                        staff.getId().toString(),
                                        "device_test"));
                }

                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(participantsList);
                when(escaneoRepository.findByParticipanteIdIn(any())).thenReturn(Collections.emptyList());

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(items, "device_test");
                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);

                assertNotNull(response);
                assertEquals(50, response.confirmados());
                assertEquals(0, response.rechazados());

                // Verificar que se invocan exactamente 1 vez por lote y NO 50 veces en bucle
                verify(beneficioRepository, times(1)).findAllById(any());
                verify(participantRepository, times(1)).findAllById(any());
                verify(escaneoRepository, times(1)).findByParticipanteIdIn(any());
                verify(escaneoRepository, times(1)).saveAll(argThat(list -> {
                        int count = 0;
                        for (Object o : list) count++;
                        return count == 50;
                }));

                verify(beneficioRepository, never()).findById(any());
                verify(participantRepository, never()).findById(any());
                verify(escaneoRepository, never()).findByParticipanteIdAndBeneficioId(any(), any());
                verify(escaneoRepository, never()).save(any());
        }
}
