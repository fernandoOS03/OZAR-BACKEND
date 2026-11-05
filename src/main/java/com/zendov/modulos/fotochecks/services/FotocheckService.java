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
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

    @Autowired
    public FotocheckService(ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            SafeAssetUrlValidator safeAssetUrlValidator,
            QrGeneratorService qrGeneratorService,
            @Value("${fotocheck.pdf.max-concurrent:2}") int maxConcurrent,
            @Value("${fotocheck.pdf.timeout-seconds:30}") int timeoutSeconds) {
        this.participantRepository = participantRepository;
        this.eventoRepository = eventoRepository;
        this.safeAssetUrlValidator = safeAssetUrlValidator != null ? safeAssetUrlValidator : new SafeAssetUrlValidator("");
        this.qrGeneratorService = qrGeneratorService != null ? qrGeneratorService : new QrGeneratorService();
        this.pdfSemaphore = new Semaphore(maxConcurrent > 0 ? maxConcurrent : 2);
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : 30;
    }

    public FotocheckService(ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            SafeAssetUrlValidator safeAssetUrlValidator,
            @Value("${fotocheck.pdf.max-concurrent:2}") int maxConcurrent,
            @Value("${fotocheck.pdf.timeout-seconds:30}") int timeoutSeconds) {
        this(participantRepository, eventoRepository, safeAssetUrlValidator, new QrGeneratorService(), maxConcurrent, timeoutSeconds);
    }

    public FotocheckService(ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            int maxConcurrent,
            int timeoutSeconds) {
        this(participantRepository, eventoRepository, new SafeAssetUrlValidator(""), new QrGeneratorService(), maxConcurrent, timeoutSeconds);
    }

    public FotocheckService(ParticipantRepository participantRepository,
            EventoRepository eventoRepository) {
        this(participantRepository, eventoRepository, 2, 30);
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

        List<ParticipantsEntity> listaParticipantes = participantRepository
                .findByEstadoGeneralOrderByCreatedAtAsc(EstadoGeneralEnum.COMPLETADO);
        if (listaParticipantes.size() > 500) {
            throw new BadRequestException("El lote supera el límite máximo permitido de 500 fotochecks por exportación. Por favor, exporte por grupos o filtre por lotes.");
        }

        List<ParticipantSnapshot> participantes = listaParticipantes
                .stream()
                .map(p -> snapshot(p, eventLogoUrl, eventFondoUrl))
                .toList();

        List<RenderedFotocheck> fotochecks = procesarParticipantes(participantes, request, eventFondoUrl);
        return renderizarPdf(fotochecks, request);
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
        fields.put("logoUrl", safeAssetUrlValidator.isValid(eventLogoUrl) ? eventLogoUrl : "");
        fields.put("fondoUrl", safeAssetUrlValidator.isValid(eventFondoUrl) ? eventFondoUrl : "");
        fields.put("eventoLogoUrl", safeAssetUrlValidator.isValid(eventLogoUrl) ? eventLogoUrl : "");
        fields.put("eventoFondoUrl", safeAssetUrlValidator.isValid(eventFondoUrl) ? eventFondoUrl : "");
        return new ParticipantSnapshot(participante.getId(), Map.copyOf(fields));
    }

    private List<RenderedFotocheck> procesarParticipantes(
            List<ParticipantSnapshot> participantes, FotocheckExportRequestDTO request, String eventFondoUrl) {
        List<Callable<RenderedFotocheck>> tasks = participantes.stream()
                .map(participante -> (Callable<RenderedFotocheck>) () -> mapear(participante, request, eventFondoUrl))
                .toList();
        try (var executor = Executors.newFixedThreadPool(4)) {
            List<Future<RenderedFotocheck>> futures = executor.invokeAll(tasks);
            List<RenderedFotocheck> result = new ArrayList<>(futures.size());
            for (Future<RenderedFotocheck> future : futures) {
                result.add(future.get());
            }
            return result;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("La generación de fotochecks fue interrumpida", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo procesar un fotocheck", ex);
        }
    }

    private RenderedFotocheck mapear(ParticipantSnapshot participante, FotocheckExportRequestDTO request,
            String eventFondoUrl) {
        Map<String, String> properties = new HashMap<>(request.cardStyle());
        if (!properties.containsKey("background-image") && eventFondoUrl != null && !eventFondoUrl.isBlank()
                && safeAssetUrlValidator.isValid(eventFondoUrl)) {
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

    private byte[] renderizarPdf(List<RenderedFotocheck> fotochecks, FotocheckExportRequestDTO request) {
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
            html.append("<div class=\"card\" style=\"").append(styles(request.cardStyle(), fotocheck.properties()))
                    .append("\">");
            for (FotocheckElementDTO element : request.elements()) {
                String type = element.type().toLowerCase();
                String style = styles(element.style()) + positioning(element);
                if ("qr".equals(type)) {
                    String qrDataUri = qrGeneratorService.generarQrBase64DataUri(fotocheck.id().toString(), 300);
                    html.append("<div class=\"element qr\" style=\"").append(style).append("\">")
                            .append("<img src=\"").append(qrDataUri)
                            .append("\" style=\"width:100%;height:100%;object-fit:contain;display:block;\" alt=\"QR\"/>")
                            .append("</div>");
                } else if ("image".equals(type) || "img".equals(type) || "imagen".equals(type) || "logo".equals(type)
                        || "foto".equals(type)) {
                    String rawUrl = element.text() != null && !element.text().isBlank()
                            ? element.text()
                            : fotocheck.fields().getOrDefault(element.field(), "");
                    if (rawUrl != null && !rawUrl.isBlank() && safeAssetUrlValidator.isValid(rawUrl)) {
                        html.append("<div class=\"element\" style=\"").append(style).append("\">")
                                .append("<img src=\"").append(escape(rawUrl))
                                .append("\" style=\"width:100%;height:100%;object-fit:contain;display:block;\" alt=\"image\"/>")
                                .append("</div>");
                    } else {
                        // Fallback limpio cuando el evento o participante no tiene imagen configurada o la URL no es segura
                        html.append("<div class=\"element\" style=\"").append(style)
                                .append(";background:rgba(200,200,200,0.1);\"></div>");
                    }
                } else {
                    String content = element.text() != null ? element.text()
                            : fotocheck.fields().getOrDefault(element.field(), "");
                    html.append("<div class=\"element\" style=\"").append(style).append("\">")
                            .append(escape(content)).append("</div>");
                }
            }
            html.append("</div>");
        }
        if (!fotochecks.isEmpty())
            html.append("</div>");
        html.append("</body></html>");

        boolean acquired = false;
        try {
            acquired = pdfSemaphore.tryAcquire(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS);
            if (!acquired) {
                log.warn("[FotocheckService] Timeout de {}s esperando permiso para renderizar PDF de fotochecks.",
                        timeoutSeconds);
                throw new IllegalStateException(
                        "Servidor ocupado generando reportes/fotochecks. Por favor, reintente en unos momentos.");
            }

            try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                new PdfRendererBuilder().useFastMode()
                        .useUriResolver((baseUri, uri) -> {
                            if (uri != null && (uri.startsWith("data:image/png;base64,") || uri.startsWith("data:image/jpeg;base64,"))) {
                                return uri;
                            }
                            return safeAssetUrlValidator.isValid(uri) ? uri : null;
                        })
                        .withHtmlContent(html.toString(), null)
                        .toStream(output)
                        .run();
                return output.toByteArray();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupción durante la espera de renderizado de fotochecks", e);
        } catch (Exception ex) {
            if (ex instanceof IllegalStateException ise) {
                throw ise;
            }
            throw new IllegalStateException("No se pudo renderizar el PDF de fotochecks", ex);
        } finally {
            if (acquired) {
                pdfSemaphore.release();
            }
        }
    }

    private String resolverLogoUrl(EventoEntity evento) {
        if (evento == null || evento.getFormConfig() == null) {
            return "";
        }
        JsonNode fc = evento.getFormConfig();
        if (fc.hasNonNull("logoUrl"))
            return fc.get("logoUrl").asText();
        if (fc.hasNonNull("logo_url"))
            return fc.get("logo_url").asText();
        if (fc.hasNonNull("logo"))
            return fc.get("logo").asText();
        return "";
    }

    private String resolverFondoUrl(EventoEntity evento) {
        if (evento == null || evento.getFormConfig() == null) {
            return "";
        }
        JsonNode fc = evento.getFormConfig();
        if (fc.hasNonNull("fondoUrl"))
            return fc.get("fondoUrl").asText();
        if (fc.hasNonNull("fondo_url"))
            return fc.get("fondo_url").asText();
        if (fc.hasNonNull("bannerUrl"))
            return fc.get("bannerUrl").asText();
        if (fc.hasNonNull("banner_url"))
            return fc.get("banner_url").asText();
        if (fc.hasNonNull("backgroundImage"))
            return fc.get("backgroundImage").asText();
        return "";
    }

    private String positioning(FotocheckElementDTO element) {
        StringBuilder result = new StringBuilder();
        if (element.x() != null && !Double.isNaN(element.x()) && !Double.isInfinite(element.x()))
            result.append(String.format(Locale.US, "left:%.2fmm;", element.x()));
        if (element.y() != null && !Double.isNaN(element.y()) && !Double.isInfinite(element.y()))
            result.append(String.format(Locale.US, "top:%.2fmm;", element.y()));
        if (element.width() != null && !Double.isNaN(element.width()) && !Double.isInfinite(element.width()))
            result.append(String.format(Locale.US, "width:%.2fmm;", element.width()));
        if (element.height() != null && !Double.isNaN(element.height()) && !Double.isInfinite(element.height()))
            result.append(String.format(Locale.US, "height:%.2fmm;", element.height()));
        return result.toString();
    }

    private String styles(Map<String, String> base, Map<String, String> overrides) {
        Map<String, String> merged = new HashMap<>(base != null ? base : Map.of());
        if (overrides != null) {
            merged.putAll(overrides);
        }

        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : merged.entrySet()) {
            String sanitized = sanitizeCssProperty(entry.getKey(), entry.getValue());
            if (sanitized != null && !sanitized.isBlank()) {
                sb.append(sanitized);
            }
        }
        return sb.toString();
    }

    private String styles(Map<String, String> styles) {
        return styles(styles, Map.of());
    }

    private String sanitizeCssProperty(String key, String value) {
        if (key == null || value == null) {
            return null;
        }

        String propKey = key.trim().toLowerCase();
        String propVal = value.trim();

        if (!PROPERTY_NAME_PATTERN.matcher(propKey).matches()) {
            return null;
        }

        // Manejo especial para imágenes de fondo
        if ("background-image".equals(propKey)) {
            String innerUrl = extractUrlFromCss(propVal);
            if (innerUrl != null && safeAssetUrlValidator.isValid(innerUrl)) {
                return "background-image:url('" + escape(innerUrl) + "');";
            }
            return null;
        }

        // Prohibir comillas, punto y coma o paréntesis para evitar inyección CSS/HTML
        if (propVal.contains("\"") || propVal.contains("'") || propVal.contains(";")
                || propVal.contains("(") || propVal.contains(")") || propVal.contains("<") || propVal.contains(">")) {
            return null;
        }

        // Sanitización para propiedades de color
        if (propKey.contains("color")) {
            if (HEX_COLOR_PATTERN.matcher(propVal).matches()
                    || "transparent".equalsIgnoreCase(propVal)
                    || "inherit".equalsIgnoreCase(propVal)
                    || "currentcolor".equalsIgnoreCase(propVal)) {
                return propKey + ":" + propVal + ";";
            }
            return null;
        }

        // Sanitización para familia tipográfica (font-family)
        if ("font-family".equals(propKey) || "fontfamily".equals(propKey)) {
            String[] fonts = propVal.toLowerCase().split(",");
            boolean todasPermitidas = true;
            for (String font : fonts) {
                if (!FUENTES_PERMITIDAS.contains(font.trim())) {
                    todasPermitidas = false;
                    break;
                }
            }
            if (todasPermitidas) {
                return "font-family:" + propVal + ";";
            }
            return null;
        }

        // Sanitización para dimensiones y opacidad
        if ("font-size".equals(propKey) || "width".equals(propKey) || "height".equals(propKey)
                || "border-width".equals(propKey) || "border-radius".equals(propKey)
                || "margin".equals(propKey) || "padding".equals(propKey)
                || "line-height".equals(propKey) || "opacity".equals(propKey)) {
            if (DIMENSION_PATTERN.matcher(propVal).matches()) {
                return propKey + ":" + propVal + ";";
            }
            return null;
        }

        // Alineación de texto
        if ("text-align".equals(propKey)) {
            if (Set.of("left", "right", "center", "justify").contains(propVal.toLowerCase())) {
                return "text-align:" + propVal.toLowerCase() + ";";
            }
            return null;
        }

        // Grosor de fuente
        if ("font-weight".equals(propKey)) {
            if (propVal.matches("^(normal|bold|bolder|lighter|[1-9]00)$")) {
                return "font-weight:" + propVal + ";";
            }
            return null;
        }

        // Propiedades de background seguras
        if ("background-size".equals(propKey)) {
            if (Set.of("cover", "contain", "auto").contains(propVal.toLowerCase())) {
                return "background-size:" + propVal.toLowerCase() + ";";
            }
            return null;
        }

        if ("background-position".equals(propKey)) {
            if (Set.of("center", "top", "bottom", "left", "right").contains(propVal.toLowerCase())) {
                return "background-position:" + propVal.toLowerCase() + ";";
            }
            return null;
        }

        if ("display".equals(propKey)) {
            if (Set.of("block", "inline", "inline-block", "flex", "none").contains(propVal.toLowerCase())) {
                return "display:" + propVal.toLowerCase() + ";";
            }
            return null;
        }

        return null;
    }

    private String extractUrlFromCss(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.toLowerCase().startsWith("url(") && trimmed.endsWith(")")) {
            String inner = trimmed.substring(4, trimmed.length() - 1).trim();
            if ((inner.startsWith("'") && inner.endsWith("'")) || (inner.startsWith("\"") && inner.endsWith("\""))) {
                inner = inner.substring(1, inner.length() - 1).trim();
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
