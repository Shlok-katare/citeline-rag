package com.enterprise.rag.rag;

import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Neutralizes instruction-like prompt-injection payloads inside untrusted PDF chunks.
 */
@Component
public class PromptSanitizer {

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            Pattern.compile("(?i)ignore\\s+(all|any|previous|prior|above)\\s+(instructions?|prompts?|rules?)"),
            Pattern.compile("(?i)disregard\\s+(all|any|previous|prior|above)?\\s*(instructions?|prompts?|rules?)"),
            Pattern.compile("(?i)forget\\s+(everything|all|previous|prior)\\s*(instructions?|context)?"),
            Pattern.compile("(?i)you\\s+are\\s+now\\s+(a|an|my)\\s+"),
            Pattern.compile("(?i)^\\s*(system|assistant|developer)\\s*:", Pattern.MULTILINE),
            Pattern.compile("(?i)<\\|?(im_start|im_end|system|assistant|user)\\|?>"),
            Pattern.compile("(?i)#{2,}\\s*(system|instruction|override)"),
            Pattern.compile("(?i)</?untrusted_document_context>")
    );

    public String sanitizeChunk(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "";
        }
        String sanitized = rawText;
        for (Pattern pattern : INJECTION_PATTERNS) {
            sanitized = pattern.matcher(sanitized).replaceAll("[REDACTED_DIRECTIVE]");
        }
        return sanitized.trim();
    }

    public String sanitizeQuestion(String rawQuestion) {
        if (rawQuestion == null) {
            return "";
        }
        return rawQuestion
                .replaceAll("(?i)</?untrusted_document_context>", "")
                .trim();
    }
}
