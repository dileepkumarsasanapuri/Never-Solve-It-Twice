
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
@Table(name = "issues")
public class Issue {

    private static final Map<IssueStatus, Set<IssueStatus>> ALLOWED_TRANSITIONS = Map.of(
            IssueStatus.OPEN, Set.of(
                    IssueStatus.ANALYSIS_QUEUED,
                    IssueStatus.RESOLVED,
                    IssueStatus.CLOSED),
            IssueStatus.ANALYSIS_QUEUED, Set.of(
                    IssueStatus.ANALYZING,
                    IssueStatus.OPEN,
                    IssueStatus.REOPENED),
            IssueStatus.ANALYZING, Set.of(
                    IssueStatus.OPEN,
                    IssueStatus.REOPENED,
                    IssueStatus.RESOLVED,
                    IssueStatus.CLOSED),
            IssueStatus.RESOLVED, Set.of(
                    IssueStatus.CLOSED,
                    IssueStatus.REOPENED),
            IssueStatus.CLOSED, Set.of(
                    IssueStatus.REOPENED),
            IssueStatus.REOPENED, Set.of(
                    IssueStatus.OPEN,
                    IssueStatus.ANALYSIS_QUEUED,
                    IssueStatus.RESOLVED));

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(length = 150)
    private String component;

    @Column(name = "error_signature", columnDefinition = "TEXT")
    private String errorSignature;

    @Column(columnDefinition = "TEXT")
    private String environment;

    @Column(name = "affected_version", length = 150)
    private String affectedVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private IssueStatus status = IssueStatus.OPEN;

    @Version
    @Column(nullable = false)
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Issue() {
    }

    public Issue(
            UUID organizationId,
            UUID projectId,
            UUID createdBy,
            String title,
            String description,
            String component,
            String errorSignature,
            String environment,
            String affectedVersion) {

        this.organizationId = organizationId;
        this.projectId = projectId;
        this.createdBy = createdBy;
        this.title = title;
        this.description = description;
        this.component = component;
        this.errorSignature = errorSignature;
        this.environment = environment;
        this.affectedVersion = affectedVersion;
        this.status = IssueStatus.OPEN;
    }

    public void transitionTo(IssueStatus targetStatus) {
        if (targetStatus == null) {
            throw new IllegalArgumentException(
                    "Target issue status cannot be null");
        }

        Set<IssueStatus> allowed = ALLOWED_TRANSITIONS.get(this.status);

        if (!allowed.contains(targetStatus)) {
            throw new IllegalStateException(
                    "Invalid issue status transition: "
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

    public UUID getCreatedBy() {
        return createdBy;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getComponent() {
        return component;
    }

    public String getErrorSignature() {
        return errorSignature;
    }

    public String getEnvironment() {
        return environment;
    }

    public String getAffectedVersion() {
        return affectedVersion;
    }

    public IssueStatus getStatus() {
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
