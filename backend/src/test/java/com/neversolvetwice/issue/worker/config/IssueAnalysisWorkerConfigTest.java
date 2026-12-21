package com.neversolvetwice.issue.worker.config;

import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class IssueAnalysisWorkerConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(
                    AutoConfigurations.of(
                            ConfigurationPropertiesAutoConfiguration.class))
            .withUserConfiguration(
                    AiWorkerPropertiesConfig.class,
                    IssueAnalysisHeartbeatConfig.class,
                    IssueAnalysisWorkerConfig.class);

    @Test
    void shouldNotCreateExecutorWhenWorkerIsDisabled() {

        contextRunner
                .withPropertyValues("ai.chat.enabled=true")
                .run(context -> {

                    assertThat(context)
                            .doesNotHaveBean("issueAnalysisTaskExecutor");

                });
    }

    @Test
    void shouldNotCreateExecutorWhenChatIsDisabled() {

        contextRunner
                .withPropertyValues("ai.worker.enabled=true")
                .run(context -> {

                    assertThat(context)
                            .doesNotHaveBean("issueAnalysisTaskExecutor");

                });
    }

    @Test
    void shouldCreateBoundedExecutorWhenWorkerAndChatAreEnabled() {

        contextRunner
                .withPropertyValues(
                        "ai.worker.enabled=true",
                        "ai.chat.enabled=true",
                        "ai.worker.concurrency=3")
                .run(context -> {

                    assertThat(context)
                            .hasBean("issueAnalysisTaskExecutor");

                    ThreadPoolTaskExecutor executor = context.getBean(
                            "issueAnalysisTaskExecutor",
                            ThreadPoolTaskExecutor.class);

                    assertThat(executor.getCorePoolSize()).isEqualTo(3);
                    assertThat(executor.getMaxPoolSize()).isEqualTo(3);
                    assertThat(executor.getThreadNamePrefix())
                            .isEqualTo("issue-analysis-");

                });
    }

    @Test
    void shouldDestroyWorkerExecutorBeforeHeartbeatExecutor() {

        contextRunner
                .withPropertyValues(
                        "ai.worker.enabled=true",
                        "ai.chat.enabled=true")
                .run(context -> {

                    String[] dependencies = context.getBeanFactory()
                            .getBeanDefinition("issueAnalysisTaskExecutor")
                            .getDependsOn();

                    assertThat(dependencies)
                            .contains("issueAnalysisHeartbeatExecutor");

                });
    }

    @Test
    void shouldUseDefaultHeartbeatAndLeaseDurations() {

        contextRunner
                .withPropertyValues("ai.worker.enabled=true")
                .run(context -> {

                    AiWorkerProperties properties = context.getBean(
                            AiWorkerProperties.class);

                    assertThat(properties.getHeartbeatInterval())
                            .isEqualTo(Duration.ofSeconds(30));

                    assertThat(properties.getLeaseDuration())
                            .isEqualTo(Duration.ofSeconds(120));

                });
    }

    @Test
    void shouldAcceptCustomHeartbeatAndLeaseDurations() {

        contextRunner
                .withPropertyValues(
                        "ai.worker.enabled=true",
                        "ai.worker.heartbeat-interval=20s",
                        "ai.worker.lease-duration=90s")
                .run(context -> {

                    assertThat(context).hasNotFailed();

                    AiWorkerProperties properties = context.getBean(
                            AiWorkerProperties.class);

                    assertThat(properties.getHeartbeatInterval())
                            .isEqualTo(Duration.ofSeconds(20));

                    assertThat(properties.getLeaseDuration())
                            .isEqualTo(Duration.ofSeconds(90));

                });
    }

    @Test
    void shouldRejectLeaseDurationNotGreaterThanHeartbeatInterval() {

        contextRunner
                .withPropertyValues(
                        "ai.worker.enabled=true",
                        "ai.worker.heartbeat-interval=30s",
                        "ai.worker.lease-duration=30s")
                .run(context -> {

                    assertThat(context).hasFailed();

                });
    }

    @Test
    void shouldRejectNonPositiveHeartbeatInterval() {

        contextRunner
                .withPropertyValues(
                        "ai.worker.enabled=true",
                        "ai.worker.heartbeat-interval=0s")
                .run(context -> {

                    assertThat(context).hasFailed();

                });
    }

    @Test
    void shouldRejectConcurrencyAboveMaximum() {

        contextRunner
                .withPropertyValues(
                        "ai.worker.enabled=true",
                        "ai.worker.concurrency=11")
                .run(context -> {

                    assertThat(context).hasFailed();

                });
    }

    @Test
    void shouldRejectZeroConcurrency() {

        contextRunner
                .withPropertyValues(
                        "ai.worker.enabled=true",
                        "ai.worker.concurrency=0")
                .run(context -> {

                    assertThat(context).hasFailed();

                });
    }
}