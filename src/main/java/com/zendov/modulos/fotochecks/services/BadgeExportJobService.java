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
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantRepository;
import com.zendov.shared.services.AlmacenamientoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class BadgeExportJobService {

    private final BadgeExportJobRepository jobRepository;
    private final BadgeConfigService configService;
    private final BadgeParticipantQueryService participantQueryService;
    private final BadgePdfRendererService pdfRendererService;
    private final AlmacenamientoService almacenamientoService;
    private final BadgeExportSseService sseService;
    private final BadgeExportHashCalculator hashCalculator;
    private final BadgeParticipantRepository participantRepository;
    private final EventConfigurationRepository eventConfigurationRepository;

    public record CachedBadgeExport(String hash, String destinationKey, String presignedUrl) {}

    @Transactional(readOnly = true)
    public Optional<CachedBadgeExport> findCachedExport(UUID eventId, BadgeExportRequestDTO request) {
        try {
            Instant configUpdatedAt = eventConfigurationRepository.findByEventoId(eventId)
                    .map(EventConfiguration::getUpdatedAt)
                    .map(java.time.OffsetDateTime::toInstant)
                    .orElse(Instant.EPOCH);

            Instant maxParticipantUpdatedAt;
            if (Boolean.TRUE.equals(request.all())) {
                maxParticipantUpdatedAt = participantRepository.findMaxUpdatedAt();
            } else if (request.groupId() != null) {
                maxParticipantUpdatedAt = participantRepository.findMaxUpdatedAtByGroup(request.groupId());
            } else if (request.participantIds() != null && !request.participantIds().isEmpty()) {
                maxParticipantUpdatedAt = participantRepository.findMaxUpdatedAtByIds(request.participantIds());
            } else {
                maxParticipantUpdatedAt = null;
            }

            String hash = hashCalculator.calculateHash(eventId, configUpdatedAt, request, maxParticipantUpdatedAt);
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

    @Async
    public void processExportAsync(UUID jobId, UUID eventId, String tenantId, BadgeExportRequestDTO request) {
        TenantContext.setCurrentTenant(tenantId);
        int total = 0;
        try {
            log.info("Iniciando procesamiento asíncrono de fotochecks para jobId={}", jobId);
            updateJobStatus(jobId, BadgeExportJobStatus.PROCESSING, null, null);

            BadgeConfigDTO config = configService.getValidated(eventId);
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants =
                    participantQueryService.findEligible(request);

            total = participants.size();
            final int totalParticipants = total;
            sseService.emitProgress(jobId, 0, totalParticipants);

            byte[] pdfBytes = pdfRendererService.render(
                    eventId,
                    config,
                    request.effectivePageConfig(),
                    participants,
                    (processed) -> {
                        updateProgress(jobId, processed);
                        sseService.emitProgress(jobId, processed, totalParticipants);
                    }
            );

            // Calcular hash determinista para almacenamiento efímero en Cloudflare R2
            Instant configUpdatedAt = eventConfigurationRepository.findByEventoId(eventId)
                    .map(EventConfiguration::getUpdatedAt)
                    .map(java.time.OffsetDateTime::toInstant)
                    .orElse(Instant.EPOCH);

            Instant maxParticipantUpdatedAt;
            if (Boolean.TRUE.equals(request.all())) {
                maxParticipantUpdatedAt = participantRepository.findMaxUpdatedAt();
            } else if (request.groupId() != null) {
                maxParticipantUpdatedAt = participantRepository.findMaxUpdatedAtByGroup(request.groupId());
            } else if (request.participantIds() != null && !request.participantIds().isEmpty()) {
                maxParticipantUpdatedAt = participantRepository.findMaxUpdatedAtByIds(request.participantIds());
            } else {
                maxParticipantUpdatedAt = null;
            }

            String hash = hashCalculator.calculateHash(eventId, configUpdatedAt, request, maxParticipantUpdatedAt);
            String destinationKey = "exports/badges/" + eventId + "/" + hash + ".pdf";

            almacenamientoService.subirPdfEfimero(pdfBytes, destinationKey);
            String presignedUrl = almacenamientoService.generarPresignedDownloadUrl(
                    destinationKey, "fotochecks.pdf", Duration.ofMinutes(15));

            updateJobStatus(jobId, BadgeExportJobStatus.DONE, presignedUrl, null);
            sseService.emitComplete(jobId, presignedUrl);
            log.info("Procesamiento asíncrono completado con éxito para jobId={}", jobId);
        } catch (Exception e) {
            log.error("Fallo al procesar exportación asíncrona de fotochecks para jobId={}: {}", jobId, e.getMessage(), e);
            updateJobStatus(jobId, BadgeExportJobStatus.FAILED, null, e.getMessage());
            sseService.emitError(jobId, e.getMessage());
        } finally {
            TenantContext.clear();
        }
    }

    @Transactional
    public void updateProgress(UUID jobId, int processed) {
        jobRepository.findById(jobId).ifPresent(job -> {
            job.setProcessedParticipants(processed);
            jobRepository.save(job);
        });
    }

    @Transactional
    public void updateJobStatus(UUID jobId, BadgeExportJobStatus status, String downloadUrl, String errorMessage) {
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
    }

    public SseEmitter subscribeSse(UUID jobId) {
        return sseService.subscribe(jobId);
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
