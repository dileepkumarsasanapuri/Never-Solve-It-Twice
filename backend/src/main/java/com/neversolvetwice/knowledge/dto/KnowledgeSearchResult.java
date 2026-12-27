package com.neversolvetwice.knowledge.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record KnowledgeSearchResult(
                UUID id,
                int revision,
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
                Instant indexedAt) {
}