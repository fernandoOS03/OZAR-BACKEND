package com.goodNews.genesis.modulos.auth.controllers;

import com.goodNews.genesis.core.security.CustomUserDetails;
import com.goodNews.genesis.modulos.auth.dtos.AuthResultDTO;
import com.goodNews.genesis.modulos.auth.dtos.LoginAdminRequestDTO;
import com.goodNews.genesis.modulos.auth.dtos.LoginAdminResponseDTO;
import com.goodNews.genesis.modulos.auth.dtos.UserResponse;
import com.goodNews.genesis.modulos.auth.services.AuthService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;

    @PostMapping
    public ResponseEntity<LoginAdminResponseDTO> login(@RequestBody @Valid LoginAdminRequestDTO request, HttpServletResponse response) {
        AuthResultDTO result = authService.login(request);

        ResponseCookie cookie = ResponseCookie.from("ozar_token", result.token())
                .httpOnly(true)
                .secure(false)
                .path("/")
                .maxAge(86400)
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

        return ResponseEntity.ok(new LoginAdminResponseDTO(result.user()));
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal CustomUserDetails userDetails) {
        if (userDetails == null) {
            return ResponseEntity.status(org.springframework.http.HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(authService.getUserById(userDetails.getUserId()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from("ozar_token", "")
                .httpOnly(true)
                .secure(false)
                .path("/")
                .maxAge(0)
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return ResponseEntity.ok().build();
    }
}
