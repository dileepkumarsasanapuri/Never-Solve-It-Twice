package com.neversolvetwice.knowledge.dto;

import java.util.List;
import java.util.Objects;

import com.neversolvetwice.knowledge.model.KnowledgeSearchMode;

public record KnowledgeInvestigationSearchResult(
        List<KnowledgeSearchResult> results,
        KnowledgeSearchMode mode) {

    public KnowledgeInvestigationSearchResult {
        results = List.copyOf(
                Objects.requireNonNull(
                        results,
                        "Knowledge search results cannot be null."));

        Objects.requireNonNull(
                mode,
                "Knowledge search mode cannot be null.");
    }
}