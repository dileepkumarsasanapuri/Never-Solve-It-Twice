package com.neversolvetwice.issue.worker.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration
@ConditionalOnProperty(prefix = "ai.chat", name = "enabled", havingValue = "true")
public class IssueAnalysisHeartbeatConfig {

    @Bean(name = "issueAnalysisHeartbeatExecutor", destroyMethod = "shutdown")
    public ScheduledThreadPoolExecutor issueAnalysisHeartbeatExecutor(
            AiWorkerProperties properties) {

        AtomicInteger threadNumber = new AtomicInteger(1);

        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(
                properties.getConcurrency(),
                runnable -> {
                    Thread thread = new Thread(
                            runnable,
                            "issue-analysis-heartbeat-"
                                    + threadNumber.getAndIncrement());

                    thread.setDaemon(false);

                    return thread;
                });

        // Remove cancelled heartbeat tasks immediately.
        executor.setRemoveOnCancelPolicy(true);

        // Do not execute delayed or periodic tasks after shutdown.
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        executor.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);

        return executor;
    }
}