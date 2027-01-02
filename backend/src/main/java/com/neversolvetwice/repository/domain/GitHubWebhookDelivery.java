package com.neversolvetwice.repository.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "github_webhook_deliveries")
public class GitHubWebhookDelivery {

    @Id
    @Column(name = "delivery_id", nullable = false, updatable = false)
    private UUID deliveryId;

    @Column(name = "event_type", nullable = false, length = 50, updatable = false)
    private String eventType;

    @Column(name = "github_repository_id", updatable = false)
    private Long githubRepositoryId;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    protected GitHubWebhookDelivery() {
        // Required by JPA.
    }

    public GitHubWebhookDelivery(
            UUID deliveryId,
            String eventType,
            Long githubRepositoryId,
            Instant receivedAt,
            Instant expiresAt) {

        this.deliveryId = Objects.requireNonNull(deliveryId, "Delivery ID is required.");
        if (eventType == null || eventType.isBlank() || eventType.trim().length() > 50) {
            throw new IllegalArgumentException("Event type must be between 1 and 50 characters.");
        }
        if (githubRepositoryId != null && githubRepositoryId <= 0) {
            throw new IllegalArgumentException("GitHub repository ID must be positive.");
        }
        this.receivedAt = Objects.requireNonNull(receivedAt, "Received-at timestamp is required.");
        this.expiresAt = Objects.requireNonNull(expiresAt, "Expires-at timestamp is required.");
        if (!this.expiresAt.isAfter(this.receivedAt)) {
            throw new IllegalArgumentException("Expires-at must be after received-at.");
        }
        this.eventType = eventType.trim();
        this.githubRepositoryId = githubRepositoryId;
    }

    public UUID getDeliveryId() {
        return deliveryId;
    }

    public String getEventType() {
        return eventType;
    }

    public Long getGithubRepositoryId() {
        return githubRepositoryId;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
