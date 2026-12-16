package com.enterprise.rag.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Persisted lexical chunk store supporting BM25 hybrid retrieval, section metadata, and RBAC filtering.
 */
@Entity
@Table(
        name = "document_chunks",
        indexes = {
                @Index(name = "idx_chunks_doc_id", columnList = "doc_id"),
                @Index(name = "idx_chunks_allowed_roles", columnList = "allowed_roles")
        }
)
public class DocumentChunk {

    @Id
    @Column(length = 64)
    private String id;

    @Column(name = "doc_id", nullable = false)
    private UUID docId;

    @Column(name = "doc_name", nullable = false, length = 255)
    private String docName;

    @Column(name = "page_number", nullable = false)
    private Integer pageNumber;

    @Column(name = "section_title", nullable = false, length = 255)
    private String sectionTitle;

    @Column(name = "chunk_index", nullable = false)
    private Integer chunkIndex;

    @Column(name = "allowed_roles", nullable = false, length = 120)
    private String allowedRoles;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    public DocumentChunk() {
    }

    public DocumentChunk(
            String id,
            UUID docId,
            String docName,
            Integer pageNumber,
            String sectionTitle,
            Integer chunkIndex,
            String allowedRoles,
            String content,
            Instant uploadedAt
    ) {
        this.id = id;
        this.docId = docId;
        this.docName = docName;
        this.pageNumber = pageNumber;
        this.sectionTitle = sectionTitle;
        this.chunkIndex = chunkIndex;
        this.allowedRoles = allowedRoles;
        this.content = content;
        this.uploadedAt = uploadedAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public UUID getDocId() {
        return docId;
    }

    public void setDocId(UUID docId) {
        this.docId = docId;
    }

    public String getDocName() {
        return docName;
    }

    public void setDocName(String docName) {
        this.docName = docName;
    }

    public Integer getPageNumber() {
        return pageNumber;
    }

    public void setPageNumber(Integer pageNumber) {
        this.pageNumber = pageNumber;
    }

    public String getSectionTitle() {
        return sectionTitle;
    }

    public void setSectionTitle(String sectionTitle) {
        this.sectionTitle = sectionTitle;
    }

    public Integer getChunkIndex() {
        return chunkIndex;
    }

    public void setChunkIndex(Integer chunkIndex) {
        this.chunkIndex = chunkIndex;
    }

    public String getAllowedRoles() {
        return allowedRoles;
    }

    public void setAllowedRoles(String allowedRoles) {
        this.allowedRoles = allowedRoles;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(Instant uploadedAt) {
        this.uploadedAt = uploadedAt;
    }
}
