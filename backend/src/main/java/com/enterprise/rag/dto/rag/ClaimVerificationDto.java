package com.enterprise.rag.dto.rag;

/**
 * Per-claim verification outcome produced by {@link com.enterprise.rag.rag.CitationVerificationService}.
 */
public record ClaimVerificationDto(
        String claim,
        boolean verified,
        String citedSource,
        String reason
) {
}
