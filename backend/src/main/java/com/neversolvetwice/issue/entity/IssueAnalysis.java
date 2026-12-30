package com.neversolvetwice.issue.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "issue_analyses")
public class IssueAnalysis {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "issue_id", nullable = false)
    private UUID issueId;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IssueAnalysisStatus status = IssueAnalysisStatus.QUEUED;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber = 1;

    @Column(length = 100)
    private String provider;

    @Column(length = 150)
    private String model;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result", columnDefinition = "jsonb")
    private String result;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "claim_token")
    private UUID claimToken;

    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;

    @Column(name = "lease_recovery_count", nullable = false)
    private int leaseRecoveryCount = 0;

    @Version
    @Column(nullable = false)
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected IssueAnalysis() {
    }

    public IssueAnalysis(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID requestedBy,
            int attemptNumber) {

        if (organizationId == null
                || projectId == null
                || issueId == null
                || requestedBy == null) {
            throw new IllegalArgumentException(
                    "Analysis ownership fields cannot be null.");
        }

        if (attemptNumber < 1) {
            throw new IllegalArgumentException(
                    "Attempt number must be at least 1.");
        }

        this.organizationId = organizationId;
        this.projectId = projectId;
        this.issueId = issueId;
        this.requestedBy = requestedBy;
        this.attemptNumber = attemptNumber;
        this.status = IssueAnalysisStatus.QUEUED;
    }

    /**
     * Starts an analysis while assigning ownership to a worker.
     */
    public void start(
            String provider,
            String model,
            UUID claimToken,
            Instant leaseExpiresAt) {

        if (claimToken == null) {
            throw new IllegalArgumentException("Claim token is required.");
        }

        if (leaseExpiresAt == null
                || !leaseExpiresAt.isAfter(Instant.now())) {
            throw new IllegalArgumentException(
                    "Lease expiry must be in the future.");
        }

        startProcessing(provider, model);

        this.claimToken = claimToken;
        this.leaseExpiresAt = leaseExpiresAt;
    }

    /**
     * Internal transition. Callers must use the claim-protected start method.
     */
    private void startProcessing(String provider, String model) {

        if (this.status != IssueAnalysisStatus.QUEUED) {
            throw new IllegalStateException(
                    "Only queued analyses can be started.");
        }

        this.provider = requireNonBlank(provider, "Provider");
        this.model = requireNonBlank(model, "Model");

        this.startedAt = Instant.now();
        this.status = IssueAnalysisStatus.PROCESSING;
    }

    /**
     * Renews the lease only while the caller owns a valid active claim.
     */
    public void renewLease(UUID claimToken, Instant newLeaseExpiresAt) {

        validateClaim(claimToken);

        if (newLeaseExpiresAt == null
                || !newLeaseExpiresAt.isAfter(leaseExpiresAt)) {
            throw new IllegalArgumentException(
                    "New lease expiry must be later than the current lease expiry.");
        }

        this.leaseExpiresAt = newLeaseExpiresAt;
    }

    /**
     * Completes an analysis only when the caller owns the active claim.
     */
    public void complete(UUID claimToken, String serializedResult) {

        validateClaim(claimToken);
        completeResult(serializedResult);

        this.claimToken = null;
        this.leaseExpiresAt = null;
    }

    /**
     * Internal completion transition.
     */
    private void completeResult(String serializedResult) {

        if (this.status != IssueAnalysisStatus.PROCESSING) {
            throw new IllegalStateException(
                    "Only processing analyses can be completed.");
        }

        if (serializedResult == null || serializedResult.isBlank()) {
            throw new IllegalArgumentException(
                    "Analysis result cannot be blank.");
        }

        this.result = serializedResult;
        this.errorCode = null;
        this.errorMessage = null;
        this.completedAt = Instant.now();
        this.status = IssueAnalysisStatus.COMPLETED;
    }

    /**
     * Fails an analysis only when the caller owns the active claim.
     */
    public void fail(
            UUID claimToken,
            String errorCode,
            String errorMessage) {

        validateClaim(claimToken);
        failProcessing(errorCode, errorMessage);

        this.claimToken = null;
        this.leaseExpiresAt = null;
    }

    /**
     * Internal failure transition.
     */
    private void failProcessing(
            String errorCode,
            String errorMessage) {

        if (this.status != IssueAnalysisStatus.PROCESSING) {
            throw new IllegalStateException(
                    "Only processing analyses can fail.");
        }

        this.errorCode = requireNonBlank(errorCode, "Error code");
        this.errorMessage = requireNonBlank(
                errorMessage,
                "Error message");

        this.result = null;
        this.completedAt = Instant.now();
        this.status = IssueAnalysisStatus.FAILED;
    }

    private void validateClaim(UUID claimToken) {

        if (claimToken == null || !claimToken.equals(this.claimToken)) {
            throw new IllegalStateException(
                    "Analysis claim is no longer owned by this worker.");
        }

        if (status != IssueAnalysisStatus.PROCESSING) {
            throw new IllegalStateException(
                    "Only processing analyses can be completed or failed.");
        }

        if (leaseExpiresAt == null
                || !leaseExpiresAt.isAfter(Instant.now())) {
            throw new IllegalStateException(
                    "Analysis claim lease has expired.");
        }
    }

    private String requireNonBlank(String value, String fieldName) {

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    fieldName + " cannot be blank.");
        }

        return value.trim();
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

    public UUID getIssueId() {
        return issueId;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public IssueAnalysisStatus getStatus() {
        return status;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public String getProvider() {
        return provider;
    }

    public String getModel() {
        return model;
    }

    public String getResult() {
        return result;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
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

    public UUID getClaimToken() {
        return claimToken;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public int getLeaseRecoveryCount() {
        return leaseRecoveryCount;
    }
}