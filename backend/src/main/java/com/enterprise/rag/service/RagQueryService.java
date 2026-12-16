package com.enterprise.rag.service;

import com.enterprise.rag.dto.rag.CitationDto;
import com.enterprise.rag.dto.rag.QueryHistoryResponse;
import com.enterprise.rag.dto.rag.RagQueryRequest;
import com.enterprise.rag.dto.rag.RagQueryResponse;
import com.enterprise.rag.entity.QueryHistory;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.ResourceNotFoundException;
import com.enterprise.rag.repository.QueryHistoryRepository;
import com.enterprise.rag.repository.UserRepository;
import com.enterprise.rag.security.CustomUserDetails;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Performs semantic similarity search in Pinecone and generates grounded,
 * source-cited answers via Spring AI {@link ChatClient}.
 */
@Service
public class RagQueryService {

    private static final Logger log = LoggerFactory.getLogger(RagQueryService.class);
    private static final int MAX_SNIPPET_LENGTH = 280;
    private static final String NO_CONTEXT_RESPONSE =
            "I could not find any relevant information in the indexed enterprise documents to answer your question.";

    private final VectorStore vectorStore;
    private final ChatClient chatClient;
    private final QueryHistoryRepository queryHistoryRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final int defaultTopK;
    private final double similarityThreshold;

    public RagQueryService(
            VectorStore vectorStore,
            ChatClient chatClient,
            QueryHistoryRepository queryHistoryRepository,
            UserRepository userRepository,
            ObjectMapper objectMapper,
            @Value("${app.rag.top-k:5}") int defaultTopK,
            @Value("${app.rag.similarity-threshold:0.35}") double similarityThreshold
    ) {
        this.vectorStore = vectorStore;
        this.chatClient = chatClient;
        this.queryHistoryRepository = queryHistoryRepository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.defaultTopK = defaultTopK;
        this.similarityThreshold = similarityThreshold;
    }

    public RagQueryResponse queryKnowledgeBase(RagQueryRequest request, CustomUserDetails currentUser) {
        long startNanos = System.nanoTime();
        String question = request.question().trim();
        int effectiveTopK = request.topK() != null ? request.topK() : defaultTopK;

        User user = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));

        SearchRequest.Builder searchBuilder = SearchRequest.builder()
                .query(question)
                .topK(effectiveTopK)
                .similarityThreshold(similarityThreshold);

        if (request.documentId() != null) {
            searchBuilder.filterExpression(
                    new FilterExpressionBuilder().eq("documentId", request.documentId().toString()).build()
            );
        }

        List<Document> retrievedDocs = vectorStore.similaritySearch(searchBuilder.build());
        if (retrievedDocs == null || retrievedDocs.isEmpty()) {
            long latencyMs = elapsedMillis(startNanos);
            QueryHistory savedHistory = queryHistoryRepository.save(new QueryHistory(
                    user,
                    question,
                    NO_CONTEXT_RESPONSE,
                    "[]",
                    0,
                    latencyMs
            ));
            return new RagQueryResponse(
                    savedHistory.getId(),
                    question,
                    NO_CONTEXT_RESPONSE,
                    List.of(),
                    0,
                    latencyMs,
                    savedHistory.getCreatedAt()
            );
        }

        List<CitationDto> citations = extractCitations(retrievedDocs);
        String augmentedPrompt = buildAugmentedPrompt(question, retrievedDocs);
        String answer = chatClient.prompt()
                .user(augmentedPrompt)
                .call()
                .content();

        if (answer == null || answer.isBlank()) {
            answer = NO_CONTEXT_RESPONSE;
        }

        long latencyMs = elapsedMillis(startNanos);
        String serializedCitations = serializeCitations(citations);

        QueryHistory savedHistory = queryHistoryRepository.save(new QueryHistory(
                user,
                question,
                answer,
                serializedCitations,
                retrievedDocs.size(),
                latencyMs
        ));

        log.info(
                "RAG query answered for user={} (chunks={}, latencyMs={})",
                currentUser.getEmail(), retrievedDocs.size(), latencyMs
        );

        return new RagQueryResponse(
                savedHistory.getId(),
                question,
                answer,
                citations,
                retrievedDocs.size(),
                latencyMs,
                savedHistory.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<QueryHistoryResponse> getUserQueryHistory(CustomUserDetails currentUser) {
        return queryHistoryRepository.findByUserIdOrderByCreatedAtDesc(currentUser.getId()).stream()
                .map(QueryHistoryResponse::from)
                .toList();
    }

    private List<CitationDto> extractCitations(List<Document> documents) {
        List<CitationDto> citations = new ArrayList<>(documents.size());
        for (Document doc : documents) {
            Map<String, Object> metadata = doc.getMetadata();
            String documentId = getStringMetadata(metadata, "documentId", doc.getId());
            String fileName = getStringMetadata(metadata, "fileName", "Unknown Document");
            Integer pageNumber = getIntegerMetadata(metadata, "pageNumber", 1);
            Integer chunkIndex = getIntegerMetadata(metadata, "chunkIndex", 0);
            Double score = resolveScore(doc, metadata);
            String snippet = buildSnippet(doc.getText());

            citations.add(new CitationDto(documentId, fileName, pageNumber, chunkIndex, score, snippet));
        }
        return citations;
    }

    private String buildAugmentedPrompt(String question, List<Document> retrievedDocs) {
        StringBuilder contextBuilder = new StringBuilder();
        for (int i = 0; i < retrievedDocs.size(); i++) {
            Document doc = retrievedDocs.get(i);
            Map<String, Object> metadata = doc.getMetadata();
            String fileName = getStringMetadata(metadata, "fileName", "Unknown Document");
            Integer pageNumber = getIntegerMetadata(metadata, "pageNumber", 1);
            String chunkText = doc.getText() != null ? doc.getText().trim() : "";

            contextBuilder.append("[Source ")
                    .append(i + 1)
                    .append(" | File: ")
                    .append(fileName)
                    .append(" | Page: ")
                    .append(pageNumber)
                    .append("]\n")
                    .append(chunkText)
                    .append("\n\n");
        }

        return """
                Context Excerpts:
                %s
                User Question:
                %s

                Instructions:
                Answer the user's question strictly from the context excerpts above.
                Cite your sources inline using [Source N] along with the file name and page number.
                If the answer is not present in the context, state that the indexed documents do not contain enough information.
                """.formatted(contextBuilder.toString().trim(), question);
    }

    private String buildSnippet(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= MAX_SNIPPET_LENGTH) {
            return normalized;
        }
        return normalized.substring(0, MAX_SNIPPET_LENGTH - 3) + "...";
    }

    private String getStringMetadata(Map<String, Object> metadata, String key, String fallback) {
        if (metadata == null || metadata.get(key) == null) {
            return fallback;
        }
        String value = metadata.get(key).toString().trim();
        return value.isEmpty() ? fallback : value;
    }

    private Integer getIntegerMetadata(Map<String, Object> metadata, String key, int fallback) {
        if (metadata == null || metadata.get(key) == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(metadata.get(key).toString().trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private Double resolveScore(Document doc, Map<String, Object> metadata) {
        if (doc.getScore() != null) {
            return doc.getScore();
        }
        if (metadata != null && metadata.get("distance") != null) {
            try {
                return 1.0 - Double.parseDouble(metadata.get("distance").toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private String serializeCitations(List<CitationDto> citations) {
        try {
            return objectMapper.writeValueAsString(citations);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize citations for query history: {}", ex.getMessage());
            return "[]";
        }
    }

    private long elapsedMillis(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }
}
