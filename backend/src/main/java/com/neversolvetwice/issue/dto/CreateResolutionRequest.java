package com.neversolvetwice.issue.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateResolutionRequest(

        @NotBlank String changeSummary,

        @NotBlank String resolutionSteps) {
}