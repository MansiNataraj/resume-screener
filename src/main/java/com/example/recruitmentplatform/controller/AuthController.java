package com.example.recruitmentplatform.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.example.recruitmentplatform.dto.AuthDtos.AuthResponse;
import static com.example.recruitmentplatform.dto.AuthDtos.LoginRequest;
import static com.example.recruitmentplatform.dto.AuthDtos.RegisterRequest;
import com.example.recruitmentplatform.service.AuthService;

import jakarta.validation.Valid;

/**
 * Public authentication endpoints - registration and login. Both return a
 * JWT the client attaches to subsequent requests as
 * "Authorization: Bearer <token>".
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }
}
