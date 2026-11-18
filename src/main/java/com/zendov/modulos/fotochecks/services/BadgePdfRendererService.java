package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfWriter;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.fotochecks.dtos.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.util.*;

@Slf4j
@Service
public class BadgePdfRendererService {

    private static final float POINTS_PER_CM = 28.3464567f;
    private static final float CROP_MARK_LENGTH = 8f;
    private static final BaseFont HELVETICA = createFont(BaseFont.HELVETICA);
    private static final BaseFont HELVETICA_BOLD = createFont(BaseFont.HELVETICA_BOLD);
    private static final BaseFont COURIER = createFont(BaseFont.COURIER);

    private final BadgeConfigService badgeConfigService;
    private final SafeAssetUrlValidator safeAssetUrlValidator;

    @Autowired
    public BadgePdfRendererService(
            BadgeConfigService badgeConfigService,
            @Autowired(required = false) SafeAssetUrlValidator safeAssetUrlValidator
    ) {
        this.badgeConfigService = badgeConfigService;
        this.safeAssetUrlValidator = safeAssetUrlValidator;
    }

    public BadgePdfRendererService(BadgeConfigService badgeConfigService) {
        this(badgeConfigService, null);
    }

    public byte[] render(
            UUID eventId,
            BadgeConfigDTO config,
            PageConfigDTO pageConfig,
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants
    ) {
        return render(eventId, config, pageConfig, participants, null);
    }

    public byte[] render(
            UUID eventId,
            BadgeConfigDTO config,
            PageConfigDTO pageConfig,
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants,
            java.util.function.Consumer<Integer> progressConsumer
    ) {
        if (participants == null || participants.isEmpty()) {
            throw new BadRequestException("No se encontraron participantes registrados para generar los fotochecks.");
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PageConfigDTO effectivePage = pageConfig != null ? pageConfig : new PageConfigDTO(
                    PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.valueOf(0.5), BigDecimal.valueOf(0.2), true
            );
            PageDimensions page = pageDimensions(config, effectivePage);
            Document document = new Document(new Rectangle(page.width(), page.height()), 0, 0, 0, 0);
            PdfWriter writer = PdfWriter.getInstance(document, output);
            document.open();

            String effectiveLogoUrl = badgeConfigService.resolveEffectiveLogoUrl(eventId, config);
            byte[] logoBytes = loadLogoImage(effectiveLogoUrl);
            if (logoBytes != null) {
                log.info("Logo para fotocheck precargado exitosamente en memoria ({} bytes)", logoBytes.length);
            }

            int columns = columns(config, effectivePage, page);
            int rows = rows(config, effectivePage, page);
            if (effectivePage.format() != PageFormat.EXACT_SIZE && (columns <= 0 || rows <= 0)) {
                throw new BadRequestException("El tamaño del fotocheck excede el área disponible de la página con los márgenes seleccionados.");
            }
            int perPage = effectivePage.format() == PageFormat.EXACT_SIZE ? 1 : Math.max(1, columns * rows);

            Image sharedLogoImage = null;
            if (logoBytes != null) {
                try {
                    sharedLogoImage = Image.getInstance(logoBytes);
                    float badgeWidth = cm(config.badge().widthCm().floatValue());
                    float badgeHeight = cm(config.badge().heightCm().floatValue());
                    float headerHeight = badgeHeight * 0.18f;
                    float maxLogoW = badgeWidth * 0.70f;
                    float maxLogoH = headerHeight * 0.65f;
                    sharedLogoImage.scaleToFit(maxLogoW, maxLogoH);
                } catch (Exception e) {
                    log.warn("No se pudo preparar la instancia compartida de imagen de logo: {}", e.getMessage());
                }
            }

            for (int index = 0; index < participants.size(); index++) {
                if (index % perPage == 0) {
                    if (index > 0) {
                        document.newPage();
                    }
                    writer.setPageEmpty(false);
                    renderPage(writer.getDirectContent(), config, effectivePage, page,
                            participants.subList(index, Math.min(index + perPage, participants.size())),
                            columns, rows, sharedLogoImage);
                }
                if (progressConsumer != null) {
                    progressConsumer.accept(index + 1);
                }
            }
            document.close();
            return output.toByteArray();
        } catch (BadRequestException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudo generar el PDF de fotochecks.", exception);
        } catch (Exception exception) {
            throw new BadRequestException("No se pudo renderizar el PDF de fotochecks: " + exception.getMessage());
        }
    }

