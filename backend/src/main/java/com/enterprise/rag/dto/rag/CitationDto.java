package com.enterprise.rag.dto.rag;

/**
 * Exact document chunk citation supporting a RAG-generated answer.
 */
public record CitationDto(
        String documentId,
        String fileName,
        Integer pageNumber,
        Integer chunkIndex,
        Double score,
        String snippet
) {
}
