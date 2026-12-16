package com.enterprise.rag.dto.auth;

import jakarta.validation.constraints.NotBlank;

/**
 * Payload containing a rotating refresh token for token renewal or logout revocation.
 */
public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token is required")
        String refreshToken
) {
}
