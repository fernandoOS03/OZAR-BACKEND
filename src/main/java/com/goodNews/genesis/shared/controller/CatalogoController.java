package com.goodNews.genesis.shared.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.shared.services.CatalogoService;
import com.goodNews.genesis.shared.services.CatalogoService.Pais;
import com.goodNews.genesis.shared.services.CatalogoService.TipoDocumento;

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
}
