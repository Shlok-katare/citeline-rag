package com.enterprise.rag.service;

import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Executes queued PDF ingestion asynchronously so uploads return QUEUED immediately and progress to PROCESSING/INDEXED.
 */
@Component
public class AsyncIngestionWorker {

    private final DocumentIngestionService documentIngestionService;

    public AsyncIngestionWorker(@Lazy DocumentIngestionService documentIngestionService) {
        this.documentIngestionService = documentIngestionService;
    }

    @Async
    public void processAsync(UUID documentId, byte[] fileBytes, String fileName, String allowedRoles) {
        documentIngestionService.processQueuedDocument(documentId, fileBytes, fileName, allowedRoles);
    }
}
