package com.neversolvetwice.issue.worker.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "ai.worker", name = "enabled", havingValue = "true")
@ConditionalOnProperty(prefix = "ai.chat", name = "enabled", havingValue = "true")
public class IssueAnalysisWorkerConfig {

    @Bean(name = "issueAnalysisTaskExecutor")
    @DependsOn("issueAnalysisHeartbeatExecutor")
    public ThreadPoolTaskExecutor issueAnalysisTaskExecutor(
            AiWorkerProperties properties) {

        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        executor.setCorePoolSize(properties.getConcurrency());
        executor.setMaxPoolSize(properties.getConcurrency());

        // No waiting queue: only run work when a worker thread is available.
        executor.setQueueCapacity(0);

        executor.setThreadNamePrefix("issue-analysis-");

        // Allow active analyses to finish during graceful shutdown.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);

        executor.initialize();

        return executor;
    }
}