
package com.neversolvetwice.issue.controller;

import com.neversolvetwice.issue.dto.CreateResolutionRequest;
import com.neversolvetwice.issue.dto.ResolutionResponse;
import com.neversolvetwice.issue.dto.SubmitVerificationRequest;
import com.neversolvetwice.issue.dto.VerificationResponse;
import com.neversolvetwice.issue.service.ResolutionService;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/resolutions")
public class ResolutionController {

    private final ResolutionService resolutionService;

    public ResolutionController(ResolutionService resolutionService) {
        this.resolutionService = resolutionService;
    }

    @PostMapping
    public ResponseEntity<ResolutionResponse> createResolution(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @Valid @RequestBody CreateResolutionRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        ResolutionResponse response = resolutionService.createResolution(
                organizationId,
                projectId,
                issueId,
                request,
                authenticatedUserId);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<Page<ResolutionResponse>> getIssueResolutions(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        Page<ResolutionResponse> responses = resolutionService.getIssueResolutions(
                organizationId,
                projectId,
                issueId,
                authenticatedUserId,
                page,
                size);

        return ResponseEntity.ok(responses);
    }

    @PostMapping("/{resolutionId}/submit-for-verification")
    public ResponseEntity<ResolutionResponse> submitForVerification(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @PathVariable UUID resolutionId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        ResolutionResponse response = resolutionService.submitForVerification(
                organizationId,
                projectId,
                issueId,
                resolutionId,
                authenticatedUserId);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/{resolutionId}/verifications")
    public ResponseEntity<ResolutionResponse> verifyResolution(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @PathVariable UUID resolutionId,
            @Valid @RequestBody SubmitVerificationRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        ResolutionResponse response = resolutionService.verifyResolution(
                organizationId,
                projectId,
                issueId,
                resolutionId,
                request,
                authenticatedUserId);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{resolutionId}/verifications")
    public ResponseEntity<List<VerificationResponse>> getVerifications(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @PathVariable UUID resolutionId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        List<VerificationResponse> responses = resolutionService.getVerifications(
                organizationId,
                projectId,
                issueId,
                resolutionId,
                authenticatedUserId);

        return ResponseEntity.ok(responses);
    }
}
