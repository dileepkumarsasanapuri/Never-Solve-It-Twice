package com.neversolvetwice.knowledge.entity;

import java.time.Instant;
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
@Table(name = "learning_proposals")
public class LearningProposal {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "source_resolution_id", nullable = false, updatable = false)
    private UUID sourceResolutionId;

    @Column(name = "proposer_id", nullable = false, updatable = false)
    private UUID proposerId;

    @Column(name = "problem", nullable = false, columnDefinition = "TEXT")
    private String problem;

    @Column(name = "symptoms", nullable = false, columnDefinition = "TEXT")
    private String symptoms;

    @Column(name = "component", nullable = false, length = 150)
    private String component;

    @Column(name = "root_cause", nullable = false, columnDefinition = "TEXT")
    private String rootCause;

    @Column(name = "resolution_steps", nullable = false, columnDefinition = "TEXT")
    private String resolutionSteps;

    @Column(name = "preconditions", columnDefinition = "TEXT")
    private String preconditions;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "affected_versions", nullable = false, columnDefinition = "text[]")
    private String[] affectedVersions = new String[0];

    @Column(name = "verification", nullable = false, columnDefinition = "TEXT")
    private String verification;

    @Column(name = "limitations", columnDefinition = "TEXT")
    private String limitations;

    @Column(name = "rollback", columnDefinition = "TEXT")
    private String rollback;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "tags", nullable = false, columnDefinition = "text[]")
    private String[] tags = new String[0];

    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_status", nullable = false, length = 30)
    private LearningLifecycleStatus lifecycleStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "indexing_status", nullable = false, length = 30)
    private LearningIndexingStatus indexingStatus;

    @Column(name = "revision", nullable = false)
    private int revision;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "supersedes_learning_id")
    private UUID supersedesLearningId;

    @Column(name = "superseded_by_learning_id")
    private UUID supersededByLearningId;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_revision")
    private Integer approvedRevision;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "revoked_by")
    private UUID revokedBy;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revocation_reason", columnDefinition = "TEXT")
    private String revocationReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LearningProposal() {
        // Required by JPA.
    }

    public LearningProposal(
            UUID organizationId,
            UUID projectId,
            UUID sourceResolutionId,
            UUID proposerId,
            String problem,
            String symptoms,
            String component,
            String rootCause,
            String resolutionSteps,
            String preconditions,
            String[] affectedVersions,
            String verification,
            String limitations,
            String rollback,
            String[] tags) {

        this.organizationId = organizationId;
        this.projectId = projectId;
        this.sourceResolutionId = sourceResolutionId;
        this.proposerId = proposerId;

        this.problem = problem;
        this.symptoms = symptoms;
        this.component = component;
        this.rootCause = rootCause;
        this.resolutionSteps = resolutionSteps;

        this.preconditions = preconditions;
        this.affectedVersions = affectedVersions == null
                ? new String[0]
                : affectedVersions.clone();

        this.verification = verification;
        this.limitations = limitations;
        this.rollback = rollback;

        this.tags = tags == null
                ? new String[0]
                : tags.clone();

        this.lifecycleStatus = LearningLifecycleStatus.DRAFT;
        this.indexingStatus = LearningIndexingStatus.PENDING;

        this.revision = 1;
        this.version = 0;
    }

    public void updateContent(
            String problem,
            String symptoms,
            String component,
            String rootCause,
            String resolutionSteps,
            String preconditions,
            String[] affectedVersions,
            String verification,
            String limitations,
            String rollback,
            String[] tags) {

        if (lifecycleStatus != LearningLifecycleStatus.DRAFT
                && lifecycleStatus != LearningLifecycleStatus.CHANGES_REQUESTED) {
            throw new IllegalStateException(
                    "Only draft or changes-requested proposals can be edited.");
        }

        this.problem = problem;
        this.symptoms = symptoms;
        this.component = component;
        this.rootCause = rootCause;
        this.resolutionSteps = resolutionSteps;
        this.preconditions = preconditions;
        this.affectedVersions = affectedVersions == null
                ? new String[0]
                : affectedVersions.clone();
        this.verification = verification;
        this.limitations = limitations;
        this.rollback = rollback;
        this.tags = tags == null
                ? new String[0]
                : tags.clone();

        if (lifecycleStatus == LearningLifecycleStatus.CHANGES_REQUESTED) {
            this.lifecycleStatus = LearningLifecycleStatus.DRAFT;
        }

        this.revision++;
    }

    public void submitForReview() {
        if (lifecycleStatus != LearningLifecycleStatus.DRAFT) {
            throw new IllegalStateException(
                    "Only draft proposals can be submitted for review.");
        }

        this.lifecycleStatus = LearningLifecycleStatus.PENDING_REVIEW;
    }

    public void requestChanges() {
        if (lifecycleStatus != LearningLifecycleStatus.PENDING_REVIEW) {
            throw new IllegalStateException(
                    "Only proposals pending review can have changes requested.");
        }

        this.lifecycleStatus = LearningLifecycleStatus.CHANGES_REQUESTED;
    }

    public void reject() {
        if (lifecycleStatus != LearningLifecycleStatus.PENDING_REVIEW) {
            throw new IllegalStateException(
                    "Only proposals pending review can be rejected.");
        }

        this.lifecycleStatus = LearningLifecycleStatus.REJECTED;
    }

    public void approve(UUID reviewerId) {
        if (lifecycleStatus != LearningLifecycleStatus.PENDING_REVIEW) {
            throw new IllegalStateException(
                    "Only proposals pending review can be approved.");
        }

        if (reviewerId == null) {
            throw new IllegalArgumentException("Reviewer ID is required.");
        }

        if (proposerId.equals(reviewerId)) {
            throw new IllegalArgumentException(
                    "The proposer cannot approve their own proposal.");
        }

        this.lifecycleStatus = LearningLifecycleStatus.APPROVED;
        this.indexingStatus = LearningIndexingStatus.PENDING;
        this.approvedBy = reviewerId;
        this.approvedRevision = revision;
        this.approvedAt = Instant.now();
    }

    public void startIndexing(int eventRevision) {
        requireApprovedRevision(eventRevision);

        if (indexingStatus != LearningIndexingStatus.PENDING
                && indexingStatus != LearningIndexingStatus.RETRYING) {
            throw new IllegalStateException(
                    "Only pending or retrying proposals can start indexing.");
        }

        this.indexingStatus = LearningIndexingStatus.PROCESSING;
    }

    public void markIndexed(int eventRevision) {
        requireApprovedRevision(eventRevision);

        if (indexingStatus != LearningIndexingStatus.PROCESSING) {
            throw new IllegalStateException(
                    "Only proposals being processed can be marked indexed.");
        }

        this.indexingStatus = LearningIndexingStatus.INDEXED;
    }

    public void markIndexingRetry(int eventRevision) {
        requireApprovedRevision(eventRevision);

        if (indexingStatus != LearningIndexingStatus.PENDING
                && indexingStatus != LearningIndexingStatus.PROCESSING
                && indexingStatus != LearningIndexingStatus.RETRYING) {
            throw new IllegalStateException(
                    "Only pending, processing, or retrying proposals can be scheduled for retry.");
        }

        this.indexingStatus = LearningIndexingStatus.RETRYING;
    }

    public void markIndexingFailed(int eventRevision) {
        requireApprovedRevision(eventRevision);

        if (indexingStatus != LearningIndexingStatus.PENDING
                && indexingStatus != LearningIndexingStatus.PROCESSING
                && indexingStatus != LearningIndexingStatus.RETRYING) {
            throw new IllegalStateException(
                    "Only pending, processing, or retrying proposals can be marked failed.");
        }

        this.indexingStatus = LearningIndexingStatus.FAILED;
    }

    /**
     * Revokes an approved learning, removing it from retrieval.
     *
     * Policy: any authorized project reviewer (canReview=true) may revoke,
     * including the original proposer, so flawed guidance can be withdrawn
     * immediately even in single-reviewer teams. Every revocation records
     * revoked_by, revoked_at, revocation_reason, and an append-only REVOKED
     * review entry.
     */
    public void revoke(UUID reviewerId, String reason) {
        if (lifecycleStatus != LearningLifecycleStatus.APPROVED) {
            throw new IllegalStateException(
                    "Only approved learnings can be revoked.");
        }

        if (reviewerId == null) {
            throw new IllegalArgumentException("Reviewer ID is required.");
        }

        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Revocation reason is required.");
        }

        this.lifecycleStatus = LearningLifecycleStatus.REVOKED;
        this.revokedBy = reviewerId;
        this.revokedAt = Instant.now();
        this.revocationReason = reason.trim();
    }

    public void retryIndexing(int eventRevision) {
        requireApprovedRevision(eventRevision);

        if (indexingStatus != LearningIndexingStatus.FAILED) {
            throw new IllegalStateException(
                    "Only failed indexing proposals can be retried.");
        }

        this.indexingStatus = LearningIndexingStatus.RETRYING;
    }

    public void requestReindex(int eventRevision) {
        requireApprovedRevision(eventRevision);

        if (indexingStatus != LearningIndexingStatus.INDEXED
                && indexingStatus != LearningIndexingStatus.FAILED) {
            throw new IllegalStateException(
                    "Only indexed or failed approved learnings can be re-indexed.");
        }

        this.indexingStatus = LearningIndexingStatus.RETRYING;
    }

    /**
     * Marks an approved learning as superseded by an approved, indexed replacement.
     *
     * Policy: any authorized project reviewer (canReview=true) may supersede
     * (consistent with revoke), since the replacement must already have passed
     * independent review. Preserves content, revision, approval metadata, and
     * indexing metadata for audit purposes.
     */
    public void markSuperseded(UUID replacementLearningId) {
        if (lifecycleStatus != LearningLifecycleStatus.APPROVED) {
            throw new IllegalStateException(
                    "Only approved learnings can be superseded.");
        }

        if (supersededByLearningId != null) {
            throw new IllegalStateException(
                    "This learning has already been superseded.");
        }

        if (replacementLearningId == null) {
            throw new IllegalArgumentException(
                    "Replacement learning ID is required.");
        }

        if (this.id != null && this.id.equals(replacementLearningId)) {
            throw new IllegalArgumentException(
                    "A learning cannot supersede itself.");
        }

        this.lifecycleStatus = LearningLifecycleStatus.SUPERSEDED;
        this.supersededByLearningId = replacementLearningId;
    }

    public void markSupersedes(UUID previousLearningId) {
        if (lifecycleStatus != LearningLifecycleStatus.APPROVED) {
            throw new IllegalStateException(
                    "Only approved learnings can supersede another learning.");
        }

        if (supersedesLearningId != null) {
            throw new IllegalStateException(
                    "This learning already supersedes another learning.");
        }

        if (previousLearningId == null) {
            throw new IllegalArgumentException(
                    "Previous learning ID is required.");
        }

        if (this.id != null && this.id.equals(previousLearningId)) {
            throw new IllegalArgumentException(
                    "A learning cannot supersede itself.");
        }

        this.supersedesLearningId = previousLearningId;
    }

    private void requireApprovedRevision(int eventRevision) {
        if (lifecycleStatus != LearningLifecycleStatus.APPROVED) {
            throw new IllegalStateException(
                    "Only approved proposals can be indexed.");
        }

        if (eventRevision != revision || eventRevision != approvedRevision) {
            throw new IllegalStateException(
                    "The indexing event does not match the approved proposal revision.");
        }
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

    public UUID getSourceResolutionId() {
        return sourceResolutionId;
    }

    public UUID getProposerId() {
        return proposerId;
    }

    public String getProblem() {
        return problem;
    }

    public String getSymptoms() {
        return symptoms;
    }

    public String getComponent() {
        return component;
    }

    public String getRootCause() {
        return rootCause;
    }

    public String getResolutionSteps() {
        return resolutionSteps;
    }

    public String getPreconditions() {
        return preconditions;
    }

    public String[] getAffectedVersions() {
        return affectedVersions.clone();
    }

    public String getVerification() {
        return verification;
    }

    public String getLimitations() {
        return limitations;
    }

    public String getRollback() {
        return rollback;
    }

    public String[] getTags() {
        return tags.clone();
    }

    public LearningLifecycleStatus getLifecycleStatus() {
        return lifecycleStatus;
    }

    public LearningIndexingStatus getIndexingStatus() {
        return indexingStatus;
    }

    public int getRevision() {
        return revision;
    }

    public long getVersion() {
        return version;
    }

    public UUID getSupersedesLearningId() {
        return supersedesLearningId;
    }

    public UUID getSupersededByLearningId() {
        return supersededByLearningId;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public Integer getApprovedRevision() {
        return approvedRevision;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public UUID getRevokedBy() {
        return revokedBy;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public String getRevocationReason() {
        return revocationReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}