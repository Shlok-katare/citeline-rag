package com.enterprise.rag.dto.document;

import com.enterprise.rag.entity.DocumentMetadata;
import com.enterprise.rag.entity.DocumentStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Response projection for an ingested document's metadata and indexing status.
 */
public record DocumentResponse(
        UUID id,
        String fileName,
        String contentType,
        Long fileSizeBytes,
        Integer chunkCount,
        Integer pageCount,
        DocumentStatus status,
        String errorMessage,
        String uploadedByEmail,
        Instant uploadedAt,
        Instant indexedAt
) {
    public static DocumentResponse from(DocumentMetadata metadata) {
        return from(
                metadata,
                metadata.getUploadedBy() != null ? metadata.getUploadedBy().getEmail() : null
        );
    }

    public static DocumentResponse from(DocumentMetadata metadata, String uploadedByEmail) {
        return new DocumentResponse(
                metadata.getId(),
                metadata.getFileName(),
                metadata.getContentType(),
                metadata.getFileSizeBytes(),
                metadata.getChunkCount(),
                metadata.getPageCount(),
                metadata.getStatus(),
                metadata.getErrorMessage(),
                uploadedByEmail,
                metadata.getUploadedAt(),
                metadata.getIndexedAt()
        );
    }
}
