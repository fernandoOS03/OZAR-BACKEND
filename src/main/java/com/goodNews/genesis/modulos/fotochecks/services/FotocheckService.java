package com.goodNews.genesis.modulos.fotochecks.services;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.fotochecks.dtos.FotocheckElementDTO;
import com.goodNews.genesis.modulos.fotochecks.dtos.FotocheckExportRequestDTO;
import com.goodNews.genesis.modulos.fotochecks.dtos.FotocheckRuleDTO;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class FotocheckService {

    private static final Pattern RULE_PATTERN = Pattern.compile(
            "\\[([^]]+)]\\s*(==|!=)\\s*['\"]([^'\"]*)['\"]\\s*(?:ENTONCES\\s*)?\\[([^]]+)]\\s*=\\s*['\"]([^'\"]*)['\"]",
            Pattern.CASE_INSENSITIVE);

    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;

    public byte[] generarPdf(UUID eventId, FotocheckExportRequestDTO request) {
        EventoEntity evento = eventoRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado: " + eventId));
        validarTenant(evento);

        if (!evento.isRequiereFotochecks()) {
            throw new BadRequestException("El módulo de fotochecks no está habilitado para este evento.");
        }

        List<ParticipantSnapshot> participantes = participantRepository
                .findByEstadoGeneralOrderByCreatedAtAsc(EstadoGeneralEnum.COMPLETADO)
                .stream()
                .map(this::snapshot)
                .toList();

        List<RenderedFotocheck> fotochecks = procesarParticipantes(participantes, request);
        return renderizarPdf(fotochecks, request);
    }

    private void validarTenant(EventoEntity evento) {
        String tenantActual = TenantContext.getCurrentTenant();
        if (tenantActual == null || TenantContext.DEFAULT_TENANT.equals(tenantActual)
                || !evento.getTenantId().equals(tenantActual)) {
            throw new BadRequestException("El evento no corresponde al tenant activo");
        }
    }

    private ParticipantSnapshot snapshot(ParticipantsEntity participante) {
        Map<String, String> fields = new HashMap<>();
        if (participante.getRespuestasDinamicas() != null) {
            participante.getRespuestasDinamicas().forEach((key, value) ->
                    fields.put(key, value == null ? "" : String.valueOf(value)));
        }
        fields.put("id", participante.getId().toString());
        fields.put("codigoViaje", nullToEmpty(participante.getCodigoViaje()));
        fields.put("grupo", participante.getGrupo() == null ? "" : participante.getGrupo().getNombre());
        fields.put("nombres", nullToEmpty(participante.getNombres()));
        fields.put("apellidos", nullToEmpty(participante.getApellidos()));
        return new ParticipantSnapshot(participante.getId(), Map.copyOf(fields));
    }

    private List<RenderedFotocheck> procesarParticipantes(
            List<ParticipantSnapshot> participantes, FotocheckExportRequestDTO request) {
        List<Callable<RenderedFotocheck>> tasks = participantes.stream()
                .map(participante -> (Callable<RenderedFotocheck>) () -> mapear(participante, request))
                .toList();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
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

    private RenderedFotocheck mapear(ParticipantSnapshot participante, FotocheckExportRequestDTO request) {
        Map<String, String> properties = new HashMap<>(request.cardStyle());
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

        StringBuilder html = new StringBuilder("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>
                @page { size: A4; margin: 10mm; }
                body { margin: 0; font-family: Arial, sans-serif; }
                .page { page-break-after: always; display: grid; grid-template-columns: repeat(%d, 1fr);
                        grid-template-rows: repeat(%d, 1fr); gap: 4mm; height: 277mm; }
                .card { position: relative; overflow: hidden; border: 0.3mm solid #777; box-sizing: border-box; }
                .element { position: absolute; overflow: hidden; white-space: pre-wrap; }
                .qr { border: 0.3mm dashed #555; display: flex; align-items: center; justify-content: center;
                      font-size: 8pt; text-align: center; }
                </style></head><body>
                """.formatted(columns, rows));

        for (int index = 0; index < fotochecks.size(); index++) {
            if (index % cardsPerPage == 0) {
                if (index > 0) html.append("</div>");
                html.append("<div class=\"page\">");
            }
            RenderedFotocheck fotocheck = fotochecks.get(index);
            html.append("<div class=\"card\" style=\"").append(styles(request.cardStyle(), fotocheck.properties())).append("\">");
            for (FotocheckElementDTO element : request.elements()) {
                String type = element.type().toLowerCase();
                String style = styles(element.style()) + positioning(element);
                if ("qr".equals(type)) {
                    html.append("<div class=\"element qr\" style=\"").append(style).append("\">")
                            .append(escape("QR-" + fotocheck.id())).append("</div>");
                } else {
                    String content = element.text() != null ? element.text()
                            : fotocheck.fields().getOrDefault(element.field(), "");
                    html.append("<div class=\"element\" style=\"").append(style).append("\">")
                            .append(escape(content)).append("</div>");
                }
            }
            html.append("</div>");
        }
        if (!fotochecks.isEmpty()) html.append("</div>");
        html.append("</body></html>");

        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            new PdfRendererBuilder().useFastMode()
                    .withHtmlContent(html.toString(), null)
                    .toStream(output)
                    .run();
            return output.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo renderizar el PDF de fotochecks", ex);
        }
    }

    private String positioning(FotocheckElementDTO element) {
        StringBuilder result = new StringBuilder();
        if (element.x() != null) result.append("left:").append(element.x()).append("mm;");
        if (element.y() != null) result.append("top:").append(element.y()).append("mm;");
        if (element.width() != null) result.append("width:").append(element.width()).append("mm;");
        if (element.height() != null) result.append("height:").append(element.height()).append("mm;");
        return result.toString();
    }

    private String styles(Map<String, String> base, Map<String, String> overrides) {
        Map<String, String> merged = new HashMap<>(base);
        merged.putAll(overrides);
        return merged.entrySet().stream()
                .map(entry -> entry.getKey() + ":" + entry.getValue() + ";")
                .collect(java.util.stream.Collectors.joining());
    }

    private String styles(Map<String, String> styles) {
        return styles(styles, Map.of());
    }

    private String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record ParticipantSnapshot(UUID id, Map<String, String> fields) {}
    private record RenderedFotocheck(UUID id, Map<String, String> fields, Map<String, String> properties) {}
}
