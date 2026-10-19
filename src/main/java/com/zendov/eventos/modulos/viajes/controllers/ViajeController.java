package com.zendov.eventos.modulos.viajes.controllers;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.eventos.core.config.ApiRoutes;
import com.zendov.eventos.core.security.annotations.RequiresModule;
import com.zendov.eventos.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.eventos.modulos.viajes.dtos.VerificacionResponseDTO;
import com.zendov.eventos.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.eventos.modulos.viajes.services.ViajeService;
import com.zendov.eventos.shared.enums.ModuloEnum;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping({ApiRoutes.API_V1 + "/viajes", ApiRoutes.API_V1 + "/viaje", ApiRoutes.API_V1 + "/participantes/viaje"})
@RequiresModule(ModuloEnum.VIAJES)
public class ViajeController {

    private final ViajeService viajeService;

    public ViajeController(ViajeService viajeService) {
        this.viajeService = viajeService;
    }

    @PostMapping("/verificar")
    public ResponseEntity<VerificacionResponseDTO> verificarCodigo(
            @RequestBody @Valid VerificarViajeDTO dto) {
        log.info("Verificando código de viaje para documento {}", dto.nroDocumento());
        return ResponseEntity.ok(viajeService.verificarCodigoViaje(dto));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ActualizarViajeDTO> actualizarViaje(
            @PathVariable UUID id,
            @RequestBody @Valid ActualizarViajeDTO dto) {
        log.info("Actualizando información de viaje para participante {}", id);
        return ResponseEntity.ok(viajeService.actualizarViajeParticipante(dto, id));
    }
}
