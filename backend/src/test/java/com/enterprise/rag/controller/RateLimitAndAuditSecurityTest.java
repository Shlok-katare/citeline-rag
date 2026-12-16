package com.enterprise.rag.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.enterprise.rag.config.CorsConfig;
import com.enterprise.rag.config.SecurityConfig;
import com.enterprise.rag.dto.auth.AuthResponse;
import com.enterprise.rag.dto.auth.LoginRequest;
import com.enterprise.rag.dto.auth.UserProfileResponse;
import com.enterprise.rag.entity.QueryHistory;
import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.GlobalExceptionHandler;
import com.enterprise.rag.repository.QueryHistoryRepository;
import com.enterprise.rag.security.CustomUserDetails;
import com.enterprise.rag.security.CustomUserDetailsService;
import com.enterprise.rag.security.JwtAccessDeniedHandler;
import com.enterprise.rag.security.JwtAuthenticationEntryPoint;
import com.enterprise.rag.security.JwtAuthenticationFilter;
import com.enterprise.rag.security.JwtService;
import com.enterprise.rag.security.RateLimitFilter;
import com.enterprise.rag.security.RateLimiterService;
import com.enterprise.rag.service.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {AuthController.class, AdminAuditController.class})
@Import({
        SecurityConfig.class,
        CorsConfig.class,
        JwtService.class,
        JwtAuthenticationFilter.class,
        JwtAuthenticationEntryPoint.class,
        JwtAccessDeniedHandler.class,
        RateLimiterService.class,
        RateLimitFilter.class,
        GlobalExceptionHandler.class
})
@TestPropertySource(properties = {
        "app.jwt.secret=enterprise-rag-test-secret-key-at-least-32-bytes",
        "app.jwt.expiration-ms=900000",
        "app.cors.allowed-origins=http://localhost:5173",
        "app.rate-limit.enabled=true",
        "app.rate-limit.login-max-requests=2",
        "app.rate-limit.login-window-seconds=60"
})
class RateLimitAndAuditSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private RateLimiterService rateLimiterService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private QueryHistoryRepository queryHistoryRepository;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    private String adminToken;
    private String userToken;

    @BeforeEach
    void setUp() {
        rateLimiterService.resetAll();

        User admin = new User("Admin", "admin@enterprise.com", "hashed", Role.ROLE_ADMIN);
        admin.setId(UUID.randomUUID());
        CustomUserDetails adminDetails = new CustomUserDetails(admin);
        adminToken = jwtService.generateToken(adminDetails);

        User user = new User("Alice", "alice@enterprise.com", "hashed", Role.ROLE_USER);
        user.setId(UUID.randomUUID());
        CustomUserDetails userDetails = new CustomUserDetails(user);
        userToken = jwtService.generateToken(userDetails);

        when(customUserDetailsService.loadUserByUsername("admin@enterprise.com")).thenReturn(adminDetails);
        when(customUserDetailsService.loadUserByUsername("alice@enterprise.com")).thenReturn(userDetails);
    }

    @Test
    void login_whenRateLimitExceeded_returnsTooManyRequests() throws Exception {
        UserProfileResponse profile = new UserProfileResponse(
                UUID.randomUUID(), "Alice", "alice@enterprise.com", Role.ROLE_USER, Instant.now()
        );
        when(authService.login(any(LoginRequest.class)))
                .thenReturn(AuthResponse.bearer("jwt", "refresh", 900_000L, 604_800_000L, profile));

        String body = objectMapper.writeValueAsString(new LoginRequest("alice@enterprise.com", "Password123!"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429));
    }

    @Test
    void auditLogs_asRoleUser_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditLogs_asRoleAdmin_returnsAuditEntries() throws Exception {
        User user = new User("Alice", "alice@enterprise.com", "hashed", Role.ROLE_USER);
        user.setId(UUID.randomUUID());
        QueryHistory entry = new QueryHistory(
                user,
                "ROLE_USER",
                "What is the PTO policy?",
                "Employees receive 20 days [hr.pdf, p. 4].",
                "[{\"fileName\":\"hr.pdf\",\"pageNumber\":4}]",
                1,
                1,
                0,
                125L
        );
        entry.setId(UUID.randomUUID());

        when(queryHistoryRepository.findTop200ByOrderByCreatedAtDesc()).thenReturn(List.of(entry));

        mockMvc.perform(get("/api/admin/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userEmail").value("alice@enterprise.com"))
                .andExpect(jsonPath("$[0].userRole").value("ROLE_USER"))
                .andExpect(jsonPath("$[0].question").value("What is the PTO policy?"))
                .andExpect(jsonPath("$[0].citedDocuments[0]").value("hr.pdf (p.4)"));
    }
}
