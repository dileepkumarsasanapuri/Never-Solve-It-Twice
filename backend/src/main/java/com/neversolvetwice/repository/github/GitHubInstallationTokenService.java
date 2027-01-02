package com.neversolvetwice.repository.github;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.neversolvetwice.repository.github.GitHubInstallationTokenClient.IssuedInstallationToken;

/**
 * In-memory, single-flight cache for short-lived GitHub App installation access
 * tokens. Never persists tokens to the database and never logs tokens, JWTs, or
 * private keys.
 */
@Service
@ConditionalOnProperty(prefix = "github.app", name = "enabled", havingValue = "true")
public class GitHubInstallationTokenService {

    private static final Logger log = LoggerFactory.getLogger(GitHubInstallationTokenService.class);

    private final GitHubAppJwtProvider jwtProvider;
    private final GitHubInstallationTokenClient tokenClient;
    private final Duration refreshSafetyMargin;
    private final Clock clock;

    private final ConcurrentHashMap<Long, CompletableFuture<CachedToken>> cache =
            new ConcurrentHashMap<>();

    public GitHubInstallationTokenService(
            GitHubAppJwtProvider jwtProvider,
            GitHubInstallationTokenClient tokenClient,
            GitHubAppProperties properties,
            Clock clock) {

        this.jwtProvider = Objects.requireNonNull(jwtProvider, "GitHubAppJwtProvider is required.");
        this.tokenClient = Objects.requireNonNull(tokenClient, "GitHubInstallationTokenClient is required.");
        Objects.requireNonNull(properties, "GitHubAppProperties is required.");
        this.refreshSafetyMargin = Objects.requireNonNull(
                properties.getTokenRefreshSafetyMargin(),
                "Token refresh safety margin is required.");
        if (this.refreshSafetyMargin.isNegative() || this.refreshSafetyMargin.isZero()) {
            throw new IllegalArgumentException("Token refresh safety margin must be positive.");
        }
        this.clock = Objects.requireNonNull(clock, "Clock is required.");
    }

    /**
     * Returns a valid cached installation access token, or refreshes it using a
     * per-installation single-flight {@link CompletableFuture}. The HTTP token
     * exchange always executes outside {@code ConcurrentHashMap.compute()} so a
     * slow GitHub response never holds a map computation lock.
     */
    public String getAccessToken(long installationId) {
        if (installationId <= 0L) {
            throw new IllegalArgumentException("GitHub installation ID must be positive.");
        }

        Instant now = clock.instant();
        AtomicReference<CompletableFuture<CachedToken>> createdByCaller = new AtomicReference<>();

        CompletableFuture<CachedToken> future = cache.compute(installationId, (id, existing) -> {
            if (existing != null) {
                if (!existing.isDone()) {
                    return existing;
                }
                if (!existing.isCompletedExceptionally() && !existing.isCancelled()) {
                    CachedToken cached = existing.getNow(null);
                    if (cached != null && !cached.isExpiringSoon(now, refreshSafetyMargin)) {
                        return existing;
                    }
                }
            }

            CompletableFuture<CachedToken> replacement = new CompletableFuture<>();
            createdByCaller.set(replacement);
            return replacement;
        });

        CompletableFuture<CachedToken> ownFuture = createdByCaller.get();
        if (ownFuture != null) {
            mintAndComplete(installationId, ownFuture);
        }

        return awaitToken(future).token();
    }

    /**
     * Unconditionally removes any cached entry for the given installation ID.
     */
    public void evict(long installationId) {
        if (installationId <= 0L) {
            throw new IllegalArgumentException("GitHub installation ID must be positive.");
        }
        cache.remove(installationId);
    }

