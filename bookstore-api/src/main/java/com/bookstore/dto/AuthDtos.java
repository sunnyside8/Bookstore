package com.bookstore.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuthDtos {

    public record RegisterRequest(
            @Schema(example = "reader@example.com") @NotBlank @Email @Size(max = 254) String email,
            @Schema(example = "Password123", description = "8 to 72 characters") @NotBlank @Size(min = 8, max = 72) String password,
            @Schema(example = "Jane Reader") @NotBlank @Size(max = 100) String fullName,
            @Schema(example = "+359 888 123 456") @Size(max = 30) String phone,
            @Schema(example = "12 Book Street, Sofia") @Size(max = 500) String address) {
    }

    public record LoginRequest(
            @Schema(example = "admin@bookstore.local", description = "The local default admin, seeded by bookstore-migration") @NotBlank @Email String email,
            @Schema(example = "Admin@12345") @NotBlank String password) {
    }

    public record AuthResponse(
            String accessToken,
            String tokenType,
            long expiresInSeconds,
            UserDtos.UserResponse user) {
    }
}
