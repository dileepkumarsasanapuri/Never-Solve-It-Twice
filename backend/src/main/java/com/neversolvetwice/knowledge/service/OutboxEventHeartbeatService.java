package com.neversolvetwice.knowledge.service;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import com.neversolvetwice.knowledge.config.KnowledgeWorkerProperties;
import com.neversolvetwice.knowledge.entity.ClaimedOutboxEvent;

@ConditionalOnExpression("${knowledge.worker.enabled:false} && ${ai.embedding.enabled:false}")
@Service
public class OutboxEventHeartbeatService {

    private static final Logger log = LoggerFactory.getLogger(OutboxEventHeartbeatService.class);

    private final ScheduledExecutorService scheduler;
    private final OutboxEventLeaseService leaseService;
    private final KnowledgeWorkerProperties properties;

    public OutboxEventHeartbeatService(
            ScheduledExecutorService knowledgeHeartbeatExecutor,
            OutboxEventLeaseService leaseService,
            KnowledgeWorkerProperties properties) {

        this.scheduler = knowledgeHeartbeatExecutor;
        this.leaseService = leaseService;
        this.properties = properties;
    }

    public ScheduledFuture<?> start(
            ClaimedOutboxEvent claimedEvent) {

        long intervalMillis = properties.getHeartbeatInterval().toMillis();

        return scheduler.scheduleWithFixedDelay(
                () -> renewLease(claimedEvent),
                intervalMillis,
                intervalMillis,
                TimeUnit.MILLISECONDS);
    }

    private void renewLease(ClaimedOutboxEvent claimedEvent) {

        try {
            leaseService.renewLease(
                    claimedEvent.eventId(),
                    claimedEvent.leaseOwner());

            log.debug(
                    "Successfully renewed outbox event lease. eventId={}",
                    claimedEvent.eventId());

        } catch (RuntimeException exception) {

            log.warn(
                    "Failed to renew outbox event lease. eventId={}. "
                            + "The final ownership check will prevent stale completion.",
                    claimedEvent.eventId(),
                    exception);
        }
    }
}