package com.neversolvetwice.organization.service;

import com.neversolvetwice.identity.entity.User;
import com.neversolvetwice.identity.entity.UserStatus;
import com.neversolvetwice.identity.repository.UserRepository;
import com.neversolvetwice.organization.dto.AddOrganizationMemberRequest;
import com.neversolvetwice.organization.dto.OrganizationMemberResponse;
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

import java.util.Locale;
import java.util.UUID;

@Service
public class OrganizationService {

        private final OrganizationRepository organizationRepository;
        private final OrganizationMembershipRepository membershipRepository;
        private final UserRepository userRepository;

        public OrganizationService(
                        OrganizationRepository organizationRepository,
                        OrganizationMembershipRepository membershipRepository,
                        UserRepository userRepository) {

                this.organizationRepository = organizationRepository;
                this.membershipRepository = membershipRepository;
                this.userRepository = userRepository;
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

        @Transactional
        public OrganizationMemberResponse addMember(
                        UUID organizationId,
                        AddOrganizationMemberRequest request,
                        UUID authenticatedUserId) {

                Organization organization = organizationRepository.findById(organizationId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Organization not found."));

                OrganizationMembership callerMembership = membershipRepository
                                .findByOrganizationIdAndUserId(organizationId, authenticatedUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.FORBIDDEN,
                                                "You are not a member of this organization."));

                if (callerMembership.getRole() != OrganizationRole.ORG_OWNER
                                && callerMembership.getRole() != OrganizationRole.ORG_ADMIN) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Only organization owners and admins can add members.");
                }

                String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);

                User user = userRepository.findByEmail(normalizedEmail)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "User not found."));

                if (user.getStatus() != UserStatus.ACTIVE) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Cannot add a disabled user to an organization.");
                }

                if (membershipRepository.existsByOrganizationIdAndUserId(
                                organizationId, user.getId())) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "User is already a member of this organization.");
                }

                OrganizationMembership membership = new OrganizationMembership(
                                organization.getId(),
                                user.getId(),
                                OrganizationRole.ORG_MEMBER);

                membership = membershipRepository.saveAndFlush(membership);

                return new OrganizationMemberResponse(
                                organization.getId(),
                                user.getId(),
                                user.getEmail(),
                                membership.getRole(),
                                membership.getCreatedAt());
        }

}