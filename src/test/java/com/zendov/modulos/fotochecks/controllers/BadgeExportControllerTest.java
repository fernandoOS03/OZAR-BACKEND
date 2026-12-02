package com.zendov.modulos.fotochecks.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportJobStatusDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.dtos.PageConfigDTO;
import com.zendov.modulos.fotochecks.dtos.PageFormat;
import com.zendov.modulos.fotochecks.dtos.PageOrientation;
import com.zendov.modulos.fotochecks.enums.BadgeExportJobStatus;
import com.zendov.modulos.fotochecks.services.BadgeConfigService;
import com.zendov.modulos.fotochecks.services.BadgeExportJobService;
import com.zendov.modulos.fotochecks.services.BadgeParticipantQueryService;
import com.zendov.modulos.fotochecks.services.BadgePdfRendererService;
import com.zendov.shared.services.AlmacenamientoService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class BadgeExportControllerTest {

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

    private BadgeExportController controller;
    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant("tenant_badges");
        controller = new BadgeExportController(
                configService,
                participantQueryService,
                pdfRendererService,
                exportJobService,
                tenantOwnershipGuard,
                almacenamientoService
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("Validación Jakarta de BadgeExportRequestDTO exige exactamente un selector y máximo 5000 IDs")
    void testExportRequestDtoValidation() {
        BadgeExportRequestDTO zeroSelectors = new BadgeExportRequestDTO(null, null, null, null, null, null);
        Set<ConstraintViolation<BadgeExportRequestDTO>> zeroViolations = validator.validate(zeroSelectors);
        assertThat(zeroViolations).isNotEmpty();

        BadgeExportRequestDTO twoSelectorsAllAndVariant = new BadgeExportRequestDTO(null, null, true, "v1", null, null);
        assertThat(validator.validate(twoSelectorsAllAndVariant)).isNotEmpty();

        BadgeExportRequestDTO twoSelectorsVariantAndAllVariants = new BadgeExportRequestDTO(null, null, null, "v1", true, null);
        assertThat(validator.validate(twoSelectorsVariantAndAllVariants)).isNotEmpty();

        BadgeExportRequestDTO validVariantId = new BadgeExportRequestDTO(null, null, null, "v1", null, null);
        assertThat(validator.validate(validVariantId)).isEmpty();

        BadgeExportRequestDTO validAllVariants = new BadgeExportRequestDTO(null, null, null, null, true, null);
        assertThat(validator.validate(validAllVariants)).isEmpty();

        List<UUID> tooManyIds = IntStream.range(0, 5001).mapToObj(i -> UUID.randomUUID()).toList();
        BadgeExportRequestDTO overLimit = new BadgeExportRequestDTO(tooManyIds, null, null, null, null, null);
        assertThat(validator.validate(overLimit)).isNotEmpty();
    }

    @Test
    @DisplayName("POST /export retorna 400 Bad Request cuando faltan selectores válidos")
    void testExportHttpValidationRejectsInvalidSelector() throws Exception {
        UUID eventId = UUID.randomUUID();
        BadgeExportRequestDTO invalid = new BadgeExportRequestDTO(null, null, true, "v1", null, null);

        mockMvc.perform(post("/api/v1/eventos/{eventId}/badges/export", eventId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(participantQueryService, pdfRendererService, exportJobService);
    }

    @Test
    @DisplayName("Cache hit R2 con async=true retorna 202 Accepted JSON y evita renderizado")
    void testExportCacheHitAsyncReturns202() {
        UUID eventId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, null, "v1", null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants = sampleParticipants(1);

        when(configService.getValidated(eventId)).thenReturn(config);
        when(participantQueryService.findEligible(req, config)).thenReturn(participants);
        when(exportJobService.findCachedExport(eventId, req, config, participants))
                .thenReturn(Optional.of(new BadgeExportJobService.CachedBadgeExport(
                        "abc", "exports/badges/" + eventId + "/abc.pdf", "https://r2/cached.pdf")));

        BadgeExportJobStatusDTO doneDto = new BadgeExportJobStatusDTO(
                jobId, eventId, BadgeExportJobStatus.DONE, 1, 1, "https://r2/cached.pdf", null, Instant.now(), Instant.now());
        when(exportJobService.createCompletedJob(eventId, 1, "https://r2/cached.pdf")).thenReturn(doneDto);

        ResponseEntity<?> response = controller.export(eventId, req, true);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(response.getBody()).isEqualTo(doneDto);
        verifyNoInteractions(pdfRendererService);
    }

    @Test
    @DisplayName("Cache hit R2 con async=false descarga bytes desde R2 y retorna 200 OK application/pdf")
    void testExportCacheHitSyncReturns200PdfFromR2() {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants = sampleParticipants(1);
        String key = "exports/badges/" + eventId + "/hash123.pdf";
        byte[] cachedPdf = "%PDF-CACHED".getBytes();

        when(configService.getValidated(eventId)).thenReturn(config);
        when(participantQueryService.findEligible(req, config)).thenReturn(participants);
        when(exportJobService.findCachedExport(eventId, req, config, participants))
                .thenReturn(Optional.of(new BadgeExportJobService.CachedBadgeExport("hash123", key, "https://r2/signed")));
        when(almacenamientoService.descargarObjeto(key)).thenReturn(cachedPdf);

        ResponseEntity<?> response = controller.export(eventId, req, false);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("fotochecks.pdf");
        assertThat(response.getBody()).isEqualTo(cachedPdf);
        verify(almacenamientoService).descargarObjeto(key);
        verifyNoInteractions(pdfRendererService);
    }

    @Test
    @DisplayName("Cache miss síncrono vs asíncrono y lista vacía")
    void testExportCacheMissSyncAsyncAndEmpty() {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        PageConfigDTO pageConfig = new PageConfigDTO(PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.ONE, BigDecimal.ZERO, true);
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, null, null, true, pageConfig);

        // Lista vacía -> BadRequestException
        when(configService.getValidated(eventId)).thenReturn(config);
        when(participantQueryService.findEligible(req, config)).thenReturn(List.of());
        assertThatThrownBy(() -> controller.export(eventId, req, false))
                .isInstanceOf(BadRequestException.class);

        // Sync miss
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants = sampleParticipants(2);
        byte[] rendered = "%PDF-FRESH".getBytes();
        when(participantQueryService.findEligible(req, config)).thenReturn(participants);
        when(exportJobService.findCachedExport(eventId, req, config, participants)).thenReturn(Optional.empty());
        when(pdfRendererService.render(eventId, config, pageConfig, participants)).thenReturn(rendered);

        ResponseEntity<?> syncResponse = controller.export(eventId, req, false);
        assertThat(syncResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(syncResponse.getBody()).isEqualTo(rendered);

        // Async miss
        UUID jobId = UUID.randomUUID();
        BadgeExportJobStatusDTO pendingJob = new BadgeExportJobStatusDTO(
                jobId, eventId, BadgeExportJobStatus.PENDING, 2, 0, null, null, Instant.now(), null);
        when(exportJobService.createJob(eventId, req, 2)).thenReturn(pendingJob);

        ResponseEntity<?> asyncResponse = controller.export(eventId, req, true);
        assertThat(asyncResponse.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(asyncResponse.getBody()).isEqualTo(pendingJob);
        verify(exportJobService).processExportAsync(jobId, eventId, "tenant_badges", req);
    }

    @Test
    @DisplayName("getJobStatus valida ownership y retorna el estado")
    void testGetJobStatus() {
        UUID eventId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        BadgeExportJobStatusDTO statusDto = new BadgeExportJobStatusDTO(
                jobId, eventId, BadgeExportJobStatus.PROCESSING, 10, 4, null, null, Instant.now(), null);
        when(exportJobService.getJobStatus(eventId, jobId)).thenReturn(statusDto);

        ResponseEntity<BadgeExportJobStatusDTO> res = controller.getJobStatus(eventId, jobId);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isEqualTo(statusDto);
        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventId);
    }

    @Test
    @DisplayName("streamJobStatus cierra la ventana de carrera SSE entre consulta y suscripción")
    void testStreamJobStatusRaceConditionAndNormalPaths() {
        UUID eventId = UUID.randomUUID();

        // 1. DONE inmediato -> no subscribe
        UUID doneJobId = UUID.randomUUID();
        when(exportJobService.getJobStatus(eventId, doneJobId)).thenReturn(new BadgeExportJobStatusDTO(
                doneJobId, eventId, BadgeExportJobStatus.DONE, 5, 5, "https://r2/done.pdf", null, Instant.now(), Instant.now()));
        assertThat(controller.streamJobStatus(eventId, doneJobId)).isNotNull();
        verify(exportJobService, never()).subscribeSse(doneJobId);

        // 2. Race PROCESSING -> DONE entre getJobStatus y subscribeSse -> unsubscribeSse
        UUID raceDoneJobId = UUID.randomUUID();
        SseEmitter raceDoneEmitter = new SseEmitter(60_000L);
        when(exportJobService.subscribeSse(raceDoneJobId)).thenReturn(raceDoneEmitter);
        when(exportJobService.getJobStatus(eventId, raceDoneJobId)).thenReturn(
                new BadgeExportJobStatusDTO(raceDoneJobId, eventId, BadgeExportJobStatus.PROCESSING, 10, 2, null, null, Instant.now(), null),
                new BadgeExportJobStatusDTO(raceDoneJobId, eventId, BadgeExportJobStatus.DONE, 10, 10, "https://r2/race.pdf", null, Instant.now(), Instant.now())
        );
        SseEmitter returnedDone = controller.streamJobStatus(eventId, raceDoneJobId);
        assertThat(returnedDone).isSameAs(raceDoneEmitter);
        verify(exportJobService).unsubscribeSse(raceDoneJobId, raceDoneEmitter);

        // 3. Race PROCESSING -> FAILED -> unsubscribeSse
        UUID raceFailJobId = UUID.randomUUID();
        SseEmitter raceFailEmitter = new SseEmitter(60_000L);
        when(exportJobService.subscribeSse(raceFailJobId)).thenReturn(raceFailEmitter);
        when(exportJobService.getJobStatus(eventId, raceFailJobId)).thenReturn(
                new BadgeExportJobStatusDTO(raceFailJobId, eventId, BadgeExportJobStatus.PROCESSING, 10, 2, null, null, Instant.now(), null),
                new BadgeExportJobStatusDTO(raceFailJobId, eventId, BadgeExportJobStatus.FAILED, 10, 2, null, "Error fatal", Instant.now(), Instant.now())
        );
        SseEmitter returnedFail = controller.streamJobStatus(eventId, raceFailJobId);
        assertThat(returnedFail).isSameAs(raceFailEmitter);
        verify(exportJobService).unsubscribeSse(raceFailJobId, raceFailEmitter);

        // 4. PROCESSING estable -> subscribe y mantiene suscrito
        UUID activeJobId = UUID.randomUUID();
        SseEmitter activeEmitter = new SseEmitter(60_000L);
        when(exportJobService.subscribeSse(activeJobId)).thenReturn(activeEmitter);
        when(exportJobService.getJobStatus(eventId, activeJobId)).thenReturn(
                new BadgeExportJobStatusDTO(activeJobId, eventId, BadgeExportJobStatus.PROCESSING, 10, 3, null, null, Instant.now(), null),
                new BadgeExportJobStatusDTO(activeJobId, eventId, BadgeExportJobStatus.PROCESSING, 10, 4, null, null, Instant.now(), null)
        );
        SseEmitter returnedActive = controller.streamJobStatus(eventId, activeJobId);
        assertThat(returnedActive).isSameAs(activeEmitter);
        verify(exportJobService, never()).unsubscribeSse(activeJobId, activeEmitter);
    }

    private List<BadgeParticipantQueryService.BadgeParticipantSnapshot> sampleParticipants(int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        UUID.randomUUID(), "VIP", "Hotel Sol", "10" + i, objectMapper.createObjectNode().put("nombres", "P" + i)))
                .toList();
    }
}
