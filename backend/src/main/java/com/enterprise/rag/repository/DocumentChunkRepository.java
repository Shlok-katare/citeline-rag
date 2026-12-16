package com.enterprise.rag.repository;

import com.enterprise.rag.entity.DocumentChunk;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link DocumentChunk} entities powering BM25 hybrid retrieval.
 */
@Repository
public interface DocumentChunkRepository extends JpaRepository<DocumentChunk, String> {

    List<DocumentChunk> findByDocIdOrderByChunkIndexAsc(UUID docId);

    @Query("""
            SELECT c FROM DocumentChunk c
            WHERE c.allowedRoles LIKE CONCAT('%', :roleFilter, '%')
            """)
    List<DocumentChunk> findByAllowedRole(@Param("roleFilter") String roleFilter);

    @Query("""
            SELECT c FROM DocumentChunk c
            WHERE c.docId = :docId
              AND c.allowedRoles LIKE CONCAT('%', :roleFilter, '%')
            """)
    List<DocumentChunk> findByDocIdAndAllowedRole(
            @Param("docId") UUID docId,
            @Param("roleFilter") String roleFilter
    );

    default List<DocumentChunk> findAccessibleChunks(UUID docId, String roleFilter) {
        boolean hasDoc = docId != null;
        boolean hasRole = roleFilter != null && !roleFilter.isBlank();
        if (hasDoc && hasRole) {
            return findByDocIdAndAllowedRole(docId, roleFilter);
        }
        if (hasDoc) {
            return findByDocIdOrderByChunkIndexAsc(docId);
        }
        if (hasRole) {
            return findByAllowedRole(roleFilter);
        }
        return findAll();
    }

    @Modifying
    @Query("DELETE FROM DocumentChunk c WHERE c.docId = :docId")
    void deleteByDocId(@Param("docId") UUID docId);
}
