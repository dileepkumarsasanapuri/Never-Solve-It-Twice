package com.neversolvetwice.repository.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "repository_syncs")
public class RepositorySync {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "repository_id", nullable = false, updatable = false)
    private UUID repositoryId;

    @Enumerated(EnumType.STRING)
    @Column(name = "sync_mode", nullable = false, length = 20)
    private RepositorySyncMode syncMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 30, updatable = false)
    private RepositorySyncTrigger triggerType;

    @Column(name = "branch", nullable = false, length = 255, updatable = false)
    private String branch;

    @Column(name = "base_commit_sha", length = 40)
    private String baseCommitSha;

    @Column(name = "target_commit_sha", length = 40)
    private String targetCommitSha;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RepositorySyncStatus status = RepositorySyncStatus.QUEUED;

    @Column(name = "files_processed", nullable = false)
    private int filesProcessed;

    @Column(name = "files_reused", nullable = false)
    private int filesReused;

    @Column(name = "files_skipped", nullable = false)
    private int filesSkipped;

    @Column(name = "chunks_indexed", nullable = false)
    private int chunksIndexed;

    @Column(name = "chunks_reused", nullable = false)
    private int chunksReused;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "lease_owner", length = 200)
    private String leaseOwner;

    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;

    @Column(name = "lease_recovery_count", nullable = false)
    private int leaseRecoveryCount;

    @Column(name = "dead_lettered_at")
    private Instant deadLetteredAt;

    @Column(name = "error_category", length = 100)
    private String errorCategory;

    @Column(name = "error_summary", length = 500)
    private String errorSummary;

    @Column(name = "requested_by", updatable = false)
    private UUID requestedBy;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RepositorySync() {
        // Required by JPA.
    }

    public RepositorySync(
            UUID organizationId,
            UUID projectId,
            UUID repositoryId,
            RepositorySyncMode syncMode,
            RepositorySyncTrigger triggerType,
            String branch,
            String baseCommitSha,
            String targetCommitSha,
            UUID requestedBy,
            Instant nextAttemptAt) {

        this.organizationId = Objects.requireNonNull(organizationId, "Organization ID is required.");
        this.projectId = Objects.requireNonNull(projectId, "Project ID is required.");
        this.repositoryId = Objects.requireNonNull(repositoryId, "Repository ID is required.");
        this.syncMode = Objects.requireNonNull(syncMode, "Sync mode is required.");
        this.triggerType = Objects.requireNonNull(triggerType, "Trigger type is required.");
        this.branch = requireNonBlank(branch, "Branch", 255);
        this.baseCommitSha = requireOptionalSha(baseCommitSha, "Base commit SHA");
        this.targetCommitSha = requireOptionalSha(targetCommitSha, "Target commit SHA");
        this.requestedBy = requestedBy;
        this.status = RepositorySyncStatus.QUEUED;
        this.nextAttemptAt = nextAttemptAt == null ? Instant.now() : nextAttemptAt;
    }

    public void claim(String owner, Instant dbNow, Instant leaseExpiresAt) {
        if (this.status != RepositorySyncStatus.QUEUED) {
            throw new IllegalStateException("Only QUEUED syncs can be claimed.");
        }
        String validOwner = requireNonBlank(owner, "Lease owner", 200);
        Objects.requireNonNull(dbNow, "Database timestamp is required.");
        if (leaseExpiresAt == null || !leaseExpiresAt.isAfter(dbNow)) {
            throw new IllegalArgumentException("Lease expiry must be after current database time.");
        }

        this.status = RepositorySyncStatus.PROCESSING;
        this.leaseOwner = validOwner;
        this.leaseExpiresAt = leaseExpiresAt;
        this.attempts += 1;
        this.startedAt = dbNow;
        this.errorCategory = null;
        this.errorSummary = null;
    }

    public void promoteToFull(String owner, Instant dbNow) {
        requireActiveLease(owner, dbNow);
        this.syncMode = RepositorySyncMode.FULL;
        this.baseCommitSha = null;
    }

    public void resolveTargetCommitSha(String owner, Instant dbNow, String commitSha) {
        requireActiveLease(owner, dbNow);
        this.targetCommitSha = requireOptionalSha(commitSha, "Target commit SHA");
    }

    public void recordProgress(
            String owner,
            Instant dbNow,
            int filesProcessed,
            int filesReused,
            int filesSkipped,
            int chunksIndexed,
            int chunksReused) {

        requireActiveLease(owner, dbNow);
        if (filesProcessed < 0 || filesReused < 0 || filesSkipped < 0
                || chunksIndexed < 0 || chunksReused < 0) {
            throw new IllegalArgumentException("Sync progress counts cannot be negative.");
        }
        this.filesProcessed = filesProcessed;
        this.filesReused = filesReused;
        this.filesSkipped = filesSkipped;
        this.chunksIndexed = chunksIndexed;
        this.chunksReused = chunksReused;
    }

    public void renewLease(String owner, Instant dbNow, Instant newExpiry) {
        requireActiveLease(owner, dbNow);
        if (newExpiry == null || !newExpiry.isAfter(dbNow)) {
            throw new IllegalArgumentException("New lease expiry must be in the future.");
        }
        this.leaseExpiresAt = newExpiry;
    }

    public void complete(String owner, Instant dbNow) {
        requireActiveLease(owner, dbNow);
        this.status = RepositorySyncStatus.COMPLETED;
        this.completedAt = dbNow.isBefore(this.startedAt) ? this.startedAt : dbNow;
        this.errorCategory = null;
        this.errorSummary = null;
        clearLease();
    }

    public void scheduleRetry(
            String owner,
            Instant dbNow,
            Instant nextAttempt,
            String errorCategory,
            String errorSummary) {

        requireActiveLease(owner, dbNow);
        if (nextAttempt == null || !nextAttempt.isAfter(dbNow)) {
            throw new IllegalArgumentException("Next attempt must be after current database time.");
        }
        this.status = RepositorySyncStatus.QUEUED;
        this.nextAttemptAt = nextAttempt;
        this.errorCategory = requireNonBlank(errorCategory, "Error category", 100);
        this.errorSummary = trimOptional(errorSummary, 500);
        clearLease();
    }

    public void markFailed(
            String owner,
            Instant dbNow,
            String errorCategory,
            String errorSummary,
            boolean deadLettered) {

        requireActiveLease(owner, dbNow);
        this.status = RepositorySyncStatus.FAILED;
        this.completedAt = dbNow.isBefore(this.startedAt) ? this.startedAt : dbNow;
        this.errorCategory = requireNonBlank(errorCategory, "Error category", 100);
        this.errorSummary = trimOptional(errorSummary, 500);
        if (deadLettered) {
            this.deadLetteredAt = this.completedAt;
        }
        clearLease();
    }

    public void cancel(Instant dbNow, String reasonCategory, String reasonSummary) {
        if (this.status != RepositorySyncStatus.QUEUED
                && this.status != RepositorySyncStatus.PROCESSING) {
            throw new IllegalStateException("Only active or queued syncs can be cancelled.");
        }
        Objects.requireNonNull(dbNow, "Database timestamp is required.");
        this.status = RepositorySyncStatus.CANCELLED;
        this.completedAt = this.startedAt != null && dbNow.isBefore(this.startedAt)
                ? this.startedAt
                : dbNow;
        this.errorCategory = trimOptional(reasonCategory, 100);
        this.errorSummary = trimOptional(reasonSummary, 500);
        clearLease();
    }

    private void requireActiveLease(String owner, Instant dbNow) {
        if (this.status != RepositorySyncStatus.PROCESSING) {
            throw new IllegalStateException("Sync is not in PROCESSING state.");
        }
        if (owner == null || !owner.equals(this.leaseOwner)) {
            throw new IllegalStateException("Worker does not own this sync lease.");
        }
        if (dbNow == null || this.leaseExpiresAt == null || !this.leaseExpiresAt.isAfter(dbNow)) {
            throw new IllegalStateException("Sync lease has expired according to database clock_timestamp().");
        }
    }

    private void clearLease() {
        this.leaseOwner = null;
        this.leaseExpiresAt = null;
    }

    private static String requireNonBlank(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(field + " cannot exceed " + maxLength + " characters.");
        }
        return trimmed;
    }

    private static String trimOptional(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    private static String requireOptionalSha(String sha, String field) {
        if (sha == null) {
            return null;
        }
        if (!sha.matches("^[0-9a-f]{40}$")) {
            throw new IllegalArgumentException(field + " must be a 40-character lowercase hex SHA.");
        }
        return sha;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public UUID getRepositoryId() {
        return repositoryId;
    }

    public RepositorySyncMode getSyncMode() {
        return syncMode;
    }

    public RepositorySyncTrigger getTriggerType() {
        return triggerType;
    }

    public String getBranch() {
        return branch;
    }

    public String getBaseCommitSha() {
        return baseCommitSha;
    }

    public String getTargetCommitSha() {
        return targetCommitSha;
    }

    public RepositorySyncStatus getStatus() {
        return status;
    }

    public int getFilesProcessed() {
        return filesProcessed;
    }

    public int getFilesReused() {
        return filesReused;
    }

    public int getFilesSkipped() {
        return filesSkipped;
    }

    public int getChunksIndexed() {
        return chunksIndexed;
    }

    public int getChunksReused() {
        return chunksReused;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLeaseOwner() {
        return leaseOwner;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public int getLeaseRecoveryCount() {
        return leaseRecoveryCount;
    }

    public Instant getDeadLetteredAt() {
        return deadLetteredAt;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public String getErrorSummary() {
        return errorSummary;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
