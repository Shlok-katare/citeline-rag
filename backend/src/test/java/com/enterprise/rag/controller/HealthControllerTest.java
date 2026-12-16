package com.enterprise.rag.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.enterprise.rag.config.CorsConfig;
import com.enterprise.rag.config.SecurityConfig;
import com.enterprise.rag.exception.GlobalExceptionHandler;
import com.enterprise.rag.security.CustomUserDetailsService;
import com.enterprise.rag.security.JwtAccessDeniedHandler;
import com.enterprise.rag.security.JwtAuthenticationEntryPoint;
import com.enterprise.rag.security.JwtAuthenticationFilter;
import com.enterprise.rag.security.JwtService;
import com.enterprise.rag.service.HealthCheckService;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = HealthController.class)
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
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HealthCheckService healthCheckService;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void health_whenAllSystemsUp_returnsOk() throws Exception {
        when(healthCheckService.checkHealth()).thenReturn(Map.of(
                "status", "UP",
                "database", "PostgreSQL Connected",
                "vectorStore", "Pinecone (enterprise-rag) Ready",
                "llm", "gemini-3.5-flash-lite Reachable"
        ));

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void health_whenDegraded_returnsOkWithDegradedStatus() throws Exception {
        when(healthCheckService.checkHealth()).thenReturn(Map.of(
                "status", "DEGRADED",
                "database", "PostgreSQL Connected",
                "vectorStore", "Pinecone unreachable",
                "llm", "gemini-3.5-flash-lite Reachable"
        ));

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEGRADED"));
    }

    @Test
    void health_whenDown_returnsServiceUnavailable() throws Exception {
        when(healthCheckService.checkHealth()).thenReturn(Map.of(
                "status", "DOWN",
                "database", "PostgreSQL unreachable"
        ));

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"));
    }
}
