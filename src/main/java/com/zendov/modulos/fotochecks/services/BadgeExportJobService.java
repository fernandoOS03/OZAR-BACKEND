package com.zendov.modulos.fotochecks.services;

import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportJobStatusDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.entities.BadgeExportJobEntity;
import com.zendov.modulos.fotochecks.enums.BadgeExportJobStatus;
import com.zendov.modulos.fotochecks.repositories.BadgeExportJobRepository;
import com.zendov.shared.services.AlmacenamientoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
public class BadgeExportJobService {

    private final BadgeExportJobRepository jobRepository;
    private final BadgeConfigService configService;
    private final BadgeParticipantQueryService participantQueryService;
    private final BadgePdfRendererService pdfRendererService;
    private final AlmacenamientoService almacenamientoService;
    private final BadgeExportSseService sseService;
    private final BadgeExportHashCalculator hashCalculator;
    private final EventConfigurationRepository eventConfigurationRepository;
    private final TransactionTemplate transactionTemplate;

    @Autowired
    public BadgeExportJobService(
            BadgeExportJobRepository jobRepository,
            BadgeConfigService configService,
            BadgeParticipantQueryService participantQueryService,
            BadgePdfRendererService pdfRendererService,
            AlmacenamientoService almacenamientoService,
            BadgeExportSseService sseService,
            BadgeExportHashCalculator hashCalculator,
            EventConfigurationRepository eventConfigurationRepository,
            @Autowired(required = false) PlatformTransactionManager transactionManager
    ) {
        this.jobRepository = jobRepository;
        this.configService = configService;
        this.participantQueryService = participantQueryService;
        this.pdfRendererService = pdfRendererService;
        this.almacenamientoService = almacenamientoService;
        this.sseService = sseService;
        this.hashCalculator = hashCalculator;
        this.eventConfigurationRepository = eventConfigurationRepository;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    public record CachedBadgeExport(String hash, String destinationKey, String presignedUrl) {}

    @Transactional(readOnly = true)
    public Optional<CachedBadgeExport> findCachedExport(
            UUID eventId,
            BadgeExportRequestDTO request,
            BadgeConfigDTO config,
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants
    ) {
        try {
            String hash = buildContentHash(eventId, request, config, participants);
            String destinationKey = "exports/badges/" + eventId + "/" + hash + ".pdf";

            if (almacenamientoService.existeObjeto(destinationKey)) {
                String presignedUrl = almacenamientoService.generarPresignedDownloadUrl(
                        destinationKey, "fotochecks.pdf", Duration.ofMinutes(15));
                log.info("Caché R2 por hash hit para eventId={}: hash={}", eventId, hash);
                return Optional.of(new CachedBadgeExport(hash, destinationKey, presignedUrl));
            }
        } catch (Exception e) {
            log.warn("No se pudo verificar caché por hash en R2 para eventId={}: {}", eventId, e.getMessage());
        }
        return Optional.empty();
    }

    @Transactional
    public BadgeExportJobStatusDTO createJob(UUID eventId, BadgeExportRequestDTO request, int totalParticipants) {
        String tenantId = TenantContext.getCurrentTenant();
        UUID jobId = UUID.randomUUID();
        BadgeExportJobEntity job = new BadgeExportJobEntity(jobId, eventId, tenantId, totalParticipants);
        jobRepository.save(job);
        return toDto(job);
    }

    @Transactional
    public BadgeExportJobStatusDTO createCompletedJob(UUID eventId, int totalParticipants, String downloadUrl) {
        String tenantId = TenantContext.getCurrentTenant();
        UUID jobId = UUID.randomUUID();
        BadgeExportJobEntity job = new BadgeExportJobEntity(jobId, eventId, tenantId, totalParticipants);
        job.setStatus(BadgeExportJobStatus.DONE);
        job.setProcessedParticipants(totalParticipants);
        job.setDownloadUrl(downloadUrl);
        job.setCompletedAt(Instant.now());
        jobRepository.save(job);
        return toDto(job);
    }

    @Transactional(readOnly = true)
    public BadgeExportJobStatusDTO getJobStatus(UUID eventId, UUID jobId) {
        String tenantId = TenantContext.getCurrentTenant();
        BadgeExportJobEntity job = jobRepository.findByIdAndEventIdAndTenantId(jobId, eventId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Trabajo de exportación no encontrado: " + jobId));
        return toDto(job);
    }

    @Async("badgeExportExecutor")
    public void processExportAsync(UUID jobId, UUID eventId, String tenantId, BadgeExportRequestDTO request) {
        TenantContext.setCurrentTenant(tenantId);
        try {
            log.info("Iniciando procesamiento asíncrono de fotochecks para jobId={}", jobId);
            updateJobStatus(jobId, BadgeExportJobStatus.PROCESSING, null, null);

            BadgeConfigDTO config = configService.getValidated(eventId);
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants =
                    participantQueryService.findEligible(request, config);

            final int totalParticipants = participants.size();
            final int dbStep = totalParticipants <= 20
                    ? Math.max(1, totalParticipants / 4)
                    : Math.max(25, totalParticipants / 10);
            final int sseStep = Math.max(1, totalParticipants / 50);
            sseService.emitProgress(jobId, 0, totalParticipants);

            byte[] pdfBytes = pdfRendererService.render(
                    eventId,
                    config,
                    request.effectivePageConfig(),
                    participants,
                    (processed) -> {
                        if (processed == totalParticipants || processed % dbStep == 0) {
                            updateProgress(jobId, processed);
                        }
                        if (processed == totalParticipants || processed % sseStep == 0) {
                            sseService.emitProgress(jobId, processed, totalParticipants);
                        }
                    }
            );

            String hash = buildContentHash(eventId, request, config, participants);
            String destinationKey = "exports/badges/" + eventId + "/" + hash + ".pdf";

            almacenamientoService.subirPdfEfimero(pdfBytes, destinationKey);
            String presignedUrl = almacenamientoService.generarPresignedDownloadUrl(
                    destinationKey, "fotochecks.pdf", Duration.ofMinutes(15));

            updateJobStatus(jobId, BadgeExportJobStatus.DONE, presignedUrl, null);
            sseService.emitComplete(jobId, presignedUrl);
            log.info("Procesamiento asíncrono completado con éxito para jobId={}", jobId);
        } catch (Exception e) {
            String ref = UUID.randomUUID().toString().substring(0, 8);
            log.error("[ref={}] Fallo al procesar exportación asíncrona de fotochecks para jobId={}: {}",
                    ref, jobId, e.getMessage(), e);
            String safeError = "Error interno al generar la exportación de fotochecks (ref " + ref + ")";
            updateJobStatus(jobId, BadgeExportJobStatus.FAILED, null, safeError);
            sseService.emitError(jobId, safeError);
        } finally {
            TenantContext.clear();
        }
    }

    public void updateProgress(UUID jobId, int processed) {
        executeInTransaction(() -> jobRepository.updateProcessedParticipants(jobId, processed));
    }

    public void updateJobStatus(UUID jobId, BadgeExportJobStatus status, String downloadUrl, String errorMessage) {
        executeInTransaction(() -> {
            jobRepository.findById(jobId).ifPresent(job -> {
                job.setStatus(status);
                if (downloadUrl != null) {
                    job.setDownloadUrl(downloadUrl);
                }
                if (errorMessage != null) {
                    job.setErrorMessage(errorMessage);
                }
                if (status == BadgeExportJobStatus.DONE) {
                    job.setProcessedParticipants(job.getTotalParticipants());
                    job.setCompletedAt(Instant.now());
                } else if (status == BadgeExportJobStatus.FAILED) {
                    job.setCompletedAt(Instant.now());
                }
                jobRepository.save(job);
            });
        });
    }

    public SseEmitter subscribeSse(UUID jobId) {
        return sseService.subscribe(jobId);
    }

    public void unsubscribeSse(UUID jobId, SseEmitter emitter) {
        sseService.removeEmitter(jobId, emitter);
    }

    private String buildContentHash(
            UUID eventId,
            BadgeExportRequestDTO request,
            BadgeConfigDTO config,
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants
    ) {
        Instant configUpdatedAt = eventConfigurationRepository.findByEventoId(eventId)
                .map(EventConfiguration::getUpdatedAt)
                .map(java.time.OffsetDateTime::toInstant)
                .orElse(Instant.EPOCH);
        String effectiveLogoUrl = configService.resolveEffectiveLogoUrl(eventId, config);
        String eventName = configService.resolveEventName(eventId);
        return hashCalculator.calculateContentHash(
                eventId, configUpdatedAt, config, effectiveLogoUrl, eventName, request, participants);
    }

    private void executeInTransaction(Runnable action) {
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> action.run());
        } else {
            action.run();
        }
    }

    private BadgeExportJobStatusDTO toDto(BadgeExportJobEntity entity) {
        return new BadgeExportJobStatusDTO(
                entity.getId(),
                entity.getEventId(),
                entity.getStatus(),
                entity.getTotalParticipants(),
                entity.getProcessedParticipants(),
                entity.getDownloadUrl(),
                entity.getErrorMessage(),
                entity.getCreatedAt(),
                entity.getCompletedAt()
        );
    }
}