    private void renderPage(
            PdfContentByte canvas,
            BadgeConfigDTO config,
            PageConfigDTO pageConfig,
            PageDimensions page,
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants,
            int columns,
            int rows,
            Image sharedLogoImage
    ) throws Exception {
        float badgeWidth = cm(config.badge().widthCm().floatValue());
        float badgeHeight = cm(config.badge().heightCm().floatValue());
        float margin = cm(pageConfig.marginCm().floatValue());
        float gap = cm(pageConfig.gapCm().floatValue());
        boolean exact = pageConfig.format() == PageFormat.EXACT_SIZE;

        for (int index = 0; index < participants.size(); index++) {
            int column = exact ? 0 : index % columns;
            int row = exact ? 0 : index / columns;
            float x = exact ? 0 : margin + column * (badgeWidth + gap);
            float y = exact ? 0 : page.height() - margin - badgeHeight - row * (badgeHeight + gap);
            renderBadge(canvas, config, participants.get(index), x, y, badgeWidth, badgeHeight, sharedLogoImage);
            if (!exact && pageConfig.cropMarks()) {
                drawCropMarks(canvas, x, y, badgeWidth, badgeHeight);
            }
        }
    }

    private void renderBadge(
            PdfContentByte canvas,
            BadgeConfigDTO config,
            BadgeParticipantQueryService.BadgeParticipantSnapshot participant,
            float x,
            float y,
            float width,
            float height,
            Image sharedLogoImage
    ) throws Exception {
        Color bgColor = color(config.baseStyle().backgroundColor());
        fill(canvas, x, y, width, height, bgColor);

        // ZONA 1 — CABECERA (18% altura aprox)
        float headerHeight = height * 0.18f;
        float headerY = y + height - headerHeight;

        // Ranura superior lanyard
        float slotWidth = width * 0.28f;
        float slotHeight = 4f;
        float slotX = x + (width - slotWidth) / 2f;
        float slotY = y + height - 8f;
        fill(canvas, slotX, slotY, slotWidth, slotHeight, new Color(220, 220, 220));

        // Logo (reutiliza el mismo XObject de imagen para todo el lote)
        if (sharedLogoImage != null) {
            try {
                float logoX = x + width * 0.08f;
                float logoY = headerY + (headerHeight - sharedLogoImage.getScaledHeight()) / 2f;
                sharedLogoImage.setAbsolutePosition(logoX, logoY);
                canvas.addImage(sharedLogoImage);
            } catch (Exception e) {
                log.warn("No se pudo renderizar el logo en el badge: {}", e.getMessage());
            }
        }

        // Línea divisoria inferior de cabecera (#E5E7EB)
        Color dividerColor = color("#E5E7EB");
        strokeLine(canvas, x + width * 0.08f, headerY, x + width * 0.92f, headerY, dividerColor, 1f);

        // ZONA 5 — FOOTER IDENTIFICATIVO (14% altura total, borde a borde)
        float footerHeight = height * 0.14f;
        float footerY = y;
        String footerColorHex = resolveFooterColor(config, participant);
        Color footerColor = color(footerColorHex);
        fill(canvas, x, footerY, width, footerHeight, footerColor);

        // Texto del footer: fixedZones.footerTextField() o fallback
        String footerKey = (config.fixedZones() != null && config.fixedZones().footerTextField() != null)
                ? config.fixedZones().footerTextField()
                : "management.groupName";
        String groupText = !footerKey.isBlank() ? resolveValue(footerKey, participant) : null;
        if (groupText == null || groupText.isBlank()) {
            groupText = config.fixedZones() != null ? config.fixedZones().footerFallbackText() : null;
            if (groupText == null || groupText.isBlank()) {
                groupText = "PARTICIPANTE";
            }
        }
        groupText = groupText.toUpperCase(Locale.ROOT);
        Color footerTextColor = resolveFooterTextColor(footerColorHex);
        Font footerFont = new Font(HELVETICA_BOLD, 9.5f, Font.BOLD, footerTextColor);
        float footerTextX = x + width * 0.08f;
        float footerTextY = footerY + (footerHeight - 9.5f) / 2f + 2f;
        showText(canvas, groupText, footerTextX, footerTextY, footerFont);

        // ZONA 2 — IDENTIDAD PRINCIPAL (Debajo de cabecera)
        float identityTopY = headerY - height * 0.04f;
        String titleKey = (config.fixedZones() != null && config.fixedZones().titleField() != null)
                ? config.fixedZones().titleField()
                : "fullName";
        String fullName = !titleKey.isBlank() ? resolveValue(titleKey, participant) : null;
        float currY = identityTopY;
        if (fullName != null && !fullName.isBlank()) {
            float nameWidth = width * 0.84f;
            Font nameFont = new Font(HELVETICA_BOLD, 18f, Font.BOLD, color("#0F172A"));
            List<String> nameLines = wrap(fullName, 2, nameWidth, 18f);
            for (String line : nameLines) {
                showText(canvas, line, x + width * 0.08f, currY - 18f, nameFont);
                currY -= 19f;
            }
        }

        // Subtitle: fixedZones.subtitleField()
        String subtitleKey = (config.fixedZones() != null && config.fixedZones().subtitleField() != null)
                ? config.fixedZones().subtitleField()
                : "documentNumber";
        String docNum = !subtitleKey.isBlank() ? resolveValue(subtitleKey, participant) : null;
        if (docNum != null && !docNum.isBlank()) {
            Font docFont = new Font(COURIER, 10f, Font.NORMAL, color("#64748B"));
            showText(canvas, docNum, x + width * 0.08f, currY - 11f, docFont);
            currY -= 18f;
        }

        // ZONA 3 & 4: BLOQUE INFERIOR IZQUIERDO (60%) Y CÓDIGO QR (40%)
        // Espacio vertical disponible entre currY y footerHeight
        float contentBottomY = footerY + footerHeight + height * 0.03f;
        float leftBlockWidth = width * 0.52f;
        float leftBlockX = x + width * 0.08f;

        // ZONA 4: QR
        float qrSize = Math.min(width * 0.32f, height * 0.22f);
        float qrX = x + width * 0.62f;
        float qrY = contentBottomY + (currY - contentBottomY - qrSize) / 2f;
        if (qrY < contentBottomY) {
            qrY = contentBottomY;
        }
        drawQr(canvas, participant.participantId().toString(), qrX, qrY, qrSize);

        // ZONA 3: Campos dinámicos ordenados en columna izquierda
        float fieldY = currY - 6f;
        List<BadgeFieldDTO> fields = config.fields().stream()
                .filter(f -> !"qr".equals(f.key()) && !"fullName".equals(f.key()) && !"documentNumber".equals(f.key()))
                .sorted(Comparator.comparingInt(BadgeFieldDTO::order))
                .toList();

        for (int i = 0; i < fields.size(); i++) {
            BadgeFieldDTO field = fields.get(i);
            String val = resolveValue(field.key(), participant);
            if (val == null || val.isBlank()) {
                if (field.fallback() != null && field.fallback().mode() == FallbackMode.TEXT) {
                    val = field.fallback().text();
                } else {
                    continue;
                }
            }
            if (val == null || val.isBlank()) {
                continue;
            }

            String display = (field.prefix() != null ? field.prefix() : "") + val;
            boolean isFirst = (i == 0);
            float fSize = isFirst ? 10f : 9.5f;
            Color fColor = isFirst ? color("#0F172A") : color("#334155");
            BaseFont bFont = (isFirst || field.bold()) ? HELVETICA_BOLD : HELVETICA;
            Font font = new Font(bFont, fSize, (isFirst || field.bold()) ? Font.BOLD : Font.NORMAL, fColor);

            List<String> wrapped = wrap(display, field.maxLines(), leftBlockWidth, fSize);
            for (String line : wrapped) {
                if (fieldY - fSize < contentBottomY) {
                    break;
                }
                showText(canvas, line, leftBlockX, fieldY - fSize, font);
                fieldY -= (fSize * 1.25f);
            }
            fieldY -= 4f; // Separación entre campos
            if (fieldY < contentBottomY) {
                break;
            }
        }
    }

