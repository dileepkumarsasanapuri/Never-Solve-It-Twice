package com.neversolvetwice.issue.ai.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neversolvetwice.issue.ai.adapter.OpenAiCompatibleChatModelAdapter;
import com.neversolvetwice.issue.service.IssueAnalysisExecutionService;
import com.neversolvetwice.issue.service.IssueAnalysisHeartbeatService;
import com.neversolvetwice.issue.service.IssueAnalysisLifecycleService;

import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class AiConfigurationIntegrationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(
                    AiClientConfig.class,
                    OpenAiCompatibleChatModelAdapter.class,
                    IssueAnalysisExecutionService.class,
                    TestBeans.class);

    @Test
    void shouldNotRegisterAiBeansWhenDisabled() {

        contextRunner
                .withPropertyValues(
                        "ai.chat.enabled=false")
                .run(context -> {

                    assertNull(context.getStartupFailure());

                    assertFalse(context.containsBean(
                            "openAiCompatibleChatModelAdapter"));

                    assertFalse(context.containsBean(
                            "issueAnalysisExecutionService"));
                });
    }

    @Test
    void shouldRegisterAiBeansWhenEnabledWithApiKey() {

        contextRunner
                .withPropertyValues(
                        "ai.chat.enabled=true",
                        "ai.chat.api-key=test-api-key")
                .run(context -> {

                    assertNull(context.getStartupFailure());

                    assertTrue(context.getBean(
                            OpenAiCompatibleChatModelAdapter.class) != null);

                    assertTrue(context.getBean(
                            IssueAnalysisExecutionService.class) != null);
                });
    }

    @Test
    void shouldRejectEnabledAiWithoutApiKey() {

        contextRunner
                .withPropertyValues(
                        "ai.chat.enabled=true",
                        "ai.chat.api-key=")
                .run(context -> {

                    assertNotNull(context.getStartupFailure());
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class TestBeans {

        @Bean
        RestClient.Builder restClientBuilder() {
            return RestClient.builder();
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        IssueAnalysisLifecycleService issueAnalysisLifecycleService() {
            return mock(IssueAnalysisLifecycleService.class);
        }

        @Bean
        IssueAnalysisHeartbeatService issueAnalysisHeartbeatService() {
            return mock(IssueAnalysisHeartbeatService.class);
        }
    }
}