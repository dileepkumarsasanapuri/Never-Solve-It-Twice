package com.neversolvetwice.repository.domain;

public enum RepositorySyncTrigger {
    INITIAL,
    WEBHOOK_PUSH,
    MANUAL,
    BRANCH_CHANGE,
    REINDEX,
    EXCLUSION_CHANGE
}
