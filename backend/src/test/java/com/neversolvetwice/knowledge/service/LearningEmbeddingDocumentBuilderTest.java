package com.neversolvetwice.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.neversolvetwice.knowledge.entity.LearningProposal;

class LearningEmbeddingDocumentBuilderTest {

    private final LearningEmbeddingDocumentBuilder builder =
            new LearningEmbeddingDocumentBuilder();

    @Test
    void buildShouldIncludeAllProposalFields() {
        LearningProposal proposal = createProposal();

        String document = builder.build(proposal);

        assertThat(document)
                .contains("Incorrect premium calculation")
                .contains("Premium is calculated incorrectly")
                .contains("Premium")
                .contains("Incorrect calculation rule")
                .contains("Corrected the calculation")
                .contains("Regression test passed")
                .contains("1.0")
                .contains("premium");
    }

    @Test
    void buildShouldProduceDeterministicOutput() {
        LearningProposal proposal = createProposal();

        String first = builder.build(proposal);
        String second = builder.build(proposal);

        assertThat(second).isEqualTo(first);
    }

    @Test
    void buildShouldHandleNullAndEmptyOptionalFields() {
        LearningProposal proposal = new LearningProposal(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Problem",
                "Symptoms",
                "Component",
                "Root cause",
                "Resolution",
                null,
                new String[0],
                "Verified",
                null,
                null,
                new String[0]);

        String document = builder.build(proposal);

        assertThat(document)
                .contains("Preconditions:\nNot specified")
                .contains("Affected versions:\nNot specified")
                .contains("Limitations:\nNot specified")
                .contains("Rollback:\nNot specified")
                .contains("Tags:\nNot specified");
    }

    @Test
    void buildShouldIgnoreBlankArrayElements() {
        LearningProposal proposal = new LearningProposal(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Problem",
                "Symptoms",
                "Component",
                "Root cause",
                "Resolution",
                null,
                new String[] { "1.0", " ", null, "2.0" },
                "Verified",
                null,
                null,
                new String[] { "premium", "", null, "policy" });

        String document = builder.build(proposal);

        assertThat(document)
                .contains("Affected versions:\n1.0, 2.0")
                .contains("Tags:\npremium, policy");
    }

    @Test
    void buildShouldRejectNullProposal() {
        assertThatThrownBy(() -> builder.build(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("Learning proposal is required");
    }

    private LearningProposal createProposal() {
        return new LearningProposal(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Incorrect premium calculation",
                "Premium is calculated incorrectly",
                "Premium",
                "Incorrect calculation rule",
                "Corrected the calculation",
                "Policy must be active",
                new String[] { "1.0" },
                "Regression test passed",
                "Legacy policies may differ",
                "Restore previous calculation rule",
                new String[] { "premium" });
    }
}