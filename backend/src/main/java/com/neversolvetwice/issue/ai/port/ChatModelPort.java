package com.neversolvetwice.issue.ai.port;

import java.util.List;

import com.neversolvetwice.issue.ai.model.InvestigationEvidence;
import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.IssueAnalysisResult;

public interface ChatModelPort {

    IssueAnalysisResult analyze(IssueAnalysisInput input);

    default IssueAnalysisResult analyze(
            IssueAnalysisInput input,
            List<InvestigationEvidence> evidence) {

        if (evidence == null) {
            throw new NullPointerException("Investigation evidence cannot be null.");
        }

        return analyze(input);
    }

    String providerName();

    String modelName();
}