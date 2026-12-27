package com.neversolvetwice.knowledge.entity;

import java.time.Instant;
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
@Table(name = "learning_reviews")
public class LearningReview {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "learning_id", nullable = false, updatable = false)
    private UUID learningId;

    @Column(name = "reviewer_id", nullable = false, updatable = false)
    private UUID reviewerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 30, updatable = false)
    private LearningReviewAction action;

    @Column(name = "comments", columnDefinition = "TEXT", updatable = false)
    private String comments;

    @Column(name = "proposal_revision", nullable = false, updatable = false)
    private int proposalRevision;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LearningReview() {
        // Required by JPA.
    }

    public LearningReview(
            UUID organizationId,
            UUID projectId,
            UUID learningId,
            UUID reviewerId,
            LearningReviewAction action,
            String comments,
            int proposalRevision) {

        this.organizationId = organizationId;
        this.projectId = projectId;
        this.learningId = learningId;
        this.reviewerId = reviewerId;
        this.action = action;
        this.comments = comments;
        this.proposalRevision = proposalRevision;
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

    public UUID getLearningId() {
        return learningId;
    }

    public UUID getReviewerId() {
        return reviewerId;
    }

    public LearningReviewAction getAction() {
        return action;
    }

    public String getComments() {
        return comments;
    }

    public int getProposalRevision() {
        return proposalRevision;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}