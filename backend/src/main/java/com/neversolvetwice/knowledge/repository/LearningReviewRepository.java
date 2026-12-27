
package com.neversolvetwice.knowledge.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.neversolvetwice.knowledge.entity.LearningReview;

public interface LearningReviewRepository
        extends JpaRepository<LearningReview, UUID> {

    List<LearningReview> findAllByLearningIdOrderByCreatedAtDesc(
            UUID learningId);

    List<LearningReview> findAllByLearningIdAndProjectIdAndOrganizationIdOrderByCreatedAtDesc(
            UUID learningId,
            UUID projectId,
            UUID organizationId);
}
