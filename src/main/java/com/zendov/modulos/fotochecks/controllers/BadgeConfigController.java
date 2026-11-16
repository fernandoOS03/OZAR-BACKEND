package com.zendov.modulos.fotochecks.controllers;

import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.fotochecks.dtos.*;
import com.zendov.modulos.fotochecks.services.BadgeConfigService;
import com.zendov.shared.enums.ModuloEnum;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/eventos/{eventId}/badge-config")
@RequiresModule(ModuloEnum.FOTOCHECKS)
@RequiredArgsConstructor
public class BadgeConfigController {

    private final BadgeConfigService service;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @GetMapping("/available-fields")
    public AvailableBadgeFieldsResponseDTO availableFields(@PathVariable UUID eventId) {
        assertOwnership(eventId);
        return new AvailableBadgeFieldsResponseDTO(service.availableFields(eventId));
    }

    @GetMapping
    public BadgeConfigResponseDTO get(@PathVariable UUID eventId) {
        assertOwnership(eventId);
        return service.get(eventId);
    }

    @PutMapping
    public BadgeConfigResponseDTO update(
            @PathVariable UUID eventId,
            @Valid @RequestBody BadgeConfigDTO request
    ) {
        assertOwnership(eventId);
        return service.update(eventId, request);
    }

    private void assertOwnership(UUID eventId) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventId);
    }
}
