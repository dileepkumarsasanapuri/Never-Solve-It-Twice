package com.neversolvetwice.knowledge.controller;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import com.neversolvetwice.knowledge.dto.UpdateLearningProposalRequest;
import com.neversolvetwice.knowledge.dto.CreateLearningProposalRequest;
import com.neversolvetwice.knowledge.dto.LearningProposalResponse;
import com.neversolvetwice.knowledge.dto.LearningReviewRequest;
import com.neversolvetwice.knowledge.service.LearningProposalService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import com.neversolvetwice.knowledge.dto.LearningReviewResponse;
import com.neversolvetwice.knowledge.dto.SupersedeLearningProposalRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/projects/{projectId}/learning-proposals")
public class LearningProposalController {

    private final LearningProposalService learningProposalService;

    public LearningProposalController(
            LearningProposalService learningProposalService) {
        this.learningProposalService = learningProposalService;
    }

    @GetMapping
    public ResponseEntity<Page<LearningProposalResponse>> getProposals(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "false") boolean eligibleForSupersede,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        Page<LearningProposalResponse> response = learningProposalService.getProposals(
                organizationId,
                projectId,
                authenticatedUserId,
                page,
                size,
                eligibleForSupersede);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{proposalId}")
    public ResponseEntity<LearningProposalResponse> getProposal(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.getProposal(
                organizationId,
                projectId,
                proposalId,
                authenticatedUserId);

        return ResponseEntity.ok()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    @PostMapping
    public ResponseEntity<LearningProposalResponse> createProposal(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @Valid @RequestBody CreateLearningProposalRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.createProposal(
                organizationId,
                projectId,
                request,
                authenticatedUserId);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @PatchMapping("/{proposalId}")
    public ResponseEntity<LearningProposalResponse> updateProposal(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @Valid @RequestBody UpdateLearningProposalRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        long expectedVersion = parseIfMatchVersion(ifMatch);

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.updateProposal(
                organizationId,
                projectId,
                proposalId,
                request,
                authenticatedUserId,
                expectedVersion);

        return ResponseEntity.ok()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    @PostMapping("/{proposalId}/submit")
    public ResponseEntity<LearningProposalResponse> submitProposal(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.submitProposal(
                organizationId,
                projectId,
                proposalId,
                authenticatedUserId);

        return ResponseEntity.ok()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    @PostMapping("/{proposalId}/request-changes")
    public ResponseEntity<LearningProposalResponse> requestChanges(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @Valid @RequestBody LearningReviewRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        long expectedVersion = parseIfMatchVersion(ifMatch);
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.requestChanges(
                organizationId,
                projectId,
                proposalId,
                request,
                authenticatedUserId,
                expectedVersion);

        return ResponseEntity.ok()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    @PostMapping("/{proposalId}/reject")
    public ResponseEntity<LearningProposalResponse> rejectProposal(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @Valid @RequestBody LearningReviewRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        long expectedVersion = parseIfMatchVersion(ifMatch);
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.rejectProposal(
                organizationId,
                projectId,
                proposalId,
                request,
                authenticatedUserId,
                expectedVersion);

        return ResponseEntity.ok()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    @GetMapping("/{proposalId}/reviews")
    public ResponseEntity<List<LearningReviewResponse>> getReviewHistory(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        List<LearningReviewResponse> response = learningProposalService.getReviewHistory(
                organizationId,
                projectId,
                proposalId,
                authenticatedUserId);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/{proposalId}/approve")
    public ResponseEntity<LearningProposalResponse> approveProposal(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @Valid @RequestBody LearningReviewRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        long expectedVersion = parseIfMatchVersion(ifMatch);
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.approveProposal(
                organizationId,
                projectId,
                proposalId,
                request,
                authenticatedUserId,
                expectedVersion);

        return ResponseEntity.accepted()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    @PostMapping("/{proposalId}/revoke")
    public ResponseEntity<LearningProposalResponse> revokeProposal(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @Valid @RequestBody LearningReviewRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        long expectedVersion = parseIfMatchVersion(ifMatch);
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.revokeProposal(
                organizationId,
                projectId,
                proposalId,
                request,
                authenticatedUserId,
                expectedVersion);

        return ResponseEntity.ok()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    @PostMapping("/{proposalId}/retry-indexing")
    public ResponseEntity<LearningProposalResponse> retryIndexing(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        long expectedVersion = parseIfMatchVersion(ifMatch);
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.retryIndexing(
                organizationId,
                projectId,
                proposalId,
                authenticatedUserId,
                expectedVersion);

        return ResponseEntity.accepted()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    @PostMapping("/{proposalId}/reindex")
    public ResponseEntity<LearningProposalResponse> reindexLearning(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        long expectedVersion = parseIfMatchVersion(ifMatch);
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.reindexApprovedLearning(
                organizationId,
                projectId,
                proposalId,
                authenticatedUserId,
                expectedVersion);

        return ResponseEntity.accepted()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    @PostMapping("/{proposalId}/supersede")
    public ResponseEntity<LearningProposalResponse> supersedeProposal(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @Valid @RequestBody SupersedeLearningProposalRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        long expectedVersion = parseIfMatchVersion(ifMatch);
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningProposalResponse response = learningProposalService.supersedeProposal(
                organizationId,
                projectId,
                proposalId,
                request,
                authenticatedUserId,
                expectedVersion);

        return ResponseEntity.ok()
                .header("ETag", "\"" + response.version() + "\"")
                .body(response);
    }

    private long parseIfMatchVersion(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.PRECONDITION_REQUIRED,
                    "The If-Match header is required.");
        }

        try {
            String versionValue = ifMatch.trim();

            if (versionValue.startsWith("W/")) {
                throw new NumberFormatException();
            }

            if (versionValue.length() > 1
                    && versionValue.startsWith("\"")
                    && versionValue.endsWith("\"")) {
                versionValue = versionValue.substring(1, versionValue.length() - 1);
            }

            long expectedVersion = Long.parseLong(versionValue);

            if (expectedVersion < 0) {
                throw new NumberFormatException();
            }

            return expectedVersion;
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "If-Match must contain a valid non-negative proposal version.");
        }
    }
}