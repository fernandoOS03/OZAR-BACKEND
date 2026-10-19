package com.zendov.eventos.modulos.pagos.controllers;

import com.zendov.eventos.core.config.ApiRoutes;
import com.zendov.eventos.modulos.pagos.dtos.TarifaRequestDTO;
import com.zendov.eventos.modulos.pagos.dtos.TarifaResponseDTO;
import com.zendov.eventos.modulos.pagos.services.TarifaConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import com.zendov.eventos.core.security.annotations.RequiresModule;
import com.zendov.eventos.shared.enums.ModuloEnum;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/tarifas")
@RequiredArgsConstructor
@RequiresModule(ModuloEnum.PAGOS)
public class TarifaConfigController {

    private final TarifaConfigService service;

    @PostMapping
    public ResponseEntity<TarifaResponseDTO> crearTarifa(@RequestBody @Valid TarifaRequestDTO dto) {
        TarifaResponseDTO response = service.crearTarifa(dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<TarifaResponseDTO>> listarTodas() {
        List<TarifaResponseDTO> response = service.listarTodas();
        return ResponseEntity.ok(response);
    }
}
