package com.neversolvetwice.issue.ai.port;

import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.IssueAnalysisResult;

public interface ChatModelPort {

    IssueAnalysisResult analyze(IssueAnalysisInput input);

    String providerName();

    String modelName();

}