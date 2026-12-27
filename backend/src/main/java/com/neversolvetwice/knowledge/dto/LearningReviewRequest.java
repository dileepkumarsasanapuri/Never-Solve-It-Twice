package com.neversolvetwice.knowledge.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LearningReviewRequest(
        @NotBlank(message = "Review comments are required.") @Size(max = 5000, message = "Review comments cannot exceed 5000 characters.") String comments) {
}