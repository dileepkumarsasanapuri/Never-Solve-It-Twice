
package com.neversolvetwice.knowledge.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.neversolvetwice.knowledge.entity.OutboxEvent;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

  @Query(value = """
      SELECT *
      FROM outbox_events
      WHERE processed_at IS NULL
        AND dead_lettered_at IS NULL
        AND next_attempt_at <= :now
        AND (
            lease_expires_at IS NULL
            OR lease_expires_at <= :now
        )
      ORDER BY next_attempt_at ASC, created_at ASC, id ASC
      LIMIT 1
      FOR UPDATE SKIP LOCKED
      """, nativeQuery = true)
  Optional<OutboxEvent> findNextAvailableForUpdate(
      @Param("now") Instant now);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
      SELECT event
      FROM OutboxEvent event
      WHERE event.id = :eventId
      """)
  Optional<OutboxEvent> findByIdForUpdate(
      @Param("eventId") UUID eventId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
      SELECT event
      FROM OutboxEvent event
      WHERE event.organizationId = :organizationId
        AND event.projectId = :projectId
        AND event.aggregateId = :aggregateId
        AND event.aggregateRevision = :aggregateRevision
        AND event.embeddingModelId = :embeddingModelId
        AND event.eventType = 'INDEX_LEARNING'
      """)
  Optional<OutboxEvent> findIndexEventForUpdate(
      @Param("organizationId") UUID organizationId,
      @Param("projectId") UUID projectId,
      @Param("aggregateId") UUID aggregateId,
      @Param("aggregateRevision") int aggregateRevision,
      @Param("embeddingModelId") String embeddingModelId);
}
