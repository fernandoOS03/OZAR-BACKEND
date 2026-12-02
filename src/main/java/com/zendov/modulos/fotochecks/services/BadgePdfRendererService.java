package com.zendov.modulos.fotochecks.services;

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
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLConnection;
import java.util.*;

@Slf4j
@Service
public class BadgePdfRendererService {

    private static final float POINTS_PER_CM = 28.3464567f;
    private static final float CROP_MARK_LENGTH = 8f;
    private static final int LOGO_CONNECT_TIMEOUT_MS = 5_000;
    private static final int LOGO_READ_TIMEOUT_MS = 10_000;
    private static final int MAX_LOGO_BYTES = 10 * 1024 * 1024;
    private static final BaseFont HELVETICA = createFont("/fonts/LiberationSans-Regular.ttf");
    private static final BaseFont HELVETICA_BOLD = createFont("/fonts/LiberationSans-Bold.ttf");
    private static final BaseFont COURIER = createFont("/fonts/LiberationMono-Bold.ttf");

    private final BadgeConfigService badgeConfigService;
    private final SafeAssetUrlValidator safeAssetUrlValidator;
    private final BadgeParticipantFieldResolver fieldResolver;

    @Autowired
    public BadgePdfRendererService(
            BadgeConfigService badgeConfigService,
            @Autowired(required = false) SafeAssetUrlValidator safeAssetUrlValidator,
            @Autowired(required = false) BadgeParticipantFieldResolver fieldResolver
    ) {
        this.badgeConfigService = badgeConfigService;
        this.safeAssetUrlValidator = safeAssetUrlValidator;
        this.fieldResolver = fieldResolver != null ? fieldResolver : new BadgeParticipantFieldResolver();
    }

    public BadgePdfRendererService(
            BadgeConfigService badgeConfigService,
            SafeAssetUrlValidator safeAssetUrlValidator
    ) {
        this(badgeConfigService, safeAssetUrlValidator, null);
    }

    public BadgePdfRendererService(BadgeConfigService badgeConfigService) {
        this(badgeConfigService, null, null);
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
                    PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.valueOf(1.0), BigDecimal.valueOf(0.5), true
            );
            PageDimensions page = pageDimensions(config, effectivePage);
            GridLayout grid = computeGridLayout(config, effectivePage, page);
            Document document = new Document(new Rectangle(page.width(), page.height()), 0, 0, 0, 0);
            PdfWriter writer = PdfWriter.getInstance(document, output);
            document.open();

            String effectiveLogoUrl = badgeConfigService.resolveEffectiveLogoUrl(eventId, config);
            String eventName = badgeConfigService.resolveEventName(eventId);
            byte[] logoBytes = loadLogoImage(effectiveLogoUrl);
            if (logoBytes != null) {
                log.info("Logo para fotocheck precargado exitosamente en memoria ({} bytes)", logoBytes.length);
            }

            if (effectivePage.format() != PageFormat.EXACT_SIZE && (grid.columns() <= 0 || grid.rows() <= 0)) {
                throw new BadRequestException("El tamaño del fotocheck excede el área disponible de la página con los márgenes seleccionados.");
            }
            int perPage = effectivePage.format() == PageFormat.EXACT_SIZE ? 1 : Math.max(1, grid.columns() * grid.rows());

            Image sharedLogoImage = null;
            if (logoBytes != null) {
                try {
                    sharedLogoImage = decodeLogoImage(logoBytes);
                    if (sharedLogoImage != null) {
                        float maxLogoW = grid.badgeWidth() * 0.36f;
                        float maxLogoH = grid.badgeHeight() * 0.045f;
                        sharedLogoImage.scaleToFit(maxLogoW, maxLogoH);
                    }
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
                    renderPage(writer.getDirectContent(), config, effectivePage, page, grid,
                            participants.subList(index, Math.min(index + perPage, participants.size())),
                            sharedLogoImage, eventName);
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
            log.error("No se pudo renderizar el PDF de fotochecks", exception);
            throw new BadRequestException("No se pudo renderizar el PDF de fotochecks.");
        }
    }

