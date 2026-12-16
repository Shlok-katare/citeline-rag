package com.enterprise.rag.service;

import com.enterprise.rag.dto.document.DocumentResponse;
import com.enterprise.rag.entity.DocumentChunk;
import com.enterprise.rag.entity.DocumentMetadata;
import com.enterprise.rag.entity.DocumentStatus;
import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.BadRequestException;
import com.enterprise.rag.exception.DocumentProcessingException;
import com.enterprise.rag.exception.ResourceNotFoundException;
import com.enterprise.rag.rag.SectionAwareChunker;
import com.enterprise.rag.rag.SectionAwareChunker.ChunkDraft;
import com.enterprise.rag.rag.SectionAwareChunker.ParsedPdf;
import com.enterprise.rag.repository.DocumentChunkRepository;
import com.enterprise.rag.repository.DocumentMetadataRepository;
import com.enterprise.rag.repository.UserRepository;
import com.enterprise.rag.security.CustomUserDetails;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Orchestrates PDF validation, page-by-page section-aware chunking, BM25 lexical persistence,
 * OpenAI/Gemini embedding generation, and Pinecone vector upsert.
 */
@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);
    private static final int MAX_ERROR_MESSAGE_LENGTH = 1000;
    private static final long MAX_FILE_SIZE_BYTES = 20L * 1024L * 1024L;
    private static final byte[] PDF_MAGIC_HEADER = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final DocumentMetadataRepository documentMetadataRepository;
    private final DocumentChunkRepository documentChunkRepository;
    private final UserRepository userRepository;
    private final SectionAwareChunker sectionAwareChunker;
    private final VectorStore vectorStore;

    public DocumentIngestionService(
            DocumentMetadataRepository documentMetadataRepository,
            DocumentChunkRepository documentChunkRepository,
            UserRepository userRepository,
            SectionAwareChunker sectionAwareChunker,
            VectorStore vectorStore
    ) {
        this.documentMetadataRepository = documentMetadataRepository;
        this.documentChunkRepository = documentChunkRepository;
        this.userRepository = userRepository;
        this.sectionAwareChunker = sectionAwareChunker;
        this.vectorStore = vectorStore;
    }

    public DocumentResponse ingestDocument(MultipartFile file, CustomUserDetails uploader) {
        return ingestDocument(file, uploader, "ROLE_USER,ROLE_ADMIN");
    }

    public DocumentResponse ingestDocument(
            MultipartFile file,
            CustomUserDetails uploader,
            String allowedRoles
    ) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Uploaded PDF file must not be empty");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("Uploaded PDF exceeds the 20 MB maximum file size limit");
        }

        byte[] fileBytes = readFileBytes(file);
        if (fileBytes.length > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("Uploaded PDF exceeds the 20 MB maximum file size limit");
        }
        String fileName = sanitizeFileName(file.getOriginalFilename());
        validatePdfFile(fileName, file.getContentType(), fileBytes);

        String normalizedRoles = normalizeAllowedRoles(allowedRoles);

        User user = userRepository.findById(uploader.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Uploader account not found"));

        DocumentMetadata metadata = new DocumentMetadata(
                fileName,
                MediaType.APPLICATION_PDF_VALUE,
                file.getSize(),
                user,
                normalizedRoles
        );
        metadata.setStatus(DocumentStatus.PROCESSING);
        metadata = documentMetadataRepository.save(metadata);

        try {
            ParsedPdf parsedPdf = parseAndChunk(fileBytes, fileName);
            List<ChunkDraft> chunkDrafts = parsedPdf.chunks();
            if (chunkDrafts.isEmpty()) {
                throw new DocumentProcessingException("No extractable text found in PDF '" + fileName + "'");
            }

            Instant uploadedAt = metadata.getUploadedAt() != null ? metadata.getUploadedAt() : Instant.now();
            boolean userAccessible = normalizedRoles.contains(Role.ROLE_USER.name());

            List<Document> vectorDocuments = new ArrayList<>(chunkDrafts.size());
            List<DocumentChunk> lexicalChunks = new ArrayList<>(chunkDrafts.size());

            for (ChunkDraft draft : chunkDrafts) {
                String vectorId = buildChunkVectorId(metadata.getId(), draft.chunkIndex());

                Map<String, Object> vectorMeta = new LinkedHashMap<>();
                vectorMeta.put("doc_id", metadata.getId().toString());
                vectorMeta.put("doc_name", fileName);
                vectorMeta.put("page_number", draft.pageNumber());
                vectorMeta.put("section_title", draft.sectionTitle());
                vectorMeta.put("allowed_roles", normalizedRoles);
                vectorMeta.put("user_accessible", userAccessible);
                vectorMeta.put("uploaded_at", uploadedAt.toString());
                vectorMeta.put("chunk_index", draft.chunkIndex());

                vectorDocuments.add(Document.builder()
                        .id(vectorId)
                        .text(draft.content())
                        .metadata(vectorMeta)
                        .build());

                lexicalChunks.add(new DocumentChunk(
                        vectorId,
                        metadata.getId(),
                        fileName,
                        draft.pageNumber(),
                        draft.sectionTitle(),
                        draft.chunkIndex(),
                        normalizedRoles,
                        draft.content(),
                        uploadedAt
                ));
            }

            documentChunkRepository.saveAll(lexicalChunks);
            vectorStore.add(vectorDocuments);

            metadata.setStatus(DocumentStatus.INDEXED);
            metadata.setChunkCount(vectorDocuments.size());
            metadata.setPageCount(parsedPdf.pageCount());
            metadata.setIndexedAt(Instant.now());
            metadata.setErrorMessage(null);
            metadata = documentMetadataRepository.save(metadata);

            log.info(
                    "Indexed document '{}' (id={}, pages={}, chunks={}, roles={})",
                    fileName, metadata.getId(), parsedPdf.pageCount(), vectorDocuments.size(), normalizedRoles
            );
            return DocumentResponse.from(metadata, uploader.getEmail());
        } catch (BadRequestException | DocumentProcessingException ex) {
            markIngestionFailed(metadata, ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to ingest document '{}' (id={}): {}", fileName, metadata.getId(), ex.getMessage(), ex);
            markIngestionFailed(metadata, ex.getMessage());
            throw new DocumentProcessingException("Failed to process and index PDF '" + fileName + "'", ex);
        }
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> listDocuments() {
        return documentMetadataRepository.findAllByOrderByUploadedAtDesc().stream()
                .map(DocumentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> listDocumentsForUser(CustomUserDetails userDetails) {
        if (userDetails != null && userDetails.getRole() == Role.ROLE_ADMIN) {
            return listDocuments();
        }
        return documentMetadataRepository.findByAllowedRoleOrderByUploadedAtDesc(Role.ROLE_USER.name())
                .stream()
                .map(DocumentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DocumentResponse getDocument(UUID documentId) {
        DocumentMetadata metadata = documentMetadataRepository.findById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found with id: " + documentId));
        return DocumentResponse.from(metadata);
    }

    @Transactional
    public void deleteDocument(UUID documentId) {
        DocumentMetadata metadata = documentMetadataRepository.findById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found with id: " + documentId));

        Integer chunkCount = metadata.getChunkCount();
        if (chunkCount != null && chunkCount > 0) {
            List<String> vectorIds = IntStream.range(0, chunkCount)
                    .mapToObj(index -> buildChunkVectorId(documentId, index))
                    .toList();
            vectorStore.delete(vectorIds);
            log.info("Deleted {} vectors from Pinecone for document id={}", vectorIds.size(), documentId);
        }

        documentChunkRepository.deleteByDocId(documentId);
        documentMetadataRepository.delete(metadata);
    }

    protected ParsedPdf parseAndChunk(byte[] fileBytes, String fileName) {
        return sectionAwareChunker.extractAndChunk(fileBytes, fileName);
    }

    static String buildChunkVectorId(UUID documentId, int chunkIndex) {
        String key = documentId + ":chunk:" + chunkIndex;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }

    public static String normalizeAllowedRoles(String allowedRoles) {
        if (allowedRoles == null || allowedRoles.isBlank()) {
            return "ROLE_USER,ROLE_ADMIN";
        }
        String trimmed = allowedRoles.trim().toUpperCase(Locale.ROOT);
        if ("ROLE_ADMIN".equals(trimmed) || "ADMIN".equals(trimmed)) {
            return "ROLE_ADMIN";
        }
        return "ROLE_USER,ROLE_ADMIN";
    }

    private byte[] readFileBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new DocumentProcessingException("Unable to read uploaded file bytes", ex);
        }
    }

    private String sanitizeFileName(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "document.pdf";
        }
        return Paths.get(originalFilename.trim()).getFileName().toString();
    }

    private void validatePdfFile(String fileName, String contentType, byte[] bytes) {
        boolean hasPdfExtension = fileName.toLowerCase(Locale.ROOT).endsWith(".pdf");
        boolean hasPdfContentType = MediaType.APPLICATION_PDF_VALUE.equalsIgnoreCase(contentType);
        if (!hasPdfExtension && !hasPdfContentType) {
            throw new BadRequestException("Only PDF documents (.pdf) are supported");
        }
        if (!startsWithPdfMagicHeader(bytes)) {
            throw new BadRequestException("Invalid PDF file signature");
        }
    }

    private boolean startsWithPdfMagicHeader(byte[] bytes) {
        if (bytes.length < PDF_MAGIC_HEADER.length) {
            return false;
        }
        for (int i = 0; i < PDF_MAGIC_HEADER.length; i++) {
            if (bytes[i] != PDF_MAGIC_HEADER[i]) {
                return false;
            }
        }
        return true;
    }

    private void markIngestionFailed(DocumentMetadata metadata, String message) {
        String truncated = message == null ? "Unknown ingestion error" : message;
        if (truncated.length() > MAX_ERROR_MESSAGE_LENGTH) {
            truncated = truncated.substring(0, MAX_ERROR_MESSAGE_LENGTH);
        }
        metadata.setStatus(DocumentStatus.FAILED);
        metadata.setErrorMessage(truncated);
        documentMetadataRepository.save(metadata);
    }
}
