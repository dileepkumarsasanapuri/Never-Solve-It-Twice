package com.neversolvetwice.repository.domain;

public enum RepositorySyncStatus {
    QUEUED,
    PROCESSING,
    COMPLETED,
    FAILED,
    CANCELLED
}
