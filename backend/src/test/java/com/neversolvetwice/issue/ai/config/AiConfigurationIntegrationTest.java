package com.neversolvetwice.issue.ai.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neversolvetwice.issue.ai.adapter.OpenAiCompatibleChatModelAdapter;
import com.neversolvetwice.issue.ai.adapter.SarvamChatModelAdapter;
import com.neversolvetwice.issue.ai.port.ChatModelPort;
import com.neversolvetwice.issue.ai.service.InvestigationEvidenceFactory;
import com.neversolvetwice.issue.service.IssueAnalysisExecutionService;
import com.neversolvetwice.issue.service.IssueAnalysisHeartbeatService;
import com.neversolvetwice.issue.service.IssueAnalysisLifecycleService;
import com.neversolvetwice.knowledge.service.KnowledgeRetrievalService;

import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class AiConfigurationIntegrationTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withUserConfiguration(
                            AiClientConfig.class,
                            OpenAiCompatibleChatModelAdapter.class,
                            SarvamChatModelAdapter.class,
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
                            "sarvamChatModelAdapter"));

                    assertFalse(context.containsBean(
                            "issueAnalysisExecutionService"));

                    assertTrue(context.getBeansOfType(
                            ChatModelPort.class).isEmpty());
                });
    }

    @Test
    void shouldRegisterGroqAdapterByDefaultWhenEnabled() {

        contextRunner
                .withPropertyValues(
                        "ai.chat.enabled=true",
                        "ai.chat.api-key=test-api-key")
                .run(context -> {

                    assertNull(context.getStartupFailure());

                    assertTrue(context.containsBean(
                            "openAiCompatibleChatModelAdapter"));

                    assertFalse(context.containsBean(
                            "sarvamChatModelAdapter"));

                    assertNotNull(context.getBean(
                            IssueAnalysisExecutionService.class));

                    assertEquals(
                            1,
                            context.getBeansOfType(
                                    ChatModelPort.class).size());

                    assertNotNull(context.getBean(
                            OpenAiCompatibleChatModelAdapter.class));
                });
    }

    @Test
    void shouldRegisterOnlySarvamAdapterWhenSarvamIsSelected() {

        contextRunner
                .withPropertyValues(
                        "ai.chat.enabled=true",
                        "ai.chat.provider=sarvam",
                        "ai.chat.api-key=test-sarvam-key",
                        "ai.chat.base-url=https://api.sarvam.ai/v2",
                        "ai.chat.model=sarvam-105b")
                .run(context -> {

                    assertNull(context.getStartupFailure());

                    assertFalse(context.containsBean(
                            "openAiCompatibleChatModelAdapter"));

                    assertTrue(context.containsBean(
                            "sarvamChatModelAdapter"));

                    assertNotNull(context.getBean(
                            IssueAnalysisExecutionService.class));

                    assertEquals(
                            1,
                            context.getBeansOfType(
                                    ChatModelPort.class).size());

                    ChatModelPort chatModel =
                            context.getBean(ChatModelPort.class);

                    assertEquals("sarvam", chatModel.providerName());
                    assertEquals("sarvam-105b", chatModel.modelName());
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

        @Bean
        KnowledgeRetrievalService knowledgeRetrievalService() {
            return mock(KnowledgeRetrievalService.class);
        }

        @Bean
        InvestigationEvidenceFactory investigationEvidenceFactory() {
            return mock(InvestigationEvidenceFactory.class);
        }

        @Bean
        MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }
}
