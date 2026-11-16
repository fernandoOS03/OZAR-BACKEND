package com.zendov.modulos.boletos.services;

import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.boletos.dtos.BoletoParticipanteDTO;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.services.QrGeneratorService;
import com.zendov.shared.utils.LogMasker;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class BoletoService {

    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final QrGeneratorService qrGeneratorService;
    private final SafeAssetUrlValidator safeAssetUrlValidator;
    private final TenantOwnershipGuard tenantOwnershipGuard;
    private final Semaphore pdfSemaphore;
    private final int timeoutSeconds;

    @Autowired
    public BoletoService(
            ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            QrGeneratorService qrGeneratorService,
            SafeAssetUrlValidator safeAssetUrlValidator,
            TenantOwnershipGuard tenantOwnershipGuard,
            @Value("${boleto.pdf.max-concurrent:2}") int maxConcurrent,
            @Value("${boleto.pdf.timeout-seconds:30}") int timeoutSeconds) {
        this.participantRepository = Objects.requireNonNull(participantRepository, "participantRepository no puede ser null");
        this.eventoRepository = Objects.requireNonNull(eventoRepository, "eventoRepository no puede ser null");
        this.qrGeneratorService = Objects.requireNonNull(qrGeneratorService, "qrGeneratorService no puede ser null");
        this.safeAssetUrlValidator = Objects.requireNonNull(safeAssetUrlValidator, "safeAssetUrlValidator no puede ser null");
        this.tenantOwnershipGuard = Objects.requireNonNull(tenantOwnershipGuard, "tenantOwnershipGuard no puede ser null");
        this.pdfSemaphore = new Semaphore(maxConcurrent > 0 ? maxConcurrent : 2);
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : 30;
    }

    public BoletoService(
            ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            QrGeneratorService qrGeneratorService) {
        this(participantRepository, eventoRepository, qrGeneratorService, new SafeAssetUrlValidator("https://pub-r2.example.com"), new TenantOwnershipGuard(new com.zendov.core.multitenancy.TenantMetadataCacheService(null)), 2, 30);
    }

    private static final SpringTemplateEngine BOLETO_TEMPLATE_ENGINE = crearBoletoTemplateEngine();

    private static SpringTemplateEngine crearBoletoTemplateEngine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.XML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCacheable(false);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    @Value("${boleto.default.nroBus:Por confirmar}")
    private String nroBusPorDefecto;

    @Value("${boleto.default.hotel:Por confirmar}")
    private String hotelPorDefecto;

    @Value("${boleto.default.nroHabitacion:Por confirmar}")
    private String nroHabitacionPorDefecto;

    @Value("${boleto.default.maestro:Por confirmar}")
    private String maestroPorDefecto;

    @Value("${boleto.default.grupo:Por confirmar}")
    private String grupoPorDefecto;

    /**
     * Valida los requisitos para la emisión del boleto individual y retorna los
     * bytes del PDF.
     *
     * @param participanteId ID del participante
     * @return arreglo de bytes del PDF generado
     */
    @Transactional(readOnly = true)
    public byte[] enviarBoletoIndividual(UUID participanteId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Participante no encontrado: " + participanteId));

        validarEventoConBoletos();

        if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO
                && participante.getEstadoGeneral() != EstadoGeneralEnum.COMPLETADO) {
            throw new IllegalStateException(
                    "El participante con documento '" + participante.getIdentificador() +
                            "' no tiene estado CONFIRMADO o COMPLETADO. Estado actual: "
                            + participante.getEstadoGeneral());
        }

        byte[] pdfBytes = construirPdf(mapearADto(participante));
        log.info("Boleto individual validado y generado exitosamente para participante: {} ({})",
                participante.getEmail(), participante.getIdentificador());
        return pdfBytes;
    }

    /**
     * Genera el PDF del boleto para un participante específico.
     *
     * @param participanteId ID del participante
     * @return arreglo de bytes del PDF generado
     */
    @Transactional(readOnly = true)
    public BoletoParticipanteDTO obtenerBoletoDto(UUID participanteId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Participante no encontrado: " + participanteId));
        validarEventoConBoletos();
        return mapearADto(participante);
    }

    public byte[] generarPdfParticipante(UUID participanteId) {
        BoletoParticipanteDTO dto = obtenerBoletoDto(participanteId);
        return construirPdf(dto);
    }

    /**
     * Sobrecarga para generar el PDF a partir de la entidad del participante ya
     * cargada.
     *
     * @param participante Entidad del participante
     * @return arreglo de bytes del PDF generado
     */
    public byte[] generarPdfParticipante(ParticipantsEntity participante) {
        validarEventoConBoletos();
        return construirPdf(mapearADto(participante));
    }

    private void validarEventoConBoletos() {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            return;
        }
        if (tenantOwnershipGuard != null) {
            org.springframework.security.core.Authentication auth =
                    org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated()
                    && !(auth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken)) {
                tenantOwnershipGuard.assertCurrentUserOwnsTenant(tenantId);
            }
        }
        EventoEntity evento = eventoRepository.findByTenantId(tenantId).orElse(null);
        if (evento != null && !evento.isRequiereBoletos()) {
            throw new IllegalStateException(
                    "El evento no tiene habilitado el módulo de boletos.");
        }
    }

    private BoletoParticipanteDTO mapearADto(ParticipantsEntity entity) {
        String grupoNombre = grupoPorDefecto;
        String maestroNombre = maestroPorDefecto;

        if (entity.getGrupo() != null) {
            grupoNombre = entity.getGrupo().getNombre();
            if (entity.getGrupo().getMaestro() != null) {
                maestroNombre = entity.getGrupo().getMaestro().getNombres()
                        + " " + entity.getGrupo().getMaestro().getApellidos();
            }
        }

        EventoEntity evento = resolverEventoActual();

        return new BoletoParticipanteDTO(
                entity,
                nroBusPorDefecto,
                hotelPorDefecto,
                nroHabitacionPorDefecto,
                maestroNombre,
                grupoNombre,
                evento);
    }

    private EventoEntity resolverEventoActual() {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            return null;
        }
        return eventoRepository.findByTenantId(tenantId).orElse(null);
    }

    private byte[] construirPdf(BoletoParticipanteDTO dto) {
        try {
            String qrContenido = (dto.id() != null)
                    ? dto.id().toString()
                    : (dto.nroDocumento() != null && !dto.nroDocumento().isBlank()
                            ? dto.nroDocumento()
                            : UUID.randomUUID().toString());

            byte[] qrBytes = qrGeneratorService.generarQrPng(qrContenido, 300);
            String qrBase64 = Base64.getEncoder().encodeToString(qrBytes);

            String html = renderizarHtml(dto, qrBase64);
            return htmlAPdf(html);

        } catch (Exception e) {
            log.error("Error generando PDF para {}: {}", LogMasker.maskDocument(dto.nroDocumento()), e.getMessage(), e);
            throw new RuntimeException("Error al generar el PDF del boleto", e);
        }
    }

    private String renderizarHtml(BoletoParticipanteDTO dto, String qrBase64) {
        Context ctx = new Context();

        // Validar URLs con SafeAssetUrlValidator antes de inyectarlas en la plantilla
        String safeLogoUrl = (dto.logoUrl() != null && safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(dto.logoUrl()))
                ? dto.logoUrl()
                : "";
        String safeFondoUrl = (dto.fondoUrl() != null && safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(dto.fondoUrl()))
                ? dto.fondoUrl()
                : "";

        // DTO con URLs sanitizadas para uso en th:style y th:src
        BoletoParticipanteDTO safeDto = new BoletoParticipanteDTO(
                dto.id(),
                dto.nombres(),
                dto.apellidos(),
                dto.tipoDocumento(),
                dto.nroDocumento(),
                dto.sede(),
                dto.pais(),
                dto.rol(),
                dto.nroBus(),
                dto.hotel(),
                dto.nroHabitacion(),
                dto.maestro(),
                dto.grupo(),
                dto.nombreEvento(),
                dto.fechasEvento(),
                dto.lugarEvento(),
                safeLogoUrl,
                safeFondoUrl);

        ctx.setVariable("dto", safeDto);
        ctx.setVariable("qrBase64", qrBase64);
        ctx.setVariable("logoUrl", safeLogoUrl);
        ctx.setVariable("fondoUrl", safeFondoUrl);
        ctx.setVariable("fondoWcBase64", "");
        return BOLETO_TEMPLATE_ENGINE.process("boletos/boleto", ctx);
    }

    private byte[] htmlAPdf(String html) throws Exception {
        boolean acquired = false;
        try {
            acquired = pdfSemaphore.tryAcquire(timeoutSeconds, TimeUnit.SECONDS);
            if (!acquired) {
                log.warn("[BoletoService] Timeout de {}s esperando permiso de renderizado de boleto PDF.",
                        timeoutSeconds);
                throw new IllegalStateException(
                        "Servidor ocupado generando boletos. Por favor, reintente en unos momentos.");
            }

            html = html.replace("\uFEFF", "").trim();

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.useUriResolver((baseUri, uri) -> {
                if (uri != null && (uri.startsWith("data:image/png;base64,") || uri.startsWith("data:image/jpeg;base64,"))) {
                    return uri;
                }
                return (safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(uri)) ? uri : null;
            });
            builder.withHtmlContent(html, null);
            builder.toStream(baos);
            builder.run();
            return baos.toByteArray();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupción durante la espera de renderizado de boleto PDF", e);
        } finally {
            if (acquired) {
                pdfSemaphore.release();
            }
        }
    }
}
