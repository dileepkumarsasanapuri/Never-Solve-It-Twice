package com.neversolvetwice.knowledge.config;

import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableScheduling
@ConditionalOnExpression("${knowledge.worker.enabled:false} && ${ai.embedding.enabled:false}")
public class KnowledgeWorkerConfig {

        @Bean(name = "knowledgeHeartbeatExecutor", destroyMethod = "shutdown")
        public ScheduledThreadPoolExecutor knowledgeHeartbeatExecutor(
                        KnowledgeWorkerProperties properties) {

                AtomicInteger threadNumber = new AtomicInteger(1);

                ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(
                                properties.getConcurrency(),
                                runnable -> {
                                        Thread thread = new Thread(
                                                        runnable,
                                                        "knowledge-heartbeat-"
                                                                        + threadNumber.getAndIncrement());

                                        thread.setDaemon(false);
                                        return thread;
                                });

                executor.setRemoveOnCancelPolicy(true);
                executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
                executor.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);

                return executor;
        }

        @Bean(name = "knowledgeTaskExecutor")
        @DependsOn("knowledgeHeartbeatExecutor")
        public ThreadPoolTaskExecutor knowledgeTaskExecutor(
                        KnowledgeWorkerProperties properties) {

                ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

                executor.setCorePoolSize(properties.getConcurrency());
                executor.setMaxPoolSize(properties.getConcurrency());
                executor.setQueueCapacity(0);
                executor.setThreadNamePrefix("knowledge-index-");
                executor.setWaitForTasksToCompleteOnShutdown(true);
                executor.setAwaitTerminationSeconds(30);
                executor.initialize();

                return executor;
        }
}