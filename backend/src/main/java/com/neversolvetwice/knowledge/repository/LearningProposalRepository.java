package com.neversolvetwice.knowledge.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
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

        List<LearningProposal> findAllByOrganizationIdAndProjectIdOrderByCreatedAtDesc(
                        UUID organizationId,
                        UUID projectId);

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