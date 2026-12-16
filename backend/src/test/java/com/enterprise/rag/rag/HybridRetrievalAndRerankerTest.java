package com.enterprise.rag.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.enterprise.rag.entity.DocumentChunk;
import com.enterprise.rag.rag.Bm25RetrieverService.ScoredChunk;
import com.enterprise.rag.rag.RerankerService.RetrievalCandidate;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

class HybridRetrievalAndRerankerTest {

    @Test
    void retrieveTopK_fusesBm25AndVectorViaRrfAndEnforcesRoleFilter() {
        VectorStore vectorStore = mock(VectorStore.class);
        Bm25RetrieverService bm25Service = mock(Bm25RetrieverService.class);
        RerankerService rerankerService = new RerankerService("", "rerank-v3.5", new ObjectMapper());
        HybridRetrievalService hybridService = new HybridRetrievalService(vectorStore, bm25Service, rerankerService, 0.20);

        UUID docId = UUID.randomUUID();
        DocumentChunk overlappingChunk = new DocumentChunk(
                "c-1", docId, "finance.pdf", 6, "Contract Approval", 0, "ROLE_USER,ROLE_ADMIN",
                "Vendor contracts above $50,000 require CFO approval.", Instant.now()
        );
        DocumentChunk bm25OnlyChunk = new DocumentChunk(
                "c-2", docId, "finance.pdf", 8, "General Expenses", 1, "ROLE_USER,ROLE_ADMIN",
                "Expense receipts must be submitted monthly.", Instant.now()
        );

        when(bm25Service.search("CFO approval vendor contracts", null, "ROLE_USER", 15))
                .thenReturn(List.of(new ScoredChunk(overlappingChunk, 4.2), new ScoredChunk(bm25OnlyChunk, 1.1)));

        Document vectorDoc = Document.builder()
                .id("c-1")
                .text("Vendor contracts above $50,000 require CFO approval.")
                .metadata(Map.of(
                        "doc_id", docId.toString(),
                        "doc_name", "finance.pdf",
                        "page_number", 6,
                        "section_title", "Contract Approval",
                        "chunk_index", 0,
                        "allowed_roles", "ROLE_USER,ROLE_ADMIN"
                ))
                .score(0.88)
                .build();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(vectorDoc));

        List<RetrievalCandidate> top = hybridService.retrieveTopK("CFO approval vendor contracts", null, "ROLE_USER", 5);

        ArgumentCaptor<SearchRequest> requestCaptor = ArgumentCaptor.forClass(SearchRequest.class);
        org.mockito.Mockito.verify(vectorStore).similaritySearch(requestCaptor.capture());
        assertTrue(requestCaptor.getValue().hasFilterExpression());
        assertEquals(2, top.size());
        assertEquals("c-1", top.get(0).chunkId());
        assertTrue(top.get(0).finalScore() > top.get(1).finalScore());
    }
}
