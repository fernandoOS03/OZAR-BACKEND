package com.goodNews.genesis.modulos.boletos.services;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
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
     * Valida los requisitos para la emisión del boleto individual y retorna los bytes del PDF.
     * Nota: El envío de correos ha sido desacoplado y es responsabilidad del módulo de notificaciones.
     *
     * @param participanteId ID del participante
     * @return arreglo de bytes del PDF generado
     */
    public byte[] enviarBoletoIndividual(UUID participanteId) {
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

        byte[] pdfBytes = construirPdf(mapearADto(participante));
        log.info("Boleto individual validado y generado exitosamente para participante: {} ({})",
                participante.getEmail(), participante.getIdentificador());
        return pdfBytes;
    }

    /**
     * Genera el PDF del boleto para un participante específico.
     * Método público principal para obtener los bytes del PDF del boleto.
     *
     * @param participanteId ID del participante
     * @return arreglo de bytes del PDF generado
     */
    public byte[] generarPdfParticipante(UUID participanteId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Participante no encontrado: " + participanteId));

        validarEventoConBoletos();
        return construirPdf(mapearADto(participante));
    }

    /**
     * Sobrecarga para generar el PDF a partir de la entidad del participante ya cargada.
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
            String qrContenido = (dto.id() != null)
                    ? dto.id().toString()
                    : (dto.nroDocumento() != null && !dto.nroDocumento().isBlank()
                        ? dto.nroDocumento()
                        : UUID.randomUUID().toString());

            byte[] qrBytes  = qrGeneratorService.generarQr(qrContenido);
            String qrBase64 = Base64.getEncoder().encodeToString(qrBytes);

            String html = renderizarHtml(dto, qrBase64);
            return htmlAPdf(html);

        } catch (Exception e) {
            log.error("Error generando PDF para {}: {}", dto.nroDocumento(), e.getMessage(), e);
            throw new RuntimeException("Error al generar el PDF del boleto", e);
        }
    }

    private String renderizarHtml(BoletoParticipanteDTO dto, String qrBase64) {
        Context ctx = new Context();
        ctx.setVariable("dto",           dto);
        ctx.setVariable("qrBase64",      qrBase64);
        ctx.setVariable("fondoWcBase64", "");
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
        if (path == null || path.isBlank()) {
            return "";
        }
        try {
            ClassPathResource resource = new ClassPathResource(path);
            if (resource.exists()) {
                try (InputStream is = resource.getInputStream()) {
                    return Base64.getEncoder().encodeToString(is.readAllBytes());
                }
            }
            log.debug("Recurso opcional no encontrado en classpath: {}", path);
        } catch (IOException e) {
            log.warn("No se pudo cargar recurso '{}': {}", path, e.getMessage());
        }
        return "";
    }
}
