package com.enterprise.rag.repository;

import com.enterprise.rag.entity.DocumentMetadata;
import com.enterprise.rag.entity.DocumentStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    @EntityGraph(attributePaths = "uploadedBy")
    @Query("""
            SELECT d FROM DocumentMetadata d
            WHERE d.allowedRoles LIKE CONCAT('%', :roleFilter, '%')
            ORDER BY d.uploadedAt DESC
            """)
    List<DocumentMetadata> findByAllowedRoleOrderByUploadedAtDesc(@Param("roleFilter") String roleFilter);

    List<DocumentMetadata> findByStatusOrderByUploadedAtDesc(DocumentStatus status);

    List<DocumentMetadata> findByUploadedByIdOrderByUploadedAtDesc(UUID userId);
}
