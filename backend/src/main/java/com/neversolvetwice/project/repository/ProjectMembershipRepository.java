package com.neversolvetwice.project.repository;

import com.neversolvetwice.project.entity.ProjectMembership;
import com.neversolvetwice.project.entity.ProjectRole;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectMembershipRepository
                extends JpaRepository<ProjectMembership, UUID> {

        Optional<ProjectMembership> findByProjectIdAndUserId(
                        UUID projectId,
                        UUID userId);

        List<ProjectMembership> findAllByUserId(UUID userId);

        List<ProjectMembership> findAllByProjectId(UUID projectId);

        boolean existsByProjectIdAndUserId(
                        UUID projectId,
                        UUID userId);

        List<ProjectMembership> findAllByProjectIdAndCanReviewTrue(
                        UUID projectId);

        long countByProjectIdAndRole(
                        UUID projectId,
                        ProjectRole role);
}