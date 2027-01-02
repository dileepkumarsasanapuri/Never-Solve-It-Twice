package com.neversolvetwice.repository.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.neversolvetwice.repository.domain.RepositorySync;

import jakarta.persistence.LockModeType;

public interface RepositorySyncJpaRepository extends JpaRepository<RepositorySync, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s
            FROM RepositorySync s
            WHERE s.id = :syncId
            """)
    Optional<RepositorySync> findByIdForUpdate(@Param("syncId") UUID syncId);

    @Query(value = """
            SELECT *
            FROM repository_syncs
            WHERE status = 'QUEUED'
              AND dead_lettered_at IS NULL
              AND next_attempt_at <= clock_timestamp()
            ORDER BY next_attempt_at ASC, created_at ASC, id ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<RepositorySync> findNextClaimableForUpdateSkipLocked();

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE repository_syncs
            SET status = 'FAILED',
                lease_owner = NULL,
                lease_expires_at = NULL,
                completed_at = GREATEST(clock_timestamp(), COALESCE(started_at, clock_timestamp())),
                dead_lettered_at = GREATEST(clock_timestamp(), COALESCE(started_at, clock_timestamp())),
                error_category = 'LEASE_EXPIRED_MAX_RETRIES',
                error_summary = 'Repository sync exceeded maximum automatic recovery attempts.'
            WHERE status = 'PROCESSING'
              AND lease_expires_at <= clock_timestamp()
              AND lease_recovery_count >= :maxRecoveries
            """, nativeQuery = true)
    int failExpiredLeases(@Param("maxRecoveries") int maxRecoveries);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE repository_syncs
            SET status = 'QUEUED',
                lease_owner = NULL,
                lease_expires_at = NULL,
                started_at = NULL,
                lease_recovery_count = lease_recovery_count + 1,
                next_attempt_at = clock_timestamp(),
                error_category = 'LEASE_EXPIRED_RECOVERED',
                error_summary = 'Previous worker lease expired; sync requeued for retry.'
            WHERE status = 'PROCESSING'
              AND lease_expires_at <= clock_timestamp()
              AND lease_recovery_count < :maxRecoveries
            """, nativeQuery = true)
    int recoverExpiredLeases(@Param("maxRecoveries") int maxRecoveries);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE repository_syncs
            SET status = 'CANCELLED',
                lease_owner = NULL,
                lease_expires_at = NULL,
                completed_at = GREATEST(clock_timestamp(), COALESCE(started_at, clock_timestamp())),
                error_category = :reasonCategory,
                error_summary = :reasonSummary
            WHERE repository_id = :repositoryId
              AND status = 'QUEUED'
            """, nativeQuery = true)
    int cancelQueuedByRepositoryId(
            @Param("repositoryId") UUID repositoryId,
            @Param("reasonCategory") String reasonCategory,
            @Param("reasonSummary") String reasonSummary);

    Page<RepositorySync> findByRepositoryIdAndProjectIdAndOrganizationIdOrderByCreatedAtDesc(
            UUID repositoryId,
            UUID projectId,
            UUID organizationId,
            Pageable pageable);
}
