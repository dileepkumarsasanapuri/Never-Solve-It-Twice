package com.neversolvetwice.issue.ai.service;

import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;

import com.neversolvetwice.issue.ai.model.InvestigationEvidence;
import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;

@Component
public class InvestigationEvidenceFactory {

    private final KnowledgeApplicabilityEvaluator applicabilityEvaluator;

    public InvestigationEvidenceFactory(
            KnowledgeApplicabilityEvaluator applicabilityEvaluator) {

        this.applicabilityEvaluator = Objects.requireNonNull(
                applicabilityEvaluator,
                "Applicability evaluator cannot be null.");
    }

    public InvestigationEvidence create(
            IssueAnalysisInput issue,
            KnowledgeSearchResult knowledge) {

        Objects.requireNonNull(issue, "Issue cannot be null.");
        Objects.requireNonNull(knowledge, "Knowledge cannot be null.");

        var assessment = applicabilityEvaluator.evaluate(issue, knowledge);

        return new InvestigationEvidence(
                knowledge.id(),
                knowledge.revision(),
                assessment.applicability(),
                assessment.reason(),
                knowledge.problem(),
                knowledge.symptoms(),
                knowledge.component(),
                knowledge.rootCause(),
                knowledge.resolutionSteps(),
                knowledge.preconditions(),
                immutableList(knowledge.affectedVersions()),
                knowledge.verification(),
                knowledge.limitations(),
                knowledge.rollback(),
                immutableList(knowledge.tags()));
    }

    private static List<String> immutableList(List<String> values) {
        return values == null ? List.of() : List.copyOf(values);
    }
}