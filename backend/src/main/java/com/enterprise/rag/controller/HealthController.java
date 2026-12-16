package com.enterprise.rag.controller;

import java.time.Instant;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lightweight public health endpoint for frontend connectivity and presentation telemetry.
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final DataSource dataSource;
    private final String chatModel;
    private final String embeddingModel;
    private final String indexName;

    public HealthController(
            DataSource dataSource,
            @Value("${spring.ai.openai.chat.options.model:gemini-3.5-flash-lite}") String chatModel,
            @Value("${spring.ai.openai.embedding.options.model:gemini-embedding-001}") String embeddingModel,
            @Value("${spring.ai.vectorstore.pinecone.index-name:enterprise-rag}") String indexName
    ) {
        this.dataSource = dataSource;
        this.chatModel = chatModel;
        this.embeddingModel = embeddingModel;
        this.indexName = indexName;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        boolean dbUp = false;
        try (var conn = dataSource.getConnection()) {
            dbUp = conn.isValid(2);
        } catch (Exception ignored) {
            dbUp = false;
        }

        return ResponseEntity.ok(Map.of(
                "status", dbUp ? "UP" : "DEGRADED",
                "database", dbUp ? "PostgreSQL Connected" : "PostgreSQL Unavailable",
                "vectorStore", "Pinecone (" + indexName + ")",
                "chatModel", chatModel,
                "embeddingModel", embeddingModel,
                "timestamp", Instant.now().toString()
        ));
    }
}
