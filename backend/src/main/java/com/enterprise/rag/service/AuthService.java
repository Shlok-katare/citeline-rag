package com.enterprise.rag.service;

import com.enterprise.rag.dto.auth.AuthResponse;
import com.enterprise.rag.dto.auth.LoginRequest;
import com.enterprise.rag.dto.auth.RegisterRequest;
import com.enterprise.rag.dto.auth.UserProfileResponse;
import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.BadRequestException;
import com.enterprise.rag.exception.DuplicateResourceException;
import com.enterprise.rag.repository.UserRepository;
import com.enterprise.rag.security.CustomUserDetails;
import com.enterprise.rag.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles user registration, credential authentication, and JWT issuance.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final String adminRegistrationSecret;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuthenticationManager authenticationManager,
            @Value("${app.auth.admin-registration-secret:}") String adminRegistrationSecret
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
        this.adminRegistrationSecret = adminRegistrationSecret;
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
        String token = jwtService.generateToken(userDetails);
        return AuthResponse.bearer(token, jwtService.getExpirationMs(), UserProfileResponse.from(savedUser));
    }

    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
        );

        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        String token = jwtService.generateToken(userDetails);
        return AuthResponse.bearer(token, jwtService.getExpirationMs(), UserProfileResponse.from(userDetails));
    }

    public UserProfileResponse getCurrentUser(CustomUserDetails userDetails) {
        return UserProfileResponse.from(userDetails);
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
