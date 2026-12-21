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
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "resolutions")
public class Resolution {

    private static final Map<ResolutionStatus, Set<ResolutionStatus>> ALLOWED_TRANSITIONS = Map.of(
            ResolutionStatus.RECORDED,
            Set.of(
                    ResolutionStatus.PENDING_VERIFICATION,
                    ResolutionStatus.WITHDRAWN),

            ResolutionStatus.PENDING_VERIFICATION,
            Set.of(
                    ResolutionStatus.VERIFIED,
                    ResolutionStatus.VERIFICATION_FAILED,
                    ResolutionStatus.WITHDRAWN),

            ResolutionStatus.VERIFICATION_FAILED,
            Set.of(
                    ResolutionStatus.PENDING_VERIFICATION,
                    ResolutionStatus.WITHDRAWN),

            ResolutionStatus.VERIFIED,
            Set.of(ResolutionStatus.WITHDRAWN),

            ResolutionStatus.WITHDRAWN,
            Set.of());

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

    @Column(name = "author_id", nullable = false)
    private UUID authorId;

    @Column(name = "change_summary", nullable = false, columnDefinition = "TEXT")
    private String changeSummary;

    @Column(name = "resolution_steps", nullable = false, columnDefinition = "TEXT")
    private String resolutionSteps;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ResolutionStatus status = ResolutionStatus.RECORDED;

    @Version
    @Column(nullable = false)
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Resolution() {
    }

    public Resolution(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID authorId,
            String changeSummary,
            String resolutionSteps) {

        this.organizationId = organizationId;
        this.projectId = projectId;
        this.issueId = issueId;
        this.authorId = authorId;
        this.changeSummary = changeSummary;
        this.resolutionSteps = resolutionSteps;
        this.status = ResolutionStatus.RECORDED;
    }

    public void transitionTo(ResolutionStatus targetStatus) {
        if (targetStatus == null) {
            throw new IllegalArgumentException(
                    "Target resolution status cannot be null");
        }

        Set<ResolutionStatus> allowed = ALLOWED_TRANSITIONS.get(this.status);

        if (!allowed.contains(targetStatus)) {
            throw new IllegalStateException(
                    "Invalid resolution status transition: "
                            + this.status + " -> " + targetStatus);
        }

        this.status = targetStatus;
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

    public UUID getAuthorId() {
        return authorId;
    }

    public String getChangeSummary() {
        return changeSummary;
    }

    public String getResolutionSteps() {
        return resolutionSteps;
    }

    public ResolutionStatus getStatus() {
        return status;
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