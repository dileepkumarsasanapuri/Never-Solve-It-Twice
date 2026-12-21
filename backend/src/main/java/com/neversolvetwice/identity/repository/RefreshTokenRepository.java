
package com.neversolvetwice.identity.repository;

import com.neversolvetwice.identity.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository
                extends JpaRepository<RefreshToken, UUID> {

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("""
                        SELECT token
                        FROM RefreshToken token
                        WHERE token.tokenHash = :tokenHash
                        """)
        Optional<RefreshToken> findByTokenHashForUpdate(
                        @Param("tokenHash") String tokenHash);

        List<RefreshToken> findAllByFamilyId(UUID familyId);

        List<RefreshToken> findAllByUserId(UUID userId);

        @Modifying
        @Query("""
                        UPDATE RefreshToken token
                        SET token.revokedAt = CURRENT_TIMESTAMP
                        WHERE token.familyId = :familyId
                        AND token.revokedAt IS NULL
                        """)
        int revokeActiveTokensByFamilyId(
                        @Param("familyId") UUID familyId);
}
