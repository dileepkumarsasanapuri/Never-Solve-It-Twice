package com.neversolvetwice.issue.ai.service;

import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;

import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.KnowledgeApplicability;
import com.neversolvetwice.issue.ai.model.KnowledgeApplicabilityAssessment;
import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;

@Component
public class KnowledgeApplicabilityEvaluator {

    public KnowledgeApplicabilityAssessment evaluate(
            IssueAnalysisInput issue,
            KnowledgeSearchResult knowledge) {

        Objects.requireNonNull(issue, "Issue cannot be null.");
        Objects.requireNonNull(knowledge, "Knowledge cannot be null.");

        String issueComponent = normalize(issue.component());
        String knowledgeComponent = normalize(knowledge.component());

        if (issueComponent == null || knowledgeComponent == null) {
            return assessment(
                    KnowledgeApplicability.UNKNOWN,
                    "Component information is incomplete; applicability cannot be established.");
        }

        if (!issueComponent.equalsIgnoreCase(knowledgeComponent)) {
            return assessment(
                    KnowledgeApplicability.RELATED,
                    "The issue and historical knowledge refer to different components.");
        }

        List<String> affectedVersions = knowledge.affectedVersions() == null
                ? List.of()
                : knowledge.affectedVersions();

        if (affectedVersions.isEmpty()) {
            return assessment(
                    KnowledgeApplicability.SUPPORTING,
                    "The components match and the historical knowledge has no version restriction.");
        }

        String issueVersion = normalize(issue.affectedVersion());

        if (issueVersion == null) {
            return assessment(
                    KnowledgeApplicability.UNKNOWN,
                    "The components match, but the issue version is unavailable and the historical knowledge specifies affected versions.");
        }

        String normalizedIssueVersion = normalizeVersion(issueVersion);

        boolean versionMatches = affectedVersions.stream()
                .filter(Objects::nonNull)
                .map(KnowledgeApplicabilityEvaluator::normalizeVersion)
                .filter(Objects::nonNull)
                .anyMatch(version -> version.equalsIgnoreCase(normalizedIssueVersion));

        if (versionMatches) {
            return assessment(
                    KnowledgeApplicability.SUPPORTING,
                    "Both the component and affected version match the historical knowledge.");
        }

        return assessment(
                KnowledgeApplicability.NOT_APPLICABLE,
                "The component matches, but the issue version is outside the historical knowledge's affected versions.");
    }

    private static KnowledgeApplicabilityAssessment assessment(
            KnowledgeApplicability applicability,
            String reason) {

        return new KnowledgeApplicabilityAssessment(
                applicability,
                reason);
    }

    private static String normalizeVersion(String value) {
        String normalized = normalize(value);

        if (normalized == null) {
            return null;
        }

        if (normalized.length() >= 2
                && (normalized.charAt(0) == 'v' || normalized.charAt(0) == 'V')
                && Character.isDigit(normalized.charAt(1))) {
            return normalized.substring(1);
        }

        return normalized;
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}