    private void renderPage(
            PdfContentByte canvas,
            BadgeConfigDTO config,
            PageConfigDTO pageConfig,
            PageDimensions page,
            GridLayout grid,
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants,
            Image sharedLogoImage,
            String eventName
    ) throws Exception {
        boolean exact = pageConfig.format() == PageFormat.EXACT_SIZE;
        float badgeWidth = grid.badgeWidth();
        float badgeHeight = grid.badgeHeight();
        float gap = exact ? 0f : cm(pageConfig.gapCm().floatValue());
        float markLen = exact ? 0f : Math.min(CROP_MARK_LENGTH, Math.max(3f, Math.min(grid.startX(), gap > 0f ? gap * 0.42f : CROP_MARK_LENGTH)));

        for (int index = 0; index < participants.size(); index++) {
            int column = exact ? 0 : index % grid.columns();
            int row = exact ? 0 : index / grid.columns();
            float x = exact ? 0 : grid.startX() + column * (badgeWidth + gap);
            float y = exact ? 0 : page.height() - grid.startYTop() - badgeHeight - row * (badgeHeight + gap);
            renderBadge(canvas, config, participants.get(index), x, y, badgeWidth, badgeHeight, sharedLogoImage, eventName);
            if (!exact && pageConfig.cropMarks()) {
                drawCropMarks(canvas, x, y, badgeWidth, badgeHeight, markLen);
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
            Image sharedLogoImage,
            String eventName
    ) throws Exception {
        float s = Math.min(width / cm(10.5f), height / cm(14.8f));
        float padX = width * 0.08f;

        Color bgColor = color(config.baseStyle().backgroundColor());
        fill(canvas, x, y, width, height, bgColor);

        // ZONA 1 — CABECERA (14.5% altura aprox, alineada 1:1 con BadgeCardPreview)
        float headerHeight = height * 0.145f;
        float headerY = y + height - headerHeight;

        // Doble ranura superior lanyard (píldoras redondeadas #B8C2CC)
        float holeW = width * 0.115f;
        float holeH = Math.max(2.5f, height * 0.011f);
        float holeGap = width * 0.035f;
        float holeY = y + height - height * 0.030f;
        float leftHoleX = x + (width - (2f * holeW + holeGap)) / 2f;
        float rightHoleX = leftHoleX + holeW + holeGap;
        roundFillAndStroke(canvas, leftHoleX, holeY, holeW, holeH, holeH / 2f, color("#B8C2CC"), color("#A3AEB8"), 0.4f);
        roundFillAndStroke(canvas, rightHoleX, holeY, holeW, holeH, holeH / 2f, color("#B8C2CC"), color("#A3AEB8"), 0.4f);

        // Logo personalizado o nombre del evento limpio (sin marca hardcodeada)
        float logoAreaHeight = headerHeight - height * 0.034f;
        if (sharedLogoImage != null) {
            try {
                float logoX = x + padX;
                float logoY = headerY + (logoAreaHeight - sharedLogoImage.getScaledHeight()) / 2f;
                sharedLogoImage.setAbsolutePosition(logoX, logoY);
                canvas.addImage(sharedLogoImage);
            } catch (Exception e) {
                log.warn("No se pudo renderizar el logo en el badge: {}", e.getMessage());
            }
        } else if (eventName != null && !eventName.isBlank()) {
            float brandSize = 10f * s;
            Font eventFont = new Font(HELVETICA_BOLD, brandSize, Font.BOLD, color("#171615"));
            float brandY = headerY + (logoAreaHeight - brandSize * 0.72f) / 2f;
            String fittedEventName = truncateToWidth(eventName.trim(), width - 2f * padX, eventFont, 0f);
            showText(canvas, fittedEventName, x + padX, brandY, eventFont);
        }

        // Línea divisoria inferior de cabecera (#E2DDD2, borde a borde como en Canvas)
        Color borderColor = color("#E2DDD2");
        strokeLine(canvas, x, headerY, x + width, headerY, borderColor, 0.75f);

        // ZONA 5 — FOOTER IDENTIFICATIVO (15% altura total, borde a borde)
        float footerHeight = height * 0.15f;
        float footerY = y;
        String footerColorHex = resolveFooterColor(config, participant);
        Color footerColor = color(footerColorHex);
        fill(canvas, x, footerY, width, footerHeight, footerColor);

        // Slot 5: solo se imprime si el slot está asignado y el participante tiene valor (sin texto inventado)
        String footerKey = config.fixedZones() != null ? config.fixedZones().footerTextField() : null;
        String groupText = (footerKey != null && !footerKey.isBlank()) ? resolveValue(footerKey, participant) : null;
        if (groupText == null || groupText.isBlank()) {
            String fallbackText = config.fixedZones() != null ? config.fixedZones().footerFallbackText() : null;
            if (fallbackText != null && !fallbackText.isBlank()
                    && !"ATTENDEE".equalsIgnoreCase(fallbackText.trim())
                    && !"PARTICIPANTE".equalsIgnoreCase(fallbackText.trim())) {
                groupText = fallbackText;
            }
        }
        if (groupText != null && !groupText.isBlank()) {
            groupText = groupText.toUpperCase(Locale.ROOT).trim();
            Color footerTextColor = resolveFooterTextColor(footerColorHex);
            float footerFontSize = 9.5f * s;
            float charSpacing = 1.4f * s;
            Font footerFont = new Font(HELVETICA_BOLD, footerFontSize, Font.BOLD, footerTextColor);
            String fittedGroup = truncateToWidth(groupText, width * 0.80f, footerFont, charSpacing);
            float footerTextX = x + padX;
            float footerTextY = footerY + (footerHeight - footerFontSize * 0.72f) / 2f;
            showTextWithSpacing(canvas, fittedGroup, footerTextX, footerTextY, footerFont, charSpacing);
        }

        // ZONA 2 — IDENTIDAD PRINCIPAL (Slot 1 y Slot 2)
        float currY = headerY - height * 0.055f;
        String titleKey = config.fixedZones() != null ? config.fixedZones().titleField() : null;
        String titleVal = (titleKey != null && !titleKey.isBlank()) ? resolveValue(titleKey, participant) : null;
        if (titleKey != null && !titleKey.isBlank()) {
            if ("qr".equals(titleKey)) {
                float slotQrSize = Math.min(width * 0.24f, height * 0.16f);
                drawQrBox(canvas, participant.participantId().toString(), x + padX, currY - slotQrSize, slotQrSize, s);
                currY -= (slotQrSize + 8f * s);
            } else if (titleVal != null && !titleVal.isBlank()) {
                float nameFontSize = 18.5f * s;
                Font nameFont = new Font(HELVETICA_BOLD, nameFontSize, Font.BOLD, color("#171615"));
                List<String> nameLines = wrap(titleVal, 2, width * 0.84f, nameFont);
                for (String line : nameLines) {
                    showText(canvas, line, x + padX, currY - nameFontSize * 0.85f, nameFont);
                    currY -= nameFontSize * 1.12f;
                }
            }
        }

        String subtitleKey = config.fixedZones() != null ? config.fixedZones().subtitleField() : null;
        String subVal = (subtitleKey != null && !subtitleKey.isBlank()) ? resolveValue(subtitleKey, participant) : null;
        if (subtitleKey != null && !subtitleKey.isBlank()) {
            if ("qr".equals(subtitleKey)) {
                currY -= 6f * s;
                float slotQrSize = Math.min(width * 0.20f, height * 0.14f);
                drawQrBox(canvas, participant.participantId().toString(), x + padX, currY - slotQrSize, slotQrSize, s);
                currY -= (slotQrSize + 6f * s);
            } else if (subVal != null && !subVal.isBlank()) {
                currY -= 5f * s;
                float docFontSize = 9.5f * s;
                Font docFont = new Font(COURIER, docFontSize, Font.NORMAL, color("#64748B"));
                List<String> docLines = wrap(subVal, 1, width * 0.75f, docFont);
                if (!docLines.isEmpty()) {
                    showText(canvas, docLines.get(0), x + padX, currY - docFontSize * 0.85f, docFont);
                    currY -= docFontSize * 1.30f;
                }
            }
        }

        // ZONA 4 — SLOT 4 (Anclado invariablemente en la esquina inferior derecha sobre el footer)
        float contentBottomY = footerY + footerHeight + height * 0.036f;
        String qrKey = config.fixedZones() != null ? config.fixedZones().qrField() : null;
        boolean hasSlot4 = qrKey != null && !qrKey.isBlank();
        if (hasSlot4) {
            if ("qr".equals(qrKey)) {
                float qrBoxSize = Math.min(width * 0.27f, height * 0.19f);
                float qrBoxX = x + width - padX - qrBoxSize;
                float qrBoxY = contentBottomY;
                drawQrBox(canvas, participant.participantId().toString(), qrBoxX, qrBoxY, qrBoxSize, s);
            } else {
                String slot4Val = resolveValue(qrKey, participant);
                if (slot4Val != null && !slot4Val.isBlank()) {
                    float boxW = width * 0.36f;
                    float boxH = 30f * s;
                    float boxX = x + width - padX - boxW;
                    float boxY = contentBottomY;
                    roundFillAndStroke(canvas, boxX, boxY, boxW, boxH, 5f * s, Color.WHITE, borderColor, 0.75f);
                    Font s4LabelFont = new Font(COURIER, 6.5f * s, Font.BOLD, color("#94A3B8"));
                    Font s4ValFont = new Font(COURIER, 8.5f * s, Font.BOLD, color("#171615"));
                    showText(canvas, truncateToWidth(qrKey.toUpperCase(Locale.ROOT), boxW - 10f * s, s4LabelFont, 0f),
                            boxX + 6f * s, boxY + boxH - 10f * s, s4LabelFont);
                    showText(canvas, truncateToWidth(slot4Val, boxW - 10f * s, s4ValFont, 0f),
                            boxX + 6f * s, boxY + 8f * s, s4ValFont);
                } else {
                    hasSlot4 = false;
                }
            }
        }

        // ZONA 3 — SLOT 3 (Único campo asignado debajo del Slot 2)
        BadgeFieldDTO slot3Field = config.fields().stream()
                .sorted(Comparator.comparingInt(BadgeFieldDTO::order))
                .findFirst()
                .orElse(null);

        if (slot3Field != null && slot3Field.key() != null && !slot3Field.key().isBlank()) {
            currY -= 14f * s;
            if ("qr".equals(slot3Field.key())) {
                float slotQrSize = Math.min(width * 0.24f, height * 0.16f);
                if (currY - slotQrSize >= contentBottomY) {
                    drawQrBox(canvas, participant.participantId().toString(), x + padX, currY - slotQrSize, slotQrSize, s);
                }
            } else {
                String val = resolveValue(slot3Field.key(), participant);
                if ((val == null || val.isBlank()) && slot3Field.fallback() != null && slot3Field.fallback().mode() == FallbackMode.TEXT) {
                    val = slot3Field.fallback().text();
                }
                if (val != null && !val.isBlank()) {
                    float leftBlockWidth = hasSlot4 ? width * 0.46f : width * 0.84f;
                    String labelText = "management.hotelName".equals(slot3Field.key())
                            ? "HOTEL"
                            : ((slot3Field.label() != null && !slot3Field.label().isBlank() ? slot3Field.label() : slot3Field.key())
                                .toUpperCase(Locale.ROOT));
                    float labelSize = 7.5f * s;
                    Font labelFont = new Font(COURIER, labelSize, Font.BOLD, color("#94A3B8"));
                    if (currY - labelSize >= contentBottomY) {
                        showText(canvas, truncateToWidth(labelText, leftBlockWidth, labelFont, 0f),
                                x + padX, currY - labelSize * 0.85f, labelFont);
                        currY -= labelSize * 1.45f;
                    }

                    String display = (slot3Field.prefix() != null ? slot3Field.prefix() : "") + val;
                    if ("management.hotelName".equals(slot3Field.key()) && display.matches("(?i).*\\s+-\\s+Hab[.: ]+.*")) {
                        String[] parts = display.split("(?i)\\s+-\\s+Hab[.: ]+", 2);
                        String hotelName = parts[0].trim();
                        String roomDetail = parts.length > 1 && !parts[1].isBlank() ? "Hab. " + parts[1].trim() : null;

                        float hotelFontSize = 10.5f * s;
                        Font hotelFont = new Font(HELVETICA_BOLD, hotelFontSize, Font.BOLD, color("#171615"));
                        List<String> hotelLines = wrap(hotelName, 2, leftBlockWidth, hotelFont);
                        for (String line : hotelLines) {
                            if (currY - hotelFontSize < contentBottomY) break;
                            showText(canvas, line, x + padX, currY - hotelFontSize * 0.85f, hotelFont);
                            currY -= hotelFontSize * 1.25f;
                        }
                        if (roomDetail != null && currY - (8.5f * s) >= contentBottomY) {
                            float roomFontSize = 8.5f * s;
                            Font roomFont = new Font(HELVETICA, roomFontSize, Font.NORMAL, color("#64748B"));
                            showText(canvas, truncateToWidth(roomDetail, leftBlockWidth, roomFont, 0f),
                                    x + padX, currY - roomFontSize * 0.85f, roomFont);
                        }
                    } else {
                        float valFontSize = 10.5f * s;
                        Font valFont = new Font(HELVETICA_BOLD, valFontSize, Font.BOLD, color("#171615"));
                        List<String> wrapped = wrap(display, Math.min(2, Math.max(1, slot3Field.maxLines())), leftBlockWidth, valFont);
                        for (String line : wrapped) {
                            if (currY - valFontSize < contentBottomY) break;
                            showText(canvas, line, x + padX, currY - valFontSize * 0.85f, valFont);
                            currY -= valFontSize * 1.25f;
                        }
                    }
                }
            }
        }

        // Borde sutil perimetral del fotocheck para delimitación limpia en hojas de impresión
        stroke(canvas, x, y, width, height, borderColor, 0.75f);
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
        return fieldResolver.matchesCondition(participant, condition);
    }

    private String resolveValue(
            String key,
            BadgeParticipantQueryService.BadgeParticipantSnapshot participant
    ) {
        return fieldResolver.resolveValue(key, participant);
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

    Image decodeLogoImage(byte[] logoBytes) {
        if (logoBytes == null || logoBytes.length == 0) {
            return null;
        }
        try {
            return Image.getInstance(logoBytes);
        } catch (Exception directError) {
            try {
                BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(logoBytes));
                if (decoded == null) {
                    log.warn("No se pudo decodificar imagen de logo (ni directa ni vía ImageIO): {}", directError.getMessage());
                    return null;
                }
                try (ByteArrayOutputStream pngOut = new ByteArrayOutputStream()) {
                    ImageIO.write(decoded, "PNG", pngOut);
                    return Image.getInstance(pngOut.toByteArray());
                }
            } catch (Exception fallbackError) {
                log.warn("Falló decodificación/transcodificación del logo para fotocheck: {}", fallbackError.getMessage());
                return null;
            }
        }
    }

    private byte[] loadLogoImage(String logoUrl) {
        if (logoUrl == null || logoUrl.isBlank()) {
            return null;
        }
        if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(logoUrl)) {
            log.warn("URL de logo bloqueada por SafeAssetUrlValidator: {}", logoUrl);
            return null;
        }
        HttpURLConnection httpConn = null;
        try {
            URI uri = URI.create(logoUrl);
            URLConnection conn = uri.toURL().openConnection();
            if (!(conn instanceof HttpURLConnection hConn)) {
                log.warn("Protocolo no HTTP/HTTPS rechazado al descargar logo de '{}'", logoUrl);
                return null;
            }
            httpConn = hConn;
            httpConn.setInstanceFollowRedirects(false);
            httpConn.setConnectTimeout(LOGO_CONNECT_TIMEOUT_MS);
            httpConn.setReadTimeout(LOGO_READ_TIMEOUT_MS);

            int status = httpConn.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                log.warn("Respuesta HTTP no exitosa ({}) al descargar logo de '{}'; redirecciones deshabilitadas",
                        status, logoUrl);
                return null;
            }

            try (InputStream in = httpConn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int total = 0;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_LOGO_BYTES) {
                        log.warn("Logo excede el tamaño máximo permitido ({} bytes): {}", MAX_LOGO_BYTES, logoUrl);
                        return null;
                    }
                    out.write(buffer, 0, read);
                }
                return out.toByteArray();
            }
        } catch (Exception e) {
            log.warn("No se pudo descargar el logo para el fotocheck desde '{}': {}", logoUrl, e.getMessage());
            return null;
        } finally {
            if (httpConn != null) {
                httpConn.disconnect();
            }
        }
    }

    private void drawQrBox(PdfContentByte canvas, String value, float boxX, float boxY, float boxSize, float scale) throws Exception {
        roundFillAndStroke(canvas, boxX, boxY, boxSize, boxSize, 6f * scale, Color.WHITE, color("#E2DDD2"), 0.75f);
        float innerSize = boxSize * 0.80f;
        float innerX = boxX + (boxSize - innerSize) / 2f;
        float innerY = boxY + (boxSize - innerSize) / 2f;

        BitMatrix matrix = new MultiFormatWriter().encode(value, BarcodeFormat.QR_CODE, 240, 240,
                Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                        EncodeHintType.MARGIN, 1));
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
        Image image = Image.getInstance(png);
        image.scaleAbsolute(innerSize, innerSize);
        image.setAbsolutePosition(innerX, innerY);
        canvas.addImage(image);
    }

    private List<String> wrap(String value, int maxLines, float maxWidth, Font font) {
        List<String> lines = new ArrayList<>();
        if (value == null || value.isBlank() || maxLines <= 0) {
            return lines;
        }
        BaseFont bf = font.getBaseFont();
        float fontSize = font.getSize();
        String[] words = value.trim().split("\\s+");
        StringBuilder current = new StringBuilder();
        int wordIdx = 0;

        while (wordIdx < words.length && lines.size() < maxLines) {
            String word = words[wordIdx];
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (bf.getWidthPoint(candidate, fontSize) <= maxWidth) {
                current.setLength(0);
                current.append(candidate);
                wordIdx++;
            } else if (current.isEmpty()) {
                // La palabra sola es más larga que maxWidth: recortar por caracteres
                String truncated = truncateToWidth(word, maxWidth, font, 0f);
                lines.add(truncated);
                wordIdx++;
            } else {
                lines.add(current.toString());
                current.setLength(0);
            }
        }

        if (!current.isEmpty() && lines.size() < maxLines) {
            lines.add(current.toString());
        } else if (wordIdx < words.length && !lines.isEmpty()) {
            int lastIdx = lines.size() - 1;
            lines.set(lastIdx, truncateToWidth(lines.get(lastIdx) + " " + words[wordIdx], maxWidth, font, 0f));
        }

        return lines;
    }

    private String truncateToWidth(String text, float maxWidth, Font font, float charSpacing) {
        if (text == null || text.isEmpty()) return "";
        BaseFont bf = font.getBaseFont();
        float fontSize = font.getSize();
        if (measureWidth(bf, text, fontSize, charSpacing) <= maxWidth) {
            return text;
        }
        String trimmed = text;
        while (trimmed.length() > 1 && measureWidth(bf, trimmed + "…", fontSize, charSpacing) > maxWidth) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed + "…";
    }

    private float measureWidth(BaseFont bf, String text, float fontSize, float charSpacing) {
        float base = bf.getWidthPoint(text, fontSize);
        if (charSpacing > 0f && text.length() > 1) {
            return base + charSpacing * (text.length() - 1);
        }
        return base;
    }

    private void drawCropMarks(PdfContentByte canvas, float x, float y, float width, float height, float markLen) {
        canvas.saveState();
        canvas.setLineWidth(0.35f);
        canvas.setColorStroke(Color.DARK_GRAY);
        canvas.moveTo(x - markLen, y);
        canvas.lineTo(x, y);
        canvas.moveTo(x, y - markLen);
        canvas.lineTo(x, y);
        canvas.moveTo(x + width, y);
        canvas.lineTo(x + width + markLen, y);
        canvas.moveTo(x + width, y - markLen);
        canvas.lineTo(x + width, y);
        canvas.moveTo(x - markLen, y + height);
        canvas.lineTo(x, y + height);
        canvas.moveTo(x, y + height);
        canvas.lineTo(x, y + height + markLen);
        canvas.moveTo(x + width, y + height);
        canvas.lineTo(x + width + markLen, y + height);
        canvas.moveTo(x + width, y + height);
        canvas.lineTo(x + width, y + height + markLen);
        canvas.stroke();
        canvas.restoreState();
    }

    private GridLayout computeGridLayout(BadgeConfigDTO config, PageConfigDTO pageConfig, PageDimensions page) {
        float rawW = cm(config.badge().widthCm().floatValue());
        float rawH = cm(config.badge().heightCm().floatValue());
        if (pageConfig.format() == PageFormat.EXACT_SIZE) {
            return new GridLayout(1, 1, rawW, rawH, 0f, 0f);
        }

        float margin = cm(pageConfig.marginCm().floatValue());
        float gap = cm(pageConfig.gapCm().floatValue());
        float availW = page.width() - 2f * margin;
        float availH = page.height() - 2f * margin;
        if (availW <= 0f || availH <= 0f) {
            return new GridLayout(0, 0, rawW, rawH, margin, margin);
        }

        int strictCols = fitCount(availW, rawW, gap);
        int strictRows = fitCount(availH, rawH, gap);
        int nominalCols = fitCount(page.width() + cm(0.4f), rawW, 0f);
        int nominalRows = fitCount(page.height() + cm(0.4f), rawH, 0f);

        int cols = strictCols;
        if (nominalCols > strictCols && nominalCols > 0) {
            float cellW = (availW - (nominalCols - 1) * gap) / nominalCols;
            if (cellW >= rawW * 0.80f) {
                cols = nominalCols;
            }
        }

        int rows = strictRows;
        if (nominalRows > strictRows && nominalRows > 0) {
            float cellH = (availH - (nominalRows - 1) * gap) / nominalRows;
            if (cellH >= rawH * 0.80f) {
                rows = nominalRows;
            }
        }

        if (cols <= 0 || rows <= 0) {
            return new GridLayout(0, 0, rawW, rawH, margin, margin);
        }

        float maxCellW = (availW - (cols - 1) * gap) / cols;
        float maxCellH = (availH - (rows - 1) * gap) / rows;
        if (maxCellW <= 0f || maxCellH <= 0f) {
            return new GridLayout(0, 0, rawW, rawH, margin, margin);
        }

        float cellScale = Math.min(1.0f, Math.min(maxCellW / rawW, maxCellH / rawH));
        float effectiveW = rawW * cellScale;
        float effectiveH = rawH * cellScale;
        float totalGridW = cols * effectiveW + (cols - 1) * gap;
        float totalGridH = rows * effectiveH + (rows - 1) * gap;
        float startX = (page.width() - totalGridW) / 2f;
        float startYTop = (page.height() - totalGridH) / 2f;

        return new GridLayout(cols, rows, effectiveW, effectiveH, startX, startYTop);
    }

    private int fitCount(float available, float item, float gap) {
        if (available <= 0f || item <= 0f) return 0;
        return Math.max(0, (int) Math.floor((available + gap + 0.001f) / (item + gap)));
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

    private static void roundFillAndStroke(
            PdfContentByte canvas,
            float x,
            float y,
            float width,
            float height,
            float radius,
            Color fillColor,
            Color strokeColor,
            float lineWidth
    ) {
        canvas.saveState();
        canvas.setColorFill(fillColor);
        canvas.setColorStroke(strokeColor);
        canvas.setLineWidth(lineWidth);
        canvas.roundRectangle(x, y, width, height, radius);
        canvas.fillStroke();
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
        showTextWithSpacing(canvas, value, x, y, font, 0f);
    }

    private static void showTextWithSpacing(PdfContentByte canvas, String value, float x, float y, Font font, float charSpacing) {
        canvas.beginText();
        canvas.setFontAndSize(font.getBaseFont(), font.getSize());
        canvas.setColorFill(font.getColor());
        if (charSpacing != 0f) {
            canvas.setCharacterSpacing(charSpacing);
        }
        canvas.showTextAligned(Element.ALIGN_LEFT, value, x, y, 0);
        if (charSpacing != 0f) {
            canvas.setCharacterSpacing(0f);
        }
        canvas.endText();
    }

    private static BaseFont createFont(String classpathResource) {
        try (InputStream is = BadgePdfRendererService.class.getResourceAsStream(classpathResource)) {
            if (is == null) {
                throw new IllegalStateException("Recurso de fuente PDF no encontrado: " + classpathResource);
            }
            byte[] ttfBytes = is.readAllBytes();
            return BaseFont.createFont(classpathResource, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, ttfBytes, null);
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo cargar la fuente PDF Unicode: " + classpathResource, exception);
        }
    }

    private record PageDimensions(float width, float height) {}

    private record GridLayout(int columns, int rows, float badgeWidth, float badgeHeight, float startX, float startYTop) {}
}
