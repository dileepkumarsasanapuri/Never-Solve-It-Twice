package com.neversolvetwice.issue.worker.config;

import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ScheduledThreadPoolExecutor;

import static org.assertj.core.api.Assertions.assertThat;

class IssueAnalysisHeartbeatConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(
                    AutoConfigurations.of(
                            ConfigurationPropertiesAutoConfiguration.class))
            .withUserConfiguration(
                    AiWorkerPropertiesConfig.class,
                    IssueAnalysisHeartbeatConfig.class,
                    IssueAnalysisWorkerConfig.class);

    @Test
    void shouldNotCreateHeartbeatExecutorWhenChatIsDisabled() {

        contextRunner
                .withPropertyValues("ai.chat.enabled=false")
                .run(context -> {

                    assertThat(context)
                            .doesNotHaveBean("issueAnalysisHeartbeatExecutor");

                });
    }

    @Test
    void shouldCreateHeartbeatExecutorWhenChatIsEnabled() {

        contextRunner
                .withPropertyValues(
                        "ai.chat.enabled=true",
                        "ai.worker.concurrency=3")
                .run(context -> {

                    assertThat(context)
                            .hasBean("issueAnalysisHeartbeatExecutor");

                    ScheduledThreadPoolExecutor executor = context.getBean(
                            "issueAnalysisHeartbeatExecutor",
                            ScheduledThreadPoolExecutor.class);

                    assertThat(executor.getCorePoolSize()).isEqualTo(3);
                    assertThat(executor.getRemoveOnCancelPolicy()).isTrue();

                    assertThat(
                            executor.getExecuteExistingDelayedTasksAfterShutdownPolicy())
                            .isFalse();

                    assertThat(
                            executor.getContinueExistingPeriodicTasksAfterShutdownPolicy())
                            .isFalse();

                });
    }

    @Test
    void shouldKeepHeartbeatExecutorSeparateFromWorkerExecutor() {

        contextRunner
                .withPropertyValues(
                        "ai.chat.enabled=true",
                        "ai.worker.enabled=true",
                        "ai.worker.concurrency=2")
                .run(context -> {

                    ScheduledThreadPoolExecutor heartbeatExecutor = context.getBean(
                            "issueAnalysisHeartbeatExecutor",
                            ScheduledThreadPoolExecutor.class);

                    ThreadPoolTaskExecutor workerExecutor = context.getBean(
                            "issueAnalysisTaskExecutor",
                            ThreadPoolTaskExecutor.class);

                    assertThat((Object) heartbeatExecutor)
                            .isNotSameAs(workerExecutor);

                    assertThat(heartbeatExecutor.getCorePoolSize()).isEqualTo(2);
                    assertThat(workerExecutor.getCorePoolSize()).isEqualTo(2);

                });
    }
}