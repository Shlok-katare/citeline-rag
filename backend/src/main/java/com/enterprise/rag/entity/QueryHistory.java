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
 * Audit log of user questions, grounded LLM answers, citation verification counts, and feedback.
 */
@Entity
@Table(
        name = "query_history",
        indexes = {
                @Index(name = "idx_query_history_user_created", columnList = "user_id, created_at"),
                @Index(name = "idx_query_history_created", columnList = "created_at")
        }
)
public class QueryHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "user_role", length = 30)
    private String userRole;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String question;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String answer;

    @Column(name = "cited_documents", columnDefinition = "TEXT")
    private String citedDocuments;

    @Column(name = "retrieved_chunks_count")
    private Integer retrievedChunksCount;

    @Column(name = "verified_claims_count")
    private Integer verifiedClaimsCount;

    @Column(name = "unsupported_claims_count")
    private Integer unsupportedClaimsCount;

    @Column(name = "feedback", length = 16)
    private String feedback;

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
        this(user, user != null && user.getRole() != null ? user.getRole().name() : null,
                question, answer, citedDocuments, retrievedChunksCount, 0, 0, latencyMs);
    }

    public QueryHistory(
            User user,
            String userRole,
            String question,
            String answer,
            String citedDocuments,
            Integer retrievedChunksCount,
            Integer verifiedClaimsCount,
            Integer unsupportedClaimsCount,
            Long latencyMs
    ) {
        this.user = user;
        this.userRole = userRole;
        this.question = question;
        this.answer = answer;
        this.citedDocuments = citedDocuments;
        this.retrievedChunksCount = retrievedChunksCount;
        this.verifiedClaimsCount = verifiedClaimsCount;
        this.unsupportedClaimsCount = unsupportedClaimsCount;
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

    public String getUserRole() {
        return userRole;
    }

    public void setUserRole(String userRole) {
        this.userRole = userRole;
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

    public Integer getVerifiedClaimsCount() {
        return verifiedClaimsCount;
    }

    public void setVerifiedClaimsCount(Integer verifiedClaimsCount) {
        this.verifiedClaimsCount = verifiedClaimsCount;
    }

    public Integer getUnsupportedClaimsCount() {
        return unsupportedClaimsCount;
    }

    public void setUnsupportedClaimsCount(Integer unsupportedClaimsCount) {
        this.unsupportedClaimsCount = unsupportedClaimsCount;
    }

    public String getFeedback() {
        return feedback;
    }

    public void setFeedback(String feedback) {
        this.feedback = feedback;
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
