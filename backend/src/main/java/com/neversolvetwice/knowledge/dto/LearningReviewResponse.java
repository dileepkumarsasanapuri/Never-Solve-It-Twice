package com.neversolvetwice.knowledge.dto;

import java.time.Instant;
import java.util.UUID;

import com.neversolvetwice.knowledge.entity.LearningReview;
import com.neversolvetwice.knowledge.entity.LearningReviewAction;

public record LearningReviewResponse(

        UUID id,

        UUID learningId,

        UUID reviewerId,

        LearningReviewAction action,

        String comments,

        int proposalRevision,

        Instant createdAt

) {

    public static LearningReviewResponse from(LearningReview review) {
        return new LearningReviewResponse(
                review.getId(),
                review.getLearningId(),
                review.getReviewerId(),
                review.getAction(),
                review.getComments(),
                review.getProposalRevision(),
                review.getCreatedAt());
    }
}