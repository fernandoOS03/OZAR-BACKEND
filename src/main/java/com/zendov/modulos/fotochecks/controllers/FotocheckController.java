package com.zendov.modulos.fotochecks.controllers;

import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.fotochecks.dtos.FotocheckExportRequestDTO;
import com.zendov.modulos.fotochecks.services.FotocheckService;
import com.zendov.shared.enums.ModuloEnum;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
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

/**
 * @deprecated Usar {@code POST /api/v1/eventos/{eventId}/badges/export} proporcionado por
 *             {@link BadgeExportController}. Este controlador legado será retirado en una versión mayor futura.
 *             Sunset: 2027-01-01.
 */
@Deprecated(since = "1.1.0", forRemoval = true)
@RestController
@RequestMapping({ "/api/tickets/events", "/api/v1/eventos" })
@RequiresModule(ModuloEnum.FOTOCHECKS)
public class FotocheckController {

    private final FotocheckService fotocheckService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @Autowired
    public FotocheckController(FotocheckService fotocheckService, TenantOwnershipGuard tenantOwnershipGuard) {
        this.fotocheckService = fotocheckService;
        this.tenantOwnershipGuard = tenantOwnershipGuard;
    }

    public FotocheckController(FotocheckService fotocheckService) {
        this(fotocheckService, null);
    }

    @Deprecated(forRemoval = true)
    @PostMapping("/{eventId}/fotochecks/export")
    public ResponseEntity<byte[]> exportar(
            @PathVariable UUID eventId,
            @Valid @RequestBody FotocheckExportRequestDTO request) {
        if (tenantOwnershipGuard != null) {
            tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventId);
        }
        byte[] pdf = fotocheckService.generarPdf(eventId, request);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("fotochecks-" + eventId + ".pdf")
                .build());
        headers.setContentLength(pdf.length);
        headers.set("Deprecation", "true");
        headers.set("Sunset", "Fri, 01 Jan 2027 00:00:00 GMT");
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }
}
