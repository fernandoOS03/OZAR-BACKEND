package com.zendov.modulos.fotochecks.controllers;

import com.zendov.core.exceptions.BadRequestException;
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
import com.zendov.shared.services.AlmacenamientoService;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/eventos/{eventId}/badges")
@RequiresModule(ModuloEnum.FOTOCHECKS)
public class BadgeExportController {

    private static final int ASYNC_THRESHOLD = 50;

    private final BadgeConfigService configService;
    private final BadgeParticipantQueryService participantQueryService;
    private final BadgePdfRendererService pdfRendererService;
    private final BadgeExportJobService exportJobService;
    private final TenantOwnershipGuard tenantOwnershipGuard;
    private final AlmacenamientoService almacenamientoService;

    @Autowired
    public BadgeExportController(
            BadgeConfigService configService,
            BadgeParticipantQueryService participantQueryService,
            BadgePdfRendererService pdfRendererService,
            BadgeExportJobService exportJobService,
            TenantOwnershipGuard tenantOwnershipGuard,
            @Autowired(required = false) AlmacenamientoService almacenamientoService
    ) {
        this.configService = configService;
        this.participantQueryService = participantQueryService;
        this.pdfRendererService = pdfRendererService;
        this.exportJobService = exportJobService;
        this.tenantOwnershipGuard = tenantOwnershipGuard;
        this.almacenamientoService = almacenamientoService;
    }

    public BadgeExportController(
            BadgeConfigService configService,
            BadgeParticipantQueryService participantQueryService,
            BadgePdfRendererService pdfRendererService,
            BadgeExportJobService exportJobService,
            TenantOwnershipGuard tenantOwnershipGuard
    ) {
        this(configService, participantQueryService, pdfRendererService, exportJobService, tenantOwnershipGuard, null);
    }

