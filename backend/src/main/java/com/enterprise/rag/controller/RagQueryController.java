package com.enterprise.rag.controller;

import com.enterprise.rag.dto.rag.QueryHistoryResponse;
import com.enterprise.rag.dto.rag.RagFeedbackRequest;
import com.enterprise.rag.dto.rag.RagQueryRequest;
import com.enterprise.rag.dto.rag.RagQueryResponse;
import com.enterprise.rag.security.CustomUserDetails;
import com.enterprise.rag.service.RagQueryService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for submitting natural-language RAG queries and reading user query history.
 */
@RestController
@RequestMapping("/api/rag")
public class RagQueryController {

    private final RagQueryService ragQueryService;

    public RagQueryController(RagQueryService ragQueryService) {
        this.ragQueryService = ragQueryService;
    }

    @PostMapping("/query")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<RagQueryResponse> query(
            @Valid @RequestBody RagQueryRequest request,
            @AuthenticationPrincipal CustomUserDetails currentUser
    ) {
        return ResponseEntity.ok(ragQueryService.queryKnowledgeBase(request, currentUser));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<List<QueryHistoryResponse>> history(
            @AuthenticationPrincipal CustomUserDetails currentUser
    ) {
        return ResponseEntity.ok(ragQueryService.getUserQueryHistory(currentUser));
    }

    @PostMapping("/history/{id}/feedback")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<QueryHistoryResponse> submitFeedback(
            @PathVariable UUID id,
            @Valid @RequestBody RagFeedbackRequest request,
            @AuthenticationPrincipal CustomUserDetails currentUser
    ) {
        return ResponseEntity.ok(ragQueryService.submitFeedback(id, request.feedback(), currentUser));
    }
}
