package com.neversolvetwice.issue.entity;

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
@Table(name = "verification_records")
public class VerificationRecord {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "resolution_id", nullable = false)
    private UUID resolutionId;

    @Column(name = "verifier_id", nullable = false)
    private UUID verifierId;

    @Column(nullable = false, length = 100)
    private String method;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VerificationOutcome outcome;

    @Column(name = "evidence_summary", nullable = false, columnDefinition = "TEXT")
    private String evidenceSummary;

    @Column(name = "evidence_reference", columnDefinition = "TEXT")
    private String evidenceReference;

    @CreationTimestamp
    @Column(name = "verified_at", nullable = false, updatable = false)
    private Instant verifiedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected VerificationRecord() {
    }

    public VerificationRecord(
            UUID organizationId,
            UUID projectId,
            UUID resolutionId,
            UUID verifierId,
            String method,
            VerificationOutcome outcome,
            String evidenceSummary,
            String evidenceReference) {

        this.organizationId = organizationId;
        this.projectId = projectId;
        this.resolutionId = resolutionId;
        this.verifierId = verifierId;
        this.method = method;
        this.outcome = outcome;
        this.evidenceSummary = evidenceSummary;
        this.evidenceReference = evidenceReference;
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

    public UUID getResolutionId() {
        return resolutionId;
    }

    public UUID getVerifierId() {
        return verifierId;
    }

    public String getMethod() {
        return method;
    }

    public VerificationOutcome getOutcome() {
        return outcome;
    }

    public String getEvidenceSummary() {
        return evidenceSummary;
    }

    public String getEvidenceReference() {
        return evidenceReference;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}