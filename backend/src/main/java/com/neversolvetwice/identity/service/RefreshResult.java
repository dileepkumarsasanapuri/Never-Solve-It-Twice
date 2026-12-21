
package com.neversolvetwice.identity.service;

import com.neversolvetwice.identity.dto.RefreshResponse;

public record RefreshResult(
        RefreshResponse response,
        boolean reuseDetected) {
    public static RefreshResult success(RefreshResponse response) {
        return new RefreshResult(response, false);
    }

    public static RefreshResult tokenReuseDetected() {
        return new RefreshResult(null, true);
    }
}
