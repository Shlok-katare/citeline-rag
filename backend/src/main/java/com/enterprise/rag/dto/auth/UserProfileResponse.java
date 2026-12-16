package com.enterprise.rag.dto.auth;

import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.security.CustomUserDetails;
import java.time.Instant;
import java.util.UUID;

/**
 * Safe public projection of an authenticated user's profile and RBAC role.
 */
public record UserProfileResponse(
        UUID id,
        String fullName,
        String email,
        Role role,
        Instant createdAt
) {
    public static UserProfileResponse from(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole(),
                user.getCreatedAt()
        );
    }

    public static UserProfileResponse from(CustomUserDetails userDetails) {
        return new UserProfileResponse(
                userDetails.getId(),
                userDetails.getFullName(),
                userDetails.getEmail(),
                userDetails.getRole(),
                userDetails.getCreatedAt()
        );
    }
}
