package com.neversolvetwice.knowledge.dto;

import java.time.Instant;
import java.util.UUID;

import com.neversolvetwice.issue.entity.VerificationOutcome;

public record VerificationProvenanceResponse(
        UUID verifierId,
        String method,
        VerificationOutcome outcome,
        Instant verifiedAt) {
}