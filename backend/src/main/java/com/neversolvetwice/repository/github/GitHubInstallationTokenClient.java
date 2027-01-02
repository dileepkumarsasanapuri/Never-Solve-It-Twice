package com.neversolvetwice.repository.github;

import java.time.Instant;
import java.util.Objects;

public interface GitHubInstallationTokenClient {

    IssuedInstallationToken createInstallationToken(long installationId, String appJwt);

    record IssuedInstallationToken(String token, Instant expiresAt) {

        public IssuedInstallationToken {
            if (token == null || token.isBlank()) {
                throw new IllegalArgumentException("Installation token must not be blank.");
            }
            Objects.requireNonNull(expiresAt, "Installation token expiry is required.");
        }

        @Override
        public String toString() {
            return "IssuedInstallationToken{token=[REDACTED], expiresAt=" + expiresAt + '}';
        }
    }
}
