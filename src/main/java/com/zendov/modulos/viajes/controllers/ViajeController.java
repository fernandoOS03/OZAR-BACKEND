package com.zendov.modulos.viajes.controllers;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.multitenancy.TenantContext;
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

    @Autowired
    public ViajeController(ViajeService viajeService, RateLimitingService rateLimitingService) {
        this.viajeService = java.util.Objects.requireNonNull(viajeService, "viajeService no puede ser null");
        this.rateLimitingService = java.util.Objects.requireNonNull(rateLimitingService, "rateLimitingService no puede ser null");
    }

    public ViajeController(ViajeService viajeService) {
        this(viajeService, new RateLimitingService());
    }

        @GetMapping
    @RequiresModule(ModuloEnum.VIAJES)
    public ResponseEntity<?> listarViajes(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            Pageable pageable) {
        if (page != null || size != null) {
            return ResponseEntity.ok(viajeService.listarViajesPaginado(pageable));
        }
        return ResponseEntity.ok(viajeService.listarViajes());
    }

    /**
     * C-03: Rate limiting en tres dimensiones independientes para prevenir
     * enumeración por fuerza-bruta del código de viaje:
     *   - Por IP:      10 intentos / minuto  (mitiga a un atacante con una IP)
     *   - Por documento: 5 intentos / minuto (mitiga enumeración por lista de docs)
     *   - Por tenant: 120 intentos / minuto  (cota global que protege al tenant completo)
     */
    @PostMapping("/verificar")
    public ResponseEntity<VerificacionResponseDTO> verificarCodigo(
            @RequestBody @Valid VerificarViajeDTO dto,
            HttpServletRequest req) {
        String ip = rateLimitingService.resolveClientIp(req);
        rateLimitingService.checkAllowed("viaje:verify:ip:" + ip, 10);
        rateLimitingService.checkAllowed("viaje:verify:doc:" + hashDoc(dto.nroDocumento()), 5);
        rateLimitingService.checkAllowed("viaje:verify:tenant:" + TenantContext.getCurrentTenant(), 120);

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

    // C-03: Se hashea el documento antes de usarlo como clave de rate-limit
    // para no almacenar datos personales en texto plano en la tabla de límites.
    private static String hashDoc(String doc) {
        if (doc == null) return "null";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(doc.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 siempre disponible en la JVM; never thrown en práctica
            return String.valueOf(doc.hashCode());
        }
    }
}
