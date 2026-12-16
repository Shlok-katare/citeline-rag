package com.enterprise.rag.repository;

import com.enterprise.rag.entity.DocumentMetadata;
import com.enterprise.rag.entity.DocumentStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link DocumentMetadata} entities.
 */
@Repository
public interface DocumentMetadataRepository extends JpaRepository<DocumentMetadata, UUID> {

    @Override
    @EntityGraph(attributePaths = "uploadedBy")
    Optional<DocumentMetadata> findById(UUID id);

    @EntityGraph(attributePaths = "uploadedBy")
    List<DocumentMetadata> findAllByOrderByUploadedAtDesc();

    List<DocumentMetadata> findByStatusOrderByUploadedAtDesc(DocumentStatus status);

    List<DocumentMetadata> findByUploadedByIdOrderByUploadedAtDesc(UUID uploadedById);
}
