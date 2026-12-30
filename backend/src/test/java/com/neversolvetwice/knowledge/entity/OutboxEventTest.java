
package com.neversolvetwice.knowledge.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OutboxEventTest {

    private OutboxEvent event;
    private Instant now;

    @BeforeEach
    void setUp() {
        now = Instant.parse("2026-12-21T10:00:00Z");

        event = new OutboxEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                1,
                "test:test-embedding-v1");
    }

    @Test
    void shouldClaimUnprocessedEvent() {
        event.claim("worker-1", now, now.plusSeconds(60));

        assertEquals("worker-1", event.getLeaseOwner());
        assertEquals(now.plusSeconds(60), event.getLeaseExpiresAt());
        assertEquals(1, event.getAttempts());
    }

    @Test
    void shouldRejectClaimByAnotherWorkerWhileLeaseIsActive() {
        event.claim("worker-1", now, now.plusSeconds(60));

        assertThrows(
                IllegalStateException.class,
                () -> event.claim("worker-2", now, now.plusSeconds(120)));
    }

    @Test
    void shouldAllowAnotherWorkerToClaimAfterLeaseExpires() {
        event.claim("worker-1", now, now.plusSeconds(10));

        Instant afterExpiry = now.plusSeconds(11);
        event.claim("worker-2", afterExpiry, afterExpiry.plusSeconds(60));

        assertEquals("worker-2", event.getLeaseOwner());
        assertEquals(2, event.getAttempts());
    }

    @Test
    void shouldRejectRenewalByDifferentWorker() {
        event.claim("worker-1", now, now.plusSeconds(60));

        assertThrows(
                IllegalStateException.class,
                () -> event.renewLease(
                        "worker-2",
                        now,
                        now.plusSeconds(120)));
    }

    @Test
    void shouldRejectRenewalAfterLeaseExpires() {
        event.claim("worker-1", now, now.plusSeconds(60));

        assertThrows(
                IllegalStateException.class,
                () -> event.renewLease(
                        "worker-1",
                        now.plusSeconds(60),
                        now.plusSeconds(120)));
    }

    @Test
    void shouldMarkEventProcessedAndReleaseLease() {
        event.claim("worker-1", now, now.plusSeconds(60));

        event.markProcessed("worker-1", now);

        assertEquals(now, event.getProcessedAt());
        assertNull(event.getLeaseOwner());
        assertNull(event.getLeaseExpiresAt());
    }

    @Test
    void shouldRejectCompletionByDifferentWorker() {
        event.claim("worker-1", now, now.plusSeconds(60));

        assertThrows(
                IllegalStateException.class,
                () -> event.markProcessed("worker-2", now));
    }

    @Test
    void shouldScheduleRetryAndReleaseLease() {
        event.claim("worker-1", now, now.plusSeconds(60));

        event.scheduleRetry(
                "worker-1",
                now,
                now.plusSeconds(30),
                "EMBEDDING_PROVIDER_ERROR");

        assertEquals(now.plusSeconds(30), event.getNextAttemptAt());
        assertEquals("EMBEDDING_PROVIDER_ERROR", event.getLastErrorCategory());
        assertNull(event.getLeaseOwner());
        assertNull(event.getLeaseExpiresAt());
    }

    @Test
    void shouldRejectRetryByDifferentWorker() {
        event.claim("worker-1", now, now.plusSeconds(60));

        assertThrows(
                IllegalStateException.class,
                () -> event.scheduleRetry(
                        "worker-2",
                        now,
                        now.plusSeconds(30),
                        "EMBEDDING_PROVIDER_ERROR"));
    }

    @Test
    void shouldNotAllowClaimAfterProcessing() {
        event.claim("worker-1", now, now.plusSeconds(60));
        event.markProcessed("worker-1", now);

        assertThrows(
                IllegalStateException.class,
                () -> event.claim("worker-2", now, now.plusSeconds(60)));
    }

    @Test
    void shouldDeadLetterEventAndReleaseLease() {
        event.claim("worker-1", now, now.plusSeconds(60));

        event.markDeadLettered(
                "worker-1",
                now,
                "EMBEDDING_PROVIDER_ERROR");

        assertEquals(now, event.getDeadLetteredAt());
        assertEquals("EMBEDDING_PROVIDER_ERROR", event.getLastErrorCategory());
        assertNull(event.getProcessedAt());
        assertNull(event.getLeaseOwner());
        assertNull(event.getLeaseExpiresAt());
    }

    @Test
    void shouldRejectDeadLetteringByDifferentWorker() {
        event.claim("worker-1", now, now.plusSeconds(60));

        assertThrows(
                IllegalStateException.class,
                () -> event.markDeadLettered(
                        "worker-2",
                        now,
                        "EMBEDDING_PROVIDER_ERROR"));
    }

    @Test
    void shouldRejectDeadLetteringAfterLeaseExpires() {
        event.claim("worker-1", now, now.plusSeconds(60));

        assertThrows(
                IllegalStateException.class,
                () -> event.markDeadLettered(
                        "worker-1",
                        now.plusSeconds(60),
                        "EMBEDDING_PROVIDER_ERROR"));
    }

    @Test
    void shouldPreventClaimAndRenewalAfterDeadLettering() {
        event.claim("worker-1", now, now.plusSeconds(60));

        event.markDeadLettered(
                "worker-1",
                now,
                "EMBEDDING_PROVIDER_ERROR");

        assertThrows(
                IllegalStateException.class,
                () -> event.claim(
                        "worker-2",
                        now.plusSeconds(1),
                        now.plusSeconds(60)));

        assertThrows(
                IllegalStateException.class,
                () -> event.renewLease(
                        "worker-1",
                        now.plusSeconds(1),
                        now.plusSeconds(120)));
    }

    @Test
    void shouldResetDeadLetteredEventForRetry() {
        event.claim("worker-1", now, now.plusSeconds(60));
        event.markDeadLettered("worker-1", now, "EMBEDDING_PROVIDER_ERROR");

        Instant retryAt = now.plusSeconds(30);
        event.resetForRetry(retryAt);

        assertEquals(null, event.getDeadLetteredAt());
        assertEquals(0, event.getAttempts());
        assertEquals(retryAt, event.getNextAttemptAt());
        assertEquals(null, event.getLastErrorCategory());
        assertEquals(null, event.getLeaseOwner());
        assertEquals(null, event.getLeaseExpiresAt());
    }

    @Test
    void shouldRejectResetForNonDeadLetteredEvent() {
        assertThrows(
                IllegalStateException.class,
                () -> event.resetForRetry(now));
    }
}
