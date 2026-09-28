package com.goodNews.genesis.modulos.boletos.services;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.boletos.dtos.BoletoParticipanteDTO;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.goodNews.genesis.shared.services.EmailWithAttachmentService;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class BoletoService {

    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final QrGeneratorService qrGeneratorService;
    private final EmailWithAttachmentService emailWithAttachmentService;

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

    private static final String AVISO_SEGURIDAD =
            "*Recuerda: Tu código QR es lo más\nimportante de tu boleto.\nCuídalo, no lo publiques ni\nlo compartas con nadie.";
    private static final String PIE_LEGAL =
            "Conserve su boleto. Este documento es su identificación en el evento.";
    private static final String TERMINOS_INTRO =
            "¡Hola, felicitaciones! Tu inscripción ha sido confirmada. " +
            "Como todo en esta vida tiene sus reglas, aquí te mostramos las de este boleto " +
            "(Léelas todas y no te aburras):";
    private static final String TERMINOS_TEXTO =
            "• Joinnus, o sea nosotros, vende o emite esta entrada a nombre del organizador del evento.\n" +
            "• No somos responsables de lo que suceda antes, durante o después del evento al que vayas.\n" +
            "• En caso de cancelación o reprogramación del evento, la organización IYF Perú es el único responsable de la devolución del dinero de las entradas.\n" +
            "• Los organizadores siempre tienen la última palabra en cuanto al ingreso al evento. O sea, se reservan el derecho de admisión y permanencia.\n" +
            "• En todo evento hay un control de seguridad en el que se te pedirá que no ingreses objetos que puedan considerarse peligrosos: alimentos, bebidas, cámaras fotográficas, dispositivos de filmación.\n" +
            "• Prohibido ingresar dispositivos pirotécnicos, sustancias inflamables o corrosivas.\n" +
            "• Prohibido el uso de pintura facial, prendas o accesorios que dificulten la identificación.\n" +
            "• Prohibido introducir, vender o encontrarse bajo los efectos de bebidas alcohólicas, estupefacientes, psicotrópicos o sustancias análogas.";

    private static final String PATH_LOGO        = "static/imagenes/logo-iyg.png";
    private static final String PATH_FONDO_WC    = "static/imagenes/fondo-wc.png";

    public void enviarBoletoIndividual(UUID participanteId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Participante no encontrado: " + participanteId));

        validarEventoConBoletos();

        if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO
                && participante.getEstadoGeneral() != EstadoGeneralEnum.COMPLETADO) {
            throw new IllegalStateException(
                    "El participante con documento '" + participante.getIdentificador() +
                    "' no tiene estado CONFIRMADO o COMPLETADO. Estado actual: " + participante.getEstadoGeneral());
        }

        BoletoParticipanteDTO dto = mapearADto(participante);
        byte[] pdfBytes = construirPdf(dto);

        emailWithAttachmentService.sendEmailWithPdf(
                participante.getEmail(),
                "Tu boleto — " + dto.nombreEvento(),
                construirCuerpoCorreo(dto),
                pdfBytes,
                dto.nombreArchivoPdf()
        );

        log.info("Boleto enviado exitosamente a: {} ({})", participante.getEmail(), participante.getIdentificador());
    }

    public byte[] generarPdfParticipante(UUID participanteId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Participante no encontrado: " + participanteId));

        return construirPdf(mapearADto(participante));
    }

    private void validarEventoConBoletos() {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            return;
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
                evento
        );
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
            byte[] qrBytes     = qrGeneratorService.generarQr(dto.id().toString());
            String qrBase64    = Base64.getEncoder().encodeToString(qrBytes);
            String fondoBase64 = cargarBase64(PATH_FONDO_WC);

            String html = renderizarHtml(dto, qrBase64, fondoBase64);
            return htmlAPdf(html);

        } catch (Exception e) {
            log.error("Error generando PDF para {}: {}", dto.nroDocumento(), e.getMessage(), e);
            throw new RuntimeException("Error al generar el PDF del boleto", e);
        }
    }

    private String renderizarHtml(BoletoParticipanteDTO dto, String qrBase64, String fondoWcBase64) {
        Context ctx = new Context();
        ctx.setVariable("dto",           dto);
        ctx.setVariable("qrBase64",      qrBase64);
        ctx.setVariable("fondoWcBase64", fondoWcBase64);
        return BOLETO_TEMPLATE_ENGINE.process("boletos/boleto", ctx);
    }

    private byte[] htmlAPdf(String html) throws Exception {
        html = html.replace("\uFEFF", "").trim();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PdfRendererBuilder builder = new PdfRendererBuilder();
        builder.useFastMode();
        builder.withHtmlContent(html, null);
        builder.toStream(baos);
        builder.run();
        return baos.toByteArray();
    }

    private String cargarBase64(String path) {
        try {
            ClassPathResource resource = new ClassPathResource(path);
            if (resource.exists()) {
                try (InputStream is = resource.getInputStream()) {
                    return Base64.getEncoder().encodeToString(is.readAllBytes());
                }
            }
            log.warn("Recurso no encontrado en classpath: {}", path);
        } catch (IOException e) {
            log.warn("No se pudo cargar recurso '{}': {}", path, e.getMessage());
        }
        return "";
    }

    private String construirCuerpoCorreo(BoletoParticipanteDTO dto) {
        return """
                <!DOCTYPE html>
                <html lang="es">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Tu boleto — World Camp 2027</title>
                </head>
                
                <body style="
                    margin:0;
                    padding:0;
                    background:#f5f5f5;
                    font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Helvetica,Arial,sans-serif;
                ">
                
                <table width="100%%" cellpadding="0" cellspacing="0" border="0">
                <tr>
                <td align="center" style="padding:48px 24px;">
                
                <table width="620" cellpadding="0" cellspacing="0" border="0" style="
                    background:#ffffff;
                ">
                
                    <!-- Logo -->
                    <tr>
                        <td align="center" style="padding:48px 48px 0;">
                            <p style="
                                margin:0;
                                font-size:12px;
                                font-weight:700;
                                color:#9ca3af;
                                letter-spacing:2px;
                                text-transform:uppercase;
                            ">
                                IYF Perú
                            </p>
                        </td>
                    </tr>
                
                    <!-- Saludo -->
                    <tr>
                        <td align="center" style="padding:48px 56px 0;">
                            <p style="
                                margin:0;
                                font-size:18px;
                                color:#6b7280;
                                font-weight:400;
                            ">
                                Hola, <strong style="color:#111827;">%s</strong>
                            </p>
                        </td>
                    </tr>
                
                    <!-- Título principal -->
                    <tr>
                        <td align="center" style="padding:24px 56px 0;">
                            <h1 style="
                                margin:0;
                                font-family:Georgia,'Times New Roman',serif;
                                font-size:56px;
                                line-height:1.15;
                                font-weight:500;
                                color:#111827;
                                letter-spacing:-1.5px;
                            ">
                                Tu boleto para<br>
                                World Camp 2027
                            </h1>
                        </td>
                    </tr>
                
                    <!-- Descripción -->
                    <tr>
                        <td align="center" style="padding:32px 80px 0;">
                            <p style="
                                margin:0;
                                font-size:18px;
                                line-height:1.9;
                                color:#6b7280;
                                font-weight:400;
                            ">
                                Tu registro ha sido confirmado.
                                Adjuntamos tu boleto oficial para el ingreso al evento.
                            </p>
                        </td>
                    </tr>
                
                    <!-- Tarjeta Paso a Paso -->
                    <tr>
                        <td style="padding:56px;">
                            <table width="100%%" cellpadding="0" cellspacing="0" border="0"
                            style="
                                background:#f7f7f7;
                                border-radius:24px;
                            ">
                                <tr>
                                    <td style="padding:48px;">
                                        <p style="
                                            margin:0;
                                            font-size:12px;
                                            text-transform:uppercase;
                                            letter-spacing:2px;
                                            color:#9ca3af;
                                            font-weight:600;
                                        ">
                                            Qué hacer
                                        </p>
                
                                        <!-- Paso 1 -->
                                        <p style="
                                            margin:24px 0 0;
                                            font-size:28px;
                                            color:#111827;
                                            font-weight:700;
                                        ">
                                            01
                                        </p>
                                        <p style="
                                            margin:1px 0 0;
                                            font-size:15px;
                                            color:#6b7280;
                                            line-height:1.6;
                                        ">
                                            Descarga tu boleto PDF
                                        </p>
                
                                        <!-- Paso 2 -->
                                        <p style="
                                            margin:10px 0 0;
                                            font-size:28px;
                                            color:#111827;
                                            font-weight:700;
                                        ">
                                            02
                                        </p>
                                        <p style="
                                            margin: 0 0;
                                            font-size:15px;
                                            color:#6b7280;
                                            line-height:1.6;
                                        ">
                                            Preséntalo digital o impreso
                                        </p>
                
                                        <!-- Paso 3 -->
                                        <p style="
                                            margin:10px 0 0;
                                            font-size:28px;
                                            color:#111827;
                                            font-weight:700;
                                        ">
                                            03
                                        </p>
                                        <p style="
                                            margin:0px 0 0;
                                            font-size:15px;
                                            color:#6b7280;
                                            line-height:1.6;
                                        ">
                                            Disfruta del evento
                                        </p>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                
                    <!-- Footer -->
                    <tr>
                        <td align="center" style="padding:32px 56px 56px;">
                            <p style="
                                margin:0;
                                font-size:14px;
                                color:#9ca3af;
                                letter-spacing:.3px;
                            ">
                                World Camp 2027
                            </p>
                
                            <p style="
                                margin:10px 0 0;
                                font-size:13px;
                                color:#c0c4cc;
                            ">
                                International Youth Fellowship
                            </p>
                        </td>
                    </tr>
                
                </table>
                
                </td>
                </tr>
                </table>
                
                </body>
                </html>
                """.formatted(
                dto.nombreEvento(),
                dto.nombreCompleto(),
                dto.fechasEvento(),
                dto.lugarEvento(),
                dto.tipoDocumento(),
                dto.nroDocumento(),
                dto.sede()
        );
    }
}
