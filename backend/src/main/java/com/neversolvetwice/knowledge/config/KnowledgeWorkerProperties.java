package com.neversolvetwice.knowledge.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@ConfigurationProperties(prefix = "knowledge.worker")
@Validated
public class KnowledgeWorkerProperties {

    private boolean enabled = false;

    @Min(1)
    @Max(10)
    private int concurrency = 2;

    @NotNull
    private Duration pollInterval = Duration.ofMillis(1000);

    @NotNull
    private Duration heartbeatInterval = Duration.ofSeconds(30);

    @NotNull
    private Duration leaseDuration = Duration.ofSeconds(120);

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getConcurrency() {
        return concurrency;
    }

    public void setConcurrency(int concurrency) {
        this.concurrency = concurrency;
    }

    public Duration getPollInterval() {
        return pollInterval;
    }

    public void setPollInterval(Duration pollInterval) {
        this.pollInterval = pollInterval;
    }

    public Duration getHeartbeatInterval() {
        return heartbeatInterval;
    }

    public void setHeartbeatInterval(Duration heartbeatInterval) {
        this.heartbeatInterval = heartbeatInterval;
    }

    public Duration getLeaseDuration() {
        return leaseDuration;
    }

    public void setLeaseDuration(Duration leaseDuration) {
        this.leaseDuration = leaseDuration;
    }

    @AssertTrue(message = "Lease duration must be greater than a positive heartbeat interval.")
    public boolean isLeaseDurationValid() {
        return heartbeatInterval != null
                && leaseDuration != null
                && heartbeatInterval.toMillis() >= 1
                && leaseDuration.toMillis() >= 1
                && leaseDuration.compareTo(heartbeatInterval) > 0;
    }
}
