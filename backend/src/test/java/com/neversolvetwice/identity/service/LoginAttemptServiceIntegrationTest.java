package com.neversolvetwice.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@Testcontainers
class LoginAttemptServiceIntegrationTest {

    private static final Instant START_TIME = Instant.parse("2026-12-31T00:00:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                    .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("never_solve_it_twice_login_test")
            .withUsername("nst_app")
            .withPassword("test-password");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add(
                "security.jwt.secret",
                () -> "MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDE=");
        registry.add("ai.worker.enabled", () -> "false");
        registry.add("knowledge.worker.enabled", () -> "false");
        registry.add("security.login.cleanup.enabled", () -> "false");
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private MutableClock clock;
    private LoginAttemptService instanceA;
    private LoginAttemptService instanceB;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM login_attempts");
        clock = new MutableClock(START_TIME);
        instanceA = new LoginAttemptService(
                jdbcTemplate, transactionManager, clock, 5, Duration.ofMinutes(15), 2);
        instanceB = new LoginAttemptService(
                jdbcTemplate, transactionManager, clock, 5, Duration.ofMinutes(15), 2);
    }

    @Test
    void shouldEnforceLimitAcrossMultipleInstancesAndIsolateKeys() {
        String email = "multi-" + UUID.randomUUID() + "@example.com";
        String ip = "198.51.100.10";

        for (int i = 0; i < 3; i++) {
            assertThatCode(() -> instanceA.checkAllowed(email, ip)).doesNotThrowAnyException();
            instanceA.recordFailure(email, ip);
        }

        for (int i = 0; i < 2; i++) {
            assertThatCode(() -> instanceB.checkAllowed(email, ip)).doesNotThrowAnyException();
            instanceB.recordFailure(email, ip);
        }

        // Both instances see the combined lockout.
        assertThatThrownBy(() -> instanceA.checkAllowed(email, ip))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        assertThatThrownBy(() -> instanceB.checkAllowed(email, ip))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // Other (email, ip) pairs remain unaffected.
        assertThatCode(() -> instanceA.checkAllowed("other-" + email, ip)).doesNotThrowAnyException();
        assertThatCode(() -> instanceA.checkAllowed(email, "198.51.100.11")).doesNotThrowAnyException();

        // Raw email and IP are never stored.
        String storedKey = jdbcTemplate.queryForObject(
                "SELECT attempt_key FROM login_attempts",
                String.class);
        assertThat(storedKey)
                .hasSize(64)
                .matches("[0-9a-f]{64}")
                .doesNotContain(email)
                .doesNotContain(ip);
    }

    @Test
    void shouldCommitFailureEvenWhenOuterTransactionRollsBack() {
        String email = "rollback-" + UUID.randomUUID() + "@example.com";
        String ip = "203.0.113.5";

        TransactionTemplate outerTx = new TransactionTemplate(transactionManager);
        outerTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> outerTx.executeWithoutResult(status -> {
            instanceA.recordFailure(email, ip);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
        }))
                .isInstanceOf(ResponseStatusException.class);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT failed_count FROM login_attempts WHERE attempt_key = ?",
                Integer.class,
                instanceA.createKey(email, ip));
        assertThat(count).isEqualTo(1);
    }

    @Test
    void shouldRecordConcurrentFailuresAtomically() throws Exception {
        String email = "concurrent-" + UUID.randomUUID() + "@example.com";
        String ip = "192.0.2.42";
        int threads = 12;

        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threads; i++) {
                LoginAttemptService service = (i % 2 == 0) ? instanceA : instanceB;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    service.recordFailure(email, ip);
                    return null;
                }));
            }

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<?> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        Integer count = jdbcTemplate.queryForObject(
                "SELECT failed_count FROM login_attempts WHERE attempt_key = ?",
                Integer.class,
                instanceA.createKey(email, ip));
        assertThat(count).isEqualTo(threads);
    }

    @Test
    void shouldResetFixedWindowDeterministicallyAfterExpiry() {
        String email = "expiry-" + UUID.randomUUID() + "@example.com";
        String ip = "198.51.100.77";
        String key = instanceA.createKey(email, ip);

        for (int i = 0; i < 5; i++) {
            instanceA.recordFailure(email, ip);
        }

        // Still blocked 1 second before expiry.
        clock.advance(Duration.ofMinutes(15).minusSeconds(1));
        assertThatThrownBy(() -> instanceA.checkAllowed(email, ip))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // Allowed at exact expiry boundary (expires_at <= now).
        clock.advance(Duration.ofSeconds(1));
        assertThatCode(() -> instanceA.checkAllowed(email, ip)).doesNotThrowAnyException();

        // Next failure resets count to 1 and starts a new 15-minute window.
        Instant newWindowStart = clock.instant();
        instanceA.recordFailure(email, ip);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT failed_count FROM login_attempts WHERE attempt_key = ?",
                Integer.class,
                key);
        Instant windowStartedAt = jdbcTemplate.queryForObject(
                "SELECT window_started_at FROM login_attempts WHERE attempt_key = ?",
                (rs, rowNum) -> rs.getTimestamp("window_started_at").toInstant(),
                key);

        assertThat(count).isEqualTo(1);
        assertThat(windowStartedAt).isEqualTo(newWindowStart);
    }

    @Test
    void shouldClearPreLockoutAttemptsOnSuccessButPreserveActiveLockout() {
        String email = "success-" + UUID.randomUUID() + "@example.com";
        String ip = "192.0.2.8";
        String key = instanceA.createKey(email, ip);

        // 4 failures (< max) cleared by success.
        for (int i = 0; i < 4; i++) {
            instanceA.recordFailure(email, ip);
        }
        instanceB.recordSuccess(email, ip);

        Integer remaining = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM login_attempts WHERE attempt_key = ?",
                Integer.class,
                key);
        assertThat(remaining).isZero();

        // 5 failures (active lockout) NOT cleared by concurrent success.
        for (int i = 0; i < 5; i++) {
            instanceA.recordFailure(email, ip);
        }
        instanceB.recordSuccess(email, ip);

        assertThatThrownBy(() -> instanceA.checkAllowed(email, ip))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // Once expired, recordSuccess removes the stale row.
        clock.advance(Duration.ofMinutes(15));
        instanceB.recordSuccess(email, ip);

        Integer afterExpiry = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM login_attempts WHERE attempt_key = ?",
                Integer.class,
                key);
        assertThat(afterExpiry).isZero();
    }

    @Test
    void shouldCleanupExpiredRowsInBoundedBatchesAndKeepActiveRows() {
        // Insert 5 keys that will expire.
        for (int i = 0; i < 5; i++) {
            instanceA.recordFailure("expired-" + i + "@example.com", "10.0.0." + i);
        }

        // Advance past expiry, then insert 2 active keys.
        clock.advance(Duration.ofMinutes(15));
        instanceA.recordFailure("active-1@example.com", "10.0.1.1");
        instanceA.recordFailure("active-2@example.com", "10.0.1.2");

        // Batch size is 2.
        assertThat(instanceA.cleanupExpired()).isEqualTo(2);
        assertThat(instanceA.cleanupExpired()).isEqualTo(2);
        assertThat(instanceA.cleanupExpired()).isEqualTo(1);
        assertThat(instanceA.cleanupExpired()).isZero();

        Integer activeRemaining = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM login_attempts",
                Integer.class);
        assertThat(activeRemaining).isEqualTo(2);
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;
        private final ZoneId zone = ZoneOffset.UTC;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void advance(Duration duration) {
            current.updateAndGet(instant -> instant.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
