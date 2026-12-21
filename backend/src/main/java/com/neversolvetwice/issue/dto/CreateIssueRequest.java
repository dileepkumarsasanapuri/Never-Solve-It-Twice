
package com.neversolvetwice.issue.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateIssueRequest(

        @NotBlank @Size(max = 200) String title,

        @NotBlank String description,

        @Size(max = 150) String component,

        String errorSignature,

        String environment,

        @Size(max = 150) String affectedVersion

) {
}
