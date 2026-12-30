
package com.neversolvetwice.issue.repository;

import com.neversolvetwice.issue.entity.IssueAnalysis;
import com.neversolvetwice.issue.entity.IssueAnalysisStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;
import java.time.Instant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IssueAnalysisRepository
                extends JpaRepository<IssueAnalysis, UUID> {

        List<IssueAnalysis> findAllByOrganizationIdAndProjectIdAndIssueIdOrderByAttemptNumberDesc(
                        UUID organizationId,
                        UUID projectId,
                        UUID issueId);

        Optional<IssueAnalysis> findTopByOrganizationIdAndProjectIdAndIssueIdOrderByAttemptNumberDesc(
                        UUID organizationId,
                        UUID projectId,
                        UUID issueId);

        Optional<IssueAnalysis> findByOrganizationIdAndProjectIdAndIssueIdAndStatusIn(
                        UUID organizationId,
                        UUID projectId,
                        UUID issueId,
                        List<IssueAnalysisStatus> statuses);

        boolean existsByOrganizationIdAndProjectIdAndIssueIdAndStatusIn(
                        UUID organizationId,
                        UUID projectId,
                        UUID issueId,
                        List<IssueAnalysisStatus> statuses);

        Optional<IssueAnalysis> findByIdAndIssueIdAndProjectIdAndOrganizationId(
                        UUID id,
                        UUID issueId,
                        UUID projectId,
                        UUID organizationId);

        @Query(value = """
                        SELECT *
                        FROM issue_analyses
                        WHERE status = 'QUEUED'
                        ORDER BY created_at ASC, id ASC
                        LIMIT 1
                        FOR UPDATE SKIP LOCKED
                        """, nativeQuery = true)
        Optional<IssueAnalysis> findNextQueuedForUpdateSkipLocked();

        @Modifying(flushAutomatically = true, clearAutomatically = true)
        @Query(value = """
                        UPDATE issue_analyses
                        SET status = 'FAILED',
                            result = NULL,
                            error_code = 'LEASE_EXPIRED_MAX_RETRIES',
                            error_message = 'Analysis exceeded the maximum number of automatic recovery attempts.',
                            completed_at = GREATEST(:now, started_at),
                            claim_token = NULL,
                            lease_expires_at = NULL,
                            version = version + 1,
                            updated_at = CURRENT_TIMESTAMP
                        WHERE status = 'PROCESSING'
                          AND lease_expires_at <= :now
                          AND lease_recovery_count >= :maxRecoveries
                        """, nativeQuery = true)
        int failExpiredLeases(
                        @Param("now") Instant now,
                        @Param("maxRecoveries") int maxRecoveries);

        @Modifying(flushAutomatically = true, clearAutomatically = true)
        @Query(value = """
                        UPDATE issue_analyses
                        SET status = 'QUEUED',
                            started_at = NULL,
                            claim_token = NULL,
                            lease_expires_at = NULL,
                            lease_recovery_count = lease_recovery_count + 1,
                            version = version + 1,
                            updated_at = CURRENT_TIMESTAMP
                        WHERE status = 'PROCESSING'
                          AND lease_expires_at <= :now
                          AND lease_recovery_count < :maxRecoveries
                        """, nativeQuery = true)
        int recoverExpiredLeases(
                        @Param("now") Instant now,
                        @Param("maxRecoveries") int maxRecoveries);
}