package com.neversolvetwice.project.dto;

import com.neversolvetwice.project.entity.ProjectRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AddProjectMemberRequest(

        @NotBlank @Email @Size(max = 320) String email,

        @NotNull ProjectRole role,

        boolean canReview) {

    public AddProjectMemberRequest {
        email = email == null ? null : email.trim();
    }
}