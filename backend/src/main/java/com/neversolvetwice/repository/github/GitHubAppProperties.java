package com.neversolvetwice.repository.github;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

@Validated
@ConfigurationProperties(prefix = "github.app")
public class GitHubAppProperties {

    private static final Duration MAX_JWT_LIFETIME = Duration.ofSeconds(600);
    private static final Duration MIN_JWT_TTL = Duration.ofSeconds(1);
    private static final Duration MAX_CONNECT_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration MAX_READ_TIMEOUT = Duration.ofMinutes(5);
    private static final Duration MIN_REFRESH_SAFETY_MARGIN = Duration.ofMinutes(1);
    private static final Duration MAX_REFRESH_SAFETY_MARGIN = Duration.ofMinutes(30);
    private static final String ALLOWED_API_HOST = "api.github.com";

    private boolean enabled = false;

    private long appId = 0L;

    private String privateKey = "";

    private String apiBaseUrl = "https://api.github.com";

    private String apiVersion = "2022-11-28";

    @NotNull
    private Duration connectTimeout = Duration.ofSeconds(5);

    @NotNull
    private Duration readTimeout = Duration.ofSeconds(15);

    @NotNull
    private Duration jwtTtl = Duration.ofMinutes(9);

    @NotNull
    private Duration jwtClockSkew = Duration.ofSeconds(60);

    @NotNull
    private Duration tokenRefreshSafetyMargin = Duration.ofMinutes(5);

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public long getAppId() {
        return appId;
    }

    public void setAppId(long appId) {
        this.appId = appId;
    }

    public String getPrivateKey() {
        return privateKey;
    }

    public void setPrivateKey(String privateKey) {
        this.privateKey = privateKey;
    }

    public String getApiBaseUrl() {
        return apiBaseUrl;
    }

    public void setApiBaseUrl(String apiBaseUrl) {
        this.apiBaseUrl = apiBaseUrl;
    }

    public String getApiVersion() {
        return apiVersion;
    }

    public void setApiVersion(String apiVersion) {
        this.apiVersion = apiVersion;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(Duration readTimeout) {
        this.readTimeout = readTimeout;
    }

    public Duration getJwtTtl() {
        return jwtTtl;
    }

    public void setJwtTtl(Duration jwtTtl) {
        this.jwtTtl = jwtTtl;
    }

    public Duration getJwtClockSkew() {
        return jwtClockSkew;
    }

    public void setJwtClockSkew(Duration jwtClockSkew) {
        this.jwtClockSkew = jwtClockSkew;
    }

    public Duration getTokenRefreshSafetyMargin() {
        return tokenRefreshSafetyMargin;
    }

    public void setTokenRefreshSafetyMargin(Duration tokenRefreshSafetyMargin) {
        this.tokenRefreshSafetyMargin = tokenRefreshSafetyMargin;
    }

    @AssertTrue(message = "GitHub App ID must be positive when github.app.enabled=true.")
    public boolean isAppIdValidWhenEnabled() {
        return !enabled || appId > 0L;
    }

    @AssertTrue(message = "GitHub App private key must be configured when github.app.enabled=true.")
    public boolean isPrivateKeyConfiguredWhenEnabled() {
        return !enabled || (privateKey != null && !privateKey.isBlank());
    }

    @AssertTrue(message = "GitHub API version must be non-blank when github.app.enabled=true.")
    public boolean isApiVersionValidWhenEnabled() {
        return !enabled || (apiVersion != null && !apiVersion.isBlank());
    }

    @AssertTrue(message = "GitHub API base URL must be https://api.github.com (optionally with trailing slash).")
    public boolean isApiBaseUrlValid() {
        if (apiBaseUrl == null || apiBaseUrl.isBlank()) {
            return !enabled;
        }
        try {
            URI uri = URI.create(apiBaseUrl.trim());
            boolean schemeOk = "https".equalsIgnoreCase(uri.getScheme());
            boolean hostOk = ALLOWED_API_HOST.equalsIgnoreCase(uri.getHost());
            boolean portOk = uri.getPort() == -1 || uri.getPort() == 443;
            boolean noUserInfo = uri.getRawUserInfo() == null;
            boolean noQuery = uri.getRawQuery() == null;
            boolean noFragment = uri.getRawFragment() == null;
            String path = uri.getRawPath();
            boolean pathOk = path == null || path.isEmpty() || "/".equals(path);
            return schemeOk && hostOk && portOk && noUserInfo && noQuery && noFragment && pathOk;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    @AssertTrue(message = "GitHub App connect timeout must be between 1ms and 60s, and read timeout between 1ms and 5m.")
    public boolean areTimeoutsValid() {
        return isPositive(connectTimeout)
                && connectTimeout.compareTo(MAX_CONNECT_TIMEOUT) <= 0
                && isPositive(readTimeout)
                && readTimeout.compareTo(MAX_READ_TIMEOUT) <= 0;
    }

    @AssertTrue(message = "GitHub App JWT (exp - iat) lifetime must be at least 1 second and at most 600 seconds.")
    public boolean isJwtLifetimeValid() {
        if (!isPositive(jwtTtl)
                || jwtTtl.compareTo(MIN_JWT_TTL) < 0
                || jwtClockSkew == null
                || jwtClockSkew.isNegative()) {
            return false;
        }
        try {
            Duration totalLifetime = jwtClockSkew.plus(jwtTtl);
            return totalLifetime.compareTo(MAX_JWT_LIFETIME) <= 0;
        } catch (ArithmeticException exception) {
            return false;
        }
    }

    @AssertTrue(message = "GitHub App token refresh safety margin must be between 1 minute and 30 minutes.")
    public boolean isTokenRefreshSafetyMarginValid() {
        return tokenRefreshSafetyMargin != null
                && tokenRefreshSafetyMargin.compareTo(MIN_REFRESH_SAFETY_MARGIN) >= 0
                && tokenRefreshSafetyMargin.compareTo(MAX_REFRESH_SAFETY_MARGIN) <= 0;
    }

    public String normalizedApiBaseUrl() {
        if (apiBaseUrl == null || apiBaseUrl.isBlank()) {
            throw new IllegalStateException("GitHub API base URL is not configured.");
        }
        String trimmed = apiBaseUrl.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private static boolean isPositive(Duration duration) {
        return duration != null && !duration.isZero() && !duration.isNegative();
    }

    @Override
    public String toString() {
        return "GitHubAppProperties{"
                + "enabled=" + enabled
                + ", appId=" + appId
                + ", privateKey=[REDACTED]"
                + ", apiBaseUrl='" + apiBaseUrl + '\''
                + ", apiVersion='" + apiVersion + '\''
                + ", connectTimeout=" + connectTimeout
                + ", readTimeout=" + readTimeout
                + ", jwtTtl=" + jwtTtl
                + ", jwtClockSkew=" + jwtClockSkew
                + ", tokenRefreshSafetyMargin=" + tokenRefreshSafetyMargin
                + '}';
    }
}