    @PostMapping(value = "/export", produces = { MediaType.APPLICATION_PDF_VALUE, MediaType.APPLICATION_JSON_VALUE })
    public ResponseEntity<?> export(
            @PathVariable UUID eventId,
            @Valid @RequestBody BadgeExportRequestDTO request,
            @RequestParam(name = "async", required = false) Boolean forceAsync
    ) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventId);

        BadgeConfigDTO config = configService.getValidated(eventId);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants =
                participantQueryService.findEligible(request, config);

        if (participants.isEmpty()) {
            throw new BadRequestException(
                    "No se encontraron participantes registrados para exportar fotochecks.");
        }

        boolean isAsync = Boolean.TRUE.equals(forceAsync)
                || participants.size() > ASYNC_THRESHOLD;

        // Idempotencia / Caché por Hash determinista en Cloudflare R2
        Optional<BadgeExportJobService.CachedBadgeExport> cached =
                exportJobService.findCachedExport(eventId, request, config, participants);
        if (cached.isPresent()) {
            log.info("Exportación de fotochecks idéntica encontrada en caché R2 para eventoId={}. Ahorrando 100% renderizado.", eventId);
            if (isAsync) {
                BadgeExportJobStatusDTO cachedJob = exportJobService.createCompletedJob(
                        eventId, participants.size(), cached.get().presignedUrl());
                return ResponseEntity.status(HttpStatus.ACCEPTED).body(cachedJob);
            }
            if (almacenamientoService != null) {
                byte[] cachedPdf = almacenamientoService.descargarObjeto(cached.get().destinationKey());
                if (cachedPdf != null && cachedPdf.length > 0) {
                    return ResponseEntity.ok()
                            .contentType(MediaType.APPLICATION_PDF)
                            .header(HttpHeaders.CONTENT_DISPOSITION,
                                    ContentDisposition.attachment().filename("fotochecks.pdf").build().toString())
                            .body(cachedPdf);
                }
            }
        }

        if (isAsync) {
            String tenantId = TenantContext.getCurrentTenant();
            BadgeExportJobStatusDTO job = exportJobService.createJob(eventId, request, participants.size());
            exportJobService.processExportAsync(job.jobId(), eventId, tenantId, request);
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(job);
        }

        byte[] pdf = pdfRendererService.render(
                eventId,
                config,
                request.effectivePageConfig(),
                participants
        );
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("fotochecks.pdf").build().toString())
                .body(pdf);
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
     * Cierra la ventana de carrera re-consultando el estado del job inmediatamente tras registrar la suscripción.
     */
    @GetMapping(value = "/export/jobs/{jobId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamJobStatus(
            @PathVariable UUID eventId,
            @PathVariable UUID jobId
    ) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventId);
        BadgeExportJobStatusDTO status = exportJobService.getJobStatus(eventId, jobId);

        if (status.status() == BadgeExportJobStatus.DONE) {
            return buildImmediateCompletedEmitter(jobId, status);
        }
        if (status.status() == BadgeExportJobStatus.FAILED) {
            return buildImmediateFailedEmitter(jobId, status);
        }

        // Job en progreso: suscribir emitter primero y luego re-verificar estado para cerrar ventana de carrera
        SseEmitter emitter = exportJobService.subscribeSse(jobId);
        BadgeExportJobStatusDTO latest = exportJobService.getJobStatus(eventId, jobId);

        if (latest.status() == BadgeExportJobStatus.DONE) {
            exportJobService.unsubscribeSse(jobId, emitter);
            sendCompleteAndClose(emitter, jobId, latest);
            return emitter;
        }
        if (latest.status() == BadgeExportJobStatus.FAILED) {
            exportJobService.unsubscribeSse(jobId, emitter);
            sendErrorAndClose(emitter, jobId, latest);
            return emitter;
        }

        try {
            int total = latest.totalParticipants();
            int processed = latest.processedParticipants();
            int progressPct = total > 0 ? (int) Math.min(100, Math.max(0, Math.round((processed * 100.0) / total))) : 0;
            emitter.send(SseEmitter.event()
                    .name("PROGRESS")
                    .data(Map.of(
                            "status", "PROCESSING",
                            "progressPercentage", progressPct,
                            "processedCount", processed,
                            "totalCount", total
                    )));
        } catch (IOException | IllegalStateException e) {
            log.debug("Error enviando estado inicial SSE para jobId={}: {}", jobId, e.getMessage());
        }

        return emitter;
    }

    private SseEmitter buildImmediateCompletedEmitter(UUID jobId, BadgeExportJobStatusDTO status) {
        SseEmitter finishedEmitter = new SseEmitter(300_000L);
        sendCompleteAndClose(finishedEmitter, jobId, status);
        return finishedEmitter;
    }

    private SseEmitter buildImmediateFailedEmitter(UUID jobId, BadgeExportJobStatusDTO status) {
        SseEmitter failedEmitter = new SseEmitter(300_000L);
        sendErrorAndClose(failedEmitter, jobId, status);
        return failedEmitter;
    }

    private void sendCompleteAndClose(SseEmitter emitter, UUID jobId, BadgeExportJobStatusDTO status) {
        try {
            emitter.send(SseEmitter.event()
                    .name("COMPLETE")
                    .data(Map.of(
                            "status", "DONE",
                            "downloadUrl", status.downloadUrl() != null ? status.downloadUrl() : ""
                    )));
            emitter.complete();
        } catch (IOException | IllegalStateException e) {
            log.debug("Error emitiendo evento COMPLETE para jobId={}: {}", jobId, e.getMessage());
        }
    }

    private void sendErrorAndClose(SseEmitter emitter, UUID jobId, BadgeExportJobStatusDTO status) {
        try {
            emitter.send(SseEmitter.event()
                    .name("ERROR")
                    .data(Map.of(
                            "status", "FAILED",
                            "errorMessage", status.errorMessage() != null ? status.errorMessage() : "Exportación fallida"
                    )));
            emitter.complete();
        } catch (IOException | IllegalStateException e) {
            log.debug("Error emitiendo evento ERROR para jobId={}: {}", jobId, e.getMessage());
        }
    }
}
