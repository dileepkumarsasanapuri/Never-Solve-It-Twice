package com.neversolvetwice.issue.ai.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai.embedding")
public class EmbeddingProperties {

    private boolean enabled = false;

    private String provider = "";

    private String baseUrl = "";

    private String apiKey = "";

    private String model = "";

    private int dimensions;

    private Duration connectTimeout = Duration.ofSeconds(5);

    private Duration readTimeout = Duration.ofSeconds(60);

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public int getDimensions() {
        return dimensions;
    }

    public void setDimensions(int dimensions) {
        this.dimensions = dimensions;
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

    public boolean isConfigurationComplete() {
        return !enabled
                || (provider != null && !provider.isBlank()
                        && baseUrl != null && !baseUrl.isBlank()
                        && apiKey != null && !apiKey.isBlank()
                        && model != null && !model.isBlank()
                        && dimensions > 0
                        && connectTimeout != null
                        && !connectTimeout.isNegative()
                        && !connectTimeout.isZero()
                        && readTimeout != null
                        && !readTimeout.isNegative()
                        && !readTimeout.isZero());
    }
}
