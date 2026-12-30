package com.neversolvetwice.identity.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Distributed PostgreSQL-backed per-(email, clientIp) failed-login throttling.
 *
 * Stores only SHA-256 hex digests of normalized email + IP (never raw PII).
 * Uses a fixed window starting at the first failed attempt and executes
 * failure recording in REQUIRES_NEW so counters commit even when the outer
 * login transaction throws 401 UNAUTHORIZED.
 */
@Service
public class LoginAttemptService {

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate requiresNewTx;
    private final Clock clock;
    private final int maxFailedAttempts;
    private final Duration window;
    private final int cleanupBatchSize;

    public LoginAttemptService(
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${security.login.max-failed-attempts:5}") int maxFailedAttempts,
            @Value("${security.login.window:PT15M}") Duration window,
            @Value("${security.login.cleanup.batch-size:1000}") int cleanupBatchSize) {

        if (maxFailedAttempts < 1 || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException(
                    "Login throttling configuration must be positive.");
        }

        if (cleanupBatchSize < 1) {
            throw new IllegalArgumentException(
                    "Login attempt cleanup batch size must be positive.");
        }

        this.jdbcTemplate = jdbcTemplate;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
        this.maxFailedAttempts = maxFailedAttempts;
        this.window = window;
        this.cleanupBatchSize = cleanupBatchSize;
    }

    public void checkAllowed(String email, String clientIp) {
        String key = createKey(email, clientIp);
        Instant now = clock.instant();

        Integer failedCount = jdbcTemplate.query(
                """
                        SELECT failed_count
                        FROM login_attempts
                        WHERE attempt_key = ?
                          AND expires_at > ?
                        """,
                ps -> {
                    ps.setString(1, key);
                    ps.setTimestamp(2, Timestamp.from(now));
                },
                rs -> rs.next() ? rs.getInt("failed_count") : null);

        if (failedCount != null && failedCount >= maxFailedAttempts) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed login attempts. Please try again later.");
        }
    }

    public void recordFailure(String email, String clientIp) {
        String key = createKey(email, clientIp);
        Instant now = clock.instant();
        Instant expiresAt = now.plus(window);

        requiresNewTx.executeWithoutResult(status -> jdbcTemplate.update(
                """
                        INSERT INTO login_attempts (
                            attempt_key,
                            failed_count,
                            window_started_at,
                            expires_at,
                            updated_at
                        )
                        VALUES (?, 1, ?, ?, ?)
                        ON CONFLICT (attempt_key) DO UPDATE SET
                            failed_count = CASE
                                WHEN login_attempts.expires_at <= EXCLUDED.updated_at THEN 1
                                ELSE login_attempts.failed_count + 1
                            END,
                            window_started_at = CASE
                                WHEN login_attempts.expires_at <= EXCLUDED.updated_at THEN EXCLUDED.window_started_at
                                ELSE login_attempts.window_started_at
                            END,
                            expires_at = CASE
                                WHEN login_attempts.expires_at <= EXCLUDED.updated_at THEN EXCLUDED.expires_at
                                ELSE login_attempts.expires_at
                            END,
                            updated_at = EXCLUDED.updated_at
                        """,
                key,
                Timestamp.from(now),
                Timestamp.from(expiresAt),
                Timestamp.from(now)));
    }

    public void recordSuccess(String email, String clientIp) {
        String key = createKey(email, clientIp);
        Instant now = clock.instant();

        jdbcTemplate.update(
                """
                        DELETE FROM login_attempts
                        WHERE attempt_key = ?
                          AND (expires_at <= ? OR failed_count < ?)
                        """,
                key,
                Timestamp.from(now),
                maxFailedAttempts);
    }

    /**
     * Deletes at most {@code cleanupBatchSize} expired rows in a short,
     * independent transaction to keep table growth bounded without long locks.
     */
    public int cleanupExpired() {
        Instant now = clock.instant();

        Integer deleted = requiresNewTx.execute(status -> jdbcTemplate.update(
                """
                        DELETE FROM login_attempts
                        WHERE ctid IN (
                            SELECT ctid
                            FROM login_attempts
                            WHERE expires_at <= ?
                            LIMIT ?
                        )
                        """,
                Timestamp.from(now),
                cleanupBatchSize));

        return deleted == null ? 0 : deleted;
    }

    public int getCleanupBatchSize() {
        return cleanupBatchSize;
    }

    String createKey(String email, String clientIp) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        String normalizedIp = clientIp == null ? "unknown" : clientIp.trim();

        String value = normalizedEmail + "\n" + normalizedIp;

        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 is not available.",
                    exception);
        }
    }
}
