package com.enterprise.rag.dto.auth;

/**
 * JWT authentication response containing the bearer token and user profile.
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInMs,
        UserProfileResponse user
) {
    public static AuthResponse bearer(String accessToken, long expiresInMs, UserProfileResponse user) {
        return new AuthResponse(accessToken, "Bearer", expiresInMs, user);
    }
}
