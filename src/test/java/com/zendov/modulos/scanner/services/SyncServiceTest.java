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

import com.zendov.core.exceptions.ResourceNotFoundException;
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

                CustomUserDetails cud = new CustomUserDetails(staff.getId(), "12345678",
                                CustomUserDetails.TOKEN_TYPE_STAFF);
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
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(Collections.emptyList());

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
                assertEquals(beneficioId, response.resultados().get(0).beneficioId());
                assertEquals(EscaneoSyncEstado.CONFIRMADO, response.resultados().get(0).estado());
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
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(Collections.emptyList());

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
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(List.of(escaneoPrevio));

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
                                if (e == escaneoPrevio)
                                        return true;
                        }
                        return false;
                }));
        }

        @Test
        @DisplayName("Resolucion de conflicto: Mayor timestamp pierde y es rechazado")
        void testResolucionDeConflicto_MayorTimestampPierde() {
                StaffEntity staffOriginal = new StaffEntity();
                staffOriginal.setId(UUID.randomUUID());
                staffOriginal.setNombreCompleto("Ana Original");

                LocalDateTime fechaPreviaServidor = LocalDateTime.now().minusMinutes(30);
                EscaneoEntity escaneoPrevio = new EscaneoEntity();
                escaneoPrevio.setId(UUID.randomUUID());
                escaneoPrevio.setParticipante(participante);
                escaneoPrevio.setBeneficio(beneficio);
                escaneoPrevio.setStaff(staffOriginal);
                escaneoPrevio.setFechaEscaneo(fechaPreviaServidor);
                escaneoPrevio.setEstado(true);

                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(List.of(escaneoPrevio));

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
                EscaneoSyncResultadoDTO res = response.resultados().get(0);
                assertFalse(res.validado());
                assertEquals(beneficioId, res.beneficioId());
                assertEquals(EscaneoSyncEstado.YA_ENTREGADO, res.estado());
                assertEquals("Ana Original", res.staffOriginalNombre());
                assertNotNull(res.timestampValidado());
                assertTrue(res.mensaje().contains("ya fue escaneado previamente"));
        }

        @Test
        @DisplayName("Debe distinguir resultados por beneficioId cuando el mismo participante tiene multiples beneficios en un lote")
        void testMismoParticipanteMultiplesBeneficiosEnLote() {
                UUID beneficioId2 = UUID.randomUUID();
                BeneficioEntity beneficio2 = new BeneficioEntity();
                beneficio2.setId(beneficioId2);
                beneficio2.setNombre("Almuerzo");
                beneficio2.setEstado(true);

                EscaneoEntity escaneoPrevioBen1 = new EscaneoEntity();
                escaneoPrevioBen1.setId(UUID.randomUUID());
                escaneoPrevioBen1.setParticipante(participante);
                escaneoPrevioBen1.setBeneficio(beneficio);
                escaneoPrevioBen1.setStaff(staff);
                escaneoPrevioBen1.setFechaEscaneo(LocalDateTime.now().minusMinutes(20));
                escaneoPrevioBen1.setEstado(true);

                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio, beneficio2));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(List.of(escaneoPrevioBen1));

                long now = System.currentTimeMillis() - 1000L;
                EscaneoSyncItemDTO item1 = new EscaneoSyncItemDTO(participanteId.toString(), now, beneficioId,
                                staff.getId().toString(), "dev1");
                EscaneoSyncItemDTO item2 = new EscaneoSyncItemDTO(participanteId.toString(), now, beneficioId2,
                                staff.getId().toString(), "dev1");

                SyncUploadResponseDTO response = syncService
                                .procesarLoteEscaneos(new SyncUploadRequestDTO(List.of(item1, item2), "dev1"));

                assertEquals(1, response.confirmados());
                assertEquals(1, response.rechazados());
                assertEquals(2, response.resultados().size());

                EscaneoSyncResultadoDTO res1 = response.resultados().get(0);
                EscaneoSyncResultadoDTO res2 = response.resultados().get(1);
                assertEquals(beneficioId, res1.beneficioId());
                assertEquals(EscaneoSyncEstado.YA_ENTREGADO, res1.estado());
                assertEquals(beneficioId2, res2.beneficioId());
                assertEquals(EscaneoSyncEstado.CONFIRMADO, res2.estado());
        }

        @Test
        @DisplayName("Reintento idempotente con mismo timestamp y mismo staff debe responder CONFIRMADO")
        void testReintentoIdempotenteMismoTimestampYMismoStaff() {
                LocalDateTime fechaPrevia = LocalDateTime.now().minusMinutes(5).withNano(0);
                long prevMs = fechaPrevia.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();

                EscaneoEntity escaneoPrevio = new EscaneoEntity();
                escaneoPrevio.setId(UUID.randomUUID());
                escaneoPrevio.setParticipante(participante);
                escaneoPrevio.setBeneficio(beneficio);
                escaneoPrevio.setStaff(staff);
                escaneoPrevio.setFechaEscaneo(fechaPrevia);
                escaneoPrevio.setEstado(true);

                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(List.of(escaneoPrevio));

                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                participanteId.toString(),
                                prevMs,
                                beneficioId,
                                staff.getId().toString(),
                                "dev1");

                SyncUploadResponseDTO response = syncService
                                .procesarLoteEscaneos(new SyncUploadRequestDTO(List.of(item), "dev1"));

                assertEquals(1, response.confirmados());
                assertEquals(0, response.rechazados());
                assertTrue(response.resultados().get(0).validado());
                assertEquals(EscaneoSyncEstado.CONFIRMADO, response.resultados().get(0).estado());
                verify(escaneoRepository, never()).saveAll(any());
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
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(List.of(escaneoPrevio));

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
                assertEquals(staffOriginal, escaneoPrevio.getStaff(),
                                "El staff no debe ser alterado por un sync offline posterior");
        }

        @Test
        @DisplayName("SCANNER-01: Acotar timestamp en el futuro respecto al reloj del servidor")
        void testAcotarTimestampEnElFuturo() {
                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(Collections.emptyList());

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
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(Collections.emptyList());

                SyncUploadRequestDTO request = new SyncUploadRequestDTO(items, "device_test");
                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);

                assertNotNull(response);
                assertEquals(50, response.confirmados());
                assertEquals(0, response.rechazados());

                // Verificar que se invocan exactamente 1 vez por lote y NO 50 veces en bucle
                verify(beneficioRepository, times(1)).findAllById(any());
                verify(participantRepository, times(1)).findAllById(any());
                verify(escaneoRepository, times(1)).findAllByParticipanteIdIn(any());
                verify(escaneoRepository, times(1)).saveAll(argThat(list -> {
                        int count = 0;
                        for (Object o : list)
                                count++;
                        return count == 50;
                }));

                verify(beneficioRepository, never()).findById(any());
                verify(participantRepository, never()).findById(any());
                verify(escaneoRepository, never()).findByParticipanteIdAndBeneficioId(any(), any());
                verify(escaneoRepository, never()).save(any());
        }

        @Test
        void testReactivaEscaneoDeshabilitadoSinInsertarDuplicado() {
                long nowMs = System.currentTimeMillis();
                EscaneoEntity escaneoDeshabilitado = new EscaneoEntity();
                escaneoDeshabilitado.setId(UUID.randomUUID());
                escaneoDeshabilitado.setParticipante(participante);
                escaneoDeshabilitado.setBeneficio(beneficio);
                escaneoDeshabilitado.setEstado(false);
                escaneoDeshabilitado.setFechaEscaneo(LocalDateTime.now().minusMinutes(5));

                EscaneoSyncItemDTO item = new EscaneoSyncItemDTO(
                                participanteId.toString(), nowMs, beneficioId, staff.getId().toString(), "dev-1");

                when(beneficioRepository.findAllById(any())).thenReturn(List.of(beneficio));
                when(participantRepository.findAllById(any())).thenReturn(List.of(participante));
                when(escaneoRepository.findAllByParticipanteIdIn(any())).thenReturn(List.of(escaneoDeshabilitado));

                SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(
                                new SyncUploadRequestDTO(List.of(item), "dev-1"));

                assertEquals(1, response.confirmados());
                assertEquals(0, response.rechazados());
                assertTrue(Boolean.TRUE.equals(escaneoDeshabilitado.getEstado()));
                verify(escaneoRepository).adquirirLocksEscaneo(participanteId + ":" + beneficioId);
                verify(escaneoRepository).saveAll(argThat(list -> {
                        var it = list.iterator();
                        return it.hasNext() && it.next() == escaneoDeshabilitado && !it.hasNext();
                }));
        }

        private SyncParticipanteProjection mockProjection(UUID id, String nombre, String doc, boolean eliminado) {
                return new SyncParticipanteProjection() {
                        @Override public UUID getParticipanteId() { return id; }
                        @Override public String getNombreCompleto() { return nombre; }
                        @Override public String getDocumento() { return doc; }
                        @Override public String getCorreo() { return doc + "@zendov.com"; }
                        @Override public Boolean getTieneEscaneo() { return false; }
                        @Override public LocalDateTime getFechaEscaneo() { return null; }
                        @Override public Boolean getEliminado() { return eliminado; }
                };
        }

        @Test
        @DisplayName("Fase B: Download completo incluye beneficios[], beneficiosEstado[] por participante y paginación hasMore")
        void testDownloadCompletoConBeneficiosEstadoYPaginacion() {
                UUID part2 = UUID.randomUUID();
                UUID part3 = UUID.randomUUID();
                when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
                when(beneficioRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(beneficio));
                // size=2 => limitPlusOne=3 => devolvemos 3 filas para verificar hasMore=true
                when(escaneoRepository.findSyncParticipantesPaginado(3, 0)).thenReturn(List.of(
                                mockProjection(participanteId, "Carlos Mendoza", "12345678", false),
                                mockProjection(part2, "Ana Torres", "87654321", false),
                                mockProjection(part3, "Extra Page2", "99999999", false)));

                EscaneoEntity esc = new EscaneoEntity();
                esc.setId(UUID.randomUUID());
                esc.setParticipante(participante);
                esc.setBeneficio(beneficio);
                esc.setStaff(staff);
                esc.setDeviceId("uuid-dev-1");
                esc.setFechaEscaneo(LocalDateTime.now().minusMinutes(10));
                esc.setEstado(true);
                when(escaneoRepository.findAllByParticipanteIdIn(List.of(participanteId, part2)))
                                .thenReturn(List.of(esc));

                SyncDownloadResponseDTO resp = syncService.descargarEstadoConsolidado(eventoId, null, 0, 2);

                assertFalse(resp.delta());
                assertTrue(resp.hasMore());
                assertEquals(0, resp.page());
                assertEquals(2, resp.size());
                assertEquals(2, resp.participantes().size());
                assertEquals(1, resp.beneficios().size());
                assertEquals(1, resp.totalEscaneados());

                ParticipanteSyncDTO p1 = resp.participantes().get(0);
                assertTrue(p1.beneficioEntregado());
                assertFalse(p1.eliminado());
                assertEquals(1, p1.beneficiosEstado().size());
                assertEquals(beneficioId, p1.beneficiosEstado().get(0).beneficioId());
                assertEquals("Luis Staff", p1.beneficiosEstado().get(0).staffNombre());
                assertEquals("uuid-dev-1", p1.beneficiosEstado().get(0).deviceId());
        }

        @Test
        @DisplayName("Fase B: Download delta aplica since con solapamiento de 30s y propaga tombstones eliminado=true")
        void testDownloadDeltaConSinceYTombstones() {
                long sinceMs = System.currentTimeMillis() - 60_000L;
                when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
                when(beneficioRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(beneficio));
                when(escaneoRepository.findSyncParticipantesDeltaPaginado(any(LocalDateTime.class), eq(501), eq(0)))
                                .thenReturn(List.of(mockProjection(participanteId, "Carlos Eliminado", "12345678", true)));
                when(escaneoRepository.findAllByParticipanteIdIn(List.of(participanteId)))
                                .thenReturn(Collections.emptyList());

                SyncDownloadResponseDTO resp = syncService.descargarEstadoConsolidado(eventoId, sinceMs, 0, 500);

                assertTrue(resp.delta());
                assertFalse(resp.hasMore());
                assertEquals(1, resp.participantes().size());
                assertTrue(resp.participantes().get(0).eliminado());
                assertEquals(0, resp.totalEscaneados());

                verify(escaneoRepository, times(1))
                                .findSyncParticipantesDeltaPaginado(any(LocalDateTime.class), eq(501), eq(0));
                verify(escaneoRepository, never()).findSyncParticipantesPaginado(anyInt(), anyInt());
        }

        @Test
        @DisplayName("A-08: descargarEstadoConsolidado lanza ResourceNotFoundException cuando el evento no existe")
        void testDownloadEventoNoEncontradoLanzaResourceNotFound() {
                UUID missingEventoId = UUID.randomUUID();
                when(eventoRepository.findById(missingEventoId)).thenReturn(Optional.empty());

                assertThrows(ResourceNotFoundException.class,
                                () -> syncService.descargarEstadoConsolidado(missingEventoId));
        }
}
