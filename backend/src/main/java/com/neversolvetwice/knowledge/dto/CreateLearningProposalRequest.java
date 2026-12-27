package com.neversolvetwice.knowledge.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateLearningProposalRequest(

        @NotNull UUID sourceResolutionId,

        @NotBlank String problem,

        @NotBlank String symptoms,

        @NotBlank @Size(max = 150) String component,

        @NotBlank String rootCause,

        @NotBlank String resolutionSteps,

        String preconditions,

        List<@NotBlank @Size(max = 150) String> affectedVersions,

        @NotBlank String verification,

        String limitations,

        String rollback,

        List<@NotBlank @Size(max = 50) String> tags

) {
}