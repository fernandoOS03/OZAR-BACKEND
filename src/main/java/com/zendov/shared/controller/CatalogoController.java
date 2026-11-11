package com.zendov.shared.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.config.ApiRoutes;
import com.zendov.shared.services.CatalogoService;
import com.zendov.shared.services.CatalogoService.EntidadesFinancieras;
import com.zendov.shared.services.CatalogoService.Pais;
import com.zendov.shared.services.CatalogoService.TipoDocumento;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/catalogos")
@RequiredArgsConstructor
public class CatalogoController {

    private final CatalogoService catalogoService;

    @GetMapping("/paises")
    public ResponseEntity<List<Pais>> obtenerPaises() {
        return ResponseEntity.ok(catalogoService.obtenerPaises());
    }

    @GetMapping("/tipos-documento")
    public ResponseEntity<List<TipoDocumento>> obtenerTiposDocumento() {
        return ResponseEntity.ok(catalogoService.obtenerTiposDocumento());
    }

    @GetMapping("/entidades-financieras")
    public ResponseEntity<EntidadesFinancieras> obtenerEntidadesFinancieras() {
        return ResponseEntity.ok(catalogoService.obtenerEntidadesFinancieras());
    }
}
