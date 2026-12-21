package com.neversolvetwice.organization.service;

import com.neversolvetwice.organization.dto.OrganizationSummaryResponse;
import com.neversolvetwice.organization.entity.Organization;
import com.neversolvetwice.organization.entity.OrganizationMembership;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class OrganizationQueryService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository membershipRepository;

    public OrganizationQueryService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository membershipRepository) {
        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
    }

    @Transactional(readOnly = true)
    public List<OrganizationSummaryResponse> getOrganizationsForUser(UUID userId) {

        List<OrganizationMembership> memberships = membershipRepository.findAllByUserId(userId);

        return memberships.stream()
                .map(membership -> {
                    Organization organization = organizationRepository
                            .findById(membership.getOrganizationId())
                            .orElseThrow(() -> new IllegalStateException(
                                    "Organization membership references a missing organization."));

                    return new OrganizationSummaryResponse(
                            organization.getId(),
                            organization.getName(),
                            organization.getSlug(),
                            membership.getRole());
                })
                .toList();
    }
}