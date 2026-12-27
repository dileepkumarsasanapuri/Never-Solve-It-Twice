package com.neversolvetwice.issue.ai.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class IssueInvestigationReportTest {

    @Test
    void createShouldUseCurrentSchemaVersion() {
        IssueAnalysisReportFixture fixture = fixture();

        IssueInvestigationReport report = IssueInvestigationReport.create(
                fixture.analysis(),
                KnowledgeRetrievalMode.HYBRID,
                fixture.evidence());

        assertEquals(
                IssueInvestigationReport.CURRENT_SCHEMA_VERSION,
                report.schemaVersion());

        assertEquals(fixture.analysis(), report.analysis());
        assertEquals(KnowledgeRetrievalMode.HYBRID, report.retrievalMode());
        assertEquals(fixture.evidence(), report.evidence());
    }

    @Test
    void shouldAllowEmptyEvidence() {
        IssueAnalysisReportFixture fixture = fixture();

        IssueInvestigationReport report = IssueInvestigationReport.create(
                fixture.analysis(),
                KnowledgeRetrievalMode.LEXICAL,
                List.of());

        assertTrue(report.evidence().isEmpty());
        assertEquals(KnowledgeRetrievalMode.LEXICAL, report.retrievalMode());
    }

    @Test
    void shouldRejectInvalidSchemaVersion() {
        IssueAnalysisReportFixture fixture = fixture();

        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueInvestigationReport(
                        0,
                        fixture.analysis(),
                        KnowledgeRetrievalMode.HYBRID,
                        fixture.evidence()));
    }

    @Test
    void shouldRejectNullAnalysis() {
        assertThrows(
                NullPointerException.class,
                () -> IssueInvestigationReport.create(
                        null,
                        KnowledgeRetrievalMode.HYBRID,
                        List.of()));
    }

    @Test
    void shouldRejectNullRetrievalMode() {
        IssueAnalysisReportFixture fixture = fixture();

        assertThrows(
                NullPointerException.class,
                () -> IssueInvestigationReport.create(
                        fixture.analysis(),
                        null,
                        fixture.evidence()));
    }

    @Test
    void shouldRejectNullEvidence() {
        IssueAnalysisReportFixture fixture = fixture();

        assertThrows(
                NullPointerException.class,
                () -> IssueInvestigationReport.create(
                        fixture.analysis(),
                        KnowledgeRetrievalMode.HYBRID,
                        null));
    }

    @Test
    void shouldDefensivelyCopyEvidence() {
        IssueAnalysisReportFixture fixture = fixture();
        List<InvestigationEvidence> mutableEvidence = new ArrayList<>(fixture.evidence());

        IssueInvestigationReport report = IssueInvestigationReport.create(
                fixture.analysis(),
                KnowledgeRetrievalMode.HYBRID,
                mutableEvidence);

        mutableEvidence.clear();

        assertEquals(1, report.evidence().size());

        assertThrows(
                UnsupportedOperationException.class,
                () -> report.evidence().clear());
    }

    private IssueAnalysisReportFixture fixture() {
        IssueAnalysisResult analysis = new IssueAnalysisResult(
                "Renewal premium is calculated incorrectly.",
                "Previous premium is being added again.",
                List.of("Incorrect renewal calculation"),
                List.of("Inspect renewal calculation logic"),
                List.of("Recalculate premium independently"),
                0.85);

        InvestigationEvidence evidence = new InvestigationEvidence(
                UUID.randomUUID(),
                2,
                KnowledgeApplicability.SUPPORTING,
                "The component and affected version match.",
                "Incorrect renewal premium",
                "Premium increases unexpectedly during renewal.",
                "premium-calculation",
                "Previous premium is added to the revised premium.",
                "Recalculate using current policy terms.",
                null,
                List.of("1.0", "1.1"),
                "Verified by regression tests.",
                null,
                null,
                List.of("renewal", "premium"));

        return new IssueAnalysisReportFixture(
                analysis,
                List.of(evidence));
    }

    private record IssueAnalysisReportFixture(
            IssueAnalysisResult analysis,
            List<InvestigationEvidence> evidence) {
    }
}