package com.neversolvetwice.knowledge.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateLearningProposalRequest(

        @NotBlank String problem,

        @NotBlank String symptoms,

        @NotBlank @Size(max = 150) String component,

        @NotBlank String rootCause,

        @NotBlank String resolutionSteps,

        String preconditions,

        @NotNull List<@NotBlank String> affectedVersions,

        @NotBlank String verification,

        String limitations,

        String rollback,

        @NotNull List<@NotBlank String> tags) {
}