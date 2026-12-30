package com.neversolvetwice.issue.repository;

import com.neversolvetwice.issue.entity.Resolution;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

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

        Page<Resolution> findAllByIssueIdAndProjectIdAndOrganizationId(
                        UUID issueId,
                        UUID projectId,
                        UUID organizationId,
                        Pageable pageable);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        Optional<Resolution> findForVerificationByIdAndIssueIdAndProjectIdAndOrganizationId(
                        UUID id,
                        UUID issueId,
                        UUID projectId,
                        UUID organizationId);
}