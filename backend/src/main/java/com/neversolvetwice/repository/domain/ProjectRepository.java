package com.neversolvetwice.repository.domain;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "project_repositories")
public class ProjectRepository {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "github_installation_id", nullable = false)
    private long githubInstallationId;

    @Column(name = "github_repository_id", nullable = false, updatable = false)
    private long githubRepositoryId;

    @Column(name = "repository_full_name", nullable = false, length = 300)
    private String repositoryFullName;

    @Column(name = "is_private", nullable = false)
    private boolean isPrivate;

    @Column(name = "selected_branch", nullable = false, length = 255)
    private String selectedBranch;

    @Column(name = "active_revision_id")
    private UUID activeRevisionId;

    @Column(name = "last_generation_allocated", nullable = false)
    private long lastGenerationAllocated;

    @Column(name = "last_activated_generation", nullable = false)
    private long lastActivatedGeneration;

    @Column(name = "last_synced_commit_sha", length = 40)
    private String lastSyncedCommitSha;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "excluded_path_globs", nullable = false, columnDefinition = "text[]")
    private String[] excludedPathGlobs = new String[0];

    @Column(name = "excluded_globs_hash", nullable = false, length = 64)
    private String excludedGlobsHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RepositoryConnectionStatus status = RepositoryConnectionStatus.CONNECTED;

    @Column(name = "last_error_category", length = 100)
    private String lastErrorCategory;

    @Column(name = "connected_by", nullable = false, updatable = false)
    private UUID connectedBy;

    @Column(name = "disconnected_by")
    private UUID disconnectedBy;

    @Column(name = "disconnected_at")
    private Instant disconnectedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ProjectRepository() {
        // Required by JPA.
    }

    public ProjectRepository(
            UUID organizationId,
            UUID projectId,
            long githubInstallationId,
            long githubRepositoryId,
            String repositoryFullName,
            boolean isPrivate,
            String selectedBranch,
            String[] excludedPathGlobs,
            String excludedGlobsHash,
            UUID connectedBy) {

        this.organizationId = Objects.requireNonNull(organizationId, "Organization ID is required.");
        this.projectId = Objects.requireNonNull(projectId, "Project ID is required.");

        if (githubInstallationId <= 0) {
            throw new IllegalArgumentException("GitHub installation ID must be positive.");
        }
        if (githubRepositoryId <= 0) {
            throw new IllegalArgumentException("GitHub repository ID must be positive.");
        }

        this.githubInstallationId = githubInstallationId;
        this.githubRepositoryId = githubRepositoryId;
        this.repositoryFullName = requireNonBlank(repositoryFullName, "Repository full name", 300);
        this.isPrivate = isPrivate;
        this.selectedBranch = requireNonBlank(selectedBranch, "Selected branch", 255);
        this.excludedPathGlobs = excludedPathGlobs == null
                ? new String[0]
                : Arrays.copyOf(excludedPathGlobs, excludedPathGlobs.length);
        this.excludedGlobsHash = requireSha256(excludedGlobsHash, "Excluded globs hash");
        this.connectedBy = Objects.requireNonNull(connectedBy, "Connected-by user ID is required.");
        this.status = RepositoryConnectionStatus.CONNECTED;
        this.lastGenerationAllocated = 0L;
        this.lastActivatedGeneration = 0L;
    }

    /**
     * Allocates the next monotonic generation counter. Caller MUST hold a
     * pessimistic row lock ({@code FOR UPDATE}) on this binding.
     */
    public long allocateNextGeneration() {
        requireNotDisconnected();
        this.lastGenerationAllocated += 1L;
        return this.lastGenerationAllocated;
    }

    public void markSyncing() {
        requireNotDisconnected();
        this.status = RepositoryConnectionStatus.SYNCING;
    }

    public void activateRevision(
            UUID revisionId,
            long generation,
            String commitSha,
            Instant dbNow) {

        requireNotDisconnected();
        Objects.requireNonNull(revisionId, "Revision ID is required.");
        Objects.requireNonNull(dbNow, "Database timestamp is required.");
        requireCommitSha(commitSha, "Commit SHA");

        if (generation <= this.lastActivatedGeneration) {
            throw new IllegalStateException(
                    "Cannot activate generation " + generation
                            + " at or below high-water mark " + this.lastActivatedGeneration + ".");
        }
        if (generation > this.lastGenerationAllocated) {
            throw new IllegalStateException(
                    "Cannot activate unallocated generation " + generation + ".");
        }

        this.activeRevisionId = revisionId;
        this.lastActivatedGeneration = generation;
        this.lastSyncedCommitSha = commitSha;
        this.lastSyncedAt = dbNow;
        this.status = RepositoryConnectionStatus.CONNECTED;
        this.lastErrorCategory = null;
    }

    public void markError(String errorCategory) {
        requireNotDisconnected();
        this.status = RepositoryConnectionStatus.ERROR;
        this.lastErrorCategory = requireNonBlank(errorCategory, "Error category", 100);
    }

    public void changeBranch(String newBranch) {
        requireNotDisconnected();
        this.selectedBranch = requireNonBlank(newBranch, "Selected branch", 255);
    }

    public void updateRepositoryMetadata(String fullName, boolean isPrivate) {
        requireNotDisconnected();
        this.repositoryFullName = requireNonBlank(fullName, "Repository full name", 300);
        this.isPrivate = isPrivate;
    }

    /**
     * Replaces path exclusions. When {@code failClosed} is {@code true}, clears
     * {@code activeRevisionId} atomically while preserving
     * {@code lastActivatedGeneration} to fence stale in-flight revisions.
     */
    public void updateExclusions(
            String[] newGlobs,
            String newGlobsHash,
            boolean failClosed) {

        requireNotDisconnected();
        this.excludedPathGlobs = newGlobs == null
                ? new String[0]
                : Arrays.copyOf(newGlobs, newGlobs.length);
        this.excludedGlobsHash = requireSha256(newGlobsHash, "Excluded globs hash");
        if (failClosed) {
            this.activeRevisionId = null;
        }
    }

    public void disconnect(UUID disconnectedByUserId, Instant dbNow) {
        requireNotDisconnected();
        Objects.requireNonNull(dbNow, "Database timestamp is required.");
        this.status = RepositoryConnectionStatus.DISCONNECTED;
        this.activeRevisionId = null;
        this.disconnectedBy = disconnectedByUserId;
        this.disconnectedAt = dbNow;
        this.lastErrorCategory = null;
    }

    private void requireNotDisconnected() {
        if (this.status == RepositoryConnectionStatus.DISCONNECTED) {
            throw new IllegalStateException("Repository binding is disconnected.");
        }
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

    private static String requireCommitSha(String sha, String field) {
        if (sha == null || !sha.matches("^[0-9a-f]{40}$")) {
            throw new IllegalArgumentException(field + " must be a 40-character lowercase hex SHA.");
        }
        return sha;
    }

    private static String requireSha256(String hash, String field) {
        if (hash == null || !hash.matches("^[0-9a-f]{64}$")) {
            throw new IllegalArgumentException(field + " must be a 64-character lowercase SHA-256 hex digest.");
        }
        return hash;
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

    public long getGithubInstallationId() {
        return githubInstallationId;
    }

    public long getGithubRepositoryId() {
        return githubRepositoryId;
    }

    public String getRepositoryFullName() {
        return repositoryFullName;
    }

    public boolean isPrivate() {
        return isPrivate;
    }

    public String getSelectedBranch() {
        return selectedBranch;
    }

    public UUID getActiveRevisionId() {
        return activeRevisionId;
    }

    public long getLastGenerationAllocated() {
        return lastGenerationAllocated;
    }

    public long getLastActivatedGeneration() {
        return lastActivatedGeneration;
    }

    public String getLastSyncedCommitSha() {
        return lastSyncedCommitSha;
    }

    public Instant getLastSyncedAt() {
        return lastSyncedAt;
    }

    public String[] getExcludedPathGlobs() {
        return Arrays.copyOf(excludedPathGlobs, excludedPathGlobs.length);
    }

    public String getExcludedGlobsHash() {
        return excludedGlobsHash;
    }

    public RepositoryConnectionStatus getStatus() {
        return status;
    }

    public String getLastErrorCategory() {
        return lastErrorCategory;
    }

    public UUID getConnectedBy() {
        return connectedBy;
    }

    public UUID getDisconnectedBy() {
        return disconnectedBy;
    }

    public Instant getDisconnectedAt() {
        return disconnectedAt;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
