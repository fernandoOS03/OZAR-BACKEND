package com.zendov.modulos.fotochecks.controllers;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportJobStatusDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.services.BadgeConfigService;
import com.zendov.modulos.fotochecks.services.BadgeExportJobService;
import com.zendov.modulos.fotochecks.services.BadgeParticipantQueryService;
import com.zendov.modulos.fotochecks.services.BadgePdfRendererService;
import com.zendov.shared.enums.ModuloEnum;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.List;
import java.util.UUID;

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
}
