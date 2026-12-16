package com.enterprise.rag.dto.rag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * User feedback payload ("UP", "DOWN", or "NONE") for an answered RAG query.
 */
public record RagFeedbackRequest(
        @NotBlank(message = "Feedback value is required")
        @Pattern(regexp = "(?i)^(UP|DOWN|NONE)$", message = "Feedback must be UP, DOWN, or NONE")
        String feedback
) {
}
