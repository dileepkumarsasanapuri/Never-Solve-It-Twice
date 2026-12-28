package com.neversolvetwice.organization.controller;

import com.neversolvetwice.organization.dto.AddOrganizationMemberRequest;
import com.neversolvetwice.organization.dto.CreateOrganizationRequest;
import com.neversolvetwice.organization.dto.OrganizationMemberResponse;
import com.neversolvetwice.organization.dto.OrganizationResponse;
import com.neversolvetwice.organization.dto.OrganizationSummaryResponse;
import com.neversolvetwice.organization.service.OrganizationQueryService;
import com.neversolvetwice.organization.service.OrganizationService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations")
public class OrganizationController {

    private final OrganizationService organizationService;
    private final OrganizationQueryService organizationQueryService;

    public OrganizationController(
            OrganizationService organizationService,
            OrganizationQueryService organizationQueryService) {
        this.organizationService = organizationService;
        this.organizationQueryService = organizationQueryService;
    }

    @PostMapping
    public ResponseEntity<OrganizationResponse> createOrganization(
            @Valid @RequestBody CreateOrganizationRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        OrganizationResponse response = organizationService.createOrganization(
                request,
                authenticatedUserId);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<OrganizationSummaryResponse>> getOrganizations(
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        List<OrganizationSummaryResponse> organizations = organizationQueryService.getOrganizationsForUser(
                authenticatedUserId);

        return ResponseEntity.ok(organizations);
    }

    @PostMapping("/{organizationId}/members")
    public ResponseEntity<OrganizationMemberResponse> addOrganizationMember(
            @PathVariable UUID organizationId,
            @Valid @RequestBody AddOrganizationMemberRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        OrganizationMemberResponse response = organizationService.addMember(
                organizationId,
                request,
                authenticatedUserId);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{organizationId}/members")
    public ResponseEntity<List<OrganizationMemberResponse>> getOrganizationMembers(
            @PathVariable UUID organizationId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

        List<OrganizationMemberResponse> response = organizationQueryService.getOrganizationMembers(
                organizationId,
                authenticatedUserId);

        return ResponseEntity.ok(response);
    }
}