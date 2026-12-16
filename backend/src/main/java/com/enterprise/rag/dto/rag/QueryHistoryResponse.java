package com.enterprise.rag.dto.rag;

import com.enterprise.rag.entity.QueryHistory;
import java.time.Instant;
import java.util.UUID;

/**
 * Read-only projection of a user's historical RAG query, citations, verification metrics, and feedback.
 */
public record QueryHistoryResponse(
        UUID id,
        String question,
        String answer,
        String citedDocuments,
        Integer retrievedChunksCount,
        Integer verifiedClaimsCount,
        Integer unsupportedClaimsCount,
        String feedback,
        Long latencyMs,
        Instant createdAt
) {
    public static QueryHistoryResponse from(QueryHistory history) {
        return new QueryHistoryResponse(
                history.getId(),
                history.getQuestion(),
                history.getAnswer(),
                history.getCitedDocuments(),
                history.getRetrievedChunksCount(),
                history.getVerifiedClaimsCount(),
                history.getUnsupportedClaimsCount(),
                history.getFeedback(),
                history.getLatencyMs(),
                history.getCreatedAt()
        );
    }
}
