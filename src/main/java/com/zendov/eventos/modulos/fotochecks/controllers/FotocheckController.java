package com.zendov.eventos.modulos.fotochecks.controllers;

import com.zendov.eventos.core.security.annotations.RequiresModule;
import com.zendov.eventos.modulos.fotochecks.dtos.FotocheckExportRequestDTO;
import com.zendov.eventos.modulos.fotochecks.services.FotocheckService;
import com.zendov.eventos.shared.enums.ModuloEnum;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping({"/api/tickets/events", "/api/v1/eventos"})
@RequiresModule(ModuloEnum.FOTOCHECKS)
public class FotocheckController {

    private final FotocheckService fotocheckService;

    public FotocheckController(FotocheckService fotocheckService) {
        this.fotocheckService = fotocheckService;
    }

    @PostMapping("/{eventId}/fotochecks/export")
    public ResponseEntity<byte[]> exportar(
            @PathVariable UUID eventId,
            @Valid @RequestBody FotocheckExportRequestDTO request) {
        byte[] pdf = fotocheckService.generarPdf(eventId, request);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("fotochecks-" + eventId + ".pdf")
                .build());
        headers.setContentLength(pdf.length);
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }
}
