package com.neversolvetwice.project.dto;

import com.neversolvetwice.project.entity.ProjectRole;
import jakarta.validation.constraints.NotNull;

public record UpdateProjectMemberRequest(
        @NotNull ProjectRole role,

        boolean canReview) {
}