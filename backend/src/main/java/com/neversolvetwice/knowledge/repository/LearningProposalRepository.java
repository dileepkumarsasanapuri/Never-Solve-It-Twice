package com.neversolvetwice.knowledge.repository;

import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.jpa.repository.JpaRepository;

import com.neversolvetwice.knowledge.entity.LearningProposal;

public interface LearningProposalRepository
                extends JpaRepository<LearningProposal, UUID> {

        Optional<LearningProposal> findByIdAndOrganizationIdAndProjectId(
                        UUID id,
                        UUID organizationId,
                        UUID projectId);

        Page<LearningProposal> findAllByOrganizationIdAndProjectId(
                        UUID organizationId,
                        UUID projectId,
                        Pageable pageable);

        @Query("""
                        SELECT proposal
                        FROM LearningProposal proposal
                        WHERE proposal.organizationId = :organizationId
                          AND proposal.projectId = :projectId
                          AND proposal.lifecycleStatus = com.neversolvetwice.knowledge.entity.LearningLifecycleStatus.APPROVED
                          AND proposal.indexingStatus = com.neversolvetwice.knowledge.entity.LearningIndexingStatus.INDEXED
                          AND proposal.supersededByLearningId IS NULL
                          AND proposal.supersedesLearningId IS NULL
                          AND proposal.approvedRevision IS NOT NULL
                          AND proposal.revision = proposal.approvedRevision
                        """)
        Page<LearningProposal> findEligibleReplacementsByOrganizationIdAndProjectId(
                        @Param("organizationId") UUID organizationId,
                        @Param("projectId") UUID projectId,
                        Pageable pageable);

        boolean existsBySourceResolutionIdAndOrganizationIdAndProjectId(
                        UUID sourceResolutionId,
                        UUID organizationId,
                        UUID projectId);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("""
                        SELECT proposal
                        FROM LearningProposal proposal
                        WHERE proposal.id = :id
                          AND proposal.organizationId = :organizationId
                          AND proposal.projectId = :projectId
                        """)
        Optional<LearningProposal> findByIdAndOrganizationIdAndProjectIdForUpdate(
                        @Param("id") UUID id,
                        @Param("organizationId") UUID organizationId,
                        @Param("projectId") UUID projectId);
}