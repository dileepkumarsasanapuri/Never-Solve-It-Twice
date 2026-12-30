package com.neversolvetwice.issue.service;

import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.entity.Issue;
import com.neversolvetwice.issue.entity.IssueAnalysis;
import com.neversolvetwice.issue.repository.IssueAnalysisRepository;
import com.neversolvetwice.issue.repository.IssueRepository;
import com.neversolvetwice.issue.worker.config.AiWorkerProperties;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class IssueAnalysisLifecycleService {

    static final int MAX_LEASE_RECOVERIES = 3;

    private final IssueAnalysisRepository issueAnalysisRepository;
    private final IssueRepository issueRepository;
    private final AiWorkerProperties workerProperties;
    private final MeterRegistry meterRegistry;

    public IssueAnalysisLifecycleService(
            IssueAnalysisRepository issueAnalysisRepository,
            IssueRepository issueRepository,
            AiWorkerProperties workerProperties,
            MeterRegistry meterRegistry) {

        this.issueAnalysisRepository = issueAnalysisRepository;
        this.issueRepository = issueRepository;
        this.workerProperties = workerProperties;
        this.meterRegistry = meterRegistry;
    }

    private ClaimedIssueAnalysis createClaim(
            IssueAnalysis analysis,
            String provider,
            String model) {

        Issue issue = issueRepository
                .findByIdAndProjectIdAndOrganizationId(
                        analysis.getIssueId(),
                        analysis.getProjectId(),
                        analysis.getOrganizationId())
                .orElseThrow(() -> new IllegalStateException(
                        "Issue associated with analysis was not found."));

        IssueAnalysisInput input = new IssueAnalysisInput(
                issue.getTitle(),
                issue.getDescription(),
                issue.getComponent(),
                issue.getErrorSignature(),
                issue.getEnvironment(),
                issue.getAffectedVersion());

        UUID claimToken = UUID.randomUUID();
        Instant leaseExpiresAt = Instant.now()
                .plus(workerProperties.getLeaseDuration());

        analysis.start(
                provider,
                model,
                claimToken,
                leaseExpiresAt);

        issueAnalysisRepository.saveAndFlush(analysis);

        return new ClaimedIssueAnalysis(
                analysis.getId(),
                claimToken,
                analysis.getOrganizationId(),
                analysis.getProjectId(),
                analysis.getIssueId(),
                analysis.getRequestedBy(),
                input);
    }

    @Transactional
    public void complete(
            UUID analysisId,
            UUID claimToken,
            String serializedResult) {

        IssueAnalysis analysis = findAnalysis(analysisId);

        analysis.complete(claimToken, serializedResult);

        issueAnalysisRepository.saveAndFlush(analysis);
    }

    @Transactional
    public void fail(
            UUID analysisId,
            UUID claimToken,
            String errorCode,
            String errorMessage) {

        IssueAnalysis analysis = findAnalysis(analysisId);

        analysis.fail(claimToken, errorCode, errorMessage);

        issueAnalysisRepository.saveAndFlush(analysis);
    }

    private IssueAnalysis findAnalysis(UUID analysisId) {

        return issueAnalysisRepository.findById(analysisId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Issue analysis not found: " + analysisId));
    }

    @Transactional
    public Optional<ClaimedIssueAnalysis> claimNext(
            String provider,
            String model) {

        Instant now = Instant.now();

        int failedLeases = issueAnalysisRepository.failExpiredLeases(now, MAX_LEASE_RECOVERIES);
        if (failedLeases > 0) {
            meterRegistry.counter("nst.ai.analysis.lease.failed").increment(failedLeases);
        }

        int recoveredLeases = issueAnalysisRepository.recoverExpiredLeases(now, MAX_LEASE_RECOVERIES);
        if (recoveredLeases > 0) {
            meterRegistry.counter("nst.ai.analysis.lease.recovered").increment(recoveredLeases);
        }

        Optional<IssueAnalysis> nextAnalysis = issueAnalysisRepository.findNextQueuedForUpdateSkipLocked();

        return nextAnalysis.map(
                analysis -> createClaim(analysis, provider, model));
    }

    @Transactional
    public ClaimedIssueAnalysis claimById(
            UUID analysisId,
            String provider,
            String model) {

        IssueAnalysis analysis = findAnalysis(analysisId);

        return createClaim(analysis, provider, model);
    }

    @Transactional
    public void renewLease(UUID analysisId, UUID claimToken) {

        IssueAnalysis analysis = findAnalysis(analysisId);

        Instant newLeaseExpiresAt = Instant.now()
                .plus(workerProperties.getLeaseDuration());

        analysis.renewLease(claimToken, newLeaseExpiresAt);

        issueAnalysisRepository.saveAndFlush(analysis);
    }
}