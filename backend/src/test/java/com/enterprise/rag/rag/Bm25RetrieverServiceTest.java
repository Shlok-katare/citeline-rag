package com.enterprise.rag.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.enterprise.rag.entity.DocumentChunk;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import com.enterprise.rag.repository.DocumentChunkRepository;

class Bm25RetrieverServiceTest {

    private final Bm25RetrieverService service = new Bm25RetrieverService(Mockito.mock(DocumentChunkRepository.class));

    @Test
    void scoreCorpus_ranksMatchingChunkHighest() {
        UUID docId = UUID.randomUUID();
        DocumentChunk chunk1 = new DocumentChunk(
                docId + "::chunk::0", docId, "finance.pdf", 1, "Travel Policy", 0,
                "ROLE_USER,ROLE_ADMIN", "Domestic hotel reimbursement limit is 180 dollars per night.", Instant.now()
        );
        DocumentChunk chunk2 = new DocumentChunk(
                docId + "::chunk::1", docId, "finance.pdf", 2, "Procurement Policy", 1,
                "ROLE_USER,ROLE_ADMIN", "Vendor contracts over 50000 require CFO approval and dual signoff.", Instant.now()
        );

        var results = service.scoreCorpus("What is the CFO approval limit for vendor contracts?", List.of(chunk1, chunk2), 5);

        assertEquals(2, results.size());
        assertEquals(docId + "::chunk::1", results.get(0).chunk().getId());
        assertTrue(results.get(0).score() > results.get(1).score());
    }
}
