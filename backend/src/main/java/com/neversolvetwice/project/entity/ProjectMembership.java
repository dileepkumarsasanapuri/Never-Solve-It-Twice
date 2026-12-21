
package com.neversolvetwice.project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "project_memberships")
public class ProjectMembership {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ProjectRole role;

    @Column(name = "can_review", nullable = false)
    private boolean canReview = false;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ProjectMembership() {
    }

    public ProjectMembership(
            UUID projectId,
            UUID userId,
            ProjectRole role,
            boolean canReview) {
        if (role == ProjectRole.PROJECT_VIEWER && canReview) {
            throw new IllegalArgumentException(
                    "Project viewers cannot be reviewers");
        }

        this.projectId = projectId;
        this.userId = userId;
        this.role = role;
        this.canReview = canReview;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public UUID getUserId() {
        return userId;
    }

    public ProjectRole getRole() {
        return role;
    }

    public boolean isCanReview() {
        return canReview;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void changeRole(ProjectRole role) {
        if (role == ProjectRole.PROJECT_VIEWER && canReview) {
            throw new IllegalArgumentException(
                    "A reviewer cannot be changed to viewer");
        }

        this.role = role;
    }

    public void changeReviewPermission(boolean canReview) {
        if (canReview && role == ProjectRole.PROJECT_VIEWER) {
            throw new IllegalArgumentException(
                    "Project viewers cannot be reviewers");
        }

        this.canReview = canReview;
    }
}
