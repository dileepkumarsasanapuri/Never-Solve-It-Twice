package com.neversolvetwice.identity.dto;

import java.util.UUID;

public record AuthenticatedUserResponse(
                UUID userId,
                boolean authenticated) {
}