package com.neversolvetwice.repository.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "repository_revisions")
public class RepositoryRevision {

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

    @Column(name = "created_by_sync_id", nullable = false, updatable = false)
    private UUID createdBySyncId;

    @Column(name = "parent_revision_id", updatable = false)
    private UUID parentRevisionId;

    @Column(name = "generation", nullable = false, updatable = false)
    private long generation;

    @Column(name = "branch", nullable = false, length = 255, updatable = false)
    private String branch;

    @Column(name = "commit_sha", nullable = false, length = 40, updatable = false)
    private String commitSha;

    @Column(name = "excluded_globs_hash", nullable = false, length = 64, updatable = false)
    private String excludedGlobsHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RepositoryRevisionStatus status = RepositoryRevisionStatus.BUILDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "purge_reason", length = 40)
    private RepositoryPurgeReason purgeReason;

    @Column(name = "files_indexed", nullable = false)
    private int filesIndexed;

    @Column(name = "chunks_indexed", nullable = false)
    private int chunksIndexed;

    @Column(name = "embedding_model_id", length = 200)
    private String embeddingModelId;

    @Column(name = "embedding_dimensions")
    private Integer embeddingDimensions;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "superseded_at")
    private Instant supersededAt;

    @Column(name = "failed_at")
    private Instant failedAt;

    @Column(name = "purge_requested_at")
    private Instant purgeRequestedAt;

    @Column(name = "purged_at")
    private Instant purgedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RepositoryRevision() {
        // Required by JPA.
    }

    public RepositoryRevision(
            UUID organizationId,
            UUID projectId,
            UUID repositoryId,
            UUID createdBySyncId,
            UUID parentRevisionId,
            long generation,
            String branch,
            String commitSha,
            String excludedGlobsHash,
            String embeddingModelId,
            Integer embeddingDimensions) {

        this.organizationId = Objects.requireNonNull(organizationId, "Organization ID is required.");
        this.projectId = Objects.requireNonNull(projectId, "Project ID is required.");
        this.repositoryId = Objects.requireNonNull(repositoryId, "Repository ID is required.");
        this.createdBySyncId = Objects.requireNonNull(createdBySyncId, "Created-by sync ID is required.");
        this.parentRevisionId = parentRevisionId;

        if (generation < 1) {
            throw new IllegalArgumentException("Generation must be at least 1.");
        }
        this.generation = generation;
        this.branch = requireNonBlank(branch, "Branch", 255);
        this.commitSha = requireSha(commitSha, "Commit SHA");
        this.excludedGlobsHash = requireSha256(excludedGlobsHash, "Excluded globs hash");
        setEmbeddingMetadata(embeddingModelId, embeddingDimensions);
        this.status = RepositoryRevisionStatus.BUILDING;
    }

    public void recordBuildCounts(int filesIndexed, int chunksIndexed) {
        if (this.status != RepositoryRevisionStatus.BUILDING) {
            throw new IllegalStateException("Build counts can only be updated while BUILDING.");
        }
        if (filesIndexed < 0 || chunksIndexed < 0) {
            throw new IllegalArgumentException("Indexed counts cannot be negative.");
        }
        this.filesIndexed = filesIndexed;
        this.chunksIndexed = chunksIndexed;
    }

    public void activate(Instant dbNow) {
        if (this.status != RepositoryRevisionStatus.BUILDING) {
            throw new IllegalStateException("Only a BUILDING revision can be activated.");
        }
        Objects.requireNonNull(dbNow, "Database timestamp is required.");
        this.status = RepositoryRevisionStatus.ACTIVE;
        this.activatedAt = dbNow;
    }

    public void supersede(Instant dbNow) {
        if (this.status != RepositoryRevisionStatus.ACTIVE) {
            throw new IllegalStateException("Only an ACTIVE revision can be superseded.");
        }
        Objects.requireNonNull(dbNow, "Database timestamp is required.");
        this.status = RepositoryRevisionStatus.SUPERSEDED;
        this.supersededAt = dbNow.isBefore(this.activatedAt) ? this.activatedAt : dbNow;
    }

    public void markFailed(Instant dbNow) {
        if (this.status != RepositoryRevisionStatus.BUILDING) {
            throw new IllegalStateException("Only a BUILDING revision can be marked FAILED.");
        }
        Objects.requireNonNull(dbNow, "Database timestamp is required.");
        this.status = RepositoryRevisionStatus.FAILED;
        this.failedAt = dbNow;
    }

    public void requestPurge(RepositoryPurgeReason reason, Instant dbNow) {
        Objects.requireNonNull(reason, "Purge reason is required.");
        Objects.requireNonNull(dbNow, "Database timestamp is required.");

        if (this.status == RepositoryRevisionStatus.PURGING
                || this.status == RepositoryRevisionStatus.PURGED) {
            throw new IllegalStateException("Revision is already purging or purged.");
        }
        if (reason == RepositoryPurgeReason.SUPERSEDED
                && this.status != RepositoryRevisionStatus.SUPERSEDED) {
            throw new IllegalStateException("SUPERSEDED purge reason requires a SUPERSEDED revision.");
        }
        if (reason == RepositoryPurgeReason.FAILED
                && this.status != RepositoryRevisionStatus.FAILED) {
            throw new IllegalStateException("FAILED purge reason requires a FAILED revision.");
        }

        this.status = RepositoryRevisionStatus.PURGING;
        this.purgeReason = reason;
        this.purgeRequestedAt = dbNow;
    }

    public void markPurged(Instant dbNow) {
        if (this.status != RepositoryRevisionStatus.PURGING) {
            throw new IllegalStateException("Only a PURGING revision can be marked PURGED.");
        }
        Objects.requireNonNull(dbNow, "Database timestamp is required.");
        this.status = RepositoryRevisionStatus.PURGED;
        this.purgedAt = dbNow.isBefore(this.purgeRequestedAt) ? this.purgeRequestedAt : dbNow;
    }

    private void setEmbeddingMetadata(String modelId, Integer dimensions) {
        if (modelId == null && dimensions == null) {
            this.embeddingModelId = null;
            this.embeddingDimensions = null;
            return;
        }
        if (modelId == null || modelId.isBlank() || dimensions == null || dimensions <= 0) {
            throw new IllegalArgumentException(
                    "Embedding model ID and positive dimensions must both be provided or both be null.");
        }
        this.embeddingModelId = modelId.trim();
        this.embeddingDimensions = dimensions;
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

    private static String requireSha(String sha, String field) {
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

    public UUID getRepositoryId() {
        return repositoryId;
    }

    public UUID getCreatedBySyncId() {
        return createdBySyncId;
    }

    public UUID getParentRevisionId() {
        return parentRevisionId;
    }

    public long getGeneration() {
        return generation;
    }

    public String getBranch() {
        return branch;
    }

    public String getCommitSha() {
        return commitSha;
    }

    public String getExcludedGlobsHash() {
        return excludedGlobsHash;
    }

    public RepositoryRevisionStatus getStatus() {
        return status;
    }

    public RepositoryPurgeReason getPurgeReason() {
        return purgeReason;
    }

    public int getFilesIndexed() {
        return filesIndexed;
    }

    public int getChunksIndexed() {
        return chunksIndexed;
    }

    public String getEmbeddingModelId() {
        return embeddingModelId;
    }

    public Integer getEmbeddingDimensions() {
        return embeddingDimensions;
    }

    public Instant getActivatedAt() {
        return activatedAt;
    }

    public Instant getSupersededAt() {
        return supersededAt;
    }

    public Instant getFailedAt() {
        return failedAt;
    }

    public Instant getPurgeRequestedAt() {
        return purgeRequestedAt;
    }

    public Instant getPurgedAt() {
        return purgedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
