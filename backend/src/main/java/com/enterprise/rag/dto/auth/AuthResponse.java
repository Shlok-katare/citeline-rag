package com.enterprise.rag.dto.auth;

/**
 * JWT authentication response containing short-lived access token, rotating refresh token, and user profile.
 */
public record AuthResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresInMs,
        long refreshExpiresInMs,
        UserProfileResponse user
) {
    public static AuthResponse bearer(String accessToken, long expiresInMs, UserProfileResponse user) {
        return new AuthResponse(accessToken, null, "Bearer", expiresInMs, 0L, user);
    }

    public static AuthResponse bearer(
            String accessToken,
            String refreshToken,
            long expiresInMs,
            long refreshExpiresInMs,
            UserProfileResponse user
    ) {
        return new AuthResponse(accessToken, refreshToken, "Bearer", expiresInMs, refreshExpiresInMs, user);
    }
}