    private String resolveFooterColor(
            BadgeConfigDTO config,
            BadgeParticipantQueryService.BadgeParticipantSnapshot participant
    ) {
        if (config.variants() != null && !config.variants().isEmpty()) {
            for (BadgeVariantDTO variant : config.variants()) {
                if (variant.condition() != null && matchesCondition(participant, variant.condition())) {
                    return variant.footerBandColor();
                }
            }
        }
        return config.baseStyle().footerBandColor();
    }

    private boolean matchesCondition(
            BadgeParticipantQueryService.BadgeParticipantSnapshot participant,
            BadgeConditionDTO condition
    ) {
        String val = resolveValue(condition.fieldKey(), participant);
        if (val == null) {
            return false;
        }
        String target = condition.value() != null ? condition.value().trim() : "";
        if (condition.operator() == ColorRuleOperator.EQUALS) {
            return val.trim().equalsIgnoreCase(target);
        } else if (condition.operator() == ColorRuleOperator.CONTAINS) {
            return val.toLowerCase(Locale.ROOT).contains(target.toLowerCase(Locale.ROOT));
        }
        return false;
    }

    private String resolveValue(
            String key,
            BadgeParticipantQueryService.BadgeParticipantSnapshot participant
    ) {
        if ("fullName".equals(key)) {
            String names = text(participant.dynamicAnswers(), "nombres");
            String surnames = text(participant.dynamicAnswers(), "apellidos");
            String combined = ((names == null ? "" : names) + " " + (surnames == null ? "" : surnames)).trim();
            return combined.isBlank() ? text(participant.dynamicAnswers(), "fullName") : combined;
        }
        if ("documentNumber".equals(key)) {
            String tipo = text(participant.dynamicAnswers(), "tipoDocumento");
            String doc = text(participant.dynamicAnswers(), "numeroDocumento");
            if (doc == null || doc.isBlank()) {
                doc = text(participant.dynamicAnswers(), "nroDocumento");
            }
            if (doc == null || doc.isBlank()) {
                doc = text(participant.dynamicAnswers(), "documentNumber");
            }
            if (doc != null && !doc.isBlank()) {
                String tipoStr = (tipo != null && !tipo.isBlank()) ? tipo.trim() : "DNI";
                return tipoStr + " " + doc.trim();
            }
            return null;
        }
        if ("management.groupName".equals(key)) return participant.groupName();
        if ("management.hotelName".equals(key)) {
            String hName = participant.hotelName();
            String rNum = participant.roomNumber();
            if (hName != null && !hName.isBlank()) {
                if (rNum != null && !rNum.isBlank()) {
                    return hName.trim() + " - Hab. " + rNum.trim();
                }
                return hName.trim();
            }
            return null;
        }
        if ("management.roomNumber".equals(key)) return participant.roomNumber();
        if (key.startsWith("form.")) return text(participant.dynamicAnswers(), key.substring("form.".length()));
        return text(participant.dynamicAnswers(), key);
    }

