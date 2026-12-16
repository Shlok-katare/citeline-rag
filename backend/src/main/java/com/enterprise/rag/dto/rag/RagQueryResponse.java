package com.enterprise.rag.dto.rag;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Grounded answer and source citations returned by the RAG query pipeline.
 */
public record RagQueryResponse(
        UUID queryId,
        String question,
        String answer,
        List<CitationDto> citations,
        int retrievedChunksCount,
        long latencyMs,
        Instant createdAt
) {
}
