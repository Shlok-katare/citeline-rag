package com.enterprise.rag.dto.rag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Request payload for querying the enterprise RAG knowledge base.
 */
public record RagQueryRequest(
        @NotBlank(message = "Question must not be blank")
        @Size(max = 2000, message = "Question must not exceed 2000 characters")
        String question,

        @Min(value = 1, message = "topK must be at least 1")
        @Max(value = 10, message = "topK must not exceed 10")
        Integer topK,

        UUID documentId
) {
}
