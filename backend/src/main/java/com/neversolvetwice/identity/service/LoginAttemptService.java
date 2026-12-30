
package com.neversolvetwice.identity.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Map;

/**
 * In-memory per-(email, clientIp) failed-login throttling.
 *
 * Single-instance limitation: counters are local to one JVM and are not shared
 * across replicas or preserved across restarts. Before multi-replica production
 * deployment, replace with a distributed backing store (e.g., Redis or a
 * PostgreSQL sliding-window table).
 */
@Service
public class LoginAttemptService {

    private static final int MAX_TRACKED_KEYS = 50_000;

    private final int maxFailedAttempts;
    private final Duration window;

    private final Map<String, Deque<Instant>> attempts = new HashMap<>();

    public LoginAttemptService(
            @Value("${security.login.max-failed-attempts:5}") int maxFailedAttempts,

            @Value("${security.login.window:PT15M}") Duration window) {

        if (maxFailedAttempts < 1 || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException(
                    "Login throttling configuration must be positive.");
        }

        this.maxFailedAttempts = maxFailedAttempts;
        this.window = window;
    }

    public synchronized void checkAllowed(String email, String clientIp) {

        String key = createKey(email, clientIp);
        Instant now = Instant.now();

        removeExpiredAttempts(key, now);

        Deque<Instant> failures = attempts.get(key);

        if (failures != null && failures.size() >= maxFailedAttempts) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed login attempts. Please try again later.");
        }
    }

    public synchronized void recordFailure(String email, String clientIp) {

        Instant now = Instant.now();
        String key = createKey(email, clientIp);

        removeExpiredAttempts(key, now);

        Deque<Instant> failures = attempts.computeIfAbsent(
                key,
                ignored -> new ArrayDeque<>());

        failures.addLast(now);

        if (attempts.size() > MAX_TRACKED_KEYS) {
            removeExpiredEntries(now);
        }
    }

    public synchronized void recordSuccess(String email, String clientIp) {
        attempts.remove(createKey(email, clientIp));
    }

    private void removeExpiredAttempts(String key, Instant now) {

        Deque<Instant> failures = attempts.get(key);

        if (failures == null) {
            return;
        }

        removeExpiredFromQueue(failures, now);

        if (failures.isEmpty()) {
            attempts.remove(key);
        }
    }

    private void removeExpiredFromQueue(
            Deque<Instant> failures,
            Instant now) {

        Instant cutoff = now.minus(window);

        while (!failures.isEmpty()
                && !failures.peekFirst().isAfter(cutoff)) {
            failures.removeFirst();
        }
    }

    private void removeExpiredEntries(Instant now) {

        Iterator<Map.Entry<String, Deque<Instant>>> iterator = attempts.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<String, Deque<Instant>> entry = iterator.next();

            removeExpiredFromQueue(entry.getValue(), now);

            if (entry.getValue().isEmpty()) {
                iterator.remove();
            }
        }

        // Bound memory usage if many distinct keys remain active.
        if (attempts.size() > MAX_TRACKED_KEYS) {
            String oldestKey = null;
            Instant oldestAttempt = Instant.MAX;

            for (Map.Entry<String, Deque<Instant>> entry : attempts.entrySet()) {
                Instant firstAttempt = entry.getValue().peekFirst();

                if (firstAttempt != null && firstAttempt.isBefore(oldestAttempt)) {
                    oldestAttempt = firstAttempt;
                    oldestKey = entry.getKey();
                }
            }

            if (oldestKey != null) {
                attempts.remove(oldestKey);
            }
        }
    }

    private String createKey(String email, String clientIp) {

        String normalizedEmail = email.trim().toLowerCase();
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
