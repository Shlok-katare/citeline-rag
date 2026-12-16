package com.enterprise.rag.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Checks real-time reachability of PostgreSQL, Pinecone vector store, and the configured LLM endpoint.
 */
@Service
public class HealthCheckService {

    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(3);

    private final DataSource dataSource;
    private final String pineconeApiKey;
    private final String pineconeIndexName;
    private final String aiApiKey;
    private final String aiBaseUrl;
    private final String chatModel;
    private final String embeddingModel;
    private final HttpClient httpClient;

    public HealthCheckService(
            DataSource dataSource,
            @Value("${spring.ai.vectorstore.pinecone.api-key:}") String pineconeApiKey,
            @Value("${spring.ai.vectorstore.pinecone.index-name:enterprise-rag}") String pineconeIndexName,
            @Value("${spring.ai.openai.api-key:}") String aiApiKey,
            @Value("${spring.ai.openai.base-url:https://generativelanguage.googleapis.com/v1beta/openai}") String aiBaseUrl,
            @Value("${spring.ai.openai.chat.options.model:gemini-3.5-flash-lite}") String chatModel,
            @Value("${spring.ai.openai.embedding.options.model:gemini-embedding-001}") String embeddingModel
    ) {
        this.dataSource = dataSource;
        this.pineconeApiKey = pineconeApiKey;
        this.pineconeIndexName = pineconeIndexName;
        this.aiApiKey = aiApiKey;
        this.aiBaseUrl = aiBaseUrl;
        this.chatModel = chatModel;
        this.embeddingModel = embeddingModel;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(PROBE_TIMEOUT)
                .build();
    }

    public Map<String, Object> checkHealth() {
        ComponentStatus dbStatus = checkDatabase();
        ComponentStatus vectorStatus = checkPinecone();
        ComponentStatus llmStatus = checkLlm();

        String overallStatus;
        if (!dbStatus.up() && !vectorStatus.up() && !llmStatus.up()) {
            overallStatus = "DOWN";
        } else if (!dbStatus.up()) {
            overallStatus = "DOWN";
        } else if (vectorStatus.up() && llmStatus.up()) {
            overallStatus = "UP";
        } else {
            overallStatus = "DEGRADED";
        }

        Map<String, Object> checks = new LinkedHashMap<>();
        checks.put("database", dbStatus.toMap());
        checks.put("vectorStore", vectorStatus.toMap());
        checks.put("llm", llmStatus.toMap());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", overallStatus);
        payload.put("database", dbStatus.detail());
        payload.put("vectorStore", vectorStatus.detail());
        payload.put("llm", llmStatus.detail());
        payload.put("chatModel", chatModel);
        payload.put("embeddingModel", embeddingModel);
        payload.put("checks", checks);
        payload.put("timestamp", Instant.now().toString());
        return payload;
    }

    protected ComponentStatus checkDatabase() {
        try (var conn = dataSource.getConnection()) {
            if (conn.isValid(2)) {
                return new ComponentStatus("UP", true, "PostgreSQL Connected");
            }
            return new ComponentStatus("DOWN", false, "PostgreSQL validation failed");
        } catch (Exception ex) {
            return new ComponentStatus("DOWN", false, "PostgreSQL unreachable");
        }
    }

    protected ComponentStatus checkPinecone() {
        if (pineconeApiKey == null || pineconeApiKey.isBlank() || pineconeApiKey.startsWith("your-")) {
            return new ComponentStatus("DOWN", false, "Pinecone API key not configured");
        }
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.pinecone.io/indexes/" + pineconeIndexName))
                    .timeout(PROBE_TIMEOUT)
                    .header("Api-Key", pineconeApiKey)
                    .header("X-Pinecone-Api-Version", "2025-04")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return new ComponentStatus("UP", true, "Pinecone (" + pineconeIndexName + ") Ready");
            }
            return new ComponentStatus("DOWN", false, "Pinecone HTTP " + response.statusCode());
        } catch (Exception ex) {
            return new ComponentStatus("DOWN", false, "Pinecone unreachable");
        }
    }

    protected ComponentStatus checkLlm() {
        if (aiApiKey == null || aiApiKey.isBlank() || aiApiKey.startsWith("your-")) {
            return new ComponentStatus("DOWN", false, "LLM API key not configured");
        }
        try {
            String normalizedBase = aiBaseUrl.endsWith("/")
                    ? aiBaseUrl.substring(0, aiBaseUrl.length() - 1)
                    : aiBaseUrl;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(normalizedBase + "/models"))
                    .timeout(PROBE_TIMEOUT)
                    .header("Authorization", "Bearer " + aiApiKey)
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return new ComponentStatus("UP", true, chatModel + " Reachable");
            }
            return new ComponentStatus("DOWN", false, "LLM HTTP " + response.statusCode());
        } catch (Exception ex) {
            return new ComponentStatus("DOWN", false, "LLM endpoint unreachable");
        }
    }

    public record ComponentStatus(String status, boolean up, String detail) {
        public Map<String, Object> toMap() {
            return Map.of("status", status, "detail", detail);
        }
    }
}
