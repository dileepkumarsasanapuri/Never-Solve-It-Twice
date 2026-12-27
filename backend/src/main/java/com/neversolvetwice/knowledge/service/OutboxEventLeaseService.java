package com.neversolvetwice.knowledge.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.neversolvetwice.knowledge.config.KnowledgeWorkerProperties;
import com.neversolvetwice.knowledge.entity.OutboxEvent;
import com.neversolvetwice.knowledge.repository.OutboxEventRepository;

@Service
public class OutboxEventLeaseService {

    private final OutboxEventRepository outboxEventRepository;
    private final KnowledgeWorkerProperties workerProperties;

    public OutboxEventLeaseService(
            OutboxEventRepository outboxEventRepository,
            KnowledgeWorkerProperties workerProperties) {

        this.outboxEventRepository = outboxEventRepository;
        this.workerProperties = workerProperties;
    }

    @Transactional
    public void renewLease(UUID eventId, String leaseOwner) {

        OutboxEvent event = outboxEventRepository
                .findByIdForUpdate(eventId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Outbox event not found: " + eventId));

        Instant now = Instant.now();

        Instant newExpiry = now.plus(
                workerProperties.getLeaseDuration());

        event.renewLease(leaseOwner, now, newExpiry);

        outboxEventRepository.saveAndFlush(event);
    }
}