    private Color resolveFooterTextColor(String hexColor) {
        if (hexColor == null || hexColor.isBlank()) {
            return Color.WHITE;
        }
        String clean = hexColor.replace("#", "").trim();
        if (clean.length() != 6) {
            return Color.WHITE;
        }
        try {
            int r = Integer.parseInt(clean.substring(0, 2), 16);
            int g = Integer.parseInt(clean.substring(2, 4), 16);
            int b = Integer.parseInt(clean.substring(4, 6), 16);
            double luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
            return luminance > 0.4 ? color("#062E61") : Color.WHITE;
        } catch (NumberFormatException e) {
            return Color.WHITE;
        }
    }

    private String text(JsonNode answers, String key) {
        if (answers == null || !answers.has(key) || answers.get(key).isNull()) {
            return null;
        }
        String value = answers.get(key).asText();
        return value.isBlank() ? null : value;
    }

    private byte[] loadLogoImage(String logoUrl) {
        if (logoUrl == null || logoUrl.isBlank()) {
            return null;
        }
        if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(logoUrl)) {
            log.warn("URL de logo bloqueada por SafeAssetUrlValidator: {}", logoUrl);
            return null;
        }
        try {
            URI uri = URI.create(logoUrl);
            try (InputStream in = uri.toURL().openStream()) {
                return in.readAllBytes();
            }
        } catch (Exception e) {
            log.warn("No se pudo descargar el logo para el fotocheck desde '{}': {}", logoUrl, e.getMessage());
            return null;
        }
    }

    private void drawQr(PdfContentByte canvas, String value, float x, float y, float size) throws Exception {
        BitMatrix matrix = new MultiFormatWriter().encode(value, BarcodeFormat.QR_CODE, 240, 240,
                Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                        EncodeHintType.MARGIN, 2));
        BufferedImage buffered = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int px = 0; px < matrix.getWidth(); px++) {
            for (int py = 0; py < matrix.getHeight(); py++) {
                buffered.setRGB(px, py, matrix.get(px, py) ? Color.BLACK.getRGB() : Color.WHITE.getRGB());
            }
        }
        byte[] png;
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(buffered, "PNG", output);
            png = output.toByteArray();
        }
        float quiet = size * 0.05f;
        fill(canvas, x - quiet, y - quiet, size + quiet * 2, size + quiet * 2, Color.WHITE);
        stroke(canvas, x - quiet, y - quiet, size + quiet * 2, size + quiet * 2, color("#F1F5F9"), 1f);
        Image image = Image.getInstance(png);
        image.scaleAbsolute(size, size);
        image.setAbsolutePosition(x, y);
        canvas.addImage(image);
    }

    private List<String> wrap(String value, int maxLines, float width, float fontSize) {
        int maxCharacters = Math.max(1, (int) (width / Math.max(1f, fontSize * 0.52f)));
        List<String> lines = new ArrayList<>();
        String remaining = value.trim();
        for (int line = 0; line < maxLines && !remaining.isEmpty(); line++) {
            if (remaining.length() <= maxCharacters) {
                lines.add(remaining);
                break;
            }
            int cut = remaining.lastIndexOf(' ', maxCharacters);
            if (cut <= 0) cut = maxCharacters;
            String current = remaining.substring(0, cut).trim();
            remaining = remaining.substring(cut).trim();
            if (line == maxLines - 1 && !remaining.isEmpty()) {
                current = current.substring(0, Math.max(0, current.length() - 1)).trim() + "…";
            }
            lines.add(current);
        }
        return lines;
    }

    private void drawCropMarks(PdfContentByte canvas, float x, float y, float width, float height) {
        canvas.saveState();
        canvas.setLineWidth(0.35f);
        canvas.setColorStroke(Color.DARK_GRAY);
        canvas.moveTo(x - CROP_MARK_LENGTH, y);
        canvas.lineTo(x, y);
        canvas.moveTo(x, y - CROP_MARK_LENGTH);
        canvas.lineTo(x, y);
        canvas.moveTo(x + width, y);
        canvas.lineTo(x + width + CROP_MARK_LENGTH, y);
        canvas.moveTo(x + width, y - CROP_MARK_LENGTH);
        canvas.lineTo(x + width, y);
        canvas.moveTo(x - CROP_MARK_LENGTH, y + height);
        canvas.lineTo(x, y + height);
        canvas.moveTo(x, y + height);
        canvas.lineTo(x, y + height + CROP_MARK_LENGTH);
        canvas.moveTo(x + width, y + height);
        canvas.lineTo(x + width + CROP_MARK_LENGTH, y + height);
        canvas.moveTo(x + width, y + height);
        canvas.lineTo(x + width, y + height + CROP_MARK_LENGTH);
        canvas.stroke();
        canvas.restoreState();
    }

    private int columns(BadgeConfigDTO config, PageConfigDTO pageConfig, PageDimensions page) {
        float available = page.width() - 2 * cm(pageConfig.marginCm().floatValue());
        return fitCount(available, cm(config.badge().widthCm().floatValue()), cm(pageConfig.gapCm().floatValue()));
    }

    private int rows(BadgeConfigDTO config, PageConfigDTO pageConfig, PageDimensions page) {
        float available = page.height() - 2 * cm(pageConfig.marginCm().floatValue());
        return fitCount(available, cm(config.badge().heightCm().floatValue()), cm(pageConfig.gapCm().floatValue()));
    }

    private int fitCount(float available, float item, float gap) {
        return Math.max(0, (int) Math.floor((available + gap) / (item + gap)));
    }

    private PageDimensions pageDimensions(BadgeConfigDTO config, PageConfigDTO pageConfig) {
        if (pageConfig.format() == PageFormat.EXACT_SIZE) {
            return new PageDimensions(cm(config.badge().widthCm().floatValue()),
                    cm(config.badge().heightCm().floatValue()));
        }
        float width = cm(pageConfig.format().widthCm().floatValue());
        float height = cm(pageConfig.format().heightCm().floatValue());
        return pageConfig.orientation() == PageOrientation.LANDSCAPE
                ? new PageDimensions(height, width)
                : new PageDimensions(width, height);
    }

    private static float cm(float value) {
        return value * POINTS_PER_CM;
    }

    private static Color color(String value) {
        return Color.decode(value);
    }

    private static void fill(PdfContentByte canvas, float x, float y, float width, float height, Color color) {
        canvas.saveState();
        canvas.setColorFill(color);
        canvas.rectangle(x, y, width, height);
        canvas.fill();
        canvas.restoreState();
    }

    private static void stroke(PdfContentByte canvas, float x, float y, float width, float height, Color color, float lineWidth) {
        canvas.saveState();
        canvas.setLineWidth(lineWidth);
        canvas.setColorStroke(color);
        canvas.rectangle(x, y, width, height);
        canvas.stroke();
        canvas.restoreState();
    }

    private static void strokeLine(PdfContentByte canvas, float x1, float y1, float x2, float y2, Color color, float lineWidth) {
        canvas.saveState();
        canvas.setLineWidth(lineWidth);
        canvas.setColorStroke(color);
        canvas.moveTo(x1, y1);
        canvas.lineTo(x2, y2);
        canvas.stroke();
        canvas.restoreState();
    }

    private static void showText(PdfContentByte canvas, String value, float x, float y, Font font) {
        canvas.beginText();
        canvas.setFontAndSize(font.getBaseFont(), font.getSize());
        canvas.setColorFill(font.getColor());
        canvas.showTextAligned(Element.ALIGN_LEFT, value, x, y, 0);
        canvas.endText();
    }

    private static BaseFont createFont(String name) {
        try {
            return BaseFont.createFont(name, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo cargar la fuente PDF: " + name, exception);
        }
    }

    private record PageDimensions(float width, float height) {}
}
