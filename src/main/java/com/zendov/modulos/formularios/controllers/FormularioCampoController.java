package com.zendov.modulos.formularios.controllers;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.config.ApiRoutes;
import com.zendov.modulos.formularios.dtos.DesdePlantillaRequestDTO;
import com.zendov.modulos.formularios.dtos.FormularioCampoBulkItemDTO;
import com.zendov.modulos.formularios.dtos.FormularioCampoRequestDTO;
import com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.zendov.modulos.formularios.dtos.ReorderCamposRequestDTO;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;

@Validated
@RestController
@RequestMapping(ApiRoutes.API_V1 + "/formularios/campos")
@RequiredArgsConstructor
public class FormularioCampoController {

    private final FormularioCampoService service;

    // ==========================================================
    // 1. ENDPOINT : Listar campos dinámicos del formulario
    // Respeta el tenant vía X-Tenant-ID header.
    // ==========================================================
    @GetMapping
    public ResponseEntity<List<FormularioCampoResponseDTO>> listarCampos() {
        return ResponseEntity.ok(service.listarCampos());
    }

    // ==========================================================
    // 2. ENDPOINT : Crear un nuevo campo personalizado
    // ==========================================================
    @PostMapping
    public ResponseEntity<FormularioCampoResponseDTO> crearCampo(
            @Valid @RequestBody FormularioCampoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.crearCampo(dto));
    }

    // ==========================================================
    // 2.1 ENDPOINT : Crear varios campos personalizados en un solo request (batch)
    // Atómico: si un campo falla la validación, no se crea ninguno.
    // ==========================================================
    @PostMapping("/bulk")
    public ResponseEntity<List<FormularioCampoResponseDTO>> crearCamposEnLote(
            @NotEmpty(message = "Debe enviar al menos un campo") @RequestBody List<@Valid FormularioCampoBulkItemDTO> dtos) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.actualizarCamposEnLote(dtos));
    }

    // ==========================================================
    // 3. ENDPOINT : Crear campos predeterminados desde plantilla según el módulo
    // ==========================================================
    @PostMapping("/desde-plantilla")
    public ResponseEntity<List<FormularioCampoResponseDTO>> crearDesdePlantilla(
            @Valid @RequestBody DesdePlantillaRequestDTO dto) {
        return ResponseEntity.ok(service.crearDesdePlantilla(dto.modulo()));
    }

    // ==========================================================
    // 3.1 ENDPOINT : Obtener un campo por ID o Llave
    // ==========================================================
    @GetMapping("/{id}")
    public ResponseEntity<FormularioCampoResponseDTO> obtenerCampoPorId(
            @Pattern(regexp = "^[a-zA-Z0-9_-]{1,64}$", message = "El identificador del campo contiene caracteres inválidos") @PathVariable String id) {
        return ResponseEntity.ok(service.obtenerCampoPorId(id));
    }

    // ==========================================================
    // 4. ENDPOINT : Actualizar configuración de un campo dinámico por ID o ID
    // temporal
    // ==========================================================
    @PutMapping("/{id}")
    public ResponseEntity<FormularioCampoResponseDTO> actualizarCampo(
            @Pattern(regexp = "^[a-zA-Z0-9_-]{1,64}$", message = "El identificador del campo contiene caracteres inválidos") @PathVariable String id,
            @Valid @RequestBody FormularioCampoRequestDTO dto) {
        return ResponseEntity.ok(service.actualizarCampo(id, dto));
    }

    // ==========================================================
    // 4.1 ENDPOINT : Guardar / Actualizar lista completa de campos en un solo
    // request (Bulk Upsert)
    // Permite guardar todos los cambios del formulario en una sola llamada PUT
    // ==========================================================
    @PutMapping("/bulk")
    public ResponseEntity<List<FormularioCampoResponseDTO>> actualizarCamposEnLote(
            @NotEmpty(message = "Debe enviar al menos un campo") @RequestBody List<@Valid FormularioCampoBulkItemDTO> dtos) {
        return ResponseEntity.ok(service.actualizarCamposEnLote(dtos));
    }

    @PutMapping
    public ResponseEntity<List<FormularioCampoResponseDTO>> guardarCamposCompleto(
            @NotEmpty(message = "Debe enviar al menos un campo") @RequestBody List<@Valid FormularioCampoBulkItemDTO> dtos) {
        return ResponseEntity.ok(service.actualizarCamposEnLote(dtos));
    }

    // ==========================================================
    // 5. ENDPOINT : Eliminar un campo del formulario (no permite eliminar
    // esenciales)
    // ==========================================================
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarCampo(
            @Pattern(regexp = "^[a-zA-Z0-9_-]{1,64}$", message = "El identificador del campo contiene caracteres inválidos") @PathVariable String id) {
        service.eliminarCampo(id);
        return ResponseEntity.noContent().build();
    }

    // ==========================================================
    // 6. ENDPOINT : Reordenar la lista de campos del formulario
    // ==========================================================
    @PostMapping("/reorder")
    public ResponseEntity<Void> reordenarCampos(@Valid @RequestBody ReorderCamposRequestDTO body) {
        service.reordenarCamposPorString(body.ids());
        return ResponseEntity.ok().build();
    }
}
