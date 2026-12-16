package com.enterprise.rag.service;

import com.enterprise.rag.dto.document.DocumentResponse;
import com.enterprise.rag.entity.DocumentMetadata;
import com.enterprise.rag.entity.DocumentStatus;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.exception.BadRequestException;
import com.enterprise.rag.exception.DocumentProcessingException;
import com.enterprise.rag.exception.ResourceNotFoundException;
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
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Orchestrates PDF text extraction via Apache Tika, token-based chunking,
 * OpenAI embedding generation, Pinecone vector upsert, and PostgreSQL metadata tracking.
 */
@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);
    private static final int MAX_ERROR_MESSAGE_LENGTH = 1000;
    private static final byte[] PDF_MAGIC_HEADER = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final DocumentMetadataRepository documentMetadataRepository;
    private final UserRepository userRepository;
    private final TokenTextSplitter tokenTextSplitter;
    private final VectorStore vectorStore;
    private final int chunkOverlapChars;

    public DocumentIngestionService(
            DocumentMetadataRepository documentMetadataRepository,
            UserRepository userRepository,
            TokenTextSplitter tokenTextSplitter,
            VectorStore vectorStore,
            @Value("${app.rag.chunk-overlap-chars:180}") int chunkOverlapChars
    ) {
        this.documentMetadataRepository = documentMetadataRepository;
        this.userRepository = userRepository;
        this.tokenTextSplitter = tokenTextSplitter;
        this.vectorStore = vectorStore;
        this.chunkOverlapChars = Math.max(0, chunkOverlapChars);
    }

    public DocumentResponse ingestDocument(MultipartFile file, CustomUserDetails uploader) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Uploaded PDF file must not be empty");
        }

        byte[] fileBytes = readFileBytes(file);
        String fileName = sanitizeFileName(file.getOriginalFilename());
        validatePdfFile(fileName, file.getContentType(), fileBytes);

        User user = userRepository.findById(uploader.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Uploader account not found"));

        DocumentMetadata metadata = new DocumentMetadata(
                fileName,
                MediaType.APPLICATION_PDF_VALUE,
                file.getSize(),
                user
        );
        metadata = documentMetadataRepository.save(metadata);

        try {
            List<Document> extractedDocs = extractWithTika(fileBytes);
            int totalPages = resolvePageCount(extractedDocs);

            List<Document> splitDocs = tokenTextSplitter.apply(extractedDocs).stream()
                    .filter(doc -> doc.getText() != null && !doc.getText().isBlank())
                    .toList();

            if (splitDocs.isEmpty()) {
                throw new DocumentProcessingException("No extractable text found in PDF '" + fileName + "'");
            }

            List<Document> enrichedChunks = buildEnrichedChunks(
                    metadata.getId(),
                    fileName,
                    totalPages,
                    splitDocs
            );

            vectorStore.add(enrichedChunks);

            metadata.setStatus(DocumentStatus.INDEXED);
            metadata.setChunkCount(enrichedChunks.size());
            metadata.setPageCount(totalPages);
            metadata.setIndexedAt(Instant.now());
            metadata.setErrorMessage(null);
            metadata = documentMetadataRepository.save(metadata);

            log.info(
                    "Indexed document '{}' (id={}, pages={}, chunks={})",
                    fileName, metadata.getId(), totalPages, enrichedChunks.size()
            );
            return DocumentResponse.from(metadata, uploader.getEmail());
        } catch (DocumentProcessingException ex) {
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

        documentMetadataRepository.delete(metadata);
    }

    protected List<Document> extractWithTika(byte[] fileBytes) {
        TikaDocumentReader reader = new TikaDocumentReader(new ByteArrayResource(fileBytes));
        return reader.read();
    }

    static String buildChunkVectorId(UUID documentId, int chunkIndex) {
        String key = documentId + ":chunk:" + chunkIndex;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private List<Document> buildEnrichedChunks(
            UUID documentId,
            String fileName,
            int totalPages,
            List<Document> splitDocs
    ) {
        int totalChunks = splitDocs.size();
        List<String> rawTexts = splitDocs.stream()
                .map(doc -> doc.getText().trim())
                .toList();

        List<Document> enriched = new ArrayList<>(totalChunks);
        for (int i = 0; i < totalChunks; i++) {
            Document originalChunk = splitDocs.get(i);
            String chunkText = rawTexts.get(i);
            if (i > 0 && chunkOverlapChars > 0) {
                chunkText = applyTrailingOverlap(rawTexts.get(i - 1), chunkText);
            }

            int pageNumber = resolveChunkPageNumber(originalChunk.getMetadata(), i, totalChunks, totalPages);

            Map<String, Object> chunkMetadata = new LinkedHashMap<>();
            chunkMetadata.put("documentId", documentId.toString());
            chunkMetadata.put("fileName", fileName);
            chunkMetadata.put("pageNumber", pageNumber);
            chunkMetadata.put("chunkIndex", i);
            chunkMetadata.put("totalChunks", totalChunks);

            Document enrichedDoc = Document.builder()
                    .id(buildChunkVectorId(documentId, i))
                    .text(chunkText)
                    .metadata(chunkMetadata)
                    .build();
            enriched.add(enrichedDoc);
        }
        return enriched;
    }

    private String applyTrailingOverlap(String previousText, String currentText) {
        if (previousText == null || previousText.isEmpty() || chunkOverlapChars <= 0) {
            return currentText;
        }
        int start = Math.max(0, previousText.length() - chunkOverlapChars);
        if (start > 0) {
            int nextSpace = previousText.indexOf(' ', start);
            if (nextSpace > start && nextSpace < previousText.length() - 1) {
                start = nextSpace + 1;
            }
        }
        String overlap = previousText.substring(start).trim();
        if (overlap.isEmpty() || currentText.startsWith(overlap)) {
            return currentText;
        }
        return overlap + "\n" + currentText;
    }

    private int resolvePageCount(List<Document> extractedDocs) {
        int maxPages = 1;
        for (Document doc : extractedDocs) {
            Map<String, Object> meta = doc.getMetadata();
            Integer parsed = parsePositiveInt(meta.get("xmpTPg:NPages"));
            if (parsed == null) {
                parsed = parsePositiveInt(meta.get("meta:page-count"));
            }
            if (parsed == null) {
                parsed = parsePositiveInt(meta.get("page_count"));
            }
            if (parsed != null && parsed > maxPages) {
                maxPages = parsed;
            }
        }
        return Math.max(maxPages, extractedDocs.size());
    }

    private int resolveChunkPageNumber(
            Map<String, Object> metadata,
            int chunkIndex,
            int totalChunks,
            int totalPages
    ) {
        Integer explicitPage = parsePositiveInt(metadata.get("pageNumber"));
        if (explicitPage == null) {
            explicitPage = parsePositiveInt(metadata.get("page_number"));
        }
        if (explicitPage != null) {
            return Math.min(explicitPage, Math.max(1, totalPages));
        }
        if (totalPages <= 1 || totalChunks <= 1) {
            return 1;
        }
        int estimatedPage = 1 + (chunkIndex * totalPages) / totalChunks;
        return Math.min(Math.max(1, estimatedPage), totalPages);
    }

    private Integer parsePositiveInt(Object value) {
        if (value == null) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.toString().trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException ex) {
            return null;
        }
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
