package com.neversolvetwice.repository.github;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class GitHubAppPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class);

    @Test
    void usesSafeDefaultsWhenDisabledAndDoesNotInstantiateAuthBeans() {
        contextRunner
                .withUserConfiguration(
                        GitHubAppConfig.class,
                        GitHubAppJwtProvider.class,
                        RestClientGitHubInstallationTokenClient.class,
                        GitHubInstallationTokenService.class)
                .withBean(java.time.Clock.class, java.time.Clock::systemUTC)
                .withBean(org.springframework.web.client.RestClient.Builder.class,
                        org.springframework.web.client.RestClient::builder)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    GitHubAppProperties properties = context.getBean(GitHubAppProperties.class);
                    assertThat(properties.isEnabled()).isFalse();
                    assertThat(properties.getApiBaseUrl()).isEqualTo("https://api.github.com");
                    assertThat(properties.isApiBaseUrlValid()).isTrue();
                    assertThat(properties.isJwtLifetimeValid()).isTrue();
                    assertThat(properties.getJwtClockSkew().plus(properties.getJwtTtl()))
                            .isEqualTo(Duration.ofSeconds(600));
                    assertThat(context.containsBean("githubAuthRestClient")).isFalse();
                    assertThat(context.getBeansOfType(GitHubAppJwtProvider.class)).isEmpty();
                    assertThat(context.getBeansOfType(GitHubInstallationTokenClient.class)).isEmpty();
                    assertThat(context.getBeansOfType(GitHubInstallationTokenService.class)).isEmpty();
                });
    }

    @Test
    void bindsValidEnabledConfigurationAndRedactsPrivateKeyInToString() {
        String sentinelSecret = "SUPER_SECRET_PRIVATE_KEY_SENTINEL_123";

        contextRunner
                .withPropertyValues(
                        "github.app.enabled=true",
                        "github.app.app-id=424242",
                        "github.app.private-key=" + sentinelSecret,
                        "github.app.api-base-url=https://api.github.com/")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    GitHubAppProperties properties = context.getBean(GitHubAppProperties.class);
                    assertThat(properties.isEnabled()).isTrue();
                    assertThat(properties.getAppId()).isEqualTo(424242L);
                    assertThat(properties.normalizedApiBaseUrl()).isEqualTo("https://api.github.com");
                    assertThat(properties.toString())
                            .contains("[REDACTED]")
                            .doesNotContain(sentinelSecret);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://api.github.com",
            "https://github.enterprise.example.com",
            "https://api.github.com:8443",
            "https://user:pass@api.github.com",
            "https://api.github.com/api/v3",
            "https://api.github.com?foo=bar",
            "https://api.github.com#frag"
    })
    void rejectsUnexpectedApiBaseUrls(String invalidUrl) {
        GitHubAppProperties properties = new GitHubAppProperties();
        properties.setEnabled(true);
        properties.setAppId(1L);
        properties.setPrivateKey("dummy");
        properties.setApiBaseUrl(invalidUrl);

        assertThat(properties.isApiBaseUrlValid()).isFalse();
    }

    @Test
    void rejectsJwtLifetimeExceedingSixHundredSecondsIncludingClockSkew() {
        GitHubAppProperties properties = new GitHubAppProperties();
        properties.setJwtClockSkew(Duration.ofSeconds(61));
        properties.setJwtTtl(Duration.ofMinutes(9));

        assertThat(properties.isJwtLifetimeValid()).isFalse();
    }

    @Test
    void rejectsOverflowingJwtDurationAndSubSecondTtlAndExtremeTimeouts() {
        GitHubAppProperties overflowing = new GitHubAppProperties();
        overflowing.setJwtClockSkew(Duration.ofSeconds(Long.MAX_VALUE));
        overflowing.setJwtTtl(Duration.ofSeconds(10));
        assertThat(overflowing.isJwtLifetimeValid()).isFalse();

        GitHubAppProperties subSecond = new GitHubAppProperties();
        subSecond.setJwtTtl(Duration.ofMillis(500));
        assertThat(subSecond.isJwtLifetimeValid()).isFalse();

        GitHubAppProperties extremeConnect = new GitHubAppProperties();
        extremeConnect.setConnectTimeout(Duration.ofSeconds(61));
        assertThat(extremeConnect.areTimeoutsValid()).isFalse();

        GitHubAppProperties extremeRead = new GitHubAppProperties();
        extremeRead.setReadTimeout(Duration.ofMinutes(6));
        assertThat(extremeRead.areTimeoutsValid()).isFalse();

        GitHubAppProperties extremeMargin = new GitHubAppProperties();
        extremeMargin.setTokenRefreshSafetyMargin(Duration.ofMinutes(31));
        assertThat(extremeMargin.isTokenRefreshSafetyMarginValid()).isFalse();
    }

    @Test
    void rejectsInvalidEnabledPropertiesDuringValidation() {
        contextRunner
                .withPropertyValues(
                        "github.app.enabled=true",
                        "github.app.app-id=0",
                        "github.app.private-key=")
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration
    @EnableConfigurationProperties(GitHubAppProperties.class)
    static class TestConfiguration {
    }
}
