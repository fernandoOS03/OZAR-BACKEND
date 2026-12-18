package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportJobStatusDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportResult;
import com.zendov.modulos.fotochecks.entities.BadgeExportJobEntity;
import com.zendov.modulos.fotochecks.enums.BadgeExportJobStatus;
import com.zendov.modulos.fotochecks.repositories.BadgeExportJobRepository;
import com.zendov.shared.services.AlmacenamientoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BadgeExportJobServiceTest {

    @Mock
    private BadgeExportJobRepository jobRepository;
    @Mock
    private BadgeConfigService configService;
    @Mock
    private BadgeParticipantQueryService participantQueryService;
    @Mock
    private BadgePdfRendererService pdfRendererService;
    @Mock
    private AlmacenamientoService almacenamientoService;
    @Mock
    private BadgeExportSseService sseService;
    @Mock
    private EventConfigurationRepository eventConfigurationRepository;

    private final BadgeExportHashCalculator hashCalculator = new BadgeExportHashCalculator();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private BadgeExportJobService service;

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant("tenant_ozar");
        service = new BadgeExportJobService(
                jobRepository,
                configService,
                participantQueryService,
                pdfRendererService,
                almacenamientoService,
                sseService,
                hashCalculator,
                eventConfigurationRepository,
                null
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("findCachedExport retorna Optional presente en hit R2, vacío en miss y maneja excepciones")
    void testFindCachedExportHitMissAndException() {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants = List.of(
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        UUID.randomUUID(), "VIP", "Sonesta", "101", objectMapper.createObjectNode().put("nombres", "Ana"))
        );

        EventConfiguration eventConfig = EventConfiguration.builder()
                .updatedAt(OffsetDateTime.of(2026, 5, 1, 10, 0, 0, 0, ZoneOffset.UTC))
                .build();
        when(eventConfigurationRepository.findByEventoId(eventId)).thenReturn(Optional.of(eventConfig));
        when(configService.resolveEffectiveLogoUrl(eventId, config)).thenReturn("https://cdn.ozar.com/logo.png");
        when(configService.resolveEventName(eventId)).thenReturn("Congreso 2026");
        when(almacenamientoService.existeObjeto(anyString())).thenReturn(true);
        when(almacenamientoService.generarPresignedDownloadUrl(anyString(), eq("fotochecks.pdf"), any(Duration.class)))
                .thenReturn("https://r2.ozar.com/signed.pdf");

        Optional<BadgeExportJobService.CachedBadgeExport> hit =
                service.findCachedExport(eventId, req, config, participants);

        assertThat(hit).isPresent();
        assertThat(hit.get().destinationKey()).startsWith("exports/badges/" + eventId + "/").endsWith(".pdf");
        assertThat(hit.get().presignedUrl()).isEqualTo("https://r2.ozar.com/signed.pdf");

        when(almacenamientoService.existeObjeto(anyString())).thenReturn(false);
        assertThat(service.findCachedExport(eventId, req, config, participants)).isEmpty();

        when(almacenamientoService.existeObjeto(anyString())).thenThrow(new RuntimeException("R2 down"));
        assertThat(service.findCachedExport(eventId, req, config, participants)).isEmpty();
    }

    @Test
    @DisplayName("calculateContentHash cambia ante modificaciones de groupName, hotelName, roomNumber, logoUrl o eventName")
    void testCalculateContentHashDetectsContentChanges() {
        UUID eventId = UUID.randomUUID();
        UUID participantId = UUID.randomUUID();
        Instant configUpdatedAt = Instant.parse("2026-05-01T10:00:00Z");
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);

        BadgeParticipantQueryService.BadgeParticipantSnapshot baseP =
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        participantId, "VIP", "Sonesta", "101", objectMapper.createObjectNode().put("nombres", "Ana"));

        String baseHash = hashCalculator.calculateContentHash(
                eventId, configUpdatedAt, config, "https://cdn/logo1.png", "Evento A", req, List.of(baseP));

        BadgeParticipantQueryService.BadgeParticipantSnapshot diffGroup =
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        participantId, "Staff", "Sonesta", "101", baseP.dynamicAnswers());
        BadgeParticipantQueryService.BadgeParticipantSnapshot diffHotel =
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        participantId, "VIP", "Hilton", "101", baseP.dynamicAnswers());
        BadgeParticipantQueryService.BadgeParticipantSnapshot diffRoom =
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        participantId, "VIP", "Sonesta", "202", baseP.dynamicAnswers());

        assertThat(hashCalculator.calculateContentHash(
                eventId, configUpdatedAt, config, "https://cdn/logo1.png", "Evento A", req, List.of(diffGroup)))
                .isNotEqualTo(baseHash);
        assertThat(hashCalculator.calculateContentHash(
                eventId, configUpdatedAt, config, "https://cdn/logo1.png", "Evento A", req, List.of(diffHotel)))
                .isNotEqualTo(baseHash);
        assertThat(hashCalculator.calculateContentHash(
                eventId, configUpdatedAt, config, "https://cdn/logo1.png", "Evento A", req, List.of(diffRoom)))
                .isNotEqualTo(baseHash);
        assertThat(hashCalculator.calculateContentHash(
                eventId, configUpdatedAt, config, "https://cdn/logo2.png", "Evento A", req, List.of(baseP)))
                .isNotEqualTo(baseHash);
        assertThat(hashCalculator.calculateContentHash(
                eventId, configUpdatedAt, config, "https://cdn/logo1.png", "Evento B", req, List.of(baseP)))
                .isNotEqualTo(baseHash);
    }

    @Test
    @DisplayName("createJob, createCompletedJob y getJobStatus gestionan ciclo de vida y ResourceNotFoundException")
    void testCreateAndGetJobStatus() {
        UUID eventId = UUID.randomUUID();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);

        BadgeExportJobStatusDTO pending = service.createJob(eventId, req, 12);
        assertThat(pending.status()).isEqualTo(BadgeExportJobStatus.PENDING);
        assertThat(pending.totalParticipants()).isEqualTo(12);

        BadgeExportJobStatusDTO completed = service.createCompletedJob(eventId, 12, "https://r2/file.pdf");
        assertThat(completed.status()).isEqualTo(BadgeExportJobStatus.DONE);
        assertThat(completed.processedParticipants()).isEqualTo(12);
        assertThat(completed.downloadUrl()).isEqualTo("https://r2/file.pdf");

        BadgeExportJobEntity entity = new BadgeExportJobEntity(completed.jobId(), eventId, "tenant_ozar", 12);
        entity.setStatus(BadgeExportJobStatus.DONE);
        when(jobRepository.findByIdAndEventIdAndTenantId(completed.jobId(), eventId, "tenant_ozar"))
                .thenReturn(Optional.of(entity));
        assertThat(service.getJobStatus(eventId, completed.jobId()).jobId()).isEqualTo(completed.jobId());

        UUID missingId = UUID.randomUUID();
        when(jobRepository.findByIdAndEventIdAndTenantId(missingId, eventId, "tenant_ozar"))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getJobStatus(eventId, missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("processExportAsync aplica throttling en DB, sube PDF a R2, emite COMPLETE y limpia TenantContext")
    void testProcessExportAsyncSuccessThrottlesProgressAndCleansTenantContext() {
        UUID jobId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);
        BadgeExportJobEntity entity = new BadgeExportJobEntity(jobId, eventId, "tenant_async", 25);

        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            participants.add(new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                    UUID.randomUUID(), "VIP", "Hotel", String.valueOf(i), objectMapper.createObjectNode()));
        }

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(entity));
        when(configService.getValidated(eventId)).thenReturn(config);
        when(participantQueryService.findEligible(req, config)).thenReturn(participants);
        when(eventConfigurationRepository.findByEventoId(eventId)).thenReturn(Optional.empty());
        when(configService.resolveEffectiveLogoUrl(eventId, config)).thenReturn(null);
        when(configService.resolveEventName(eventId)).thenReturn("Congreso");
        when(almacenamientoService.generarPresignedDownloadUrl(anyString(), eq("fotochecks.pdf"), any(Duration.class)))
                .thenReturn("https://r2.ozar.com/export-final.pdf");

        byte[] fakePdf = "%PDF-1.4\n".getBytes();
        when(pdfRendererService.render(eq(eventId), eq(config), eq(req.effectivePageConfig()), eq(participants), any()))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked")
                    Consumer<Integer> consumer = invocation.getArgument(4, Consumer.class);
                    for (int i = 1; i <= 25; i++) {
                        consumer.accept(i);
                    }
                    return fakePdf;
                });

        service.processExportAsync(jobId, eventId, "tenant_async", req);

        // dbStep = max(25, 25/10) = 25 -> only processed == 25 should trigger DB update
        ArgumentCaptor<Integer> dbProcessedCaptor = ArgumentCaptor.forClass(Integer.class);
        verify(jobRepository, times(1)).updateProcessedParticipants(eq(jobId), dbProcessedCaptor.capture());
        assertThat(dbProcessedCaptor.getValue()).isEqualTo(25);

        verify(sseService, atLeastOnce()).emitProgress(eq(jobId), anyInt(), eq(25));
        verify(almacenamientoService).subirPdfEfimero(eq(fakePdf), anyString());
        verify(sseService).emitComplete(jobId, "https://r2.ozar.com/export-final.pdf");
        assertThat(entity.getStatus()).isEqualTo(BadgeExportJobStatus.DONE);
        assertThat(TenantContext.getCurrentTenant()).isNull();
    }

    @Test
    @DisplayName("processExportAsync marca job FAILED, emite ERROR y limpia TenantContext cuando falla el render")
    void testProcessExportAsyncFailureCleansTenantContext() {
        UUID jobId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);
        BadgeExportJobEntity entity = new BadgeExportJobEntity(jobId, eventId, "tenant_err", 1);

        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants = List.of(
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        UUID.randomUUID(), "VIP", null, null, objectMapper.createObjectNode())
        );

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(entity));
        when(configService.getValidated(eventId)).thenReturn(config);
        when(participantQueryService.findEligible(req, config)).thenReturn(participants);
        when(pdfRendererService.render(eq(eventId), eq(config), eq(req.effectivePageConfig()), eq(participants), any()))
                .thenThrow(new RuntimeException("Error simulado de render"));

        service.processExportAsync(jobId, eventId, "tenant_err", req);

        assertThat(entity.getStatus()).isEqualTo(BadgeExportJobStatus.FAILED);
        assertThat(entity.getErrorMessage()).startsWith("Error interno al generar la exportación de fotochecks (ref ");
        assertThat(entity.getErrorMessage()).doesNotContain("Error simulado de render");
        verify(sseService).emitError(eq(jobId), org.mockito.ArgumentMatchers.startsWith("Error interno al generar la exportación de fotochecks (ref "));
        assertThat(TenantContext.getCurrentTenant()).isNull();
    }

    @Test
    @DisplayName("A-02: findCachedExport no tiene @Transactional y cierra la transacción read-only de metadatos antes de llamar a R2")
    void testFindCachedExportReleasesReadOnlyTxBeforeR2() throws NoSuchMethodException {
        Method findCachedMethod = BadgeExportJobService.class.getMethod(
                "findCachedExport", UUID.class, BadgeExportRequestDTO.class, BadgeConfigDTO.class, List.class);
        assertThat(findCachedMethod.isAnnotationPresent(Transactional.class)).isFalse();

        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        TransactionStatus txStatus = mock(TransactionStatus.class);
        when(txManager.getTransaction(any())).thenReturn(txStatus);

        BadgeExportJobService txService = new BadgeExportJobService(
                jobRepository,
                configService,
                participantQueryService,
                pdfRendererService,
                almacenamientoService,
                sseService,
                hashCalculator,
                eventConfigurationRepository,
                txManager
        );

        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants = List.of(
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        UUID.randomUUID(), "VIP", "Sonesta", "101", objectMapper.createObjectNode().put("nombres", "Ana"))
        );

        when(eventConfigurationRepository.findByEventoId(eventId)).thenReturn(Optional.empty());
        when(configService.resolveEffectiveLogoUrl(eventId, config)).thenReturn(null);
        when(configService.resolveEventName(eventId)).thenReturn("Evento A-02");
        when(almacenamientoService.existeObjeto(anyString())).thenReturn(true);
        when(almacenamientoService.generarPresignedDownloadUrl(anyString(), eq("fotochecks.pdf"), any(Duration.class)))
                .thenReturn("https://r2.ozar.com/signed.pdf");

        Optional<BadgeExportJobService.CachedBadgeExport> res =
                txService.findCachedExport(eventId, req, config, participants);
        assertThat(res).isPresent();

        InOrder order = inOrder(txManager, eventConfigurationRepository, almacenamientoService);
        order.verify(txManager).getTransaction(argThat(TransactionDefinition::isReadOnly));
        order.verify(eventConfigurationRepository).findByEventoId(eventId);
        order.verify(txManager).commit(txStatus);
        order.verify(almacenamientoService).existeObjeto(anyString());
        order.verify(almacenamientoService).generarPresignedDownloadUrl(anyString(), eq("fotochecks.pdf"), any(Duration.class));
    }

    @Test
    @DisplayName("A-07: exportBadges orquesta lista vacía, cache hit sync/async y cache miss sync/async")
    @SuppressWarnings("unchecked")
    void testExportBadgesOrchestration() {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);

        when(configService.getValidated(eventId)).thenReturn(config);
        when(participantQueryService.findEligible(req, config)).thenReturn(List.of());

        assertThatThrownBy(() -> service.exportBadges(eventId, req, false))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("No se encontraron participantes");

        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> oneParticipant = List.of(
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        UUID.randomUUID(), "VIP", "Sonesta", "101", objectMapper.createObjectNode().put("nombres", "Ana"))
        );
        when(participantQueryService.findEligible(req, config)).thenReturn(oneParticipant);
        when(eventConfigurationRepository.findByEventoId(eventId)).thenReturn(Optional.empty());
        when(configService.resolveEffectiveLogoUrl(eventId, config)).thenReturn(null);
        when(configService.resolveEventName(eventId)).thenReturn("Evento A-07");

        // Cache hit async
        when(almacenamientoService.existeObjeto(anyString())).thenReturn(true);
        when(almacenamientoService.generarPresignedDownloadUrl(anyString(), eq("fotochecks.pdf"), any(Duration.class)))
                .thenReturn("https://r2/cached.pdf");
        BadgeExportResult asyncHit = service.exportBadges(eventId, req, true);
        assertThat(asyncHit).isInstanceOf(BadgeExportResult.AsyncJob.class);
        BadgeExportJobStatusDTO asyncHitJob = ((BadgeExportResult.AsyncJob) asyncHit).job();
        assertThat(asyncHitJob.status()).isEqualTo(BadgeExportJobStatus.DONE);
        assertThat(asyncHitJob.downloadUrl()).isEqualTo("https://r2/cached.pdf");
        verifyNoInteractions(pdfRendererService);

        // Cache hit sync
        byte[] cachedBytes = "%PDF-CACHED".getBytes();
        when(almacenamientoService.descargarObjeto(anyString())).thenReturn(cachedBytes);
        BadgeExportResult syncHit = service.exportBadges(eventId, req, false);
        assertThat(syncHit).isInstanceOf(BadgeExportResult.SyncPdf.class);
        assertThat(((BadgeExportResult.SyncPdf) syncHit).pdf()).isEqualTo(cachedBytes);
        verifyNoInteractions(pdfRendererService);

        // Cache miss sync
        when(almacenamientoService.existeObjeto(anyString())).thenReturn(false);
        byte[] freshBytes = "%PDF-FRESH".getBytes();
        when(pdfRendererService.render(eventId, config, req.effectivePageConfig(), oneParticipant)).thenReturn(freshBytes);
        BadgeExportResult syncMiss = service.exportBadges(eventId, req, false);
        assertThat(syncMiss).isInstanceOf(BadgeExportResult.SyncPdf.class);
        assertThat(((BadgeExportResult.SyncPdf) syncMiss).pdf()).isEqualTo(freshBytes);

        // Cache miss async via ObjectProvider proxy
        ObjectProvider<BadgeExportJobService> selfProvider = mock(ObjectProvider.class);
        BadgeExportJobService asyncProxy = mock(BadgeExportJobService.class);
        when(selfProvider.getIfAvailable(any(Supplier.class))).thenReturn(asyncProxy);

        BadgeExportJobService orchestratedService = new BadgeExportJobService(
                jobRepository, configService, participantQueryService, pdfRendererService,
                almacenamientoService, sseService, hashCalculator, eventConfigurationRepository,
                null, selfProvider);

        BadgeExportResult asyncMiss = orchestratedService.exportBadges(eventId, req, true);
        assertThat(asyncMiss).isInstanceOf(BadgeExportResult.AsyncJob.class);
        BadgeExportJobStatusDTO pendingJob = ((BadgeExportResult.AsyncJob) asyncMiss).job();
        assertThat(pendingJob.status()).isEqualTo(BadgeExportJobStatus.PENDING);
        verify(asyncProxy).processExportAsync(pendingJob.jobId(), eventId, "tenant_ozar", req);
    }
}
