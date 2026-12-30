package com.neversolvetwice.knowledge.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class KnowledgeRetrievalRepositoryTest {

    @Test
    void shouldStripInvestigationLabelsStopwordsAndOrJoinTokens() {
        String rawQuery = """
                Title: Incorrect premium calculation
                Description: Premium is calculated incorrectly during renewal.
                Component: Policy
                Error signature: PREMIUM_CALC_ERROR
                Environment: Production
                Affected version: 2.1
                """;

        String actual = KnowledgeRetrievalRepository.buildLexicalWebSearchQuery(rawQuery);

        assertEquals(
                "incorrect or premium or calculation or calculated or incorrectly or renewal "
                        + "or policy or premium_calc_error or production or 2.1",
                actual);
    }

    @Test
    void shouldOrJoinSimpleMultiWordQueriesAndDropOperators() {
        assertEquals(
                "premium or calculation",
                KnowledgeRetrievalRepository.buildLexicalWebSearchQuery("premium and or not calculation"));
    }

    @Test
    void shouldFallbackToTrimmedQueryWhenNoSearchableTermsRemain() {
        assertEquals(
                "the and or",
                KnowledgeRetrievalRepository.buildLexicalWebSearchQuery("  the and or  "));
    }
}
