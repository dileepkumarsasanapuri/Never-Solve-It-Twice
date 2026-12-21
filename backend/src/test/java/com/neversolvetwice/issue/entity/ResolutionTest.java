package com.neversolvetwice.issue.entity;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResolutionTest {

    private Resolution createResolution() {
        return new Resolution(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Fixed token refresh failure",
                "Updated refresh token validation and added regression coverage.");
    }

    @Test
    void shouldStartWithRecordedStatus() {
        Resolution resolution = createResolution();

        assertThat(resolution.getStatus())
                .isEqualTo(ResolutionStatus.RECORDED);
    }

    @Test
    void shouldAllowSubmittingRecordedResolutionForVerification() {
        Resolution resolution = createResolution();

        resolution.transitionTo(ResolutionStatus.PENDING_VERIFICATION);

        assertThat(resolution.getStatus())
                .isEqualTo(ResolutionStatus.PENDING_VERIFICATION);
    }

    @Test
    void shouldAllowVerificationToSucceed() {
        Resolution resolution = createResolution();

        resolution.transitionTo(ResolutionStatus.PENDING_VERIFICATION);
        resolution.transitionTo(ResolutionStatus.VERIFIED);

        assertThat(resolution.getStatus())
                .isEqualTo(ResolutionStatus.VERIFIED);
    }

    @Test
    void shouldAllowVerificationToFailAndBeResubmitted() {
        Resolution resolution = createResolution();

        resolution.transitionTo(ResolutionStatus.PENDING_VERIFICATION);
        resolution.transitionTo(ResolutionStatus.VERIFICATION_FAILED);
        resolution.transitionTo(ResolutionStatus.PENDING_VERIFICATION);

        assertThat(resolution.getStatus())
                .isEqualTo(ResolutionStatus.PENDING_VERIFICATION);
    }

    @Test
    void shouldAllowWithdrawingRecordedResolution() {
        Resolution resolution = createResolution();

        resolution.transitionTo(ResolutionStatus.WITHDRAWN);

        assertThat(resolution.getStatus())
                .isEqualTo(ResolutionStatus.WITHDRAWN);
    }

    @Test
    void shouldAllowWithdrawingVerifiedResolution() {
        Resolution resolution = createResolution();

        resolution.transitionTo(ResolutionStatus.PENDING_VERIFICATION);
        resolution.transitionTo(ResolutionStatus.VERIFIED);
        resolution.transitionTo(ResolutionStatus.WITHDRAWN);

        assertThat(resolution.getStatus())
                .isEqualTo(ResolutionStatus.WITHDRAWN);
    }

    @Test
    void shouldRejectDirectVerificationFromRecordedStatus() {
        Resolution resolution = createResolution();

        assertThatThrownBy(
                () -> resolution.transitionTo(ResolutionStatus.VERIFIED))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectResubmittingVerifiedResolution() {
        Resolution resolution = createResolution();

        resolution.transitionTo(ResolutionStatus.PENDING_VERIFICATION);
        resolution.transitionTo(ResolutionStatus.VERIFIED);

        assertThatThrownBy(
                () -> resolution.transitionTo(
                        ResolutionStatus.PENDING_VERIFICATION))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectAnyTransitionFromWithdrawnStatus() {
        Resolution resolution = createResolution();

        resolution.transitionTo(ResolutionStatus.WITHDRAWN);

        assertThatThrownBy(
                () -> resolution.transitionTo(ResolutionStatus.RECORDED))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectNullTargetStatus() {
        Resolution resolution = createResolution();

        assertThatThrownBy(() -> resolution.transitionTo(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}