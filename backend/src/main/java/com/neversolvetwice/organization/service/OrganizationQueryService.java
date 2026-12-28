package com.neversolvetwice.organization.service;

import com.neversolvetwice.organization.dto.OrganizationSummaryResponse;
import com.neversolvetwice.organization.entity.Organization;
import com.neversolvetwice.organization.entity.OrganizationMembership;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;
import com.neversolvetwice.identity.entity.User;
import com.neversolvetwice.identity.repository.UserRepository;
import com.neversolvetwice.organization.dto.OrganizationMemberResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class OrganizationQueryService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository membershipRepository;
    private final UserRepository userRepository;

    public OrganizationQueryService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository membershipRepository,
            UserRepository userRepository) {
        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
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

    @Transactional(readOnly = true)
    public List<OrganizationMemberResponse> getOrganizationMembers(
            UUID organizationId,
            UUID authenticatedUserId) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        if (!membershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        List<OrganizationMembership> memberships = membershipRepository.findAllByOrganizationId(organizationId);

        List<UUID> userIds = memberships.stream()
                .map(OrganizationMembership::getUserId)
                .toList();

        Map<UUID, User> usersById = userRepository.findAllById(userIds)
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return memberships.stream()
                .map(membership -> {
                    User user = usersById.get(membership.getUserId());

                    if (user == null) {
                        throw new ResponseStatusException(
                                HttpStatus.INTERNAL_SERVER_ERROR,
                                "Organization member account could not be loaded.");
                    }

                    return new OrganizationMemberResponse(
                            organizationId,
                            user.getId(),
                            user.getEmail(),
                            membership.getRole(),
                            membership.getCreatedAt());
                })
                .toList();
    }

}
