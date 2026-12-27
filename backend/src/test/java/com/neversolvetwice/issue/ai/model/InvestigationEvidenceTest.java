package com.neversolvetwice.issue.ai.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class InvestigationEvidenceTest {

    @Test
    void shouldCreateEvidenceWithValidValues() {

        UUID learningId = UUID.randomUUID();

        InvestigationEvidence evidence = new InvestigationEvidence(
                learningId,
                2,
                KnowledgeApplicability.SUPPORTING,
                "The component matches the issue.",
                "Incorrect premium calculation",
                "Renewal premium increases cumulatively.",
                "Policy",
                "Previous premium is added to revised premium.",
                "Recalculate premium independently.",
                null,
                List.of("v1", "v2"),
                "Verified against renewal scenarios.",
                null,
                "Revert the renewal calculation change.",
                List.of("premium", "renewal"));

        assertEquals(learningId, evidence.learningId());
        assertEquals(2, evidence.revision());
        assertEquals(
                KnowledgeApplicability.SUPPORTING,
                evidence.applicability());
        assertEquals(2, evidence.affectedVersions().size());
    }

    @Test
    void shouldRejectRevisionBelowOne() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new InvestigationEvidence(
                        UUID.randomUUID(),
                        0,
                        KnowledgeApplicability.UNKNOWN,
                        "Applicability cannot be determined.",
                        "A known problem",
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        List.of()));
    }

    @Test
    void shouldRejectBlankApplicabilityReason() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new InvestigationEvidence(
                        UUID.randomUUID(),
                        1,
                        KnowledgeApplicability.UNKNOWN,
                        " ",
                        "A known problem",
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        List.of()));
    }

    @Test
    void shouldDefensivelyCopyCollections() {

        List<String> versions = new ArrayList<>(
                List.of("v1"));

        List<String> tags = new ArrayList<>(
                List.of("premium"));

        InvestigationEvidence evidence = new InvestigationEvidence(
                UUID.randomUUID(),
                1,
                KnowledgeApplicability.RELATED,
                "The issue has a related symptom.",
                "A known problem",
                null,
                null,
                null,
                null,
                null,
                versions,
                null,
                null,
                null,
                tags);

        versions.add("v2");
        tags.add("renewal");

        assertEquals(List.of("v1"), evidence.affectedVersions());
        assertEquals(List.of("premium"), evidence.tags());

        assertThrows(
                UnsupportedOperationException.class,
                () -> evidence.affectedVersions().add("v3"));
    }
}