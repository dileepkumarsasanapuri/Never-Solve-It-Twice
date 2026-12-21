
package com.neversolvetwice.issue.service;

import com.neversolvetwice.issue.worker.config.AiWorkerProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Service
@ConditionalOnProperty(prefix = "ai.chat", name = "enabled", havingValue = "true")
public class IssueAnalysisHeartbeatService {

    private static final Logger log = LoggerFactory.getLogger(IssueAnalysisHeartbeatService.class);

    private final ScheduledExecutorService scheduler;
    private final IssueAnalysisLifecycleService lifecycleService;
    private final AiWorkerProperties properties;

    public IssueAnalysisHeartbeatService(
            ScheduledExecutorService issueAnalysisHeartbeatExecutor,
            IssueAnalysisLifecycleService lifecycleService,
            AiWorkerProperties properties) {

        this.scheduler = issueAnalysisHeartbeatExecutor;
        this.lifecycleService = lifecycleService;
        this.properties = properties;
    }

    public ScheduledFuture<?> start(ClaimedIssueAnalysis claimedAnalysis) {

        long intervalMillis = properties.getHeartbeatInterval().toMillis();

        return scheduler.scheduleWithFixedDelay(
                () -> renewLease(claimedAnalysis),
                intervalMillis,
                intervalMillis,
                TimeUnit.MILLISECONDS);
    }

    private void renewLease(ClaimedIssueAnalysis claimedAnalysis) {

        try {

            lifecycleService.renewLease(
                    claimedAnalysis.analysisId(),
                    claimedAnalysis.claimToken());

            log.debug(
                    "Successfully renewed analysis lease. analysisId={}",
                    claimedAnalysis.analysisId());

        } catch (RuntimeException exception) {

            log.warn(
                    "Failed to renew lease for analysis {}. "
                            + "The final claim-token check will prevent stale completion.",
                    claimedAnalysis.analysisId(),
                    exception);
        }
    }
}
