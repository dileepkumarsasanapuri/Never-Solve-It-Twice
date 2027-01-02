package com.neversolvetwice.repository.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.neversolvetwice.repository.domain.RepositoryFile;

public interface RepositoryFileJpaRepository extends JpaRepository<RepositoryFile, UUID> {

    List<RepositoryFile> findAllByRevisionId(UUID revisionId);

    Optional<RepositoryFile> findByRevisionIdAndFilePath(UUID revisionId, String filePath);

    long countByRevisionId(UUID revisionId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            DELETE FROM repository_files
            WHERE id IN (
                SELECT id
                FROM repository_files
                WHERE revision_id = :revisionId
                ORDER BY id
                LIMIT :batchSize
            )
            """, nativeQuery = true)
    int deleteBatchByRevisionId(
            @Param("revisionId") UUID revisionId,
            @Param("batchSize") int batchSize);
}
