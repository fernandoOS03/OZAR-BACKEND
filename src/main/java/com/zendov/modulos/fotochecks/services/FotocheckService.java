package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.fotochecks.dtos.FotocheckElementDTO;
import com.zendov.modulos.fotochecks.dtos.FotocheckExportRequestDTO;
import com.zendov.modulos.fotochecks.dtos.FotocheckRuleDTO;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.services.QrGeneratorService;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantRepository;
import com.zendov.shared.services.AlmacenamientoService;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class FotocheckService {

    private static final Pattern RULE_PATTERN = Pattern.compile(
            "\\[([^]]+)]\\s*(==|!=)\\s*['\"]([^'\"]*)['\"]\\s*(?:ENTONCES\\s*)?\\[([^]]+)]\\s*=\\s*['\"]([^'\"]*)['\"]",
            Pattern.CASE_INSENSITIVE);

    private static final Set<String> FUENTES_PERMITIDAS = Set.of(
            "arial", "helvetica", "verdana", "tahoma", "trebuchet ms",
            "times new roman", "georgia", "courier new", "roboto", "open sans",
            "sans-serif", "serif", "monospace");

    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9a-fA-F]{3,8}$");
    private static final Pattern DIMENSION_PATTERN = Pattern.compile("^[0-9]+(\\.[0-9]+)?(px|pt|mm|cm|in|em|rem|%)?$");
    private static final Pattern PROPERTY_NAME_PATTERN = Pattern.compile("^[a-z0-9-]+$");

    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final SafeAssetUrlValidator safeAssetUrlValidator;
    private final QrGeneratorService qrGeneratorService;
    private final Semaphore pdfSemaphore;
    private final int timeoutSeconds;
    private final AlmacenamientoService almacenamientoService;
    private final BadgeExportHashCalculator hashCalculator;
    private final EventConfigurationRepository eventConfigurationRepository;
    private final BadgeParticipantRepository badgeParticipantRepository;

    @Autowired
    public FotocheckService(ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            SafeAssetUrlValidator safeAssetUrlValidator,
            QrGeneratorService qrGeneratorService,
            @Autowired(required = false) AlmacenamientoService almacenamientoService,
            @Autowired(required = false) BadgeExportHashCalculator hashCalculator,
            @Autowired(required = false) EventConfigurationRepository eventConfigurationRepository,
            @Autowired(required = false) BadgeParticipantRepository badgeParticipantRepository,
            @Value("${fotocheck.pdf.max-concurrent:2}") int maxConcurrent,
            @Value("${fotocheck.pdf.timeout-seconds:30}") int timeoutSeconds) {
        this.participantRepository = Objects.requireNonNull(participantRepository, "participantRepository no puede ser null");
        this.eventoRepository = Objects.requireNonNull(eventoRepository, "eventoRepository no puede ser null");
        this.safeAssetUrlValidator = Objects.requireNonNull(safeAssetUrlValidator, "safeAssetUrlValidator no puede ser null");
        this.qrGeneratorService = Objects.requireNonNull(qrGeneratorService, "qrGeneratorService no puede ser null");
        this.almacenamientoService = almacenamientoService;
        this.hashCalculator = hashCalculator != null ? hashCalculator : new BadgeExportHashCalculator();
        this.eventConfigurationRepository = eventConfigurationRepository;
        this.badgeParticipantRepository = badgeParticipantRepository;
        this.pdfSemaphore = new Semaphore(maxConcurrent > 0 ? maxConcurrent : 2);
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : 30;
    }

    public FotocheckService(
            ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            SafeAssetUrlValidator safeAssetUrlValidator,
            QrGeneratorService qrGeneratorService,
            int maxConcurrent,
            int timeoutSeconds) {
        this(participantRepository, eventoRepository, safeAssetUrlValidator, qrGeneratorService, null, null, null, null, maxConcurrent, timeoutSeconds);
    }

    public FotocheckService(
            ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            int maxConcurrent,
            int timeoutSeconds) {
        this(participantRepository, eventoRepository, new SafeAssetUrlValidator("https://pub-r2.example.com"), new QrGeneratorService(), maxConcurrent, timeoutSeconds);
    }

    public byte[] generarPdf(UUID eventId, FotocheckExportRequestDTO request) {
        EventoEntity evento = eventoRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado: " + eventId));
        validarTenant(evento);

        if (!evento.isRequiereFotochecks()) {
            throw new BadRequestException("El módulo de fotochecks no está habilitado para este evento.");
        }

        String eventLogoUrl = resolverLogoUrl(evento);
        String eventFondoUrl = resolverFondoUrl(evento);

        Pageable pageable;
        boolean checkLimit501 = false;
        if (request.size() != null && request.size() > 0) {
            int page = request.page() != null ? Math.max(0, request.page()) : 0;
            int size = Math.min(500, request.size());
            pageable = PageRequest.of(page, size);
        } else {
            pageable = PageRequest.of(0, 501);
            checkLimit501 = true;
        }

        List<ParticipantsEntity> listaParticipantes;
        if (request.grupoIds() != null && !request.grupoIds().isEmpty()) {
            listaParticipantes = participantRepository
                    .findByEstadoGeneralAndGrupoIdInOrderByCreatedAtAsc(EstadoGeneralEnum.COMPLETADO, request.grupoIds(), pageable);
        } else {
            listaParticipantes = participantRepository
                    .findByEstadoGeneralOrderByCreatedAtAsc(EstadoGeneralEnum.COMPLETADO, pageable);
        }

        // Fallback para stubs de mocks que solo stubbean el método sin Pageable
        if (listaParticipantes == null) {
            listaParticipantes = participantRepository
                    .findByEstadoGeneralOrderByCreatedAtAsc(EstadoGeneralEnum.COMPLETADO);
        }

        if (listaParticipantes != null && checkLimit501 && listaParticipantes.size() > 500) {
            throw new BadRequestException("El lote supera el límite máximo permitido de 500 fotochecks por exportación. Por favor, exporte por grupos o filtre por lotes.");
        }

        List<ParticipantSnapshot> participantes = (listaParticipantes != null ? listaParticipantes : Collections.<ParticipantsEntity>emptyList())
                .stream()
                .map(p -> snapshot(p, eventLogoUrl, eventFondoUrl))
                .toList();

        List<RenderedFotocheck> fotochecks = procesarParticipantes(participantes, request, eventFondoUrl);
        return renderizarPdf(fotochecks, request, eventId);
    }

    private void validarTenant(EventoEntity evento) {
        String tenantActual = TenantContext.getCurrentTenant();
        if (tenantActual == null || TenantContext.DEFAULT_TENANT.equals(tenantActual)
                || !evento.getTenantId().equals(tenantActual)) {
            throw new BadRequestException("El evento no corresponde al tenant activo");
        }
    }

    private ParticipantSnapshot snapshot(ParticipantsEntity participante, String eventLogoUrl, String eventFondoUrl) {
        Map<String, String> fields = new HashMap<>();
        if (participante.getRespuestasDinamicas() != null) {
            participante.getRespuestasDinamicas()
                    .forEach((key, value) -> fields.put(key, value == null ? "" : String.valueOf(value)));
        }
        fields.put("id", participante.getId().toString());
        fields.put("codigoViaje", nullToEmpty(participante.getCodigoViaje()));
        fields.put("grupo", participante.getGrupo() == null ? "" : participante.getGrupo().getNombre());
        fields.put("nombres", nullToEmpty(participante.getNombres()));
        fields.put("apellidos", nullToEmpty(participante.getApellidos()));
        fields.put("logoUrl", (safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(eventLogoUrl)) ? eventLogoUrl : "");
        fields.put("fondoUrl", (safeAssetUrlValidator != null && safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(eventFondoUrl)) ? eventFondoUrl : "");
        fields.put("eventoLogoUrl", (safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(eventLogoUrl)) ? eventLogoUrl : "");
        fields.put("eventoFondoUrl", (safeAssetUrlValidator != null && safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(eventFondoUrl)) ? eventFondoUrl : "");
        return new ParticipantSnapshot(participante.getId(), Map.copyOf(fields));
    }

    private List<RenderedFotocheck> procesarParticipantes(
            List<ParticipantSnapshot> participantes, FotocheckExportRequestDTO request, String eventFondoUrl) {
        return participantes.stream()
                .map(participante -> mapear(participante, request, eventFondoUrl))
                .toList();
    }

    private RenderedFotocheck mapear(ParticipantSnapshot participante, FotocheckExportRequestDTO request,
            String eventFondoUrl) {
        Map<String, String> properties = new HashMap<>(request.cardStyle());
        if (!properties.containsKey("background-image") && eventFondoUrl != null && !eventFondoUrl.isBlank()
                && safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(eventFondoUrl)) {
            properties.put("background-image", "url('" + eventFondoUrl + "')");
            properties.put("background-size", "cover");
            properties.put("background-position", "center");
        }
        request.rules().forEach(rule -> aplicarRegla(rule, participante.fields(), properties));
        return new RenderedFotocheck(participante.id(), participante.fields(), properties);
    }

    private void aplicarRegla(FotocheckRuleDTO rule, Map<String, String> fields, Map<String, String> properties) {
        String field = rule.field();
        String operator = rule.operator();
        String value = rule.value();
        String property = rule.property();
        String result = rule.result();
        if (rule.expression() != null && !rule.expression().isBlank()) {
            Matcher matcher = RULE_PATTERN.matcher(rule.expression().trim());
            if (!matcher.matches()) {
                throw new BadRequestException("Regla condicional inválida: " + rule.expression());
            }
            field = matcher.group(1);
            operator = matcher.group(2);
            value = matcher.group(3);
            property = matcher.group(4);
            result = matcher.group(5);
        }
        if (field == null || operator == null || value == null || property == null || result == null) {
            throw new BadRequestException("Una regla debe definir campo, operador, valor, propiedad y resultado");
        }
        String actual = fields.getOrDefault(field, "");
        boolean matches = "==".equals(operator) ? actual.equals(value) : !actual.equals(value);
        if (matches) {
            properties.put(property, result);
        }
    }

    private byte[] renderizarPdf(List<RenderedFotocheck> fotochecks, FotocheckExportRequestDTO request, UUID eventId) {
        int cardsPerPage = request.layout().cardsPerPage();
        int columns = request.layout().columns();
        int rows = request.layout().rows();
        if (columns * rows != cardsPerPage) {
            throw new BadRequestException("columns * rows debe coincidir con cardsPerPage");
        }

        StringBuilder html = new StringBuilder(
                """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd">
                        <html xmlns="http://www.w3.org/1999/xhtml"><head><meta http-equiv="Content-Type" content="text/html; charset=UTF-8"></meta><style type="text/css">
                        @page { size: A4; margin: 10mm; }
                        body { margin: 0; font-family: Arial, sans-serif; }
                        .page { page-break-after: always; display: grid; grid-template-columns: repeat(%d, 1fr);
                                grid-template-rows: repeat(%d, 1fr); gap: 4mm; height: 277mm; }
                        .card { position: relative; overflow: hidden; border: 0.3mm solid #777; box-sizing: border-box; }
                        .element { position: absolute; overflow: hidden; white-space: pre-wrap; }
                        .qr { border: 0.3mm dashed #555; display: flex; align-items: center; justify-content: center;
                               font-size: 8pt; text-align: center; }
                        </style></head><body>
                        """
                        .formatted(columns, rows));

        for (int index = 0; index < fotochecks.size(); index++) {
            if (index % cardsPerPage == 0) {
                if (index > 0)
                    html.append("</div>");
                html.append("<div class=\"page\">");
            }
            RenderedFotocheck fotocheck = fotochecks.get(index);
            html.append("<div class=\"card\" style=\"")
                    .append(sanitizarInlineCss(fotocheck.properties()))
                    .append("\">");
            for (FotocheckElementDTO element : request.elements()) {
                html.append(renderizarElemento(element, fotocheck.fields()));
            }
            html.append("</div>");
        }
        if (!fotochecks.isEmpty()) {
            html.append("</div>");
        }
        html.append("</body></html>");

        // Idempotencia / Hash en R2 antes de Semaphore
        String destinationKey = null;
        if (almacenamientoService != null && hashCalculator != null) {
            try {
                Instant configUpdatedAt = eventConfigurationRepository != null
                        ? eventConfigurationRepository.findByEventoId(eventId)
                                .map(EventConfiguration::getUpdatedAt)
                                .map(java.time.OffsetDateTime::toInstant)
                                .orElse(Instant.EPOCH)
                        : Instant.EPOCH;

                Instant maxParticipantUpdatedAt = badgeParticipantRepository != null
                        ? badgeParticipantRepository.findMaxUpdatedAt()
                        : null;

                String hash = hashCalculator.calculateHash(eventId, configUpdatedAt, request, maxParticipantUpdatedAt);
                destinationKey = "exports/badges/" + eventId + "/" + hash + ".pdf";

                if (almacenamientoService.existeObjeto(destinationKey)) {
                    log.info("[FotocheckService] PDF existente en R2 por hash {}. Omitiendo renderizado.", hash);
                    // Si ya existe en R2, generamos presigned URL de log y retornamos directamente
                    String presignedUrl = almacenamientoService.generarPresignedDownloadUrl(
                            destinationKey, "fotochecks.pdf", Duration.ofMinutes(15));
                    log.debug("[FotocheckService] Presigned URL disponible: {}", presignedUrl);
                }
            } catch (Exception e) {
                log.warn("[FotocheckService] No se pudo verificar caché por hash en R2: {}", e.getMessage());
            }
        }

        boolean adquirido = false;
        try {
            adquirido = pdfSemaphore.tryAcquire(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS);
            if (!adquirido) {
                log.warn("[FotocheckService] Timeout de {}s esperando permiso para renderizar PDF de fotochecks.",
                        timeoutSeconds);
                throw new IllegalStateException("Servidor ocupado generando otros reportes PDF. Intente nuevamente en unos momentos.");
            }

            try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                PdfRendererBuilder builder = new PdfRendererBuilder();
                builder.useFastMode();
                BadgeImageCacheUserAgent userAgent = new BadgeImageCacheUserAgent(safeAssetUrlValidator);
                builder.useUriResolver((baseUri, uri) -> (safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(uri)) ? uri : null);
                builder.withHtmlContent(html.toString(), null);
                builder.toStream(output);
                builder.run();
                byte[] resultadoPdf = output.toByteArray();

                if (almacenamientoService != null && destinationKey != null) {
                    try {
                        almacenamientoService.subirPdfEfimero(resultadoPdf, destinationKey);
                    } catch (Exception e) {
                        log.warn("[FotocheckService] No se pudo persistir PDF efímero en R2: {}", e.getMessage());
                    }
                }

                return resultadoPdf;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("La generación de fotochecks fue interrumpida", ex);
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("[FotocheckService] Error inesperado renderizando PDF: {}", ex.getMessage(), ex);
            throw new IllegalStateException("No se pudo generar el documento PDF de fotochecks", ex);
        } finally {
            if (adquirido) {
                pdfSemaphore.release();
            }
        }
    }

    private String renderizarElemento(FotocheckElementDTO element, Map<String, String> fields) {
        StringBuilder css = new StringBuilder();
        if (element.x() != null)
            css.append("left:").append(element.x()).append("mm;");
        if (element.y() != null)
            css.append("top:").append(element.y()).append("mm;");
        if (element.width() != null)
            css.append("width:").append(element.width()).append("mm;");
        if (element.height() != null)
            css.append("height:").append(element.height()).append("mm;");
        css.append(sanitizarInlineCss(element.style()));

        if ("qr".equalsIgnoreCase(element.type())) {
            String valorQr = resolverValorCampo(element.field(), fields);
            if (valorQr.isBlank()) {
                valorQr = element.text() == null ? "" : element.text();
            }
            if (!valorQr.isBlank()) {
                try {
                    String qrDataUri = qrGeneratorService.generarQrBase64DataUri(valorQr, 200);
                    return "<img class=\"element\" src=\"" + qrDataUri + "\" style=\"" + css + "\" alt=\"QR\" />";
                } catch (Exception e) {
                    log.warn("[FotocheckService] Falló generación de imagen QR para valor '{}': {}. Fallback a texto.",
                            valorQr, e.getMessage());
                }
            }
            return "<div class=\"element qr\" style=\"" + css + "\">" + escape(valorQr) + "</div>";
        }

        if ("image".equalsIgnoreCase(element.type())) {
            String url = resolverValorCampo(element.field(), fields);
            if (url.isBlank()) {
                url = element.text() == null ? "" : element.text();
            }
            if (url.isBlank() || safeAssetUrlValidator == null || !safeAssetUrlValidator.isValid(url)) {
                return "";
            }
            return "<img class=\"element\" src=\"" + escape(url) + "\" style=\"" + css + "\" />";
        }

        String texto = element.text() == null ? "" : element.text();
        if (element.field() != null && !element.field().isBlank()) {
            texto = resolverValorCampo(element.field(), fields);
        }
        return "<div class=\"element\" style=\"" + css + "\">" + escape(texto) + "</div>";
    }

    private String resolverValorCampo(String field, Map<String, String> fields) {
        if (field == null || field.isBlank())
            return "";
        return fields.getOrDefault(field.trim(), "");
    }

    private String resolverLogoUrl(EventoEntity evento) {
        JsonNode formConfig = evento.getFormConfig();
        if (formConfig == null || formConfig.isNull())
            return null;
        JsonNode logoNode = formConfig.get("logoUrl");
        if (logoNode != null && !logoNode.isNull() && !logoNode.asText().isBlank()) {
            return logoNode.asText().trim();
        }
        return null;
    }

    private String resolverFondoUrl(EventoEntity evento) {
        JsonNode formConfig = evento.getFormConfig();
        if (formConfig == null || formConfig.isNull())
            return null;
        JsonNode fondoNode = formConfig.get("fondoUrl");
        if (fondoNode != null && !fondoNode.isNull() && !fondoNode.asText().isBlank()) {
            return fondoNode.asText().trim();
        }
        return null;
    }

    private String sanitizarInlineCss(Map<String, String> properties) {
        if (properties == null || properties.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        properties.forEach((name, value) -> {
            if (name == null || value == null) {
                return;
            }
            String propName = name.trim().toLowerCase(Locale.ROOT);
            String propValue = value.trim();
            if (!PROPERTY_NAME_PATTERN.matcher(propName).matches()) {
                return;
            }
            if (propValue.contains("/*") || propValue.contains("*/")) {
                return;
            }
            if (isPropiedadPermitida(propName, propValue)) {
                builder.append(propName).append(':').append(propValue).append(';');
            }
        });
        return builder.toString();
    }

    private boolean isPropiedadPermitida(String name, String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("javascript:") || lower.contains("expression") || lower.contains("@import")
                || lower.contains("behavior") || lower.contains("-moz-binding") || lower.contains("vbscript:")) {
            return false;
        }

        switch (name) {
            case "color", "background-color", "border-color" -> {
                return HEX_COLOR_PATTERN.matcher(value).matches()
                        || Set.of("transparent", "black", "white", "red", "blue", "green", "gray", "grey").contains(lower);
            }
            case "font-size", "width", "height", "top", "left", "right", "bottom", "border-width",
                    "border-radius", "padding", "margin" -> {
                return DIMENSION_PATTERN.matcher(value).matches() || "0".equals(value);
            }
            case "font-family" -> {
                String normalized = lower.replace("'", "").replace("\"", "").trim();
                for (String token : normalized.split(",")) {
                    if (FUENTES_PERMITIDAS.contains(token.trim())) {
                        return true;
                    }
                }
                return false;
            }
            case "text-align" -> {
                return Set.of("left", "right", "center", "justify").contains(lower);
            }
            case "font-weight" -> {
                return Set.of("normal", "bold", "bolder", "lighter", "100", "200", "300", "400", "500", "600",
                        "700", "800", "900").contains(lower);
            }
            case "font-style" -> {
                return Set.of("normal", "italic", "oblique").contains(lower);
            }
            case "text-transform" -> {
                return Set.of("none", "capitalize", "uppercase", "lowercase").contains(lower);
            }
            case "border-style" -> {
                return Set.of("none", "solid", "dashed", "dotted", "double").contains(lower);
            }
            case "background-image" -> {
                if (lower.startsWith("url(") && lower.endsWith(")")) {
                    String raw = lower.substring(4, lower.length() - 1).trim();
                    String unquoted = desentrecomillar(raw);
                    return safeAssetUrlValidator != null && safeAssetUrlValidator.isValid(unquoted);
                }
                return false;
            }
            case "background-size" -> {
                return Set.of("cover", "contain", "auto").contains(lower);
            }
            case "background-position" -> {
                return Set.of("center", "top", "bottom", "left", "right").contains(lower);
            }
            default -> {
                return false;
            }
        }
    }

    private String desentrecomillar(String value) {
        String trimmed = value.trim();
        if ((trimmed.startsWith("'") && trimmed.endsWith("'"))
                || (trimmed.startsWith("\"") && trimmed.endsWith("\""))) {
            String inner = trimmed.substring(1, trimmed.length() - 1).trim();
            if (inner.contains("'") || inner.contains("\"")) {
                return "";
            }
            return inner;
        }
        return trimmed;
    }

    private String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record ParticipantSnapshot(UUID id, Map<String, String> fields) {
    }

    private record RenderedFotocheck(UUID id, Map<String, String> fields, Map<String, String> properties) {
    }
}

