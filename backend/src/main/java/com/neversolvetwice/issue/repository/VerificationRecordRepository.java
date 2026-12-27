package com.neversolvetwice.issue.repository;

import com.neversolvetwice.issue.entity.VerificationOutcome;
import com.neversolvetwice.issue.entity.VerificationRecord;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.UUID;

public interface VerificationRecordRepository
                extends Repository<VerificationRecord, UUID> {

        VerificationRecord save(VerificationRecord record);

        List<VerificationRecord> findAllByResolutionIdAndProjectIdAndOrganizationIdOrderByVerifiedAtDesc(
                        UUID resolutionId,
                        UUID projectId,
                        UUID organizationId);

        boolean existsByResolutionIdAndProjectIdAndOrganizationIdAndOutcome(
                        UUID resolutionId,
                        UUID projectId,
                        UUID organizationId,
                        VerificationOutcome outcome);
}