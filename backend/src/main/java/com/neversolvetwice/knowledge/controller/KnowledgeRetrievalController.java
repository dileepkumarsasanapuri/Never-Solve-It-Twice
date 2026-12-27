
package com.neversolvetwice.knowledge.controller;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;
import com.neversolvetwice.knowledge.dto.LearningDetailResponse;
import com.neversolvetwice.knowledge.service.KnowledgeRetrievalService;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/projects/{projectId}/learnings")
public class KnowledgeRetrievalController {

    private final KnowledgeRetrievalService knowledgeRetrievalService;

    public KnowledgeRetrievalController(
            KnowledgeRetrievalService knowledgeRetrievalService) {
        this.knowledgeRetrievalService = knowledgeRetrievalService;
    }

    @GetMapping
    public ResponseEntity<Page<KnowledgeSearchResult>> getLearnings(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String component,
            @RequestParam(required = false) String tag,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        Page<KnowledgeSearchResult> response;

        if (q == null || q.isBlank()) {
            response = knowledgeRetrievalService.browse(
                    organizationId,
                    projectId,
                    authenticatedUserId,
                    component,
                    tag,
                    page,
                    size);
        } else {
            response = knowledgeRetrievalService.search(
                    organizationId,
                    projectId,
                    authenticatedUserId,
                    q,
                    component,
                    tag,
                    page,
                    size);
        }

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{learningId}")
    public ResponseEntity<LearningDetailResponse> getLearningById(
            @PathVariable UUID organizationId,
            @PathVariable UUID projectId,
            @PathVariable UUID learningId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        LearningDetailResponse response = knowledgeRetrievalService.findById(
                organizationId,
                projectId,
                authenticatedUserId,
                learningId);

        return ResponseEntity.ok(response);
    }
}
