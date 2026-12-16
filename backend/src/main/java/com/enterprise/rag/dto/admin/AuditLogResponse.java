package com.enterprise.rag.dto.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Admin audit log projection capturing user identity, role, question, cited documents, verification metrics, and timestamp.
 */
public record AuditLogResponse(
        UUID id,
        String userEmail,
        String userName,
        String userRole,
        String question,
        List<String> citedDocuments,
        Integer retrievedChunksCount,
        Integer verifiedClaimsCount,
        Integer unsupportedClaimsCount,
        String feedback,
        Long latencyMs,
        Instant timestamp
) {
}
