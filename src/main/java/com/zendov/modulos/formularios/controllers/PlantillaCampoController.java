package com.zendov.modulos.formularios.controllers;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.config.ApiRoutes;
import com.zendov.modulos.formularios.dtos.PlantillaCampoDTO;
import com.zendov.modulos.formularios.enums.PlantillaModuloEnum;
import com.zendov.modulos.formularios.services.PlantillaCampoService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/plantillas-campo")
@RequiredArgsConstructor
public class PlantillaCampoController {

    private final PlantillaCampoService plantillaCampoService;

    // ==========================================================
    // 1. ENDPOINT : Obtener plantillas de campos (opcionalmente filtradas por
    // módulo)
    // ==========================================================
    @GetMapping
    public ResponseEntity<List<PlantillaCampoDTO>> obtenerTodas(
            @RequestParam(required = false) PlantillaModuloEnum modulo) {
        return ResponseEntity.ok(plantillaCampoService.obtenerPorModulo(modulo));
    }
}
