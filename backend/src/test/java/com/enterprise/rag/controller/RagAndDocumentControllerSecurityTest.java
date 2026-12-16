package com.enterprise.rag.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.enterprise.rag.config.CorsConfig;
import com.enterprise.rag.config.SecurityConfig;
import com.enterprise.rag.dto.document.DocumentResponse;
import com.enterprise.rag.dto.rag.CitationDto;
import com.enterprise.rag.dto.rag.ClaimVerificationDto;
import com.enterprise.rag.dto.rag.RagQueryRequest;
import com.enterprise.rag.dto.rag.RagQueryResponse;
import com.enterprise.rag.entity.DocumentStatus;
import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.GlobalExceptionHandler;
import com.enterprise.rag.security.CustomUserDetails;
import com.enterprise.rag.security.CustomUserDetailsService;
import com.enterprise.rag.security.JwtAccessDeniedHandler;
import com.enterprise.rag.security.JwtAuthenticationEntryPoint;
import com.enterprise.rag.security.JwtAuthenticationFilter;
import com.enterprise.rag.security.JwtService;
import com.enterprise.rag.service.DocumentIngestionService;
import com.enterprise.rag.service.DocumentIngestionService.StoredPdfFile;
import com.enterprise.rag.service.RagQueryService;
import com.enterprise.rag.dto.rag.QueryHistoryResponse;
import com.enterprise.rag.dto.rag.RagFeedbackRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {DocumentController.class, RagQueryController.class})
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
class RagAndDocumentControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private DocumentIngestionService documentIngestionService;

    @MockitoBean
    private RagQueryService ragQueryService;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    private String adminToken;
    private String userToken;

    @BeforeEach
    void setUp() {
        User admin = new User("Admin", "admin@enterprise.com", "hashed", Role.ROLE_ADMIN);
        admin.setId(UUID.randomUUID());
        CustomUserDetails adminDetails = new CustomUserDetails(admin);
        adminToken = jwtService.generateToken(adminDetails);

        User user = new User("User", "user@enterprise.com", "hashed", Role.ROLE_USER);
        user.setId(UUID.randomUUID());
        CustomUserDetails userDetails = new CustomUserDetails(user);
        userToken = jwtService.generateToken(userDetails);

        when(customUserDetailsService.loadUserByUsername("admin@enterprise.com")).thenReturn(adminDetails);
        when(customUserDetailsService.loadUserByUsername("user@enterprise.com")).thenReturn(userDetails);
    }

    @Test
    void uploadDocument_asRoleAdmin_returnsCreated() throws Exception {
        UUID docId = UUID.randomUUID();
        DocumentResponse response = new DocumentResponse(
                docId, "policy.pdf", MediaType.APPLICATION_PDF_VALUE, 1024L,
                4, 2, "ROLE_USER,ROLE_ADMIN", DocumentStatus.INDEXED, null, "admin@enterprise.com",
                Instant.now(), Instant.now()
        );
        when(documentIngestionService.enqueueDocument(any(), any(), any())).thenReturn(response);

        MockMultipartFile file = new MockMultipartFile(
                "file", "policy.pdf", MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.4\ncontent".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/documents/upload")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(docId.toString()))
                .andExpect(jsonPath("$.status").value("INDEXED"));
    }

    @Test
    void uploadDocument_asRoleUser_returnsForbidden() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "policy.pdf", MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.4\ncontent".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/documents/upload")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteDocument_asRoleAdmin_returnsNoContent() throws Exception {
        UUID docId = UUID.randomUUID();

        mockMvc.perform(delete("/api/documents/{id}", docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        verify(documentIngestionService).deleteDocument(docId);
    }

    @Test
    void deleteDocument_asRoleUser_returnsForbidden() throws Exception {
        mockMvc.perform(delete("/api/documents/{id}", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void listDocuments_asRoleUser_returnsOk() throws Exception {
        when(documentIngestionService.listDocumentsForUser(any())).thenReturn(List.of());

        mockMvc.perform(get("/api/documents")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk());
    }

    @Test
    void streamDocumentPdf_asAuthorizedUser_returnsPdfBytes() throws Exception {
        UUID docId = UUID.randomUUID();
        when(documentIngestionService.loadDocumentFile(any(), any()))
                .thenReturn(new StoredPdfFile("policy.pdf", "%PDF-1.4\n%test".getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get("/api/documents/{id}/file", docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .contentType(MediaType.APPLICATION_PDF));
    }

    @Test
    void submitFeedback_asOwner_returnsUpdatedHistory() throws Exception {
        UUID queryId = UUID.randomUUID();
        QueryHistoryResponse updated = new QueryHistoryResponse(
                queryId, "Q", "A", "[]", 1, 1, 0, "UP", 95L, Instant.now()
        );
        when(ragQueryService.submitFeedback(any(), any(), any())).thenReturn(updated);

        mockMvc.perform(post("/api/rag/history/{id}/feedback", queryId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RagFeedbackRequest("UP"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.feedback").value("UP"));
    }

    @Test
    void queryRag_withoutAuth_returnsUnauthorized() throws Exception {
        RagQueryRequest request = new RagQueryRequest("What is the retention policy?", 5, null);

        mockMvc.perform(post("/api/rag/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void queryRag_asRoleUser_returnsCitedResponse() throws Exception {
        UUID queryId = UUID.randomUUID();
        RagQueryResponse response = new RagQueryResponse(
                queryId,
                "What is the retention policy?",
                "Records are retained for 7 years [compliance.pdf, p. 12].",
                List.of(new CitationDto(
                        UUID.randomUUID().toString(),
                        "compliance.pdf",
                        12,
                        "Retention Schedule",
                        3,
                        0.89,
                        "All audit records must be retained for 7 years."
                )),
                List.of(new ClaimVerificationDto(
                        "Records are retained for 7 years [compliance.pdf, p. 12].",
                        true,
                        "compliance.pdf, p. 12",
                        "Supported by cited chunk"
                )),
                1,
                0,
                1,
                142L,
                Instant.now()
        );
        when(ragQueryService.queryKnowledgeBase(any(RagQueryRequest.class), any())).thenReturn(response);

        RagQueryRequest request = new RagQueryRequest("What is the retention policy?", 5, null);

        mockMvc.perform(post("/api/rag/query")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queryId").value(queryId.toString()))
                .andExpect(jsonPath("$.verifiedClaimsCount").value(1))
                .andExpect(jsonPath("$.citations[0].fileName").value("compliance.pdf"))
                .andExpect(jsonPath("$.citations[0].pageNumber").value(12))
                .andExpect(jsonPath("$.citations[0].sectionTitle").value("Retention Schedule"));
    }
}
