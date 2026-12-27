package com.neversolvetwice.knowledge.service;

import java.util.UUID;

public record KnowledgeIndexingTask(
        UUID eventId,
        String leaseOwner,
        UUID learningId,
        UUID organizationId,
        UUID projectId,
        int revision,
        String embeddingModelId,
        String document,
        String contentHash) {

    public KnowledgeIndexingTask {
        if (eventId == null
                || learningId == null
                || organizationId == null
                || projectId == null) {
            throw new IllegalArgumentException(
                    "Task identifiers are required.");
        }

        if (leaseOwner == null || leaseOwner.isBlank()) {
            throw new IllegalArgumentException(
                    "Lease owner is required.");
        }

        if (revision < 1) {
            throw new IllegalArgumentException(
                    "Revision must be positive.");
        }

        if (embeddingModelId == null || embeddingModelId.isBlank()) {
            throw new IllegalArgumentException(
                    "Embedding model ID is required.");
        }

        if (document == null || document.isBlank()) {
            throw new IllegalArgumentException(
                    "Embedding document is required.");
        }

        if (contentHash == null || !contentHash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException(
                    "Content hash must be a lowercase SHA-256 hash.");
        }
    }
}