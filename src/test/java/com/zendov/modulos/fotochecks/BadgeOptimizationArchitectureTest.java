package com.zendov.modulos.fotochecks;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.fotochecks.controllers.BadgeExportController;
import com.zendov.modulos.fotochecks.dtos.*;
import com.zendov.modulos.fotochecks.enums.BadgeExportJobStatus;
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantRepository;
import com.zendov.modulos.fotochecks.services.*;
import com.zendov.shared.services.AlmacenamientoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BadgeOptimizationArchitectureTest {

    @Mock
    private BadgeConfigService configService;
    @Mock
    private BadgeParticipantQueryService participantQueryService;
    @Mock
    private BadgePdfRendererService pdfRendererService;
    @Mock
    private BadgeExportJobService exportJobService;
    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;
    @Mock
    private AlmacenamientoService almacenamientoService;
    @Mock
    private EventConfigurationRepository eventConfigurationRepository;
    @Mock
    private BadgeParticipantRepository participantRepository;

    private BadgeExportController controller;
    private BadgeExportHashCalculator hashCalculator;

    private UUID eventId;
    private UUID jobId;

    @BeforeEach
    void setUp() {
        controller = new BadgeExportController(
                configService,
                participantQueryService,
                pdfRendererService,
                exportJobService,
                tenantOwnershipGuard
        );
        hashCalculator = new BadgeExportHashCalculator();
        eventId = UUID.randomUUID();
        jobId = UUID.randomUUID();
    }

    @Test
    @DisplayName("Cálculo de hash determinista produce mismo hash para mismos inputs y distinto para cambios")
    void testDeterminismoHash() {
        Instant now = Instant.now();
        Instant maxPart = now.minusSeconds(60);

        BadgeExportRequestDTO req1 = new BadgeExportRequestDTO(null, null, true, null);
        BadgeExportRequestDTO req2 = new BadgeExportRequestDTO(null, null, true, null);
        BadgeExportRequestDTO req3 = new BadgeExportRequestDTO(null, UUID.randomUUID(), false, null);

        String hash1 = hashCalculator.calculateHash(eventId, now, req1, maxPart);
        String hash2 = hashCalculator.calculateHash(eventId, now, req2, maxPart);
        String hash3 = hashCalculator.calculateHash(eventId, now, req3, maxPart);

        assertNotNull(hash1);
        assertEquals(hash1, hash2, "Mismos parámetros deben generar exactamente el mismo hash SHA-256");
        assertNotEquals(hash1, hash3, "Diferentes parámetros deben generar distinto hash SHA-256");
    }

    @Test
    @DisplayName("Endpoint SSE emite COMPLETE de inmediato si el job ya estaba DONE")
    void testSseStreamJobAlreadyDone() {
        BadgeExportJobStatusDTO status = new BadgeExportJobStatusDTO(
                jobId, eventId, BadgeExportJobStatus.DONE, 100, 100,
                "https://r2.zendov.com/exports/badges/done.pdf", null, Instant.now(), Instant.now()
        );
        when(exportJobService.getJobStatus(eventId, jobId)).thenReturn(status);

        SseEmitter emitter = controller.streamJobStatus(eventId, jobId);
        assertNotNull(emitter);
        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventId);
    }

    @Test
    @DisplayName("Endpoint SSE suscribe al pool si el job está en PROCESSING")
    void testSseStreamJobProcessing() {
        BadgeExportJobStatusDTO status = new BadgeExportJobStatusDTO(
                jobId, eventId, BadgeExportJobStatus.PROCESSING, 100, 45,
                null, null, Instant.now(), null
        );
        when(exportJobService.getJobStatus(eventId, jobId)).thenReturn(status);
        when(exportJobService.subscribeSse(jobId)).thenReturn(new SseEmitter(300_000L));

        SseEmitter emitter = controller.streamJobStatus(eventId, jobId);
        assertNotNull(emitter);
        verify(exportJobService).subscribeSse(jobId);
    }

    @Test
    @DisplayName("UserAgent con caché en memoria no descarga dos veces la misma URL")
    void testBadgeImageCacheUserAgent() {
        SafeAssetUrlValidator validator = new SafeAssetUrlValidator("https://pub-r2.zendov.com");
        BadgeImageCacheUserAgent agent = new BadgeImageCacheUserAgent(validator);

        String sampleUrl = "https://pub-r2.zendov.com/logos/sample.png";
        byte[] sampleBytes = new byte[]{ 0x1, 0x2, 0x3 };
        agent.precacheImage(sampleUrl, sampleBytes);

        byte[] retrieved = agent.getBinaryResource(sampleUrl, null);
        assertArrayEquals(sampleBytes, retrieved, "Debe obtener los bytes de la caché en memoria");
    }

    @Test
    @DisplayName("BadgeParticipantRepository exige estado_general = 'COMPLETADO' en todas sus consultas nativas")
    void testBadgeParticipantRepositoryExigeEstadoCompletado() {
        List<String> methodNames = List.of(
                "findAllEligible",
                "findEligibleByGroup",
                "findEligibleByIds",
                "findMaxUpdatedAt",
                "findMaxUpdatedAtByGroup",
                "findMaxUpdatedAtByIds"
        );

        int checkedCount = 0;
        for (java.lang.reflect.Method method : BadgeParticipantRepository.class.getDeclaredMethods()) {
            if (methodNames.contains(method.getName())) {
                org.springframework.data.jpa.repository.Query query =
                        method.getAnnotation(org.springframework.data.jpa.repository.Query.class);
                assertNotNull(query, "El método " + method.getName() + " debe tener @Query");
                assertTrue(
                        query.value().contains("p.estado_general = 'COMPLETADO'"),
                        "La consulta de " + method.getName() + " debe filtrar estrictamente por p.estado_general = 'COMPLETADO'"
                );
                checkedCount++;
            }
        }
        assertEquals(methodNames.size(), checkedCount, "Deben verificarse los 6 métodos de consulta");
    }
}
