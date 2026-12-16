package com.enterprise.rag.service;

import com.enterprise.rag.dto.auth.AuthResponse;
import com.enterprise.rag.dto.auth.LoginRequest;
import com.enterprise.rag.dto.auth.RefreshTokenRequest;
import com.enterprise.rag.dto.auth.RegisterRequest;
import com.enterprise.rag.dto.auth.UserProfileResponse;
import com.enterprise.rag.entity.RefreshToken;
import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.BadRequestException;
import com.enterprise.rag.exception.DuplicateResourceException;
import com.enterprise.rag.repository.RefreshTokenRepository;
import com.enterprise.rag.repository.UserRepository;
import com.enterprise.rag.security.CustomUserDetails;
import com.enterprise.rag.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles user registration, credential authentication, short-lived JWT issuance,
 * and rotating refresh token lifecycle management.
 */
@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final String adminRegistrationSecret;
    private final long refreshExpirationMs;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuthenticationManager authenticationManager,
            @Value("${app.auth.admin-registration-secret:}") String adminRegistrationSecret,
            @Value("${app.jwt.refresh-expiration-ms:604800000}") long refreshExpirationMs
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
        this.adminRegistrationSecret = adminRegistrationSecret;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateResourceException("An account with email '" + normalizedEmail + "' already exists");
        }

        Role targetRole = request.role() != null ? request.role() : Role.ROLE_USER;
        validateAdminRegistration(targetRole, request.adminSecret());

        User user = new User(
                request.fullName().trim(),
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                targetRole
        );
        User savedUser = userRepository.save(user);

        CustomUserDetails userDetails = new CustomUserDetails(savedUser);
        String accessToken = jwtService.generateToken(userDetails);
        String refreshToken = issueRefreshToken(savedUser);
        return AuthResponse.bearer(
                accessToken,
                refreshToken,
                jwtService.getExpirationMs(),
                refreshExpirationMs,
                UserProfileResponse.from(savedUser)
        );
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
        );

        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        User user = userRepository.findById(userDetails.getId())
                .orElseThrow(() -> new BadCredentialsException("Authenticated user not found"));
        String accessToken = jwtService.generateToken(userDetails);
        String refreshToken = issueRefreshToken(user);
        return AuthResponse.bearer(
                accessToken,
                refreshToken,
                jwtService.getExpirationMs(),
                refreshExpirationMs,
                UserProfileResponse.from(userDetails)
        );
    }

    @Transactional
    public AuthResponse refresh(RefreshTokenRequest request) {
        String rawToken = request.refreshToken().trim();
        String hash = sha256Hex(rawToken);
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        if (stored.isRevoked() || stored.getExpiresAt().isBefore(Instant.now())) {
            throw new BadCredentialsException("Refresh token has expired or been revoked");
        }

        User user = stored.getUser();
        stored.setRevoked(true);
        refreshTokenRepository.save(stored);

        CustomUserDetails userDetails = new CustomUserDetails(user);
        String newAccessToken = jwtService.generateToken(userDetails);
        String newRefreshToken = issueRefreshToken(user);

        return AuthResponse.bearer(
                newAccessToken,
                newRefreshToken,
                jwtService.getExpirationMs(),
                refreshExpirationMs,
                UserProfileResponse.from(user)
        );
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        if (request == null || request.refreshToken() == null || request.refreshToken().isBlank()) {
            return;
        }
        String hash = sha256Hex(request.refreshToken().trim());
        refreshTokenRepository.findByTokenHash(hash).ifPresent(token -> {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
        });
    }

    public UserProfileResponse getCurrentUser(CustomUserDetails userDetails) {
        return UserProfileResponse.from(userDetails);
    }

    private String issueRefreshToken(User user) {
        byte[] bytes = new byte[48];
        SECURE_RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        RefreshToken entity = new RefreshToken(
                sha256Hex(rawToken),
                user,
                Instant.now().plusMillis(refreshExpirationMs)
        );
        refreshTokenRepository.save(entity);
        return rawToken;
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encoded = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(encoded);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private void validateAdminRegistration(Role targetRole, String providedSecret) {
        if (targetRole != Role.ROLE_ADMIN) {
            return;
        }
        if (adminRegistrationSecret == null || adminRegistrationSecret.isBlank()) {
            return;
        }
        if (providedSecret == null || providedSecret.isBlank()) {
            throw new BadRequestException("Admin registration secret is required for ROLE_ADMIN accounts");
        }
        boolean matches = MessageDigest.isEqual(
                adminRegistrationSecret.getBytes(StandardCharsets.UTF_8),
                providedSecret.getBytes(StandardCharsets.UTF_8)
        );
        if (!matches) {
            throw new BadRequestException("Invalid admin registration secret");
        }
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
