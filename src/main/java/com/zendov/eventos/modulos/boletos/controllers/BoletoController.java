package com.zendov.eventos.modulos.boletos.controllers;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.eventos.core.config.ApiRoutes;
import com.zendov.eventos.core.security.annotations.RequiresModule;
import com.zendov.eventos.modulos.boletos.services.BoletoService;
import com.zendov.eventos.shared.enums.ModuloEnum;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping(ApiRoutes.API_V1 + "/boletos")
@RequiresModule(ModuloEnum.BOLETOS)
public class BoletoController {

    private final BoletoService boletoService;

    public BoletoController(BoletoService boletoService) {
        this.boletoService = boletoService;
    }

    // ===========================================================
    // 1. Validar y generar boleto individual
    // ===========================================================

    @PostMapping("/enviar/{id}")
    public ResponseEntity<Map<String, String>> enviarBoleto(@PathVariable UUID id) {
        log.info("Solicitud de validación y emisión de boleto para participante: {}", id);

        try {
            boletoService.enviarBoletoIndividual(id);
            return ResponseEntity.ok(Map.of(
                    "mensaje", "Boleto generado exitosamente. La entrega por correo se gestiona a través del servicio de notificaciones.",
                    "participanteId", id.toString()
            ));
        } catch (IllegalStateException ex) {
            log.warn("Intento de emisión de boleto para participante no confirmado {}: {}", id, ex.getMessage());
            return ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body(Map.of(
                            "error", ex.getMessage(),
                            "participanteId", id.toString()
                    ));
        }
    }

    // ===========================================================
    // 2. Preview / descarga directa del PDF
    // ===========================================================

    @GetMapping("/preview/{id}")
    public ResponseEntity<byte[]> previewBoleto(@PathVariable UUID id) {
        log.info("Solicitud de preview de boleto para participante: {}", id);

        byte[] pdfBytes = boletoService.generarPdfParticipante(id);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                ContentDisposition.inline()
                        .filename("boleto-preview-" + id + ".pdf")
                        .build()
        );
        headers.setContentLength(pdfBytes.length);

        return new ResponseEntity<>(pdfBytes, headers, HttpStatus.OK);
    }
}
