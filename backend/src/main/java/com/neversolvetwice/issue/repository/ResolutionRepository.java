package com.neversolvetwice.issue.repository;

import com.neversolvetwice.issue.entity.Resolution;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResolutionRepository extends JpaRepository<Resolution, UUID> {

        Optional<Resolution> findByIdAndProjectIdAndOrganizationId(
                        UUID id,
                        UUID projectId,
                        UUID organizationId);

        Optional<Resolution> findByIdAndIssueIdAndProjectIdAndOrganizationId(
                        UUID id,
                        UUID issueId,
                        UUID projectId,
                        UUID organizationId);

        List<Resolution> findAllByIssueIdAndProjectIdAndOrganizationIdOrderByCreatedAtDesc(
                        UUID issueId,
                        UUID projectId,
                        UUID organizationId);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        Optional<Resolution> findForVerificationByIdAndIssueIdAndProjectIdAndOrganizationId(
                        UUID id,
                        UUID issueId,
                        UUID projectId,
                        UUID organizationId);
}