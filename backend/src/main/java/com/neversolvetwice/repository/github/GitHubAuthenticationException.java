package com.neversolvetwice.repository.github;

import java.util.Objects;

/**
 * Sanitized authentication exception for GitHub App JWT and installation token
 * operations. Never carries private keys, JWTs, installation tokens, or raw
 * GitHub HTTP response bodies.
 */
public class GitHubAuthenticationException extends RuntimeException {

    private final String errorCategory;
    private final Integer httpStatus;

    public GitHubAuthenticationException(String errorCategory, String message) {
        this(errorCategory, null, message);
    }

    public GitHubAuthenticationException(
            String errorCategory,
            Integer httpStatus,
            String message) {
        super(Objects.requireNonNull(message, "Error message is required."));
        if (errorCategory == null || errorCategory.isBlank()) {
            throw new IllegalArgumentException("Error category is required.");
        }
        this.errorCategory = errorCategory.trim();
        this.httpStatus = httpStatus;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }
}
