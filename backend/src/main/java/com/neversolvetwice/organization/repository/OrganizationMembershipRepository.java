package com.neversolvetwice.organization.repository;

import com.neversolvetwice.organization.entity.OrganizationMembership;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrganizationMembershipRepository
                extends JpaRepository<OrganizationMembership, UUID> {

        Optional<OrganizationMembership> findByOrganizationIdAndUserId(
                        UUID organizationId,
                        UUID userId);

        List<OrganizationMembership> findAllByUserId(UUID userId);

        boolean existsByOrganizationIdAndUserId(
                        UUID organizationId,
                        UUID userId);

        List<OrganizationMembership> findAllByOrganizationId(UUID organizationId);

        List<OrganizationMembership> findAllByOrganizationIdOrderByCreatedAtAsc(
                        UUID organizationId);
}