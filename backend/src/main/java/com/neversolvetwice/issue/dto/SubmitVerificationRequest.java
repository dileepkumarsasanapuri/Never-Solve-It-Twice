package com.neversolvetwice.issue.dto;

import com.neversolvetwice.issue.entity.VerificationOutcome;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SubmitVerificationRequest(

        @NotBlank @Size(max = 80) String method,

        @NotNull VerificationOutcome outcome,

        @NotBlank String evidenceSummary,

        @Size(max = 1000) String evidenceReference

) {
}