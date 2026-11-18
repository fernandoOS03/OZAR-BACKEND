package com.zendov.modulos.fotochecks.controllers;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportJobStatusDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.enums.BadgeExportJobStatus;
import com.zendov.modulos.fotochecks.services.BadgeConfigService;
import com.zendov.modulos.fotochecks.services.BadgeExportJobService;
import com.zendov.modulos.fotochecks.services.BadgeParticipantQueryService;
import com.zendov.modulos.fotochecks.services.BadgePdfRendererService;
import com.zendov.shared.enums.ModuloEnum;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/eventos/{eventId}/badges")
@RequiresModule(ModuloEnum.FOTOCHECKS)
@RequiredArgsConstructor
public class BadgeExportController {

    private static final int ASYNC_THRESHOLD = 50;

    private final BadgeConfigService configService;
    private final BadgeParticipantQueryService participantQueryService;
    private final BadgePdfRendererService pdfRendererService;
    private final BadgeExportJobService exportJobService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @PostMapping(value = "/export", produces = { MediaType.APPLICATION_PDF_VALUE, MediaType.APPLICATION_JSON_VALUE })
    public ResponseEntity<?> export(
            @PathVariable UUID eventId,
            @Valid @RequestBody BadgeExportRequestDTO request,
            @RequestParam(name = "async", required = false) Boolean forceAsync
    ) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventId);

        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants =
                participantQueryService.findEligible(request);

        if (participants.isEmpty()) {
            throw new com.zendov.core.exceptions.BadRequestException(
                    "No se encontraron participantes registrados para exportar fotochecks.");
        }

        // Idempotencia / Caché por Hash determinista en Cloudflare R2
        Optional<BadgeExportJobService.CachedBadgeExport> cached = exportJobService.findCachedExport(eventId, request);
        if (cached.isPresent()) {
            log.info("Exportación de fotochecks idéntica encontrada en caché R2 para eventoId={}. Ahorrando 100% renderizado.", eventId);
            BadgeExportJobStatusDTO cachedJob = exportJobService.createCompletedJob(
                    eventId, participants.size(), cached.get().presignedUrl());
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(cachedJob);
        }

        boolean isAsync = Boolean.TRUE.equals(forceAsync)
                || participants.size() > ASYNC_THRESHOLD;

        if (isAsync) {
            String tenantId = TenantContext.getCurrentTenant();
            BadgeExportJobStatusDTO job = exportJobService.createJob(eventId, request, participants.size());
            exportJobService.processExportAsync(job.jobId(), eventId, tenantId, request);
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(job);
        }

        BadgeConfigDTO config = configService.getValidated(eventId);
        byte[] pdf = pdfRendererService.render(
                eventId,
                config,
                request.effectivePageConfig(),
                participants
        );
        StreamingResponseBody body = output -> {
            output.write(pdf);
            output.flush();
        };
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("fotochecks.pdf").build().toString())
                .body(body);
    }

    @GetMapping("/export/jobs/{jobId}")
    public ResponseEntity<BadgeExportJobStatusDTO> getJobStatus(
            @PathVariable UUID eventId,
            @PathVariable UUID jobId
    ) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventId);
        BadgeExportJobStatusDTO status = exportJobService.getJobStatus(eventId, jobId);
        return ResponseEntity.ok(status);
    }

    /**
     * Endpoint Server-Sent Events (SSE) para suscripción en tiempo real al avance del job de exportación.
     * Retorna un SseEmitter con timeout de 5 minutos y valida el ownership del tenant.
     */
    @GetMapping(value = "/export/jobs/{jobId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamJobStatus(
            @PathVariable UUID eventId,
            @PathVariable UUID jobId
    ) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventId);
        BadgeExportJobStatusDTO status = exportJobService.getJobStatus(eventId, jobId);

        // Si el job ya terminó con éxito
        if (status.status() == BadgeExportJobStatus.DONE) {
            SseEmitter finishedEmitter = new SseEmitter(300_000L);
            try {
                finishedEmitter.send(SseEmitter.event()
                        .name("COMPLETE")
                        .data(Map.of(
                                "status", "DONE",
                                "downloadUrl", status.downloadUrl() != null ? status.downloadUrl() : ""
                        )));
                finishedEmitter.complete();
            } catch (IOException e) {
                log.debug("Error emitiendo evento COMPLETE para jobId={}: {}", jobId, e.getMessage());
            }
            return finishedEmitter;
        }

        // Si el job ya falló previamente
        if (status.status() == BadgeExportJobStatus.FAILED) {
            SseEmitter failedEmitter = new SseEmitter(300_000L);
            try {
                failedEmitter.send(SseEmitter.event()
                        .name("ERROR")
                        .data(Map.of(
                                "status", "FAILED",
                                "errorMessage", status.errorMessage() != null ? status.errorMessage() : "Exportación fallida"
                        )));
                failedEmitter.complete();
            } catch (IOException e) {
                log.debug("Error emitiendo evento ERROR para jobId={}: {}", jobId, e.getMessage());
            }
            return failedEmitter;
        }

        // Job en progreso (PENDING o PROCESSING): suscribir emitter al pool del servicio
        SseEmitter emitter = exportJobService.subscribeSse(jobId);
        try {
            int total = status.totalParticipants();
            int processed = status.processedParticipants();
            int progressPct = total > 0 ? (int) Math.min(100, Math.max(0, Math.round((processed * 100.0) / total))) : 0;
            emitter.send(SseEmitter.event()
                    .name("PROGRESS")
                    .data(Map.of(
                            "status", "PROCESSING",
                            "progressPercentage", progressPct,
                            "processedCount", processed,
                            "totalCount", total
                    )));
        } catch (IOException e) {
            log.debug("Error enviando estado inicial SSE para jobId={}: {}", jobId, e.getMessage());
        }

        return emitter;
    }
}
