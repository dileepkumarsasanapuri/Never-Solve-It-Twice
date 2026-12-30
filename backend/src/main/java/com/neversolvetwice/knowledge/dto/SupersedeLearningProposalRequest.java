package com.neversolvetwice.knowledge.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SupersedeLearningProposalRequest(
        @NotNull(message = "Replacement learning ID is required.") UUID replacementLearningId,
        @NotBlank(message = "Supersession comments are required.") @Size(max = 5000, message = "Supersession comments cannot exceed 5000 characters.") String comments) {
}
