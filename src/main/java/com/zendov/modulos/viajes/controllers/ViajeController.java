package com.zendov.modulos.viajes.controllers;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.modulos.viajes.dtos.VerificacionResponseDTO;
import com.zendov.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.modulos.viajes.dtos.ViajeAdminDTO;
import com.zendov.modulos.viajes.services.ViajeService;
import com.zendov.shared.utils.LogMasker;
import com.zendov.shared.enums.ModuloEnum;

import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping({ ApiRoutes.API_V1 + "/viajes", ApiRoutes.API_V1 + "/viaje",
        ApiRoutes.API_V1 + "/participantes/viaje" })
@RequiresModule(ModuloEnum.VIAJES)
public class ViajeController {

    private final ViajeService viajeService;
    private final RateLimitingService rateLimitingService;

    @org.springframework.beans.factory.annotation.Autowired
    public ViajeController(ViajeService viajeService, RateLimitingService rateLimitingService) {
        this.viajeService = viajeService;
        this.rateLimitingService = rateLimitingService;
    }

    public ViajeController(ViajeService viajeService) {
        this(viajeService, new RateLimitingService());
    }

    @GetMapping
    @RequiresModule(ModuloEnum.VIAJES)
    public ResponseEntity<List<ViajeAdminDTO>> listarViajes() {
        return ResponseEntity.ok(viajeService.listarViajes());
    }

    @PostMapping("/verificar")
    public ResponseEntity<VerificacionResponseDTO> verificarCodigo(
            @RequestBody @Valid VerificarViajeDTO dto) {
        log.info("Verificando código de viaje para documento {}", LogMasker.maskDocument(dto.nroDocumento()));
        return ResponseEntity.ok(viajeService.verificarCodigoViaje(dto));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ActualizarViajeDTO> actualizarViaje(
            @PathVariable UUID id,
            @RequestBody @Valid ActualizarViajeDTO dto,
            HttpServletRequest httpRequest) {
        String clientIp = rateLimitingService != null ? rateLimitingService.resolveClientIp(httpRequest) : "0.0.0.0";
        String rateLimitKey = "viaje:fail:" + clientIp + ":" + id;
        if (rateLimitingService != null) {
            rateLimitingService.checkAllowed(rateLimitKey);
        }

        log.info("Actualizando información de viaje para participante {}", id);
        try {
            ActualizarViajeDTO response = viajeService.actualizarViajeParticipante(dto, id);
            if (rateLimitingService != null) {
                rateLimitingService.reset(rateLimitKey);
            }
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            throw e;
        }
    }
}
