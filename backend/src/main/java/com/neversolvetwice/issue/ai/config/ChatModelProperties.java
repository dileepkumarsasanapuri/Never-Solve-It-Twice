package com.neversolvetwice.issue.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import jakarta.validation.constraints.AssertTrue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "ai.chat")
public class ChatModelProperties {

    private boolean enabled = false;

    private String baseUrl = "https://api.groq.com/openai/v1";

    private String apiKey = "";

    private String model = "openai/gpt-oss-20b";

    private Duration connectTimeout = Duration.ofSeconds(5);

    private Duration readTimeout = Duration.ofSeconds(60);

    private double temperature = 0.2;

    private int maxCompletionTokens = 2048;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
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

    public double getTemperature() {
        return temperature;
    }

    public void setTemperature(double temperature) {
        this.temperature = temperature;
    }

    public int getMaxCompletionTokens() {
        return maxCompletionTokens;
    }

    public void setMaxCompletionTokens(int maxCompletionTokens) {
        this.maxCompletionTokens = maxCompletionTokens;
    }

    private String provider = "groq";

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    @AssertTrue(message = "AI_CHAT_ENABLED requires GROQ_API_KEY (or the configured provider API key).")
    public boolean isApiKeyConfiguredWhenEnabled() {
        return !enabled || (apiKey != null && !apiKey.isBlank());
    }
}