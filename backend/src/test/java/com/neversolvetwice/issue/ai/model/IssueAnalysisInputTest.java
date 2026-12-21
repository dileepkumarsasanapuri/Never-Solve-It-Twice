package com.neversolvetwice.issue.ai.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IssueAnalysisInputTest {

    @Test
    void shouldCreateInputWithValidValues() {
        IssueAnalysisInput input = new IssueAnalysisInput(
                "  Incorrect premium calculation  ",
                "  Premium is calculated incorrectly.  ",
                "Policy",
                "PREMIUM_CALC_ERROR",
                "Production",
                "2.1");

        assertEquals("Incorrect premium calculation", input.title());
        assertEquals(
                "Premium is calculated incorrectly.",
                input.description());
        assertEquals("Policy", input.component());
        assertEquals("PREMIUM_CALC_ERROR", input.errorSignature());
        assertEquals("Production", input.environment());
        assertEquals("2.1", input.affectedVersion());
    }

    @Test
    void shouldRejectNullTitle() {
        assertThrows(
                NullPointerException.class,
                () -> new IssueAnalysisInput(
                        null, "Valid description", null, null, null, null));
    }

    @Test
    void shouldRejectNullDescription() {
        assertThrows(
                NullPointerException.class,
                () -> new IssueAnalysisInput(
                        "Valid title", null, null, null, null, null));
    }

    @Test
    void shouldRejectBlankTitle() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueAnalysisInput(
                        "   ", "Valid description", null, null, null, null));
    }

    @Test
    void shouldRejectBlankDescription() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueAnalysisInput(
                        "Valid title", "   ", null, null, null, null));
    }
}