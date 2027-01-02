package com.neversolvetwice.repository.domain;

public enum RepositoryRevisionStatus {
    BUILDING,
    ACTIVE,
    SUPERSEDED,
    FAILED,
    PURGING,
    PURGED
}
