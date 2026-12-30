package com.neversolvetwice.knowledge.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.neversolvetwice.knowledge.entity.LearningIndexingStatus;
import com.neversolvetwice.knowledge.entity.LearningLifecycleStatus;
import com.neversolvetwice.knowledge.entity.LearningProposal;

public record LearningProposalResponse(

        UUID id,

        UUID organizationId,

        UUID projectId,

        UUID sourceResolutionId,

        UUID proposerId,

        String problem,

        String symptoms,

        String component,

        String rootCause,

        String resolutionSteps,

        String preconditions,

        List<String> affectedVersions,

        String verification,

        String limitations,

        String rollback,

        List<String> tags,

        LearningLifecycleStatus lifecycleStatus,

        LearningIndexingStatus indexingStatus,

        int revision,

        long version,

        UUID supersedesLearningId,

        UUID supersededByLearningId,

        Instant createdAt,

        Instant updatedAt

) {

    public static LearningProposalResponse from(LearningProposal proposal) {

        return new LearningProposalResponse(
                proposal.getId(),
                proposal.getOrganizationId(),
                proposal.getProjectId(),
                proposal.getSourceResolutionId(),
                proposal.getProposerId(),
                proposal.getProblem(),
                proposal.getSymptoms(),
                proposal.getComponent(),
                proposal.getRootCause(),
                proposal.getResolutionSteps(),
                proposal.getPreconditions(),
                List.of(proposal.getAffectedVersions()),
                proposal.getVerification(),
                proposal.getLimitations(),
                proposal.getRollback(),
                List.of(proposal.getTags()),
                proposal.getLifecycleStatus(),
                proposal.getIndexingStatus(),
                proposal.getRevision(),
                proposal.getVersion(),
                proposal.getSupersedesLearningId(),
                proposal.getSupersededByLearningId(),
                proposal.getCreatedAt(),
                proposal.getUpdatedAt());
    }
}