package com.neversolvetwice.repository.persistence;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.neversolvetwice.repository.domain.GitHubWebhookDelivery;

public interface GitHubWebhookDeliveryRepository extends JpaRepository<GitHubWebhookDelivery, UUID> {

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO github_webhook_deliveries (
                delivery_id,
                event_type,
                github_repository_id,
                received_at,
                expires_at
            )
            VALUES (:deliveryId, :eventType, :githubRepositoryId, :receivedAt, :expiresAt)
            ON CONFLICT (delivery_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("deliveryId") UUID deliveryId,
            @Param("eventType") String eventType,
            @Param("githubRepositoryId") Long githubRepositoryId,
            @Param("receivedAt") Instant receivedAt,
            @Param("expiresAt") Instant expiresAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            DELETE FROM github_webhook_deliveries
            WHERE expires_at <= :cutoff
            """, nativeQuery = true)
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
