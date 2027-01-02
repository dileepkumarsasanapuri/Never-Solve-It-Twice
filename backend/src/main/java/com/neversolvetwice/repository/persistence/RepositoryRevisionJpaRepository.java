package com.neversolvetwice.repository.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.neversolvetwice.repository.domain.RepositoryRevision;

import jakarta.persistence.LockModeType;

public interface RepositoryRevisionJpaRepository extends JpaRepository<RepositoryRevision, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT rev
            FROM RepositoryRevision rev
            WHERE rev.id = :revisionId
            """)
    Optional<RepositoryRevision> findByIdForUpdate(@Param("revisionId") UUID revisionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT rev
            FROM RepositoryRevision rev
            WHERE rev.repositoryId = :repositoryId
              AND rev.status = com.neversolvetwice.repository.domain.RepositoryRevisionStatus.ACTIVE
            """)
    Optional<RepositoryRevision> findActiveByRepositoryIdForUpdate(
            @Param("repositoryId") UUID repositoryId);

    @Query(value = """
            SELECT *
            FROM repository_revisions
            WHERE status IN ('PURGING', 'FAILED')
               OR (
                   status = 'SUPERSEDED'
                   AND superseded_at <= clock_timestamp() - make_interval(mins => :supersededGraceMinutes)
               )
            ORDER BY
                CASE status
                    WHEN 'PURGING' THEN 0
                    WHEN 'FAILED' THEN 1
                    ELSE 2
                END,
                COALESCE(purge_requested_at, failed_at, superseded_at, created_at) ASC
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<RepositoryRevision> findNextEligibleForCleanup(
            @Param("supersededGraceMinutes") int supersededGraceMinutes,
            @Param("limit") int limit);

    List<RepositoryRevision> findByRepositoryIdOrderByGenerationDesc(UUID repositoryId);
}
