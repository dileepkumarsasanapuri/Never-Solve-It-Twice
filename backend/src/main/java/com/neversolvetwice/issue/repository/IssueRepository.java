
package com.neversolvetwice.issue.repository;

import com.neversolvetwice.issue.entity.Issue;
import com.neversolvetwice.issue.entity.IssueStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IssueRepository extends JpaRepository<Issue, UUID> {

    Optional<Issue> findByIdAndProjectIdAndOrganizationId(
            UUID id,
            UUID projectId,
            UUID organizationId);

    Page<Issue> findAllByProjectIdAndOrganizationId(
            UUID projectId,
            UUID organizationId,
            Pageable pageable);

    List<Issue> findAllByProjectIdAndOrganizationIdOrderByCreatedAtDesc(
            UUID projectId,
            UUID organizationId);

    List<Issue> findAllByProjectIdAndOrganizationIdAndStatusOrderByCreatedAtDesc(
            UUID projectId,
            UUID organizationId,
            IssueStatus status);

    List<Issue> findAllByProjectIdOrderByCreatedAtDesc(
            UUID projectId);

    List<Issue> findAllByProjectIdAndStatusOrderByCreatedAtDesc(
            UUID projectId,
            IssueStatus status);
}
