
package com.neversolvetwice.identity.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginAttemptServiceTest {

    private LoginAttemptService loginAttemptService;

    @BeforeEach
    void setUp() {
        loginAttemptService = new LoginAttemptService(
                5,
                Duration.ofMinutes(15));
    }

    @Test
    void shouldRejectSixthAttemptAfterFiveFailures() {

        String email = "developer@example.com";
        String ip = "127.0.0.1";

        for (int i = 0; i < 5; i++) {
            assertThatCode(() -> loginAttemptService.checkAllowed(email, ip)).doesNotThrowAnyException();

            loginAttemptService.recordFailure(email, ip);
        }

        assertThatThrownBy(() -> loginAttemptService.checkAllowed(email, ip))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> {
                    ResponseStatusException response = (ResponseStatusException) exception;

                    assertThat(response.getStatusCode())
                            .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                });
    }

    @Test
    void successfulLoginShouldClearFailureCounter() {

        String email = "developer@example.com";
        String ip = "127.0.0.1";

        for (int i = 0; i < 5; i++) {
            loginAttemptService.recordFailure(email, ip);
        }

        loginAttemptService.recordSuccess(email, ip);

        assertThatCode(() -> loginAttemptService.checkAllowed(email, ip)).doesNotThrowAnyException();
    }

    @Test
    void differentEmailAndIpCombinationsShouldHaveIndependentCounters() {

        String email = "developer@example.com";
        String anotherEmail = "another@example.com";
        String ip = "127.0.0.1";
        String anotherIp = "192.168.1.10";

        for (int i = 0; i < 5; i++) {
            loginAttemptService.recordFailure(email, ip);
        }

        assertThatThrownBy(() -> loginAttemptService.checkAllowed(email, ip))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> {
                    ResponseStatusException response = (ResponseStatusException) exception;

                    assertThat(response.getStatusCode())
                            .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                });

        assertThatCode(() -> loginAttemptService.checkAllowed(anotherEmail, ip)).doesNotThrowAnyException();

        assertThatCode(() -> loginAttemptService.checkAllowed(email, anotherIp)).doesNotThrowAnyException();
    }
}
