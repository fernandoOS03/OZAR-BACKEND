package com.goodNews.genesis.modulos.usuarios.controllers;

import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.usuarios.dtos.UserListResponse;
import com.goodNews.genesis.modulos.usuarios.dtos.UserRegisterRequest;
import com.goodNews.genesis.modulos.auth.dtos.UserResponse;
import com.goodNews.genesis.modulos.usuarios.services.UserService;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.access.prepost.PreAuthorize;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/usuarios")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    // ==========================================================
    // 1. ENDPOINT PÚBLICO : Registrar nuevo usuario en el sistema
    // ==========================================================
    @PostMapping
    public ResponseEntity<UserResponse> registrarUsuario(@RequestBody @Valid UserRegisterRequest request) {
        UserResponse response = userService.registrarUsuarioPublico(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // ==========================================================
    // 2. ENDPOINT ADMIN : Listar usuarios
    // ==========================================================
    @GetMapping
    public ResponseEntity<List<UserListResponse>> listarUsuarios() {
        return ResponseEntity.ok(userService.listarUsuarios());
    }

    // ==========================================================
    // 3. ENDPOINT ADMIN : Cambiar estado de un usuario (ej. Activar/Inactivar)
    // Requiere rol ROLE_ADMIN.
    // ==========================================================
    @PatchMapping("/{id}/estado")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> cambiarEstado(@PathVariable UUID id, @RequestParam Integer estado) {
        userService.cambiarEstado(id, estado);
        return ResponseEntity.ok().build();
    }
}
