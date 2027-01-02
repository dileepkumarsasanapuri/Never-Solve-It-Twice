package com.neversolvetwice.repository.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neversolvetwice.repository.github.GitHubInstallationTokenClient.IssuedInstallationToken;
import com.neversolvetwice.repository.github.GitHubInstallationTokenService.CachedToken;

class GitHubInstallationTokenServiceTest {

    private static String testPrivateKeyPem;

    @BeforeAll
    static void generateKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        testPrivateKeyPem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";
    }

    @Test
    void concurrentRequestsForSameInstallationShareSingleTokenRefresh() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-02T10:00:00Z"));
        AtomicInteger mintCount = new AtomicInteger();
        CountDownLatch enteredExchange = new CountDownLatch(1);
        CountDownLatch releaseExchange = new CountDownLatch(1);

        GitHubInstallationTokenClient client = (installationId, jwt) -> {
            mintCount.incrementAndGet();
            enteredExchange.countDown();
            awaitQuietly(releaseExchange);
            return new IssuedInstallationToken("ghs_shared_token", clock.instant().plus(Duration.ofHours(1)));
        };

        GitHubInstallationTokenService service = createService(client, clock);
        int callerCount = 8;
        ExecutorService pool = Executors.newFixedThreadPool(callerCount);

        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < callerCount; i++) {
                futures.add(pool.submit(() -> service.getAccessToken(100L)));
            }

            assertThat(enteredExchange.await(5, TimeUnit.SECONDS)).isTrue();
            releaseExchange.countDown();

            for (Future<String> future : futures) {
                assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo("ghs_shared_token");
            }
            assertThat(mintCount.get()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void differentInstallationsExchangeTokensWithoutHoldingMapLock() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-02T10:00:00Z"));
        CountDownLatch bothEntered = new CountDownLatch(2);

        GitHubInstallationTokenClient client = (installationId, jwt) -> {
            bothEntered.countDown();
            // Will time out unless both exchanges execute concurrently outside compute().
            boolean arrived = awaitQuietly(bothEntered);
            if (!arrived) {
                throw new IllegalStateException("Exchanges did not overlap.");
            }
            return new IssuedInstallationToken(
                    "ghs_inst_" + installationId,
                    clock.instant().plus(Duration.ofHours(1)));
        };

        GitHubInstallationTokenService service = createService(client, clock);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try {
            Future<String> f1 = pool.submit(() -> service.getAccessToken(101L));
            Future<String> f2 = pool.submit(() -> service.getAccessToken(202L));

            assertThat(f1.get(5, TimeUnit.SECONDS)).isEqualTo("ghs_inst_101");
            assertThat(f2.get(5, TimeUnit.SECONDS)).isEqualTo("ghs_inst_202");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void refreshesProactivelyWhenWithinSafetyMargin() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-02T10:00:00Z"));
        AtomicInteger counter = new AtomicInteger();

        GitHubInstallationTokenClient client = (installationId, jwt) -> {
            int n = counter.incrementAndGet();
            return new IssuedInstallationToken(
                    "ghs_tok_" + n,
                    clock.instant().plus(Duration.ofHours(1)));
        };

        GitHubInstallationTokenService service = createService(client, clock);

        assertThat(service.getAccessToken(7L)).isEqualTo("ghs_tok_1");
        assertThat(counter.get()).isEqualTo(1);

        // 54 minutes elapsed (6 minutes remaining > 5-minute safety margin) -> cache hit.
        clock.advance(Duration.ofMinutes(54));
        assertThat(service.getAccessToken(7L)).isEqualTo("ghs_tok_1");
        assertThat(counter.get()).isEqualTo(1);

        // 1 more minute elapsed (5 minutes remaining == safety margin) -> refresh.
        clock.advance(Duration.ofMinutes(1));
        assertThat(service.getAccessToken(7L)).isEqualTo("ghs_tok_2");
        assertThat(counter.get()).isEqualTo(2);
    }

    @Test
    void failedRefreshEvictsFailedFutureAndNextCallRecovers() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-02T10:00:00Z"));
        AtomicInteger attempts = new AtomicInteger();
        String secretErrorPayload = "RAW_PROVIDER_BODY_WITH_TOKEN_LEAK";

        GitHubInstallationTokenClient client = (installationId, jwt) -> {
            if (attempts.incrementAndGet() == 1) {
                throw new RuntimeException(secretErrorPayload);
            }
            return new IssuedInstallationToken(
                    "ghs_recovered",
                    clock.instant().plus(Duration.ofHours(1)));
        };

        GitHubInstallationTokenService service = createService(client, clock);

        assertThatThrownBy(() -> service.getAccessToken(9L))
                .isInstanceOf(GitHubAuthenticationException.class)
                .hasMessageNotContaining(secretErrorPayload);

        assertThat(service.getAccessToken(9L)).isEqualTo("ghs_recovered");
        assertThat(attempts.get()).isEqualTo(2);
    }

    @Test
    void invalidateIfMatchesNeverEvictsReplacementToken() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-02T10:00:00Z"));
        AtomicInteger counter = new AtomicInteger();

        GitHubInstallationTokenClient client = (installationId, jwt) -> new IssuedInstallationToken(
                "ghs_v" + counter.incrementAndGet(),
                clock.instant().plus(Duration.ofHours(1)));

        GitHubInstallationTokenService service = createService(client, clock);

        String v1 = service.getAccessToken(55L);
        assertThat(service.invalidateIfMatches(55L, v1)).isTrue();

        String v2 = service.getAccessToken(55L);
        assertThat(v2).isEqualTo("ghs_v2");

        // Delayed invalidation for v1 must NOT evict v2.
        assertThat(service.invalidateIfMatches(55L, v1)).isFalse();
        assertThat(service.getAccessToken(55L)).isEqualTo("ghs_v2");
        assertThat(counter.get()).isEqualTo(2);
    }

    @Test
    void failedRefreshDoesNotEvictNewerReplacementToken() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-02T10:00:00Z"));
        CountDownLatch firstAttemptInFlight = new CountDownLatch(1);
        CountDownLatch allowFirstToFail = new CountDownLatch(1);
        AtomicInteger callNumber = new AtomicInteger();
        AtomicReference<GitHubInstallationTokenService> serviceRef = new AtomicReference<>();

        GitHubInstallationTokenClient client = (installationId, jwt) -> {
            int attempt = callNumber.incrementAndGet();
            if (attempt == 1) {
                firstAttemptInFlight.countDown();
                awaitQuietly(allowFirstToFail);
                throw new GitHubAuthenticationException("UPSTREAM_FAIL", 500, "Upstream failure.");
            }
            return new IssuedInstallationToken(
                    "ghs_newer_token",
                    clock.instant().plus(Duration.ofHours(1)));
        };

        GitHubInstallationTokenService service = createService(client, clock);
        serviceRef.set(service);
        ExecutorService pool = Executors.newSingleThreadExecutor();

        try {
            Future<String> failingCall = pool.submit(() -> service.getAccessToken(88L));
            assertThat(firstAttemptInFlight.await(5, TimeUnit.SECONDS)).isTrue();

            // Evict in-flight entry and install a healthy replacement while attempt 1 is still running.
            service.evict(88L);
            assertThat(service.getAccessToken(88L)).isEqualTo("ghs_newer_token");

            // Now let attempt 1 fail; identity-checked removal MUST leave ghs_newer_token intact.
            allowFirstToFail.countDown();
            assertThatThrownBy(() -> failingCall.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(GitHubAuthenticationException.class);

            assertThat(service.getAccessToken(88L)).isEqualTo("ghs_newer_token");
            assertThat(callNumber.get()).isEqualTo(2);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void jvmErrorReleasesWaitingCallersAndRemovesFailedFuture() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-02T10:00:00Z"));
        CountDownLatch enteredMint = new CountDownLatch(1);
        CountDownLatch releaseError = new CountDownLatch(1);
        AtomicInteger callCount = new AtomicInteger();

        GitHubInstallationTokenClient client = (installationId, jwt) -> {
            if (callCount.incrementAndGet() == 1) {
                enteredMint.countDown();
                awaitQuietly(releaseError);
                throw new AssertionError("Simulated JVM error");
            }
            return new IssuedInstallationToken(
                    "ghs_after_error",
                    clock.instant().plus(Duration.ofHours(1)));
        };

        GitHubInstallationTokenService service = createService(client, clock);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try {
            Future<String> mintCaller = pool.submit(() -> service.getAccessToken(33L));
            assertThat(enteredMint.await(5, TimeUnit.SECONDS)).isTrue();

            AtomicReference<Throwable> waiterError = new AtomicReference<>();
            Thread waitingThread = new Thread(() -> {
                try {
                    service.getAccessToken(33L);
                } catch (Throwable throwable) {
                    waiterError.set(throwable);
                }
            });
            waitingThread.start();

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (waitingThread.getState() != Thread.State.WAITING
                    && waitingThread.getState() != Thread.State.TIMED_WAITING
                    && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
            assertThat(waitingThread.getState())
                    .isIn(Thread.State.WAITING, Thread.State.TIMED_WAITING);

            releaseError.countDown();

            assertThatThrownBy(() -> mintCaller.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(AssertionError.class);
            waitingThread.join(5000);
            assertThat(waitingThread.isAlive()).isFalse();
            assertThat(waiterError.get()).isInstanceOf(AssertionError.class);

            // Cache entry was removed, so a subsequent call recovers cleanly.
            assertThat(service.getAccessToken(33L)).isEqualTo("ghs_after_error");
            assertThat(callCount.get()).isEqualTo(2);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void nullIssuedTokenIsRejectedWithSanitizedAuthenticationException() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-02T10:00:00Z"));
        GitHubInstallationTokenClient client = (installationId, jwt) -> null;

        GitHubInstallationTokenService service = createService(client, clock);

        assertThatThrownBy(() -> service.getAccessToken(44L))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> assertThat(((GitHubAuthenticationException) ex).getErrorCategory())
                        .isEqualTo("GITHUB_TOKEN_INVALID_RESPONSE"));
    }

    @Test
    void tokenRecordsRedactSecretsInToString() {
        Instant expiry = Instant.parse("2027-01-02T11:00:00Z");
        IssuedInstallationToken issued = new IssuedInstallationToken("ghs_secret_issued", expiry);
        CachedToken cached = new CachedToken("ghs_secret_cached", expiry);

        assertThat(issued.toString()).contains("[REDACTED]").doesNotContain("ghs_secret_issued");
        assertThat(cached.toString()).contains("[REDACTED]").doesNotContain("ghs_secret_cached");
    }

    private GitHubInstallationTokenService createService(
            GitHubInstallationTokenClient client,
            Clock clock) {

        GitHubAppProperties properties = new GitHubAppProperties();
        properties.setEnabled(true);
        properties.setAppId(777L);
        properties.setPrivateKey(testPrivateKeyPem);
        properties.setTokenRefreshSafetyMargin(Duration.ofMinutes(5));

        GitHubAppJwtProvider jwtProvider = new GitHubAppJwtProvider(properties, clock);
        return new GitHubInstallationTokenService(jwtProvider, client, properties, clock);
    }

    private static boolean awaitQuietly(CountDownLatch latch) {
        try {
            return latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        private void advance(Duration duration) {
            current.updateAndGet(now -> now.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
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
