package com.zendov.modulos.usuarios.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.usuarios.dtos.UserRegisterRequest;
import com.zendov.modulos.usuarios.dtos.UserListResponse;
import com.zendov.modulos.usuarios.services.UserService;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.zendov.modulos.usuarios.dtos.UserUpdateRequest;

import com.zendov.shared.dtos.RespuestaSubidaRecurso;
import com.zendov.shared.services.AlmacenamientoService;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.MediaType;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/usuarios")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final AlmacenamientoService almacenamientoService;
    private final SecurityHelper securityHelper;
    private final RateLimitingService rateLimitingService;

    // ==========================================================
    // 1. ENDPOINT PÚBLICO : Registrar nuevo usuario en el sistema (AUTH-05, AUTH-07)
    // ==========================================================
    @PostMapping
    public ResponseEntity<UserListResponse> registrarUsuario(
            @RequestBody @Valid UserRegisterRequest request,
            HttpServletRequest httpRequest) {
        String clientIp = rateLimitingService.resolveClientIp(httpRequest);

        // Rate limit por IP general para registro (anti-spam / DoS)
        String ipKey = "register:ip:" + clientIp;
        rateLimitingService.checkAllowed(ipKey, 5);

        // Rate limit por IP + email para intentos fallidos
        String email = request.email() != null ? request.email().trim().toLowerCase() : "";
        String emailKey = "register:fail:" + clientIp + ":" + email;
        rateLimitingService.checkAllowed(emailKey, 5);

        try {
            UserListResponse response = userService.registrarUsuarioPublico(request);
            rateLimitingService.reset(emailKey);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (Exception e) {
            throw e;
        }
    }

    // ==========================================================
    // 2. ENDPOINT USUARIO : Obtener usuario por ID (Owner-Only)
    // ==========================================================
    @GetMapping("/{id}")
    public ResponseEntity<UserListResponse> obtenerUsuarioPorId(@PathVariable UUID id) {
        assertOwner(id);
        return ResponseEntity.ok(userService.obtenerUsuarioPorId(id));
    }

    // ==========================================================
    // 3. ENDPOINT USUARIO : Actualizar perfil de usuario (Owner-Only)
    // ==========================================================
    @PutMapping("/{id}")
    public ResponseEntity<UserListResponse> actualizarUsuario(
            @PathVariable UUID id,
            @Valid @RequestBody UserUpdateRequest request) {
        assertOwner(id);
        return ResponseEntity.ok(userService.actualizarUsuario(id, request));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<UserListResponse> actualizarUsuarioPatch(
            @PathVariable UUID id,
            @Valid @RequestBody UserUpdateRequest request) {
        assertOwner(id);
        return ResponseEntity.ok(userService.actualizarUsuario(id, request));
    }

    // ==========================================================
    // 4. ENDPOINT USUARIO : Cambiar estado de la propia cuenta (Owner-Only)
    // ==========================================================
    @PatchMapping("/{id}/estado")
    public ResponseEntity<Void> cambiarEstado(@PathVariable UUID id, @RequestParam Integer estado) {
        assertOwner(id);
        userService.cambiarEstado(id, estado);
        return ResponseEntity.ok().build();
    }

    // ==========================================================
    // 5. ENDPOINT PERFIL/USUARIO : Subir logo de empresa
    // ==========================================================
    @PostMapping(value = { "/{id}/logo", "/{id}/logo-empresa" }, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RespuestaSubidaRecurso> subirLogoEmpresa(
            @PathVariable UUID id,
            @RequestParam("archivo") MultipartFile archivo) {
        assertOwner(id);
        RespuestaSubidaRecurso respuesta = almacenamientoService.subirLogoEmpresa(archivo, id);
        return ResponseEntity.ok(respuesta);
    }

    private void assertOwner(UUID id) {
        UUID currentUserId = securityHelper.getCurrentUserId();
        if (currentUserId == null || !currentUserId.equals(id)) {
            throw new AccessDeniedException("Acceso denegado: no tiene permisos para acceder o modificar los datos de otro usuario");
        }
    }
}
