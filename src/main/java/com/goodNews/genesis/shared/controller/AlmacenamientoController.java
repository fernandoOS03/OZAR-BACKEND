package com.goodNews.genesis.shared.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.shared.dtos.RespuestaSubidaRecurso;
import com.goodNews.genesis.shared.enums.TipoRecurso;
import com.goodNews.genesis.shared.services.AlmacenamientoService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/**
 * Controlador REST para la carga y gestión de recursos en almacenamiento centralizado (Cloudflare R2).
 */
@RestController
@RequestMapping(ApiRoutes.API_V1 + "/almacenamiento")
@RequiredArgsConstructor
@Tag(name = "Almacenamiento", description = "Endpoints para la gestión y carga de archivos y recursos multimedia")
public class AlmacenamientoController {

    private final AlmacenamientoService almacenamientoService;

    /**
     * Sube un archivo binario a Cloudflare R2 asociándolo a un tipo de recurso y al identificador de usuario.
     *
     * @param archivo     Archivo binario multipart.
     * @param tipoRecurso Categoría del recurso (ej. PERFIL_LOGO, EVENTO_BANNER).
     * @param usuarioId   Identificador del usuario propietario o asociado.
     * @return Detalles del recurso cargado y su URL pública.
     */
    @PostMapping(value = "/subir", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Subir un archivo o recurso binario")
    public ResponseEntity<RespuestaSubidaRecurso> subirRecurso(
            @RequestParam("archivo") MultipartFile archivo,
            @RequestParam("tipoRecurso") TipoRecurso tipoRecurso,
            @RequestParam("usuarioId") UUID usuarioId
    ) {
        RespuestaSubidaRecurso respuesta = almacenamientoService.procesarSubidaRecurso(archivo, tipoRecurso, usuarioId);
        return ResponseEntity.status(HttpStatus.CREATED).body(respuesta);
    }
}
