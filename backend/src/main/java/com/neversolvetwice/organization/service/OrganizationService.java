
package com.neversolvetwice.organization.service;

import com.neversolvetwice.organization.dto.CreateOrganizationRequest;
import com.neversolvetwice.organization.dto.OrganizationResponse;
import com.neversolvetwice.organization.entity.Organization;
import com.neversolvetwice.organization.entity.OrganizationMembership;
import com.neversolvetwice.organization.entity.OrganizationRole;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository membershipRepository;

    public OrganizationService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository membershipRepository) {

        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
    }

    @Transactional
    public OrganizationResponse createOrganization(
            CreateOrganizationRequest request,
            UUID authenticatedUserId) {

        if (organizationRepository.existsBySlug(request.slug())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Organization slug is already taken.");
        }

        Organization organization = new Organization(
                request.name().trim(),
                request.slug(),
                authenticatedUserId);

        organization = organizationRepository.saveAndFlush(organization);

        OrganizationMembership ownerMembership = new OrganizationMembership(
                organization.getId(),
                authenticatedUserId,
                OrganizationRole.ORG_OWNER);

        membershipRepository.save(ownerMembership);

        return new OrganizationResponse(
                organization.getId(),
                organization.getName(),
                organization.getSlug(),
                organization.getCreatedBy(),
                organization.getCreatedAt());
    }
}
