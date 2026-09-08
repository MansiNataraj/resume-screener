package com.example.recruitmentplatform.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The three small request/response shapes used by the auth endpoints
 * (login, register). Grouped in one file since each is a handful of
 * fields with no behavior of its own - the validation annotations and
 * distinct shapes are unchanged, just no longer one file per record.
 * Call sites use a static import (e.g. {@code import static
 * com.example.recruitmentplatform.dto.AuthDtos.LoginRequest;}) so the
 * unqualified name reads exactly as it did before.
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank(message = "Email must not be blank")
            String email,

            @NotBlank(message = "Password must not be blank")
            String password
    ) {
    }

    public record RegisterRequest(
            @NotBlank(message = "Full name must not be blank")
            String fullName,

            @NotBlank(message = "Email must not be blank")
            @Email(message = "Email must be a valid email address")
            String email,

            @NotBlank(message = "Password must not be blank")
            @Size(min = 8, message = "Password must be at least 8 characters")
            String password
    ) {
    }

    public record AuthResponse(
            String token,
            String email,
            String fullName,
            String role
    ) {
    }
}
