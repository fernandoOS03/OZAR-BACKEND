package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.fotochecks.dtos.FotocheckElementDTO;
import com.zendov.modulos.fotochecks.dtos.FotocheckExportRequestDTO;
import com.zendov.modulos.fotochecks.dtos.FotocheckLayoutDTO;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FotocheckServiceSemaphoreTest {

        private static final String TENANT = "evt_fotocheck_test";

        @Mock
        private ParticipantRepository participantRepository;

        @Mock
        private EventoRepository eventoRepository;

        private final ObjectMapper objectMapper = new ObjectMapper();

        @BeforeEach
        void setUp() {
                TenantContext.setCurrentTenant(TENANT);
        }

        @AfterEach
        void tearDown() {
                TenantContext.clear();
        }

        @Test
        @DisplayName("Protección OOM: Ejecución exitosa adquiere y libera el permiso del Semaphore")
        void testSemaphoreNormalExecution() {
                FotocheckService service = new FotocheckService(participantRepository, eventoRepository, 2, 30);

                UUID eventId = UUID.randomUUID();
                EventoEntity evento = new EventoEntity();
                evento.setId(eventId);
                evento.setTenantId(TENANT);
                evento.setRequiereFotochecks(true);

                when(eventoRepository.findById(eventId)).thenReturn(Optional.of(evento));
                when(participantRepository.findByEstadoGeneralOrderByCreatedAtAsc(any()))
                                .thenReturn(Collections.emptyList());

                FotocheckLayoutDTO layout = new FotocheckLayoutDTO(8, 2, 4, "A4");
                FotocheckElementDTO element = new FotocheckElementDTO("text", "nombre", "Texto", 0.0, 0.0, 50.0, 10.0,
                                Map.of());
                FotocheckExportRequestDTO request = new FotocheckExportRequestDTO(
                                layout, List.of(element), List.of(), Map.of());

                byte[] pdf = service.generarPdf(eventId, request);
                assertNotNull(pdf);
                assertTrue(pdf.length > 0);
        }

        @Test
        @DisplayName("Protección OOM: Cuando el semáforo está saturado y se agota el timeout, lanza IllegalStateException")
        void testSemaphoreTimeoutThrowsIllegalStateException() throws Exception {
                FotocheckService service = new FotocheckService(participantRepository, eventoRepository, 1, 1);

                UUID eventId = UUID.randomUUID();
                EventoEntity evento = new EventoEntity();
                evento.setId(eventId);
                evento.setTenantId(TENANT);
                evento.setRequiereFotochecks(true);

                when(eventoRepository.findById(eventId)).thenReturn(Optional.of(evento));

                FotocheckLayoutDTO layout = new FotocheckLayoutDTO(8, 2, 4, "A4");
                FotocheckElementDTO element = new FotocheckElementDTO("text", "nombre", "Texto", 0.0, 0.0, 50.0, 10.0,
                                Map.of());
                FotocheckExportRequestDTO request = new FotocheckExportRequestDTO(
                                layout, List.of(element), List.of(), Map.of());

                // Agotamos el único permiso disponible
                Field semField = FotocheckService.class.getDeclaredField("pdfSemaphore");
                semField.setAccessible(true);
                Semaphore sem = (Semaphore) semField.get(service);
                sem.acquire();

                try {
                        IllegalStateException ex = assertThrows(IllegalStateException.class,
                                        () -> service.generarPdf(eventId, request));
                        assertTrue(ex.getMessage().contains("Servidor ocupado"),
                                        "Debe indicar que el servidor está ocupado");
                } finally {
                        sem.release();
                }
        }

        @Test
        @DisplayName("Debe procesar fotochecks con elementos de imagen y configuración visual dinámica de R2")
        void testGenerarPdfConConfiguracionVisualDinamicaYElementosImagen() {
                FotocheckService service = new FotocheckService(participantRepository, eventoRepository, 2, 30);

                UUID eventId = UUID.randomUUID();
                EventoEntity evento = new EventoEntity();
                evento.setId(eventId);
                evento.setTenantId(TENANT);
                evento.setRequiereFotochecks(true);

                ObjectNode formConfig = objectMapper.createObjectNode();
                formConfig.put("logoUrl", "https://pub-r2.example.com/logos/evento.png");
                formConfig.put("fondoUrl", "https://pub-r2.example.com/fondos/evento-bg.png");
                evento.setFormConfig(formConfig);

                when(eventoRepository.findById(eventId)).thenReturn(Optional.of(evento));

                ParticipantsEntity p = new ParticipantsEntity();
                p.setId(UUID.randomUUID());
                p.setEstadoGeneral(EstadoGeneralEnum.COMPLETADO);
                p.setRespuestasDinamicas(Map.of(
                                "nombres", "Juan",
                                "apellidos", "Perez",
                                "fotoUrl", "https://pub-r2.example.com/participantes/foto.jpg"));

                when(participantRepository.findByEstadoGeneralOrderByCreatedAtAsc(EstadoGeneralEnum.COMPLETADO))
                                .thenReturn(List.of(p));

                FotocheckLayoutDTO layout = new FotocheckLayoutDTO(8, 2, 4, "A4");
                FotocheckElementDTO elTexto = new FotocheckElementDTO("text", "nombres", null, 0.0, 0.0, 50.0, 10.0,
                                Map.of());
                FotocheckElementDTO elLogo = new FotocheckElementDTO("image", "logoUrl", null, 0.0, 10.0, 20.0, 20.0,
                                Map.of());
                FotocheckElementDTO elFoto = new FotocheckElementDTO("foto", "fotoUrl", null, 25.0, 10.0, 20.0, 20.0,
                                Map.of());
                FotocheckElementDTO elQr = new FotocheckElementDTO("qr", null, null, 0.0, 30.0, 20.0, 20.0, Map.of());

                FotocheckExportRequestDTO request = new FotocheckExportRequestDTO(
                                layout, List.of(elTexto, elLogo, elFoto, elQr), List.of(), Map.of());

                byte[] pdf = service.generarPdf(eventId, request);
                assertNotNull(pdf);
                assertTrue(pdf.length > 0);
        }
}
