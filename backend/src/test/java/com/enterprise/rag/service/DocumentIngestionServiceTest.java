package com.enterprise.rag.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.enterprise.rag.dto.document.DocumentResponse;
import com.enterprise.rag.entity.DocumentChunk;
import com.enterprise.rag.entity.DocumentMetadata;
import com.enterprise.rag.entity.DocumentStatus;
import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.BadRequestException;
import com.enterprise.rag.exception.DocumentProcessingException;
import com.enterprise.rag.rag.SectionAwareChunker;
import com.enterprise.rag.rag.SectionAwareChunker.ChunkDraft;
import com.enterprise.rag.rag.SectionAwareChunker.ParsedPdf;
import com.enterprise.rag.repository.DocumentChunkRepository;
import com.enterprise.rag.repository.DocumentMetadataRepository;
import com.enterprise.rag.repository.UserRepository;
import com.enterprise.rag.security.CustomUserDetails;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class DocumentIngestionServiceTest {

    @Mock
    private DocumentMetadataRepository documentMetadataRepository;

    @Mock
    private DocumentChunkRepository documentChunkRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private VectorStore vectorStore;

    private SectionAwareChunker sectionAwareChunker;
    private CustomUserDetails adminDetails;
    private User adminUser;

    @BeforeEach
    void setUp() {
        sectionAwareChunker = new SectionAwareChunker(400, 0.12);

        adminUser = new User("Admin", "admin@enterprise.com", "hashed", Role.ROLE_ADMIN);
        adminUser.setId(UUID.randomUUID());
        adminDetails = new CustomUserDetails(adminUser);
    }

    @Test
    void ingestDocument_rejectsNonPdfFile() {
        DocumentIngestionService service = new DocumentIngestionService(
                documentMetadataRepository, documentChunkRepository, userRepository, sectionAwareChunker, vectorStore
        );

        MockMultipartFile txtFile = new MockMultipartFile(
                "file",
                "notes.txt",
                MediaType.TEXT_PLAIN_VALUE,
                "plain text content".getBytes(StandardCharsets.UTF_8)
        );

        assertThrows(BadRequestException.class, () -> service.ingestDocument(txtFile, adminDetails));
    }

    @Test
    void ingestDocument_rejectsPdfOver20MbLimit() {
        DocumentIngestionService service = new DocumentIngestionService(
                documentMetadataRepository, documentChunkRepository, userRepository, sectionAwareChunker, vectorStore
        );
        byte[] oversized = new byte[(20 * 1024 * 1024) + 128];
        System.arraycopy("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII), 0, oversized, 0, 9);
        MockMultipartFile oversizedPdf = new MockMultipartFile(
                "file",
                "huge-policy.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                oversized
        );

        assertThrows(BadRequestException.class, () -> service.ingestDocument(oversizedPdf, adminDetails));
    }

    @Test
    void ingestDocument_extractsSplitsEnrichesMetadataAndUpsertsVectors() {
        UUID docId = UUID.randomUUID();
        when(userRepository.findById(adminUser.getId())).thenReturn(Optional.of(adminUser));
        when(documentMetadataRepository.save(any(DocumentMetadata.class))).thenAnswer(invocation -> {
            DocumentMetadata meta = invocation.getArgument(0);
            if (meta.getId() == null) {
                meta.setId(docId);
            }
            return meta;
        });

        ParsedPdf fakeParsedPdf = new ParsedPdf(
                4,
                List.of(
                        new ChunkDraft(1, "Access Control Policy", 0, "Enterprise security policy mandates strict RBAC controls."),
                        new ChunkDraft(2, "Data Retention Policy", 1, "All audit records must be retained for seven years.")
                )
        );

        DocumentIngestionService service = new DocumentIngestionService(
                documentMetadataRepository, documentChunkRepository, userRepository, sectionAwareChunker, vectorStore
        ) {
            @Override
            protected ParsedPdf parseAndChunk(byte[] fileBytes, String fileName) {
                return fakeParsedPdf;
            }
        };

        MockMultipartFile pdfFile = new MockMultipartFile(
                "file",
                "security-policy.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.4\n%fake-pdf-payload".getBytes(StandardCharsets.UTF_8)
        );

        DocumentResponse response = service.ingestDocument(pdfFile, adminDetails, "ROLE_ADMIN");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Document>> vectorCaptor = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).add(vectorCaptor.capture());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DocumentChunk>> lexicalCaptor = ArgumentCaptor.forClass(List.class);
        verify(documentChunkRepository).saveAll(lexicalCaptor.capture());

        List<Document> upsertedChunks = vectorCaptor.getValue();
        assertEquals(2, upsertedChunks.size());
        assertEquals(2, lexicalCaptor.getValue().size());
        assertEquals(DocumentStatus.INDEXED, response.status());
        assertEquals("ROLE_ADMIN", response.allowedRoles());
        assertEquals(4, response.pageCount());
        assertEquals(2, response.chunkCount());
        assertNotNull(response.indexedAt());

        Document firstChunk = upsertedChunks.get(0);
        assertEquals(docId.toString(), firstChunk.getMetadata().get("doc_id"));
        assertEquals("security-policy.pdf", firstChunk.getMetadata().get("doc_name"));
        assertEquals(1, firstChunk.getMetadata().get("page_number"));
        assertEquals("Access Control Policy", firstChunk.getMetadata().get("section_title"));
        assertEquals("ROLE_ADMIN", firstChunk.getMetadata().get("allowed_roles"));
        assertEquals(false, firstChunk.getMetadata().get("user_accessible"));
        assertEquals(0, firstChunk.getMetadata().get("chunk_index"));
        assertNotNull(firstChunk.getMetadata().get("uploaded_at"));
    }

    @Test
    void ingestDocument_whenVectorStoreFails_marksDocumentFailed() {
        UUID docId = UUID.randomUUID();
        when(userRepository.findById(adminUser.getId())).thenReturn(Optional.of(adminUser));
        when(documentMetadataRepository.save(any(DocumentMetadata.class))).thenAnswer(invocation -> {
            DocumentMetadata meta = invocation.getArgument(0);
            if (meta.getId() == null) {
                meta.setId(docId);
            }
            return meta;
        });
        doThrow(new RuntimeException("Pinecone connection timeout")).when(vectorStore).add(any());

        DocumentIngestionService service = new DocumentIngestionService(
                documentMetadataRepository, documentChunkRepository, userRepository, sectionAwareChunker, vectorStore
        ) {
            @Override
            protected ParsedPdf parseAndChunk(byte[] fileBytes, String fileName) {
                return new ParsedPdf(
                        1,
                        List.of(new ChunkDraft(1, "General", 0, "Valid enterprise knowledge chunk content for testing."))
                );
            }
        };

        MockMultipartFile pdfFile = new MockMultipartFile(
                "file",
                "handbook.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.4\n%payload".getBytes(StandardCharsets.UTF_8)
        );

        assertThrows(DocumentProcessingException.class, () -> service.ingestDocument(pdfFile, adminDetails));

        ArgumentCaptor<DocumentMetadata> metadataCaptor = ArgumentCaptor.forClass(DocumentMetadata.class);
        verify(documentMetadataRepository, org.mockito.Mockito.atLeast(2)).save(metadataCaptor.capture());
        DocumentMetadata lastSaved = metadataCaptor.getValue();
        assertEquals(DocumentStatus.FAILED, lastSaved.getStatus());
        assertTrue(lastSaved.getErrorMessage().contains("Pinecone connection timeout"));
    }

    @Test
    void deleteDocument_deletesDeterministicVectorIdsLexicalChunksAndMetadata() {
        UUID docId = UUID.randomUUID();
        DocumentMetadata metadata = new DocumentMetadata(
                "handbook.pdf", MediaType.APPLICATION_PDF_VALUE, 1024L, adminUser, "ROLE_USER,ROLE_ADMIN"
        );
        metadata.setId(docId);
        metadata.setChunkCount(3);
        metadata.setStatus(DocumentStatus.INDEXED);

        when(documentMetadataRepository.findById(docId)).thenReturn(Optional.of(metadata));

        DocumentIngestionService service = new DocumentIngestionService(
                documentMetadataRepository, documentChunkRepository, userRepository, sectionAwareChunker, vectorStore
        );
        service.deleteDocument(docId);

        List<String> expectedIds = List.of(
                DocumentIngestionService.buildChunkVectorId(docId, 0),
                DocumentIngestionService.buildChunkVectorId(docId, 1),
                DocumentIngestionService.buildChunkVectorId(docId, 2)
        );
        verify(vectorStore).delete(expectedIds);
        verify(documentChunkRepository).deleteByDocId(docId);
        verify(documentMetadataRepository).delete(metadata);
    }
}
