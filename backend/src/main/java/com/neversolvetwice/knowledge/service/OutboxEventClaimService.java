
package com.neversolvetwice.knowledge.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.neversolvetwice.knowledge.entity.ClaimedOutboxEvent;
import com.neversolvetwice.knowledge.entity.OutboxEvent;
import com.neversolvetwice.knowledge.repository.OutboxEventRepository;

@Service
public class OutboxEventClaimService {

    private final OutboxEventRepository outboxEventRepository;

    public OutboxEventClaimService(
            OutboxEventRepository outboxEventRepository) {
        this.outboxEventRepository = outboxEventRepository;
    }

    @Transactional
    public Optional<OutboxEvent> claimNext(Duration leaseDuration) {
        if (leaseDuration == null || leaseDuration.isZero()
                || leaseDuration.isNegative()) {
            throw new IllegalArgumentException(
                    "Lease duration must be positive.");
        }

        Instant now = Instant.now();

        Optional<OutboxEvent> availableEvent = outboxEventRepository.findNextAvailableForUpdate(now);

        if (availableEvent.isEmpty()) {
            return Optional.empty();
        }

        OutboxEvent event = availableEvent.get();

        String leaseOwner = UUID.randomUUID().toString();

        event.claim(
                leaseOwner,
                now,
                now.plus(leaseDuration));

        return Optional.of(event);
    }

    @Transactional
    public Optional<ClaimedOutboxEvent> claimNextForWorker(
            Duration leaseDuration) {

        if (leaseDuration == null || leaseDuration.isZero()
                || leaseDuration.isNegative()) {
            throw new IllegalArgumentException(
                    "Lease duration must be positive.");
        }

        Instant now = Instant.now();

        Optional<OutboxEvent> availableEvent = outboxEventRepository.findNextAvailableForUpdate(now);

        if (availableEvent.isEmpty()) {
            return Optional.empty();
        }

        OutboxEvent event = availableEvent.get();

        String leaseOwner = UUID.randomUUID().toString();

        event.claim(
                leaseOwner,
                now,
                now.plus(leaseDuration));

        return Optional.of(
                new ClaimedOutboxEvent(event.getId(), leaseOwner));
    }
}
