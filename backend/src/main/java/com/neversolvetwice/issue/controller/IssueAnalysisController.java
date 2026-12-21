
package com.neversolvetwice.issue.controller;

import com.neversolvetwice.issue.dto.IssueAnalysisResponse;
import com.neversolvetwice.issue.service.IssueAnalysisService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/analyses")
public class IssueAnalysisController {

    private final IssueAnalysisService issueAnalysisService;

    public IssueAnalysisController(
            IssueAnalysisService issueAnalysisService) {
        this.issueAnalysisService = issueAnalysisService;
    }

    @PostMapping
    public ResponseEntity<IssueAnalysisResponse> requestAnalysis(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        IssueAnalysisResponse response = issueAnalysisService.requestAnalysis(
                organizationId,
                projectId,
                issueId,
                authenticatedUserId);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping
    public ResponseEntity<List<IssueAnalysisResponse>> getAnalysisHistory(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        List<IssueAnalysisResponse> response = issueAnalysisService.getAnalysisHistory(
                organizationId,
                projectId,
                issueId,
                authenticatedUserId);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{analysisId}")
    public ResponseEntity<IssueAnalysisResponse> getAnalysis(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @PathVariable UUID analysisId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        IssueAnalysisResponse response = issueAnalysisService.getAnalysis(
                organizationId,
                projectId,
                issueId,
                analysisId,
                authenticatedUserId);

        return ResponseEntity.ok(response);
    }
}
