package com.enterprise.rag.repository;

import com.enterprise.rag.entity.QueryHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link QueryHistory} entities.
 */
@Repository
public interface QueryHistoryRepository extends JpaRepository<QueryHistory, UUID> {

    List<QueryHistory> findByUserIdOrderByCreatedAtDesc(UUID userId);

    List<QueryHistory> findAllByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = "user")
    List<QueryHistory> findTop200ByOrderByCreatedAtDesc();
}
