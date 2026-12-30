package com.neversolvetwice.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

class LoginAttemptServiceTest {

    @Test
    void shouldRejectNonPositiveConfiguration() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        Clock clock = Clock.systemUTC();

        assertThatThrownBy(() -> new LoginAttemptService(
                jdbcTemplate, txManager, clock, 0, Duration.ofMinutes(15), 1000))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new LoginAttemptService(
                jdbcTemplate, txManager, clock, 5, Duration.ZERO, 1000))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new LoginAttemptService(
                jdbcTemplate, txManager, clock, 5, Duration.ofMinutes(-1), 1000))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new LoginAttemptService(
                jdbcTemplate, txManager, clock, 5, Duration.ofMinutes(15), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldHashNormalizedEmailAndIpWithoutExposingRawValues() {
        LoginAttemptService service = new LoginAttemptService(
                mock(JdbcTemplate.class),
                mock(PlatformTransactionManager.class),
                Clock.systemUTC(),
                5,
                Duration.ofMinutes(15),
                1000);

        String keyA = service.createKey("  Developer@Example.COM ", " 127.0.0.1 ");
        String keyB = service.createKey("developer@example.com", "127.0.0.1");
        String nullIpKey = service.createKey("developer@example.com", null);
        String unknownIpKey = service.createKey("developer@example.com", "unknown");

        assertThat(keyA)
                .hasSize(64)
                .matches("[0-9a-f]{64}")
                .isEqualTo(keyB)
                .doesNotContain("developer")
                .doesNotContain("example.com")
                .doesNotContain("127.0.0.1");

        assertThat(nullIpKey).isEqualTo(unknownIpKey);
    }
}
