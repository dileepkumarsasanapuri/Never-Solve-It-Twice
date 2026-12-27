package com.neversolvetwice.knowledge.dto;

import java.time.Instant;
import java.util.UUID;

import com.neversolvetwice.knowledge.entity.LearningReviewAction;

public record ReviewProvenanceResponse(
        UUID reviewerId,
        LearningReviewAction action,
        String comments,
        int proposalRevision,
        Instant createdAt) {
}