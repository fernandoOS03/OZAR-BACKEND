package com.zendov.modulos.fotochecks.services;

import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportJobStatusDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.entities.BadgeExportJobEntity;
import com.zendov.modulos.fotochecks.enums.BadgeExportJobStatus;
import com.zendov.modulos.fotochecks.repositories.BadgeExportJobRepository;
import com.zendov.shared.services.AlmacenamientoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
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

    @Transactional
    public BadgeExportJobStatusDTO createJob(UUID eventId, BadgeExportRequestDTO request, int totalParticipants) {
        String tenantId = TenantContext.getCurrentTenant();
        UUID jobId = UUID.randomUUID();
        BadgeExportJobEntity job = new BadgeExportJobEntity(jobId, eventId, tenantId, totalParticipants);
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
        try {
            log.info("Iniciando procesamiento asíncrono de fotochecks para jobId={}", jobId);
            updateJobStatus(jobId, BadgeExportJobStatus.PROCESSING, null, null);

            BadgeConfigDTO config = configService.getValidated(eventId);
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants =
                    participantQueryService.findEligible(request);

            byte[] pdfBytes = pdfRendererService.render(
                    eventId,
                    config,
                    request.effectivePageConfig(),
                    participants,
                    (processed) -> updateProgress(jobId, processed)
            );

            String destinationKey = "exports/" + tenantId + "/badges/" + jobId + ".pdf";
            String downloadUrl = almacenamientoService.subirPdfGenerado(pdfBytes, destinationKey);

            updateJobStatus(jobId, BadgeExportJobStatus.DONE, downloadUrl, null);
            log.info("Procesamiento asíncrono completado con éxito para jobId={}", jobId);
        } catch (Exception e) {
            log.error("Fallo al procesar exportación asíncrona de fotochecks para jobId={}: {}", jobId, e.getMessage(), e);
            updateJobStatus(jobId, BadgeExportJobStatus.FAILED, null, e.getMessage());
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
