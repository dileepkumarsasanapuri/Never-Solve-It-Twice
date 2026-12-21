
package com.neversolvetwice.organization.dto;

import java.time.Instant;
import java.util.UUID;

public record OrganizationResponse(
        UUID id,
        String name,
        String slug,
        UUID createdBy,
        Instant createdAt) {
}
