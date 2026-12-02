package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.Image;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.sun.net.httpserver.HttpServer;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.fotochecks.dtos.BadgeBaseStyleDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeConditionDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeFieldDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeFixedZonesDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeHeaderDTO;
import com.zendov.modulos.fotochecks.dtos.BadgePreset;
import com.zendov.modulos.fotochecks.dtos.BadgeSizeDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeVariantDTO;
import com.zendov.modulos.fotochecks.dtos.ColorRuleOperator;
import com.zendov.modulos.fotochecks.dtos.FallbackMode;
import com.zendov.modulos.fotochecks.dtos.FieldFallbackDTO;
import com.zendov.modulos.fotochecks.dtos.PageConfigDTO;
import com.zendov.modulos.fotochecks.dtos.PageFormat;
import com.zendov.modulos.fotochecks.dtos.PageOrientation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BadgePdfRendererServiceTest {

    @Mock
    private BadgeConfigService badgeConfigService;

    private BadgePdfRendererService service;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new BadgePdfRendererService(badgeConfigService);
    }

    @Test
    @DisplayName("Renderiza PDF con participantes sin lanzar excepción y actualiza progreso")
    void testRenderConParticipantes() {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        PageConfigDTO pageConfig = new PageConfigDTO(
                PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.valueOf(0.5), BigDecimal.valueOf(0.2), true
        );

        when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(null);

        BadgeParticipantQueryService.BadgeParticipantSnapshot p1 = new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                UUID.randomUUID(), "Grupo VIP", "Hotel Sol", "101",
                objectMapper.createObjectNode().put("fullName", "Juan Perez")
        );

        AtomicInteger lastProgress = new AtomicInteger();
        byte[] pdf = service.render(eventId, config, pageConfig, List.of(p1), lastProgress::set);

        assertThat(pdf).isNotNull();
        assertThat(pdf.length).isGreaterThan(0);
        assertThat(lastProgress.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Lanza BadRequestException amigable cuando participants está vacío")
    void testRenderVacio() {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        PageConfigDTO pageConfig = new PageConfigDTO(
                PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.valueOf(0.5), BigDecimal.valueOf(0.2), true
        );

        assertThatThrownBy(() -> service.render(eventId, config, pageConfig, List.of()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("No se encontraron participantes registrados para generar los fotochecks.");
    }

    @Test
    @DisplayName("Imposición A6 en A4 con margen 1.0 cm y separación 0.5 cm acomoda 4 fotochecks en 1 página")
    void testImposicionA6EnA4ConMargenes() throws Exception {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        PageConfigDTO pageConfig = new PageConfigDTO(
                PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.valueOf(1.0), BigDecimal.valueOf(0.5), true
        );
        when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(null);

        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> fourParticipants = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            fourParticipants.add(new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                    UUID.randomUUID(), "VIP", "Hotel Sol", "10" + i,
                    objectMapper.createObjectNode().put("nombres", "Ana " + i).put("apellidos", "Torres")
            ));
        }

        byte[] pdf = service.render(eventId, config, pageConfig, fourParticipants);
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("Resuelve nombre_s + apellidos, aplica variante de color y omite fallback PARTICIPANTE si slot 5 está vacío")
    void testResuelveNombreCompletoYAplicaVarianteSinFallbackParticipante() throws Exception {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = new BadgeConfigDTO(
                2,
                "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.A6, BigDecimal.valueOf(10.5), BigDecimal.valueOf(14.8)),
                new BadgeHeaderDTO(null, true),
                new BadgeFixedZonesDTO("fullName", "documentNumber", "qr", "management.groupName", ""),
                List.of(
                        new BadgeFieldDTO("management.hotelName", "Hotel", "", 1,
                                BigDecimal.valueOf(11.0), true, 2, new FieldFallbackDTO(FallbackMode.HIDE, null))
                ),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                List.of(
                        new BadgeVariantDTO("v-peru", "País - Perú",
                                new BadgeConditionDTO("pais", ColorRuleOperator.EQUALS, "Perú"), "#059669")
                )
        );
        PageConfigDTO pageConfig = new PageConfigDTO(
                PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.valueOf(1.0), BigDecimal.valueOf(0.5), true
        );
        when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(null);

        BadgeParticipantQueryService.BadgeParticipantSnapshot p = new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                UUID.randomUUID(),
                null,
                "Sonesta",
                "301",
                objectMapper.createObjectNode()
                        .put("nombre_s", "Pedro")
                        .put("apellidos", "Rojas Nina")
                        .put("nroDocumento", "55443322")
                        .put("pais", "Perú")
        );

        byte[] pdf = service.render(eventId, config, pageConfig, List.of(p));
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            String text = extractor.getTextFromPage(1);
            assertThat(text).contains("Pedro Rojas Nina");
            assertThat(text).contains("DNI 55443322");
            assertThat(text).contains("Sonesta");
            assertThat(text).doesNotContain("PARTICIPANTE");
            assertThat(text).doesNotContain("ATTENDEE");

            String contentStream = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
            // Color #059669 => RGB (5/255=0.0196, 150/255=0.5882, 105/255=0.4117)
            assertThat(contentStream).contains("0.0196");
            assertThat(contentStream).contains("0.5882");
        }
    }

    @Test
    @DisplayName("Soporta EXACT_SIZE, LETTER, A3, orientación LANDSCAPE, multipágina y rechaza overflow")
    void testPageFormatsOrientationsMultipageAndOverflow() throws Exception {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(null);

        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> twoParticipants = List.of(
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        UUID.randomUUID(), "VIP", "Hotel", "1", objectMapper.createObjectNode().put("fullName", "Uno")),
                new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                        UUID.randomUUID(), "VIP", "Hotel", "2", objectMapper.createObjectNode().put("fullName", "Dos"))
        );

        // EXACT_SIZE -> 1 por página, dimensiones exactas 10.5cm x 14.8cm
        byte[] exactPdf = service.render(eventId, config,
                new PageConfigDTO(PageFormat.EXACT_SIZE, PageOrientation.PORTRAIT, BigDecimal.ONE, BigDecimal.ZERO, false),
                twoParticipants);
        try (PdfReader reader = new PdfReader(exactPdf)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            Rectangle rect = reader.getPageSize(1);
            assertThat(rect.getWidth()).isBetween(297f, 298.5f);
            assertThat(rect.getHeight()).isBetween(419f, 420.5f);
        }

        // LETTER + A3 LANDSCAPE
        byte[] letterLandscape = service.render(eventId, config,
                new PageConfigDTO(PageFormat.LETTER, PageOrientation.LANDSCAPE, BigDecimal.ONE, BigDecimal.valueOf(0.3), true),
                twoParticipants);
        try (PdfReader reader = new PdfReader(letterLandscape)) {
            Rectangle rect = reader.getPageSize(1);
            assertThat(rect.getWidth()).isGreaterThan(rect.getHeight());
        }

        byte[] a3Landscape = service.render(eventId, config,
                new PageConfigDTO(PageFormat.A3, PageOrientation.LANDSCAPE, BigDecimal.ONE, BigDecimal.valueOf(0.5), true),
                twoParticipants);
        try (PdfReader reader = new PdfReader(a3Landscape)) {
            Rectangle rect = reader.getPageSize(1);
            assertThat(rect.getWidth()).isGreaterThan(rect.getHeight());
        }

        // Multipágina (>4 A6 en A4 Portrait => 2 páginas)
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> fiveParticipants = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            fiveParticipants.add(new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                    UUID.randomUUID(), "VIP", "Hotel", "10" + i,
                    objectMapper.createObjectNode().put("fullName", "Participante " + i)));
        }
        byte[] multiPagePdf = service.render(eventId, config,
                new PageConfigDTO(PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.ONE, BigDecimal.valueOf(0.5), true),
                fiveParticipants);
        try (PdfReader reader = new PdfReader(multiPagePdf)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
        }

        // Overflow (badge demasiado grande para A4)
        BadgeConfigDTO oversized = new BadgeConfigDTO(
                2, "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.CUSTOM, BigDecimal.valueOf(25.0), BigDecimal.valueOf(30.0)),
                new BadgeHeaderDTO(null, true),
                BadgeFixedZonesDTO.defaultUniverseConference(),
                List.of(), BadgeBaseStyleDTO.defaultUniverseConference(), List.of()
        );
        assertThatThrownBy(() -> service.render(eventId, oversized,
                new PageConfigDTO(PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.ONE, BigDecimal.ZERO, true),
                twoParticipants))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("excede el área disponible");
    }

    @Test
    @DisplayName("Soporta CONTAINS, FallbackMode.TEXT, Unicode embebido, fallback limpio de evento, QR en slots y Slot 4 no-QR")
    void testContainsFallbackUnicodeCleanEventFallbackAndCustomSlots() throws Exception {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = new BadgeConfigDTO(
                2,
                "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.A6, BigDecimal.valueOf(10.5), BigDecimal.valueOf(14.8)),
                new BadgeHeaderDTO(null, true),
                new BadgeFixedZonesDTO("fullName", "", "documentNumber", "management.groupName", ""),
                List.of(
                        new BadgeFieldDTO("management.hotelName", "Hotel", "", 1,
                                BigDecimal.valueOf(11.0), true, 2, new FieldFallbackDTO(FallbackMode.TEXT, "Sin hotel asignado")),
                        new BadgeFieldDTO("qr", "QR secundario", "", 2,
                                BigDecimal.valueOf(11.0), true, 1, new FieldFallbackDTO(FallbackMode.HIDE, null))
                ),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                List.of(
                        new BadgeVariantDTO("v-contains", "País parcial",
                                new BadgeConditionDTO("pais", ColorRuleOperator.CONTAINS, "Per"), "#059669")
                )
        );
        PageConfigDTO pageConfig = new PageConfigDTO(
                PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.ONE, BigDecimal.valueOf(0.5), true
        );
        when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(null);
        when(badgeConfigService.resolveEventName(eventId)).thenReturn("Campamento Ozar 2027");

        BadgeParticipantQueryService.BadgeParticipantSnapshot p = new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                UUID.randomUUID(),
                "Staff",
                null,
                null,
                objectMapper.createObjectNode()
                        .put("nombres", "José María")
                        .put("apellidos", "Peña Ñandú")
                        .put("nroDocumento", "55443322")
                        .put("pais", "Perú")
        );

        byte[] pdf = service.render(eventId, config, pageConfig, List.of(p));
        try (PdfReader reader = new PdfReader(pdf)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("Campamento Ozar 2027");
            assertThat(text).doesNotContain("UNIVERSE '26");
            assertThat(text).contains("José María");
            assertThat(text).contains("Peña Ñandú");
            assertThat(text).contains("Sin hotel asignado");
            assertThat(text).contains("DNI 55443322");

            String contentStream = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
            assertThat(contentStream).contains("0.0196");
        }

        // Además valida Slot 3 como QR + Unicode € / Übung en Slot 1 sin excepción
        BadgeConfigDTO qrSlot3Config = new BadgeConfigDTO(
                2,
                "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.A6, BigDecimal.valueOf(10.5), BigDecimal.valueOf(14.8)),
                new BadgeHeaderDTO(null, true),
                new BadgeFixedZonesDTO("fullName", "qr", "documentNumber", "management.groupName", ""),
                List.of(new BadgeFieldDTO("qr", "Código QR", "", 1,
                        BigDecimal.valueOf(11.0), true, 1, new FieldFallbackDTO(FallbackMode.HIDE, null))),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                List.of()
        );
        BadgeParticipantQueryService.BadgeParticipantSnapshot euroParticipant = new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                UUID.randomUUID(), "Ponente", "Hotel Gran Conquistador Internacional", "402",
                objectMapper.createObjectNode().put("fullName", "Ñandú Übung € 100").put("nroDocumento", "99887766")
        );
        byte[] qrSlot3Pdf = service.render(eventId, qrSlot3Config, pageConfig, List.of(euroParticipant));
        try (PdfReader reader = new PdfReader(qrSlot3Pdf)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("Ñandú Übung € 100");
            assertThat(text).contains("DNI 99887766");
        }
    }

    @Test
    @DisplayName("Decodifica imágenes WebP VP8L y VP8 vía ImageIO TwelveMonkeys y rechaza bytes corruptos")
    void testDecodeLogoImageSupportsWebPAndRejectsCorruptBytes() {
        byte[] vp8lBytes = Base64.getDecoder().decode("UklGRh4AAABXRUJQVlA4TBEAAAAvAAAAAAfQ//73v/+BiOh/AAA=");
        byte[] vp8Bytes = Base64.getDecoder().decode("UklGRiQAAABXRUJQVlA4IBgAAAAwAQCdASoBAAEAAwA0JaQAA3AA/vuUAAA=");

        Image vp8lImg = service.decodeLogoImage(vp8lBytes);
        assertThat(vp8lImg).isNotNull();

        Image vp8Img = service.decodeLogoImage(vp8Bytes);
        assertThat(vp8Img).isNotNull();

        assertThat(service.decodeLogoImage(new byte[0])).isNull();
        assertThat(service.decodeLogoImage("not-an-image".getBytes(StandardCharsets.UTF_8))).isNull();
    }

    @Test
    @DisplayName("SafeAssetUrlValidator bloquea URL de logo no confiable antes de descargar")
    void testSafeAssetUrlValidatorBlocksUnsafeLogoUrl() {
        UUID eventId = UUID.randomUUID();
        SafeAssetUrlValidator urlValidator = mock(SafeAssetUrlValidator.class);
        BadgePdfRendererService securedRenderer = new BadgePdfRendererService(badgeConfigService, urlValidator);

        String blockedUrl = "http://169.254.169.254/latest/meta-data/logo.png";
        when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(blockedUrl);
        when(badgeConfigService.resolveEventName(eventId)).thenReturn("Evento Seguro");
        when(urlValidator.isValid(blockedUrl)).thenReturn(false);

        BadgeParticipantQueryService.BadgeParticipantSnapshot p = new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                UUID.randomUUID(), "VIP", "Hotel Sol", "101",
                objectMapper.createObjectNode().put("fullName", "Usuario Seguro")
        );

        byte[] pdf = securedRenderer.render(
                eventId,
                BadgeConfigDTO.defaultUniverseConference(),
                new PageConfigDTO(PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.ONE, BigDecimal.ZERO, true),
                List.of(p)
        );

        assertThat(pdf).isNotEmpty();
        verify(urlValidator).isValid(blockedUrl);
    }

    @Test
    @DisplayName("S-07: Deshabilita redirecciones HTTP (302) al descargar el logo y rechaza respuestas no-200")
    void testLoadLogoDoesNotFollowHttpRedirects() throws Exception {
        AtomicInteger redirectEndpointHits = new AtomicInteger(0);
        AtomicInteger targetEndpointHits = new AtomicInteger(0);

        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(img, "PNG", pngOut);
        byte[] validPng = pngOut.toByteArray();

        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        try {
            int port = server.getAddress().getPort();
            String targetUrl = "http://127.0.0.1:" + port + "/internal-target.png";
            String redirectUrl = "http://127.0.0.1:" + port + "/logo-redirect.png";
            String okUrl = "http://127.0.0.1:" + port + "/logo-ok.png";

            server.createContext("/logo-redirect.png", exchange -> {
                redirectEndpointHits.incrementAndGet();
                exchange.getResponseHeaders().add("Location", targetUrl);
                exchange.sendResponseHeaders(302, -1);
                exchange.close();
            });
            server.createContext("/internal-target.png", exchange -> {
                targetEndpointHits.incrementAndGet();
                exchange.sendResponseHeaders(200, validPng.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(validPng);
                }
                exchange.close();
            });
            server.createContext("/logo-ok.png", exchange -> {
                exchange.sendResponseHeaders(200, validPng.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(validPng);
                }
                exchange.close();
            });
            server.start();

            UUID eventId = UUID.randomUUID();
            SafeAssetUrlValidator urlValidator = mock(SafeAssetUrlValidator.class);
            when(urlValidator.isValid(redirectUrl)).thenReturn(true);
            when(urlValidator.isValid(okUrl)).thenReturn(true);

            BadgePdfRendererService renderer = new BadgePdfRendererService(badgeConfigService, urlValidator);
            BadgeParticipantQueryService.BadgeParticipantSnapshot p = new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                    UUID.randomUUID(), "VIP", "Hotel Sol", "101",
                    objectMapper.createObjectNode().put("fullName", "Usuario Redireccion")
            );
            PageConfigDTO pageConfig = new PageConfigDTO(
                    PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.ONE, BigDecimal.ZERO, true);

            when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(redirectUrl);
            when(badgeConfigService.resolveEventName(eventId)).thenReturn("Evento S-07");

            byte[] pdfAfterRedirect = renderer.render(
                    eventId, BadgeConfigDTO.defaultUniverseConference(), pageConfig, List.of(p));
            assertThat(pdfAfterRedirect).isNotEmpty();
            assertThat(redirectEndpointHits.get()).isEqualTo(1);
            assertThat(targetEndpointHits.get()).isEqualTo(0);

            when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(okUrl);
            byte[] pdfWithDirectLogo = renderer.render(
                    eventId, BadgeConfigDTO.defaultUniverseConference(), pageConfig, List.of(p));
            assertThat(pdfWithDirectLogo).isNotEmpty();
            assertThat(targetEndpointHits.get()).isEqualTo(0);

            for (int code : List.of(301, 307, 308)) {
                String path = "/redirect-" + code + ".png";
                String url = "http://127.0.0.1:" + port + path;
                when(urlValidator.isValid(url)).thenReturn(true);
                server.createContext(path, exchange -> {
                    exchange.getResponseHeaders().add("Location", targetUrl);
                    exchange.sendResponseHeaders(code, -1);
                    exchange.close();
                });
                when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(url);
                byte[] pdf = renderer.render(
                        eventId, BadgeConfigDTO.defaultUniverseConference(), pageConfig, List.of(p));
                assertThat(pdf).isNotEmpty();
                assertThat(targetEndpointHits.get()).isEqualTo(0);
            }
        } finally {
            server.stop(0);
        }
    }
}
