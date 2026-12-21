package com.neversolvetwice.project.repository;

import com.neversolvetwice.project.entity.Project;
import com.neversolvetwice.project.entity.ProjectStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository
                extends JpaRepository<Project, UUID> {

        Optional<Project> findByOrganizationIdAndSlug(
                        UUID organizationId,
                        String slug);

        List<Project> findAllByOrganizationIdAndStatus(
                        UUID organizationId,
                        ProjectStatus status);

        boolean existsByOrganizationIdAndSlug(
                        UUID organizationId,
                        String slug);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("SELECT p FROM Project p WHERE p.id = :projectId")
        Optional<Project> findByIdForUpdate(@Param("projectId") UUID projectId);
}