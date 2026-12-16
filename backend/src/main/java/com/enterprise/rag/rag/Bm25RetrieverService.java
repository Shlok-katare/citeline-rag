package com.enterprise.rag.rag;

import com.enterprise.rag.entity.DocumentChunk;
import com.enterprise.rag.repository.DocumentChunkRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes Okapi BM25 lexical relevance scores across RBAC-accessible document chunks.
 */
@Service
public class Bm25RetrieverService {

    private static final double K1 = 1.5;
    private static final double B = 0.75;
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[a-z0-9]+");
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "how",
            "in", "is", "it", "of", "on", "or", "that", "the", "this", "to", "was",
            "what", "when", "where", "which", "who", "why", "with"
    );

    private final DocumentChunkRepository chunkRepository;

    public Bm25RetrieverService(DocumentChunkRepository chunkRepository) {
        this.chunkRepository = chunkRepository;
    }

    @Transactional(readOnly = true)
    public List<ScoredChunk> search(String query, UUID docId, String roleFilter, int topN) {
        List<DocumentChunk> corpus = chunkRepository.findAccessibleChunks(docId, roleFilter);
        return scoreCorpus(query, corpus, topN);
    }

    public List<ScoredChunk> scoreCorpus(String query, List<DocumentChunk> corpus, int topN) {
        if (corpus == null || corpus.isEmpty() || query == null || query.isBlank()) {
            return List.of();
        }

        List<String> queryTerms = tokenize(query);
        if (queryTerms.isEmpty()) {
            return List.of();
        }

        int totalDocs = corpus.size();
        List<List<String>> docTokens = new ArrayList<>(totalDocs);
        Map<String, Integer> docFreq = new HashMap<>();
        long totalLength = 0L;

        for (DocumentChunk chunk : corpus) {
            String searchable = (chunk.getSectionTitle() != null ? chunk.getSectionTitle() + " " : "")
                    + (chunk.getContent() != null ? chunk.getContent() : "");
            List<String> tokens = tokenize(searchable);
            docTokens.add(tokens);
            totalLength += tokens.size();

            Set<String> uniqueTerms = new HashSet<>(tokens);
            for (String term : uniqueTerms) {
                docFreq.merge(term, 1, Integer::sum);
            }
        }

        double avgDocLength = Math.max(1.0, (double) totalLength / totalDocs);
        List<ScoredChunk> scored = new ArrayList<>();

        for (int i = 0; i < totalDocs; i++) {
            List<String> tokens = docTokens.get(i);
            if (tokens.isEmpty()) {
                continue;
            }
            Map<String, Integer> termFreq = new HashMap<>();
            for (String token : tokens) {
                termFreq.merge(token, 1, Integer::sum);
            }

            double score = 0.0;
            for (String qTerm : queryTerms) {
                int tf = termFreq.getOrDefault(qTerm, 0);
                if (tf == 0) {
                    continue;
                }
                int df = docFreq.getOrDefault(qTerm, 0);
                double idf = Math.log(1.0 + (totalDocs - df + 0.5) / (df + 0.5));
                double numerator = tf * (K1 + 1.0);
                double denominator = tf + K1 * (1.0 - B + B * (tokens.size() / avgDocLength));
                score += idf * (numerator / denominator);
            }

            if (score > 0.0) {
                scored.add(new ScoredChunk(corpus.get(i), score));
            }
        }

        scored.sort(Comparator.comparingDouble(ScoredChunk::score).reversed());
        if (scored.size() > topN) {
            return scored.subList(0, topN);
        }
        return scored;
    }

    public static List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKEN_PATTERN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String token = matcher.group();
            if (!STOP_WORDS.contains(token) && token.length() > 1) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    public record ScoredChunk(DocumentChunk chunk, double score) {
    }
}
