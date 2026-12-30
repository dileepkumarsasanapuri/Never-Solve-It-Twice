package com.neversolvetwice.issue.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.KnowledgeApplicability;
import com.neversolvetwice.issue.ai.model.KnowledgeApplicabilityAssessment;
import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;

class KnowledgeApplicabilityEvaluatorTest {

    private KnowledgeApplicabilityEvaluator evaluator;

    @BeforeEach
    void setUp() {
        evaluator = new KnowledgeApplicabilityEvaluator();
    }

    @Test
    void shouldClassifyMatchingComponentAndVersionAsSupporting() {

        KnowledgeApplicabilityAssessment result = evaluator.evaluate(
                issue("Policy", "v1"),
                knowledge("Policy", List.of("v1", "v2")));

        assertEquals(KnowledgeApplicability.SUPPORTING,
                result.applicability());
    }

    @Test
    void shouldIgnoreCaseAndSurroundingWhitespace() {

        KnowledgeApplicabilityAssessment result = evaluator.evaluate(
                issue(" policy ", " V1 "),
                knowledge("POLICY", List.of("v1")));

        assertEquals(KnowledgeApplicability.SUPPORTING,
                result.applicability());
    }

    @Test
    void shouldClassifyDifferentComponentAsRelated() {

        KnowledgeApplicabilityAssessment result = evaluator.evaluate(
                issue("Billing", "v1"),
                knowledge("Policy", List.of("v1")));

        assertEquals(KnowledgeApplicability.RELATED,
                result.applicability());
    }

    @Test
    void shouldClassifyVersionMismatchAsNotApplicable() {

        KnowledgeApplicabilityAssessment result = evaluator.evaluate(
                issue("Policy", "v3"),
                knowledge("Policy", List.of("v1", "v2")));

        assertEquals(KnowledgeApplicability.NOT_APPLICABLE,
                result.applicability());
    }

    @Test
    void shouldReturnUnknownWhenIssueVersionIsMissing() {

        KnowledgeApplicabilityAssessment result = evaluator.evaluate(
                issue("Policy", null),
                knowledge("Policy", List.of("v1")));

        assertEquals(KnowledgeApplicability.UNKNOWN,
                result.applicability());
    }

    @Test
    void shouldTreatEmptyAffectedVersionsAsUnrestricted() {

        KnowledgeApplicabilityAssessment result = evaluator.evaluate(
                issue("Policy", "v99"),
                knowledge("Policy", List.of()));

        assertEquals(KnowledgeApplicability.SUPPORTING,
                result.applicability());
    }

    @Test
    void shouldReturnUnknownWhenComponentInformationIsMissing() {

        KnowledgeApplicabilityAssessment result = evaluator.evaluate(
                issue(null, "v1"),
                knowledge("Policy", List.of("v1")));

        assertEquals(KnowledgeApplicability.UNKNOWN,
                result.applicability());
    }

    @Test
    void shouldMatchVersionWithOrWithoutLeadingVPrefix() {

        KnowledgeApplicabilityAssessment withPrefix = evaluator.evaluate(
                issue("Policy", "v2.1"),
                knowledge("Policy", List.of("2.1")));

        KnowledgeApplicabilityAssessment withoutPrefix = evaluator.evaluate(
                issue("Policy", "2.1"),
                knowledge("Policy", List.of("V2.1")));

        KnowledgeApplicabilityAssessment nonVersionWord = evaluator.evaluate(
                issue("Policy", "vista"),
                knowledge("Policy", List.of("ista")));

        assertEquals(KnowledgeApplicability.SUPPORTING, withPrefix.applicability());
        assertEquals(KnowledgeApplicability.SUPPORTING, withoutPrefix.applicability());
        assertEquals(KnowledgeApplicability.NOT_APPLICABLE, nonVersionWord.applicability());
    }

    @Test
    void shouldPreserveAnExplanationForEveryDecision() {

        KnowledgeApplicabilityAssessment result = evaluator.evaluate(
                issue("Policy", "v3"),
                knowledge("Policy", List.of("v1")));

        assertEquals(
                KnowledgeApplicability.NOT_APPLICABLE,
                result.applicability());

        assertEquals(
                true,
                result.reason().contains("version"));
    }

    private IssueAnalysisInput issue(
            String component,
            String version) {

        return new IssueAnalysisInput(
                "Incorrect premium calculation",
                "Renewal premium is calculated incorrectly.",
                component,
                null,
                "Production",
                version);
    }

    private KnowledgeSearchResult knowledge(
            String component,
            List<String> affectedVersions) {

        return new KnowledgeSearchResult(
                UUID.randomUUID(),
                1,
                "Incorrect premium calculation",
                "Renewal premium increases cumulatively.",
                component,
                "Previous premium is added to revised premium.",
                "Recalculate independently.",
                null,
                affectedVersions,
                "Verified",
                null,
                null,
                List.of("premium"),
                Instant.now());
    }
}