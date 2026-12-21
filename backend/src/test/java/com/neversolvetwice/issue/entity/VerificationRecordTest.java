package com.neversolvetwice.issue.entity;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class VerificationRecordTest {

    @Test
    void shouldCreateSuccessfulVerificationRecord() {
        UUID organizationId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID resolutionId = UUID.randomUUID();
        UUID verifierId = UUID.randomUUID();

        VerificationRecord record = new VerificationRecord(
                organizationId,
                projectId,
                resolutionId,
                verifierId,
                "AUTOMATED_TEST",
                VerificationOutcome.SUCCESS,
                "All regression tests passed.",
                "build-123");

        assertThat(record.getOrganizationId()).isEqualTo(organizationId);
        assertThat(record.getProjectId()).isEqualTo(projectId);
        assertThat(record.getResolutionId()).isEqualTo(resolutionId);
        assertThat(record.getVerifierId()).isEqualTo(verifierId);
        assertThat(record.getMethod()).isEqualTo("AUTOMATED_TEST");
        assertThat(record.getOutcome()).isEqualTo(VerificationOutcome.SUCCESS);
        assertThat(record.getEvidenceSummary())
                .isEqualTo("All regression tests passed.");
        assertThat(record.getEvidenceReference()).isEqualTo("build-123");
    }

    @Test
    void shouldCreateFailedVerificationRecord() {
        VerificationRecord record = new VerificationRecord(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "MANUAL_TEST",
                VerificationOutcome.FAILURE,
                "The original error could still be reproduced.",
                null);

        assertThat(record.getOutcome()).isEqualTo(VerificationOutcome.FAILURE);
        assertThat(record.getEvidenceReference()).isNull();
    }

    @Test
    void shouldKeepVerificationOutcomeSeparateFromResolutionStatus() {
        VerificationRecord record = new VerificationRecord(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "CODE_REVIEW",
                VerificationOutcome.SUCCESS,
                "Code review completed successfully.",
                null);

        assertThat(record.getOutcome()).isInstanceOf(VerificationOutcome.class);
    }
}