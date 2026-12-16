package com.enterprise.rag.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.enterprise.rag.dto.auth.AuthResponse;
import com.enterprise.rag.dto.auth.LoginRequest;
import com.enterprise.rag.dto.auth.RefreshTokenRequest;
import com.enterprise.rag.dto.auth.RegisterRequest;
import com.enterprise.rag.entity.RefreshToken;
import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.BadRequestException;
import com.enterprise.rag.exception.DuplicateResourceException;
import com.enterprise.rag.repository.RefreshTokenRepository;
import com.enterprise.rag.repository.UserRepository;
import com.enterprise.rag.security.CustomUserDetails;
import com.enterprise.rag.security.JwtService;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AuthenticationManager authenticationManager;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        jwtService = new JwtService("enterprise-rag-test-secret-key-at-least-32-bytes", 900_000L);
        authService = new AuthService(
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtService,
                authenticationManager,
                "top-secret-admin-key",
                604_800_000L
        );
    }

    @Test
    void register_defaultsToRoleUserAndHashesPassword() {
        when(userRepository.existsByEmail("alice@enterprise.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        AuthResponse response = authService.register(
                new RegisterRequest("Alice Smith", "  Alice@Enterprise.com ", "Password123!", null, null)
        );

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());

        User persisted = userCaptor.getValue();
        assertEquals("alice@enterprise.com", persisted.getEmail());
        assertEquals(Role.ROLE_USER, persisted.getRole());
        assertTrue(passwordEncoder.matches("Password123!", persisted.getPassword()));
        assertEquals("Bearer", response.tokenType());
        assertEquals(900_000L, response.expiresInMs());
        assertNotNull(response.refreshToken());
        assertEquals(Role.ROLE_USER, response.user().role());
        assertEquals("alice@enterprise.com", jwtService.extractUsername(response.accessToken()));
    }

    @Test
    void register_adminWithInvalidSecret_throwsBadRequest() {
        when(userRepository.existsByEmail("admin@enterprise.com")).thenReturn(false);

        assertThrows(
                BadRequestException.class,
                () -> authService.register(new RegisterRequest(
                        "Admin",
                        "admin@enterprise.com",
                        "Password123!",
                        Role.ROLE_ADMIN,
                        "wrong-secret"
                ))
        );
    }

    @Test
    void register_adminWithValidSecret_succeeds() {
        when(userRepository.existsByEmail("admin@enterprise.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        AuthResponse response = authService.register(new RegisterRequest(
                "Admin User",
                "admin@enterprise.com",
                "Password123!",
                Role.ROLE_ADMIN,
                "top-secret-admin-key"
        ));

        assertEquals(Role.ROLE_ADMIN, response.user().role());
        assertEquals("ROLE_ADMIN", jwtService.extractRole(response.accessToken()));
    }

    @Test
    void register_duplicateEmail_throwsConflict() {
        when(userRepository.existsByEmail("dup@enterprise.com")).thenReturn(true);

        assertThrows(
                DuplicateResourceException.class,
                () -> authService.register(new RegisterRequest(
                        "Dup User",
                        "dup@enterprise.com",
                        "Password123!",
                        Role.ROLE_USER,
                        null
                ))
        );
    }

    @Test
    void login_returnsShortLivedAccessAndRefreshTokens() {
        UUID userId = UUID.randomUUID();
        User user = new User("Bob", "bob@enterprise.com", passwordEncoder.encode("Password123!"), Role.ROLE_USER);
        user.setId(userId);
        CustomUserDetails principal = new CustomUserDetails(user);
        Authentication auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(auth);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        AuthResponse response = authService.login(new LoginRequest("BOB@enterprise.com", "Password123!"));

        assertEquals("bob@enterprise.com", response.user().email());
        assertEquals("Bearer", response.tokenType());
        assertEquals(900_000L, response.expiresInMs());
        assertNotNull(response.refreshToken());
        assertEquals("ROLE_USER", jwtService.extractRole(response.accessToken()));
    }

    @Test
    void refresh_rotatesTokenAndRevokesPreviousToken() {
        User user = new User("Bob", "bob@enterprise.com", "hash", Role.ROLE_USER);
        user.setId(UUID.randomUUID());
        String raw = "sample-refresh-token";
        RefreshToken existing = new RefreshToken(AuthService.sha256Hex(raw), user, Instant.now().plusSeconds(3600));

        when(refreshTokenRepository.findByTokenHash(AuthService.sha256Hex(raw)))
                .thenReturn(Optional.of(existing));

        AuthResponse refreshed = authService.refresh(new RefreshTokenRequest(raw));

        assertTrue(existing.isRevoked());
        assertNotNull(refreshed.accessToken());
        assertNotNull(refreshed.refreshToken());
        assertEquals("bob@enterprise.com", jwtService.extractUsername(refreshed.accessToken()));
    }

    @Test
    void refresh_withRevokedToken_throwsBadCredentials() {
        User user = new User("Bob", "bob@enterprise.com", "hash", Role.ROLE_USER);
        user.setId(UUID.randomUUID());
        String raw = "revoked-refresh-token";
        RefreshToken revoked = new RefreshToken(AuthService.sha256Hex(raw), user, Instant.now().plusSeconds(3600));
        revoked.setRevoked(true);

        when(refreshTokenRepository.findByTokenHash(AuthService.sha256Hex(raw)))
                .thenReturn(Optional.of(revoked));

        assertThrows(BadCredentialsException.class, () -> authService.refresh(new RefreshTokenRequest(raw)));
    }
}
