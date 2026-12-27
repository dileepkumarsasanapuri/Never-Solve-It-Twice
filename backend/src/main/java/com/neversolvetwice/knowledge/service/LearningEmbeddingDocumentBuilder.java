package com.neversolvetwice.knowledge.service;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.neversolvetwice.knowledge.entity.LearningProposal;

@Component
public class LearningEmbeddingDocumentBuilder {

    public String build(LearningProposal proposal) {
        Objects.requireNonNull(proposal, "Learning proposal is required.");

        return """
                Problem:
                %s

                Symptoms:
                %s

                Component:
                %s

                Root cause:
                %s

                Resolution steps:
                %s

                Preconditions:
                %s

                Affected versions:
                %s

                Verification:
                %s

                Limitations:
                %s

                Rollback:
                %s

                Tags:
                %s
                """.formatted(
                value(proposal.getProblem()),
                value(proposal.getSymptoms()),
                value(proposal.getComponent()),
                value(proposal.getRootCause()),
                value(proposal.getResolutionSteps()),
                value(proposal.getPreconditions()),
                values(proposal.getAffectedVersions()),
                value(proposal.getVerification()),
                value(proposal.getLimitations()),
                value(proposal.getRollback()),
                values(proposal.getTags()));
    }

    private String value(String value) {
        return value == null || value.isBlank() ? "Not specified" : value.trim();
    }

    private String values(String[] values) {
        if (values == null || values.length == 0) {
            return "Not specified";
        }

        return Arrays.stream(values)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.joining(", "));
    }
}