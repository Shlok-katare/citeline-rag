package com.enterprise.rag.entity;

/**
 * Ingestion lifecycle status of an uploaded knowledge base document.
 */
public enum DocumentStatus {
    PROCESSING,
    INDEXED,
    FAILED
}
