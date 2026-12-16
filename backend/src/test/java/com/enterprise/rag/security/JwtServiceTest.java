package com.enterprise.rag.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.security.SignatureException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String TEST_SECRET = "enterprise-rag-test-secret-key-at-least-32-bytes";

    @Test
    void generateAndValidateToken_withAdminRole_succeeds() {
        JwtService jwtService = new JwtService(TEST_SECRET, 3_600_000L);
        User user = new User("Admin User", "admin@enterprise.com", "hashed-password", Role.ROLE_ADMIN);
        user.setId(UUID.randomUUID());
        CustomUserDetails userDetails = new CustomUserDetails(user);

        String token = jwtService.generateToken(userDetails);

        assertEquals("admin@enterprise.com", jwtService.extractUsername(token));
        assertEquals("ROLE_ADMIN", jwtService.extractRole(token));
        assertTrue(jwtService.isTokenValid(token, userDetails));
    }

    @Test
    void isTokenValid_returnsFalseForDifferentUser() {
        JwtService jwtService = new JwtService(TEST_SECRET, 3_600_000L);
        User alice = new User("Alice", "alice@enterprise.com", "hashed", Role.ROLE_USER);
        User bob = new User("Bob", "bob@enterprise.com", "hashed", Role.ROLE_USER);

        String token = jwtService.generateToken(new CustomUserDetails(alice));

        assertFalse(jwtService.isTokenValid(token, new CustomUserDetails(bob)));
    }

    @Test
    void extractUsername_throwsWhenTokenIsExpired() {
        JwtService jwtService = new JwtService(TEST_SECRET, -1_000L);
        User user = new User("Expired User", "expired@enterprise.com", "hashed", Role.ROLE_USER);
        String token = jwtService.generateToken(new CustomUserDetails(user));

        assertThrows(ExpiredJwtException.class, () -> jwtService.extractUsername(token));
    }

    @Test
    void extractUsername_throwsWhenSignatureIsInvalid() {
        JwtService issuer = new JwtService(TEST_SECRET, 3_600_000L);
        JwtService verifier = new JwtService("another-completely-different-32-byte-secret-key", 3_600_000L);

        User user = new User("User", "user@enterprise.com", "hashed", Role.ROLE_USER);
        String token = issuer.generateToken(new CustomUserDetails(user));

        assertThrows(SignatureException.class, () -> verifier.extractUsername(token));
    }
}
