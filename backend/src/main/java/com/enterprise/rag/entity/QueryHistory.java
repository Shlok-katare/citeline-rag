package com.enterprise.rag.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Audit log of user questions, grounded LLM answers, and source citations.
 */
@Entity
@Table(
        name = "query_history",
        indexes = {
                @Index(name = "idx_query_history_user_created", columnList = "user_id, created_at")
        }
)
public class QueryHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String question;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String answer;

    @Column(name = "cited_documents", columnDefinition = "TEXT")
    private String citedDocuments;

    @Column(name = "retrieved_chunks_count")
    private Integer retrievedChunksCount;

    @Column(name = "latency_ms")
    private Long latencyMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public QueryHistory() {
    }

    public QueryHistory(
            User user,
            String question,
            String answer,
            String citedDocuments,
            Integer retrievedChunksCount,
            Long latencyMs
    ) {
        this.user = user;
        this.question = question;
        this.answer = answer;
        this.citedDocuments = citedDocuments;
        this.retrievedChunksCount = retrievedChunksCount;
        this.latencyMs = latencyMs;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public String getCitedDocuments() {
        return citedDocuments;
    }

    public void setCitedDocuments(String citedDocuments) {
        this.citedDocuments = citedDocuments;
    }

    public Integer getRetrievedChunksCount() {
        return retrievedChunksCount;
    }

    public void setRetrievedChunksCount(Integer retrievedChunksCount) {
        this.retrievedChunksCount = retrievedChunksCount;
    }

    public Long getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(Long latencyMs) {
        this.latencyMs = latencyMs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
