package com.zendov.modulos.auth.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.jwt.JwtDenylistService;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.modulos.auth.dtos.AuthResultDTO;
import com.zendov.modulos.auth.dtos.ChangePasswordRequest;
import com.zendov.modulos.auth.dtos.LoginAdminRequestDTO;
import com.zendov.modulos.auth.dtos.LoginAdminResponseDTO;
import com.zendov.modulos.auth.dtos.UserResponse;
import com.zendov.modulos.auth.services.AuthService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;

@Slf4j
@RestController
@RequestMapping(ApiRoutes.API_V1 + "/auth")
public class AuthController {

    private final AuthService authService;
    private final RateLimitingService rateLimitingService;
    private final JwtDenylistService jwtDenylistService;
    private final JwtUtil jwtUtil;

    @Value("${app.cookie.name:${COOKIE_NAME:zendov_token}}")
    private String cookieName;

    @Value("${app.cookie.secure:${COOKIE_SECURE:true}}")
    private boolean cookieSecure;

    @Value("${app.cookie.same-site:${COOKIE_SAME_SITE:Lax}}")
    private String cookieSameSite;

    @Value("${app.cookie.path:${COOKIE_PATH:/}}")
    private String cookiePath;

    @Value("${jwt.expiration.ms:${JWT_EXPIRATION_MS:86400000}}")
    private long expirationMs;

    public AuthController(
            AuthService authService,
            RateLimitingService rateLimitingService,
            JwtDenylistService jwtDenylistService,
            JwtUtil jwtUtil) {
        this.authService = authService;
        this.rateLimitingService = rateLimitingService;
        this.jwtDenylistService = jwtDenylistService;
        this.jwtUtil = jwtUtil;
    }

    private String resolveCookieName() {
        return (cookieName != null && !cookieName.isBlank()) ? cookieName : "zendov_token";
    }

    private String resolveCookiePath() {
        return (cookiePath != null && !cookiePath.isBlank()) ? cookiePath : "/";
    }

    @PostMapping({"", "/login"})
    public ResponseEntity<LoginAdminResponseDTO> login(
            @RequestBody @Valid LoginAdminRequestDTO request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        String clientIp = rateLimitingService.resolveClientIp(httpRequest);
        AuthResultDTO result = authService.login(request, clientIp);

        ResponseCookie cookie = ResponseCookie.from(resolveCookieName(), result.token())
                .httpOnly(true)
                .secure(cookieSecure)
                .path(resolveCookiePath())
                .maxAge(expirationMs / 1000)
                .sameSite(cookieSameSite)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

        return ResponseEntity.ok(new LoginAdminResponseDTO(result.user()));
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal CustomUserDetails userDetails) {
        if (userDetails == null || userDetails.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(authService.getUserById(userDetails.getUserId()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        revocarTokenActual(request);
        limpiarCookieAutenticacion(response);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/password")
    public ResponseEntity<Void> cambiarPassword(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestBody @Valid ChangePasswordRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        if (userDetails == null || userDetails.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String clientIp = rateLimitingService.resolveClientIp(httpRequest);
        String rateLimitKey = "change-password:" + clientIp + ":" + userDetails.getUserId();
        rateLimitingService.checkAllowed(rateLimitKey, 5);

        authService.cambiarPassword(userDetails.getUserId(), request);
        rateLimitingService.reset(rateLimitKey);

        revocarTokenActual(httpRequest);
        limpiarCookieAutenticacion(response);

        return ResponseEntity.noContent().build();
    }

    private void revocarTokenActual(HttpServletRequest request) {
        String token = extraerToken(request);
        if (token == null || token.isBlank()) {
            return;
        }
        try {
            Claims claims = jwtUtil.obtenerDatos(token);
            String jti = claims.getId();
            Date expiration = claims.getExpiration();
            if (jti != null && expiration != null) {
                jwtDenylistService.revoke(jti, expiration.getTime());
            }
        } catch (Exception e) {
            log.debug("[AuthController] Token ausente o ya expirado durante la revocación: {}", e.getMessage());
        }
    }

    private void limpiarCookieAutenticacion(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(resolveCookieName(), "")
                .httpOnly(true)
                .secure(cookieSecure)
                .path(resolveCookiePath())
                .maxAge(0)
                .sameSite(cookieSameSite)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String extraerToken(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7).trim();
        }
        String cookieToMatch = resolveCookieName();
        if (request.getCookies() != null) {
            for (jakarta.servlet.http.Cookie c : request.getCookies()) {
                if (cookieToMatch.equals(c.getName())) {
                    return c.getValue();
                }
            }
        }
        return null;
    }
}
