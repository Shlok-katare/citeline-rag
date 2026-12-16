package com.enterprise.rag.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Reranks RRF-fused hybrid retrieval candidates using Cohere Rerank (when COHERE_API_KEY is set)
 * or a built-in cross-feature lexical/semantic relevance scorer.
 */
@Service
public class RerankerService {

    private static final Logger log = LoggerFactory.getLogger(RerankerService.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(6);

    private final String cohereApiKey;
    private final String cohereModel;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public RerankerService(
            @Value("${app.rag.cohere-api-key:}") String cohereApiKey,
            @Value("${app.rag.cohere-model:rerank-v3.5}") String cohereModel,
            ObjectMapper objectMapper
    ) {
        this.cohereApiKey = cohereApiKey;
        this.cohereModel = cohereModel;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .build();
    }

    public List<RetrievalCandidate> rerank(String query, List<RetrievalCandidate> candidates, int topK) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }

        if (cohereApiKey != null && !cohereApiKey.isBlank() && !cohereApiKey.startsWith("your-")) {
            List<RetrievalCandidate> cohereRanked = tryCohereRerank(query, candidates, topK);
            if (!cohereRanked.isEmpty()) {
                return cohereRanked;
            }
        }

        return localCrossScoreRerank(query, candidates, topK);
    }

    public List<RetrievalCandidate> localCrossScoreRerank(
            String query,
            List<RetrievalCandidate> candidates,
            int topK
    ) {
        List<String> queryTerms = Bm25RetrieverService.tokenize(query);
        String normalizedQuery = query.toLowerCase(Locale.ROOT).trim();

        double maxRrf = candidates.stream()
                .mapToDouble(RetrievalCandidate::rrfScore)
                .max()
                .orElse(1.0);
        if (maxRrf <= 0.0) {
            maxRrf = 1.0;
        }

        List<RetrievalCandidate> scored = new ArrayList<>(candidates.size());
        for (RetrievalCandidate c : candidates) {
            String passageLower = (c.text() != null ? c.text() : "").toLowerCase(Locale.ROOT);
            String sectionLower = (c.sectionTitle() != null ? c.sectionTitle() : "").toLowerCase(Locale.ROOT);

            double termCoverage = computeTermCoverage(queryTerms, passageLower);
            double headingBoost = computeTermCoverage(queryTerms, sectionLower) * 0.15;
            double exactPhraseBoost = (!normalizedQuery.isBlank() && passageLower.contains(normalizedQuery)) ? 0.15 : 0.0;
            double vectorScore = c.vectorScore() != null ? Math.max(0.0, Math.min(1.0, c.vectorScore())) : 0.0;
            double rrfNorm = c.rrfScore() / maxRrf;

            double finalScore = Math.min(
                    1.0,
                    (0.40 * vectorScore) + (0.30 * rrfNorm) + (0.30 * termCoverage) + headingBoost + exactPhraseBoost
            );

            scored.add(c.withFinalScore(finalScore));
        }

        scored.sort(Comparator.comparingDouble(RetrievalCandidate::finalScore).reversed());
        return scored.size() > topK ? scored.subList(0, topK) : scored;
    }

    private List<RetrievalCandidate> tryCohereRerank(
            String query,
            List<RetrievalCandidate> candidates,
            int topK
    ) {
        try {
            List<String> docs = candidates.stream()
                    .map(c -> (c.sectionTitle() != null ? c.sectionTitle() + "\n" : "") + c.text())
                    .toList();

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", cohereModel);
            body.put("query", query);
            body.put("documents", docs);
            body.put("top_n", Math.min(topK, candidates.size()));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.cohere.com/v2/rerank"))
                    .timeout(TIMEOUT)
                    .header("Authorization", "Bearer " + cohereApiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Cohere rerank returned HTTP {}; falling back to local reranker", response.statusCode());
                return List.of();
            }

            JsonNode root = objectMapper.readTree(response.body());
            JsonNode results = root.path("results");
            if (!results.isArray()) {
                return List.of();
            }

            List<RetrievalCandidate> reranked = new ArrayList<>();
            for (JsonNode item : results) {
                int idx = item.path("index").asInt(-1);
                double score = item.path("relevance_score").asDouble(0.0);
                if (idx >= 0 && idx < candidates.size()) {
                    reranked.add(candidates.get(idx).withFinalScore(score));
                }
            }
            return reranked;
        } catch (Exception ex) {
            log.warn("Cohere rerank call failed ({}); falling back to local reranker", ex.getMessage());
            return List.of();
        }
    }

    private double computeTermCoverage(List<String> queryTerms, String textLower) {
        if (queryTerms.isEmpty() || textLower.isEmpty()) {
            return 0.0;
        }
        Set<String> passageTokens = new HashSet<>(Bm25RetrieverService.tokenize(textLower));
        long hits = queryTerms.stream().filter(passageTokens::contains).count();
        return (double) hits / queryTerms.size();
    }

    public record RetrievalCandidate(
            String chunkId,
            String docId,
            String docName,
            int pageNumber,
            String sectionTitle,
            int chunkIndex,
            String allowedRoles,
            String text,
            Double vectorScore,
            Double bm25Score,
            double rrfScore,
            double finalScore
    ) {
        public RetrievalCandidate withFinalScore(double score) {
            return new RetrievalCandidate(
                    chunkId, docId, docName, pageNumber, sectionTitle, chunkIndex,
                    allowedRoles, text, vectorScore, bm25Score, rrfScore, score
            );
        }
    }
}
