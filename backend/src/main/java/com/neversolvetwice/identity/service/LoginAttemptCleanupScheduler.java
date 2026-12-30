package com.neversolvetwice.identity.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically removes expired login throttling rows in bounded batches.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(
        prefix = "security.login.cleanup",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class LoginAttemptCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptCleanupScheduler.class);

    private final LoginAttemptService loginAttemptService;

    public LoginAttemptCleanupScheduler(LoginAttemptService loginAttemptService) {
        this.loginAttemptService = loginAttemptService;
    }

    @Scheduled(
            initialDelayString = "${security.login.cleanup.initial-delay:PT5M}",
            fixedDelayString = "${security.login.cleanup.interval:PT5M}")
    public void cleanupExpiredAttempts() {
        try {
            int deleted = loginAttemptService.cleanupExpired();
            if (deleted > 0) {
                log.debug("Cleaned up {} expired login attempt rows.", deleted);
            }
        } catch (RuntimeException exception) {
            log.warn("Failed to clean up expired login attempt rows.", exception);
        }
    }
}
