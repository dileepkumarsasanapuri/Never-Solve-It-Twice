package com.neversolvetwice.knowledge.entity;

import java.util.UUID;

public record ClaimedOutboxEvent(
        UUID eventId,
        String leaseOwner) {

    public ClaimedOutboxEvent {
        if (eventId == null) {
            throw new IllegalArgumentException(
                    "Outbox event ID is required.");
        }

        if (leaseOwner == null || leaseOwner.isBlank()) {
            throw new IllegalArgumentException(
                    "Lease owner is required.");
        }
    }
}