    /**
     * Removes the cached entry only if it holds the exact stale token value,
     * preventing a delayed 401 handler from evicting a newer replacement token.
     */
    public boolean invalidateIfMatches(long installationId, String staleToken) {
        if (installationId <= 0L) {
            throw new IllegalArgumentException("GitHub installation ID must be positive.");
        }
        if (staleToken == null || staleToken.isBlank()) {
            return false;
        }

        CompletableFuture<CachedToken> existing = cache.get(installationId);
        if (existing == null || !existing.isDone()
                || existing.isCompletedExceptionally() || existing.isCancelled()) {
            return false;
        }

        CachedToken cached = existing.getNow(null);
        if (cached != null && staleToken.equals(cached.token())) {
            return cache.remove(installationId, existing);
        }
        return false;
    }

    private void mintAndComplete(long installationId, CompletableFuture<CachedToken> targetFuture) {
        try {
            String appJwt = jwtProvider.createAppJwt();
            IssuedInstallationToken issued = tokenClient.createInstallationToken(installationId, appJwt);
            if (issued == null
                    || issued.token() == null
                    || issued.token().isBlank()
                    || issued.expiresAt() == null) {
                throw new GitHubAuthenticationException(
                        "GITHUB_TOKEN_INVALID_RESPONSE",
                        "GitHub installation token client returned an incomplete token.");
            }
            Instant now = clock.instant();
            if (!issued.expiresAt().isAfter(now)) {
                throw new GitHubAuthenticationException(
                        "GITHUB_TOKEN_ALREADY_EXPIRED",
                        "GitHub returned an installation token that is already expired.");
            }

            CachedToken cached = new CachedToken(issued.token(), issued.expiresAt());
            targetFuture.complete(cached);
            log.debug(
                    "Refreshed GitHub installation access token. installationId={}, expiresAt={}",
                    installationId,
                    cached.expiresAt());
        } catch (RuntimeException exception) {
            GitHubAuthenticationException sanitized = sanitize(exception);
            // Identity-checked removal ensures a failed refresh never removes a newer future.
            cache.remove(installationId, targetFuture);
            targetFuture.completeExceptionally(sanitized);
            log.warn(
                    "Failed to refresh GitHub installation access token. installationId={}, errorCategory={}, httpStatus={}",
                    installationId,
                    sanitized.getErrorCategory(),
                    sanitized.getHttpStatus());
        } catch (Error error) {
            cache.remove(installationId, targetFuture);
            targetFuture.completeExceptionally(error);
            throw error;
        }
    }

    private CachedToken awaitToken(CompletableFuture<CachedToken> future) {
        try {
            CachedToken cached = future.join();
            if (cached == null) {
                throw new GitHubAuthenticationException(
                        "GITHUB_TOKEN_UNAVAILABLE",
                        "GitHub installation token was unexpectedly empty.");
            }
            return cached;
        } catch (CompletionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof Error error) {
                throw error;
            }
            if (cause instanceof GitHubAuthenticationException authException) {
                throw authException;
            }
            throw new GitHubAuthenticationException(
                    "GITHUB_TOKEN_REFRESH_FAILED",
                    "Failed to obtain GitHub installation access token.");
        }
    }

    private GitHubAuthenticationException sanitize(RuntimeException exception) {
        if (exception instanceof GitHubAuthenticationException authException) {
            return authException;
        }
        return new GitHubAuthenticationException(
                "GITHUB_TOKEN_REFRESH_FAILED",
                "Failed to obtain GitHub installation access token.");
    }

    public record CachedToken(String token, Instant expiresAt) {

        public CachedToken {
            if (token == null || token.isBlank()) {
                throw new IllegalArgumentException("Cached token must not be blank.");
            }
            Objects.requireNonNull(expiresAt, "Cached token expiry is required.");
        }

        public boolean isExpiringSoon(Instant now, Duration safetyMargin) {
            Objects.requireNonNull(now, "Current time is required.");
            Objects.requireNonNull(safetyMargin, "Safety margin is required.");
            return !now.plus(safetyMargin).isBefore(expiresAt);
        }

        @Override
        public String toString() {
            return "CachedToken{token=[REDACTED], expiresAt=" + expiresAt + '}';
        }
    }
}
