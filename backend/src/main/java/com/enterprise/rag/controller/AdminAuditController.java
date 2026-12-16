package com.enterprise.rag.controller;

import com.enterprise.rag.dto.admin.AuditLogResponse;
import com.enterprise.rag.entity.QueryHistory;
import com.enterprise.rag.repository.QueryHistoryRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only security audit endpoint exposing organization-wide RAG query and citation logs.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminAuditController {

    private final QueryHistoryRepository queryHistoryRepository;
    private final ObjectMapper objectMapper;

    public AdminAuditController(QueryHistoryRepository queryHistoryRepository, ObjectMapper objectMapper) {
        this.queryHistoryRepository = queryHistoryRepository;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<AuditLogResponse>> getAuditLogs() {
        List<AuditLogResponse> logs = queryHistoryRepository.findTop200ByOrderByCreatedAtDesc()
                .stream()
                .map(this::toAuditLogResponse)
                .toList();
        return ResponseEntity.ok(logs);
    }

    private AuditLogResponse toAuditLogResponse(QueryHistory item) {
        String email = item.getUser() != null ? item.getUser().getEmail() : "unknown";
        String fullName = item.getUser() != null ? item.getUser().getFullName() : "Unknown";
        String role = item.getUserRole() != null
                ? item.getUserRole()
                : (item.getUser() != null && item.getUser().getRole() != null
                        ? item.getUser().getRole().name()
                        : "ROLE_USER");

        return new AuditLogResponse(
                item.getId(),
                email,
                fullName,
                role,
                item.getQuestion(),
                extractCitedDocLabels(item.getCitedDocuments()),
                item.getRetrievedChunksCount(),
                item.getVerifiedClaimsCount(),
                item.getUnsupportedClaimsCount(),
                item.getFeedback(),
                item.getLatencyMs(),
                item.getCreatedAt()
        );
    }

    private List<String> extractCitedDocLabels(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode array = objectMapper.readTree(json);
            if (!array.isArray()) {
                return List.of();
            }
            Set<String> labels = new LinkedHashSet<>();
            for (JsonNode node : array) {
                String fileName = node.path("fileName").asText("");
                int page = node.path("pageNumber").asInt(0);
                if (!fileName.isBlank()) {
                    labels.add(page > 0 ? fileName + " (p." + page + ")" : fileName);
                }
            }
            return new ArrayList<>(labels);
        } catch (Exception ex) {
            return List.of();
        }
    }
}
