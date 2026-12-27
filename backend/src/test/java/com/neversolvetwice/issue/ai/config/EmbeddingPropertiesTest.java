package com.neversolvetwice.issue.ai.config;

import org.junit.jupiter.api.Test;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class EmbeddingPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class);

    @Test
    void shouldUseSafeDefaultsWhenEmbeddingIsDisabled() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            EmbeddingProperties properties = context.getBean(EmbeddingProperties.class);

            assertThat(properties.isEnabled()).isFalse();
            assertThat(properties.getProvider()).isEmpty();
            assertThat(properties.getModel()).isEmpty();
            assertThat(properties.getDimensions()).isZero();
            assertThat(properties.isConfigurationComplete()).isTrue();
        });
    }

    @Test
    void shouldBindCompleteEnabledConfiguration() {
        contextRunner
                .withPropertyValues(
                        "ai.embedding.enabled=true",
                        "ai.embedding.provider=test-provider",
                        "ai.embedding.base-url=https://api.example.com/v1",
                        "ai.embedding.api-key=test-api-key",
                        "ai.embedding.model=test-model",
                        "ai.embedding.dimensions=768")
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    EmbeddingProperties properties = context.getBean(EmbeddingProperties.class);

                    assertThat(properties.isEnabled()).isTrue();
                    assertThat(properties.getProvider())
                            .isEqualTo("test-provider");
                    assertThat(properties.getBaseUrl())
                            .isEqualTo("https://api.example.com/v1");
                    assertThat(properties.getApiKey())
                            .isEqualTo("test-api-key");
                    assertThat(properties.getModel())
                            .isEqualTo("test-model");
                    assertThat(properties.getDimensions()).isEqualTo(768);
                    assertThat(properties.isConfigurationComplete()).isTrue();
                });
    }

    @Test
    void shouldDetectIncompleteEnabledConfiguration() {
        contextRunner
                .withPropertyValues(
                        "ai.embedding.enabled=true",
                        "ai.embedding.provider=test-provider",
                        "ai.embedding.model=",
                        "ai.embedding.dimensions=0")
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    EmbeddingProperties properties = context.getBean(EmbeddingProperties.class);

                    assertThat(properties.isEnabled()).isTrue();
                    assertThat(properties.isConfigurationComplete()).isFalse();
                });
    }

    @Configuration
    @EnableConfigurationProperties(EmbeddingProperties.class)
    static class TestConfiguration {
    }
}