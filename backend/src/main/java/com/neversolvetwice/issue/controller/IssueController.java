
package com.neversolvetwice.issue.controller;

import com.neversolvetwice.issue.dto.CreateIssueRequest;
import com.neversolvetwice.issue.dto.IssueResponse;
import com.neversolvetwice.issue.service.IssueService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/projects/{projectId}/issues")
public class IssueController {

    private final IssueService issueService;

    public IssueController(IssueService issueService) {
        this.issueService = issueService;
    }

    @PostMapping
    public ResponseEntity<IssueResponse> createIssue(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @Valid @RequestBody CreateIssueRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        IssueResponse response = issueService.createIssue(
                organizationId,
                projectId,
                request,
                authenticatedUserId);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping
    public ResponseEntity<List<IssueResponse>> getProjectIssues(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        List<IssueResponse> response = issueService.getProjectIssues(
                organizationId,
                projectId,
                authenticatedUserId);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{issueId}")
    public ResponseEntity<IssueResponse> getIssue(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        IssueResponse response = issueService.getIssue(
                organizationId,
                projectId,
                issueId,
                authenticatedUserId);

        return ResponseEntity.ok(response);
    }
}
