
package com.neversolvetwice.knowledge.entity;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "aggregate_type", nullable = false, length = 50, updatable = false)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, updatable = false)
    private UUID aggregateId;

    @Column(name = "aggregate_revision", nullable = false, updatable = false)
    private int aggregateRevision;

    @Column(name = "event_type", nullable = false, length = 50, updatable = false)
    private String eventType;

    @Column(name = "embedding_model_id", nullable = false, length = 200, updatable = false)
    private String embeddingModelId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> payload;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "lease_owner", length = 200)
    private String leaseOwner;

    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "dead_lettered_at")
    private Instant deadLetteredAt;

    @Column(name = "last_error_category", length = 100)
    private String lastErrorCategory;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected OutboxEvent() {
        // Required by JPA.
    }

    public OutboxEvent(
            UUID organizationId,
            UUID projectId,
            UUID aggregateId,
            int aggregateRevision,
            String embeddingModelId) {
        this(
                organizationId,
                projectId,
                aggregateId,
                aggregateRevision,
                embeddingModelId,
                Map.of());
    }

    public OutboxEvent(
            UUID organizationId,
            UUID projectId,
            UUID aggregateId,
            int aggregateRevision,
            String embeddingModelId,
            Map<String, Object> payload) {

        this.organizationId = organizationId;
        this.projectId = projectId;
        this.aggregateType = "LEARNING";
        this.aggregateId = aggregateId;
        this.aggregateRevision = aggregateRevision;
        this.eventType = "INDEX_LEARNING";
        this.embeddingModelId = embeddingModelId;
        this.payload = payload == null ? Map.of() : Map.copyOf(payload);
        this.attempts = 0;
        this.nextAttemptAt = Instant.now();
    }

    public void claim(String owner, Instant now, Instant expiresAt) {
        if (processedAt != null) {
            throw new IllegalStateException("Processed events cannot be claimed.");
        }

        if (deadLetteredAt != null) {
            throw new IllegalStateException("Dead-lettered events cannot be claimed.");
        }

        if (owner == null || owner.isBlank()) {
            throw new IllegalArgumentException("Lease owner is required.");
        }

        if (owner.length() > 200) {
            throw new IllegalArgumentException("Lease owner cannot exceed 200 characters.");
        }

        if (now == null) {
            throw new IllegalArgumentException("Current time is required.");
        }

        if (expiresAt == null || !expiresAt.isAfter(now)) {
            throw new IllegalArgumentException("Lease expiry must be in the future.");
        }

        if (leaseOwner != null && leaseExpiresAt != null
                && leaseExpiresAt.isAfter(now)) {
            throw new IllegalStateException("Event already has an active lease.");
        }

        this.leaseOwner = owner;
        this.leaseExpiresAt = expiresAt;
        this.attempts++;
    }

    public void renewLease(String owner, Instant now, Instant newExpiry) {
        requireActiveLease(owner, now);

        if (newExpiry == null || !newExpiry.isAfter(now)) {
            throw new IllegalArgumentException("New lease expiry must be in the future.");
        }

        this.leaseExpiresAt = newExpiry;
    }

    public void markProcessed(String owner, Instant now) {
        requireActiveLease(owner, now);

        this.processedAt = now;
        clearLease();
        this.lastErrorCategory = null;
    }

    public void scheduleRetry(
            String owner,
            Instant now,
            Instant nextAttempt,
            String errorCategory) {

        requireActiveLease(owner, now);
        validateErrorCategory(errorCategory);

        if (nextAttempt == null || !nextAttempt.isAfter(now)) {
            throw new IllegalArgumentException("Next attempt must be in the future.");
        }

        this.nextAttemptAt = nextAttempt;
        this.lastErrorCategory = errorCategory;
        clearLease();
    }

    public void markDeadLettered(
            String owner,
            Instant now,
            String errorCategory) {

        requireActiveLease(owner, now);
        validateErrorCategory(errorCategory);

        this.deadLetteredAt = now;
        this.lastErrorCategory = errorCategory;
        clearLease();
    }

    public void resetForRetry(Instant now) {
        if (processedAt != null) {
            throw new IllegalStateException("Processed events cannot be reset for retry.");
        }

        if (deadLetteredAt == null) {
            throw new IllegalStateException("Only dead-lettered events can be reset for retry.");
        }

        if (now == null) {
            throw new IllegalArgumentException("Current time is required.");
        }

        this.deadLetteredAt = null;
        this.attempts = 0;
        this.nextAttemptAt = now;
        this.lastErrorCategory = null;
        clearLease();
    }

    private void validateErrorCategory(String errorCategory) {
        if (errorCategory == null || errorCategory.isBlank()) {
            throw new IllegalArgumentException("Error category is required.");
        }

        if (errorCategory.length() > 100) {
            throw new IllegalArgumentException("Error category cannot exceed 100 characters.");
        }
    }

    private void requireActiveLease(String owner, Instant now) {
        if (owner == null || !owner.equals(this.leaseOwner)) {
            throw new IllegalStateException("Worker does not own this event.");
        }

        if (now == null || leaseExpiresAt == null || !leaseExpiresAt.isAfter(now)) {
            throw new IllegalStateException("Event lease has expired.");
        }

        if (processedAt != null) {
            throw new IllegalStateException("Event has already been processed.");
        }

        if (deadLetteredAt != null) {
            throw new IllegalStateException("Event has been dead-lettered.");
        }
    }

    private void clearLease() {
        this.leaseOwner = null;
        this.leaseExpiresAt = null;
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

    public String getAggregateType() {
        return aggregateType;
    }

    public UUID getAggregateId() {
        return aggregateId;
    }

    public int getAggregateRevision() {
        return aggregateRevision;
    }

    public String getEventType() {
        return eventType;
    }

    public String getEmbeddingModelId() {
        return embeddingModelId;
    }

    public Map<String, Object> getPayload() {
        return payload;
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

    public Instant getProcessedAt() {
        return processedAt;
    }

    public Instant getDeadLetteredAt() {
        return deadLetteredAt;
    }

    public String getLastErrorCategory() {
        return lastErrorCategory;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
