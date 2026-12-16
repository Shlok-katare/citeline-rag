package com.enterprise.rag.dto.rag;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Grounded answer, source citations, and claim verification metrics returned by the RAG pipeline.
 */
public record RagQueryResponse(
        UUID queryId,
        String question,
        String answer,
        List<CitationDto> citations,
        List<ClaimVerificationDto> claims,
        int verifiedClaimsCount,
        int unsupportedClaimsCount,
        int retrievedChunksCount,
        long latencyMs,
        Instant createdAt
) {
}
