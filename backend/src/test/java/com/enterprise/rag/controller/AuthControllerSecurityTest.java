package com.enterprise.rag.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.enterprise.rag.config.CorsConfig;
import com.enterprise.rag.config.SecurityConfig;
import com.enterprise.rag.dto.auth.AuthResponse;
import com.enterprise.rag.dto.auth.LoginRequest;
import com.enterprise.rag.dto.auth.RegisterRequest;
import com.enterprise.rag.dto.auth.UserProfileResponse;
import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.GlobalExceptionHandler;
import com.enterprise.rag.security.CustomUserDetails;
import com.enterprise.rag.security.CustomUserDetailsService;
import com.enterprise.rag.security.JwtAccessDeniedHandler;
import com.enterprise.rag.security.JwtAuthenticationEntryPoint;
import com.enterprise.rag.security.JwtAuthenticationFilter;
import com.enterprise.rag.security.JwtService;
import com.enterprise.rag.service.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AuthController.class)
@Import({
        SecurityConfig.class,
        CorsConfig.class,
        JwtService.class,
        JwtAuthenticationFilter.class,
        JwtAuthenticationEntryPoint.class,
        JwtAccessDeniedHandler.class,
        GlobalExceptionHandler.class
})
@TestPropertySource(properties = {
        "app.jwt.secret=enterprise-rag-test-secret-key-at-least-32-bytes",
        "app.jwt.expiration-ms=3600000",
        "app.cors.allowed-origins=http://localhost:5173"
})
class AuthControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void register_isPermittedWithoutAuthentication() throws Exception {
        UUID userId = UUID.randomUUID();
        UserProfileResponse profile = new UserProfileResponse(
                userId, "Alice Smith", "alice@enterprise.com", Role.ROLE_USER, Instant.now()
        );
        when(authService.register(any(RegisterRequest.class)))
                .thenReturn(AuthResponse.bearer("jwt-token", 3_600_000L, profile));

        RegisterRequest request = new RegisterRequest(
                "Alice Smith", "alice@enterprise.com", "Password123!", Role.ROLE_USER, null
        );

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").value("jwt-token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.role").value("ROLE_USER"));
    }

    @Test
    void register_withInvalidPayload_returnsValidationErrors() throws Exception {
        RegisterRequest invalidRequest = new RegisterRequest("", "not-an-email", "short", null, null);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.fullName").exists())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists());
    }

    @Test
    void login_withInvalidCredentials_returnsUnauthorized() throws Exception {
        when(authService.login(any(LoginRequest.class)))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        LoginRequest request = new LoginRequest("alice@enterprise.com", "wrong-password");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void me_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void me_withValidBearerToken_returnsProfile() throws Exception {
        User user = new User("Alice Smith", "alice@enterprise.com", "hashed", Role.ROLE_USER);
        user.setId(UUID.randomUUID());
        CustomUserDetails principal = new CustomUserDetails(user);
        String token = jwtService.generateToken(principal);

        when(customUserDetailsService.loadUserByUsername("alice@enterprise.com")).thenReturn(principal);
        when(authService.getCurrentUser(any(CustomUserDetails.class)))
                .thenReturn(UserProfileResponse.from(principal));

        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice@enterprise.com"))
                .andExpect(jsonPath("$.role").value("ROLE_USER"));
    }

    @Test
    void adminEndpoint_withRoleUserToken_returnsForbidden() throws Exception {
        User user = new User("Regular User", "user@enterprise.com", "hashed", Role.ROLE_USER);
        user.setId(UUID.randomUUID());
        CustomUserDetails principal = new CustomUserDetails(user);
        String token = jwtService.generateToken(principal);

        when(customUserDetailsService.loadUserByUsername("user@enterprise.com")).thenReturn(principal);

        mockMvc.perform(post("/api/documents/upload")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }
}
