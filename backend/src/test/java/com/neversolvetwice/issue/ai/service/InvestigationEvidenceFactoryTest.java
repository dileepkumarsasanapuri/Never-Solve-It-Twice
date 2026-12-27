package com.neversolvetwice.issue.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.neversolvetwice.issue.ai.model.InvestigationEvidence;
import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.KnowledgeApplicability;
import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;

class InvestigationEvidenceFactoryTest {

    private InvestigationEvidenceFactory factory;

    @BeforeEach
    void setUp() {
        factory = new InvestigationEvidenceFactory(
                new KnowledgeApplicabilityEvaluator());
    }

    @Test
    void shouldMapKnowledgeAndApplicabilityIntoEvidence() {

        IssueAnalysisInput issue = issue(
                "Premium calculation",
                "1.2");

        KnowledgeSearchResult knowledge = knowledge(
                "Premium calculation",
                "1.2");

        InvestigationEvidence evidence = factory.create(
                issue,
                knowledge);

        assertEquals(knowledge.id(), evidence.learningId());
        assertEquals(knowledge.revision(), evidence.revision());

        assertEquals(
                KnowledgeApplicability.SUPPORTING,
                evidence.applicability());

        assertEquals(
                knowledge.problem(),
                evidence.problem());

        assertEquals(
                knowledge.symptoms(),
                evidence.symptoms());

        assertEquals(
                knowledge.component(),
                evidence.component());

        assertEquals(
                knowledge.rootCause(),
                evidence.rootCause());

        assertEquals(
                knowledge.resolutionSteps(),
                evidence.resolutionSteps());

        assertEquals(
                knowledge.preconditions(),
                evidence.preconditions());

        assertEquals(
                knowledge.affectedVersions(),
                evidence.affectedVersions());

        assertEquals(
                knowledge.verification(),
                evidence.verification());

        assertEquals(
                knowledge.limitations(),
                evidence.limitations());

        assertEquals(
                knowledge.rollback(),
                evidence.rollback());

        assertEquals(
                knowledge.tags(),
                evidence.tags());

        assertEquals(
                "Both the component and affected version match the historical knowledge.",
                evidence.applicabilityReason());
    }

    @Test
    void shouldPreserveRelatedApplicability() {

        IssueAnalysisInput issue = issue(
                "Premium calculation",
                "1.2");

        KnowledgeSearchResult knowledge = knowledge(
                "Payment processing",
                "1.2");

        InvestigationEvidence evidence = factory.create(
                issue,
                knowledge);

        assertEquals(
                KnowledgeApplicability.RELATED,
                evidence.applicability());
    }

    @Test
    void shouldPreserveNotApplicableClassification() {

        IssueAnalysisInput issue = issue(
                "Premium calculation",
                "2.0");

        KnowledgeSearchResult knowledge = knowledge(
                "Premium calculation",
                "1.2");

        InvestigationEvidence evidence = factory.create(
                issue,
                knowledge);

        assertEquals(
                KnowledgeApplicability.NOT_APPLICABLE,
                evidence.applicability());
    }

    @Test
    void shouldPreserveKnowledgeRevision() {

        IssueAnalysisInput issue = issue(
                "Premium calculation",
                "1.2");

        KnowledgeSearchResult knowledge = new KnowledgeSearchResult(
                UUID.randomUUID(),
                3,
                "Premium calculation",
                "Renewal premium is incorrect.",
                "premium-service",
                "Previous premium is added twice.",
                "Recalculate the renewal premium.",
                "Policy must be active.",
                List.of("1.2"),
                "Verified by regression tests.",
                "Applies only to renewal calculations.",
                "Revert the renewal calculation change.",
                List.of("renewal", "premium"),
                Instant.now());

        InvestigationEvidence evidence = factory.create(
                issue,
                knowledge);

        assertEquals(3, evidence.revision());
    }

    @Test
    void shouldCreateIndependentImmutableListSnapshots() {

        IssueAnalysisInput issue = issue(
                "Premium calculation",
                "1.2");

        List<String> mutableVersions = new ArrayList<>(List.of("1.2"));
        List<String> mutableTags = new ArrayList<>(List.of("renewal", "premium"));

        KnowledgeSearchResult knowledge = new KnowledgeSearchResult(
                UUID.randomUUID(),
                1,
                "Premium calculation",
                "Renewal premium is incorrectly calculated.",
                "Premium calculation",
                "Previous premium is added twice.",
                "Recalculate the renewal premium.",
                "Policy must be active.",
                mutableVersions,
                "Verified by regression tests.",
                "Applies only to renewal calculations.",
                "Revert the renewal calculation change.",
                mutableTags,
                Instant.now());

        InvestigationEvidence evidence = factory.create(
                issue,
                knowledge);

        mutableVersions.add("2.0");
        mutableTags.add("mutated");

        assertNotSame(
                knowledge.affectedVersions(),
                evidence.affectedVersions());

        assertNotSame(
                knowledge.tags(),
                evidence.tags());

        assertEquals(List.of("1.2"), evidence.affectedVersions());
        assertEquals(List.of("renewal", "premium"), evidence.tags());

        assertThrows(
                UnsupportedOperationException.class,
                () -> evidence.tags().add("new-tag"));

        assertThrows(
                UnsupportedOperationException.class,
                () -> evidence.affectedVersions().add("2.0"));
    }

    @Test
    void shouldRejectNullIssue() {

        assertThrows(
                NullPointerException.class,
                () -> factory.create(null, knowledge(
                        "Premium calculation",
                        "1.2")));
    }

    @Test
    void shouldRejectNullKnowledge() {

        assertThrows(
                NullPointerException.class,
                () -> factory.create(
                        issue("Premium calculation", "1.2"),
                        null));
    }

    private static IssueAnalysisInput issue(
            String component,
            String version) {

        return new IssueAnalysisInput(
                "Renewal premium is incorrect",
                "The renewal premium is cumulatively increasing.",
                component,
                "PREMIUM-001",
                "Production",
                version);
    }

    private static KnowledgeSearchResult knowledge(
            String component,
            String version) {

        return new KnowledgeSearchResult(
                UUID.randomUUID(),
                1,
                "Premium calculation",
                "Renewal premium is incorrectly calculated.",
                component,
                "Previous premium is added twice.",
                "Recalculate the renewal premium.",
                "Policy must be active.",
                List.of(version),
                "Verified by regression tests.",
                "Applies only to renewal calculations.",
                "Revert the renewal calculation change.",
                List.of("renewal", "premium"),
                Instant.now());
    }
}