package com.enterprise.rag.rag;

import com.enterprise.rag.entity.DocumentChunk;
import com.enterprise.rag.rag.Bm25RetrieverService.ScoredChunk;
import com.enterprise.rag.rag.RerankerService.RetrievalCandidate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Executes hybrid retrieval (Okapi BM25 + Pinecone cosine vector search), merges results via
 * Reciprocal Rank Fusion (RRF), and reranks candidates to return the top-K chunks.
 */
@Service
public class HybridRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(HybridRetrievalService.class);
    private static final double RRF_K = 60.0;

    private final VectorStore vectorStore;
    private final Bm25RetrieverService bm25RetrieverService;
    private final RerankerService rerankerService;
    private final double vectorSimilarityThreshold;

    public HybridRetrievalService(
            VectorStore vectorStore,
            Bm25RetrieverService bm25RetrieverService,
            RerankerService rerankerService,
            @Value("${app.rag.similarity-threshold:0.20}") double vectorSimilarityThreshold
    ) {
        this.vectorStore = vectorStore;
        this.bm25RetrieverService = bm25RetrieverService;
        this.rerankerService = rerankerService;
        this.vectorSimilarityThreshold = vectorSimilarityThreshold;
    }

    public List<RetrievalCandidate> retrieveTopK(
            String query,
            UUID docId,
            String roleFilter,
            int topK
    ) {
        int candidateLimit = Math.max(15, topK * 3);

        List<ScoredChunk> bm25Results = bm25RetrieverService.search(query, docId, roleFilter, candidateLimit);
        List<Document> vectorResults = searchVectorStore(query, docId, roleFilter, candidateLimit);

        Map<String, CandidateAccumulator> fusedMap = new LinkedHashMap<>();

        for (int rank = 0; rank < vectorResults.size(); rank++) {
            Document doc = vectorResults.get(rank);
            String chunkId = doc.getId();
            double rrfContribution = 1.0 / (RRF_K + rank + 1);

            CandidateAccumulator acc = fusedMap.computeIfAbsent(
                    chunkId,
                    id -> CandidateAccumulator.fromVectorDocument(doc)
            );
            acc.vectorScore = doc.getScore();
            acc.rrfScore += rrfContribution;
        }

        for (int rank = 0; rank < bm25Results.size(); rank++) {
            ScoredChunk scored = bm25Results.get(rank);
            DocumentChunk chunk = scored.chunk();
            double rrfContribution = 1.0 / (RRF_K + rank + 1);

            CandidateAccumulator acc = fusedMap.computeIfAbsent(
                    chunk.getId(),
                    id -> CandidateAccumulator.fromEntity(chunk)
            );
            acc.bm25Score = scored.score();
            acc.rrfScore += rrfContribution;
        }

        List<RetrievalCandidate> fused = fusedMap.values().stream()
                .map(CandidateAccumulator::toCandidate)
                .sorted(Comparator.comparingDouble(RetrievalCandidate::rrfScore).reversed())
                .limit(candidateLimit)
                .toList();

        List<RetrievalCandidate> reranked = rerankerService.rerank(query, fused, topK);
        log.debug(
                "Hybrid retrieval completed (bm25={}, vector={}, fused={}, returned={})",
                bm25Results.size(), vectorResults.size(), fused.size(), reranked.size()
        );
        return reranked;
    }

    private List<Document> searchVectorStore(
            String query,
            UUID docId,
            String roleFilter,
            int candidateLimit
    ) {
        SearchRequest.Builder builder = SearchRequest.builder()
                .query(query)
                .topK(candidateLimit)
                .similarityThreshold(vectorSimilarityThreshold);

        Filter.Expression filterExpression = buildFilterExpression(docId, roleFilter);
        if (filterExpression != null) {
            builder.filterExpression(filterExpression);
        }

        List<Document> results = vectorStore.similaritySearch(builder.build());
        return results != null ? results : List.of();
    }

    private Filter.Expression buildFilterExpression(UUID docId, String roleFilter) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        boolean restrictToUserRole = "ROLE_USER".equals(roleFilter);

        if (docId != null && restrictToUserRole) {
            return b.and(
                    b.eq("doc_id", docId.toString()),
                    b.eq("user_accessible", true)
            ).build();
        }
        if (docId != null) {
            return b.eq("doc_id", docId.toString()).build();
        }
        if (restrictToUserRole) {
            return b.eq("user_accessible", true).build();
        }
        return null;
    }

    private static final class CandidateAccumulator {
        final String chunkId;
        final String docId;
        final String docName;
        final int pageNumber;
        final String sectionTitle;
        final int chunkIndex;
        final String allowedRoles;
        final String text;
        Double vectorScore;
        Double bm25Score;
        double rrfScore;

        private CandidateAccumulator(
                String chunkId,
                String docId,
                String docName,
                int pageNumber,
                String sectionTitle,
                int chunkIndex,
                String allowedRoles,
                String text
        ) {
            this.chunkId = chunkId;
            this.docId = docId;
            this.docName = docName;
            this.pageNumber = pageNumber;
            this.sectionTitle = sectionTitle;
            this.chunkIndex = chunkIndex;
            this.allowedRoles = allowedRoles;
            this.text = text;
        }

        static CandidateAccumulator fromVectorDocument(Document doc) {
            Map<String, Object> meta = doc.getMetadata();
            String docId = str(meta, "doc_id", str(meta, "documentId", doc.getId()));
            String docName = str(meta, "doc_name", str(meta, "fileName", "Unknown Document"));
            int page = integer(meta, "page_number", integer(meta, "pageNumber", 1));
            String section = str(meta, "section_title", "General");
            int chunkIdx = integer(meta, "chunk_index", integer(meta, "chunkIndex", 0));
            String roles = str(meta, "allowed_roles", "ROLE_USER,ROLE_ADMIN");
            return new CandidateAccumulator(
                    doc.getId(), docId, docName, page, section, chunkIdx, roles,
                    doc.getText() != null ? doc.getText() : ""
            );
        }

        static CandidateAccumulator fromEntity(DocumentChunk chunk) {
            return new CandidateAccumulator(
                    chunk.getId(),
                    chunk.getDocId().toString(),
                    chunk.getDocName(),
                    chunk.getPageNumber(),
                    chunk.getSectionTitle(),
                    chunk.getChunkIndex(),
                    chunk.getAllowedRoles(),
                    chunk.getContent()
            );
        }

        RetrievalCandidate toCandidate() {
            return new RetrievalCandidate(
                    chunkId, docId, docName, pageNumber, sectionTitle, chunkIndex,
                    allowedRoles, text, vectorScore, bm25Score, rrfScore, rrfScore
            );
        }

        private static String str(Map<String, Object> meta, String key, String fallback) {
            if (meta == null || meta.get(key) == null) return fallback;
            String val = meta.get(key).toString().trim();
            return val.isEmpty() ? fallback : val;
        }

        private static int integer(Map<String, Object> meta, String key, int fallback) {
            if (meta == null || meta.get(key) == null) return fallback;
            try {
                return Integer.parseInt(meta.get(key).toString().trim());
            } catch (NumberFormatException ex) {
                return fallback;
            }
        }
    }
}
