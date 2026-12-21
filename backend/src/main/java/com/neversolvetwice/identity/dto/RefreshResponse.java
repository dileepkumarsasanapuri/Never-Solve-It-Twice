
package com.neversolvetwice.identity.dto;

import java.time.Instant;

public record RefreshResponse(
        String accessToken,
        String tokenType,
        Instant expiresAt,
        String refreshToken,
        Instant refreshExpiresAt) {
}
