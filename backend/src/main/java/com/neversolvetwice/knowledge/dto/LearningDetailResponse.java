package com.neversolvetwice.knowledge.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.neversolvetwice.knowledge.entity.LearningIndexingStatus;
import com.neversolvetwice.knowledge.entity.LearningLifecycleStatus;

public record LearningDetailResponse(
        UUID id,
        String problem,
        String symptoms,
        String component,
        String rootCause,
        String resolutionSteps,
        String preconditions,
        List<String> affectedVersions,
        String verification,
        String limitations,
        String rollback,
        List<String> tags,
        LearningLifecycleStatus lifecycleStatus,
        LearningIndexingStatus indexingStatus,
        int revision,
        Instant indexedAt,
        LearningProvenanceResponse provenance) {
}