package com.neversolvetwice.issue.worker.config;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AiWorkerPropertiesTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validator = Validation
                .buildDefaultValidatorFactory()
                .getValidator();
    }

    @Test
    void shouldAcceptDefaultDurations() {

        AiWorkerProperties properties = new AiWorkerProperties();

        assertThat(validator.validate(properties)).isEmpty();
    }

    @Test
    void shouldRejectSubMillisecondHeartbeatInterval() {

        AiWorkerProperties properties = new AiWorkerProperties();
        properties.setHeartbeatInterval(Duration.ofNanos(500));

        assertThat(validator.validate(properties))
                .anyMatch(violation -> violation.getPropertyPath()
                        .toString()
                        .equals("leaseDurationValid"));
    }

    @Test
    void shouldRejectSubMillisecondLeaseDuration() {

        AiWorkerProperties properties = new AiWorkerProperties();
        properties.setHeartbeatInterval(Duration.ofNanos(1));
        properties.setLeaseDuration(Duration.ofNanos(500));

        assertThat(validator.validate(properties))
                .anyMatch(violation -> violation.getPropertyPath()
                        .toString()
                        .equals("leaseDurationValid"));
    }

    @Test
    void shouldRejectLeaseDurationNotGreaterThanHeartbeatInterval() {

        AiWorkerProperties properties = new AiWorkerProperties();
        properties.setHeartbeatInterval(Duration.ofSeconds(30));
        properties.setLeaseDuration(Duration.ofSeconds(30));

        assertThat(validator.validate(properties))
                .anyMatch(violation -> violation.getPropertyPath()
                        .toString()
                        .equals("leaseDurationValid"));
    }

    @Test
    void shouldAcceptValidMillisecondDurations() {

        AiWorkerProperties properties = new AiWorkerProperties();
        properties.setHeartbeatInterval(Duration.ofMillis(100));
        properties.setLeaseDuration(Duration.ofMillis(200));

        assertThat(validator.validate(properties)).isEmpty();
    }
}