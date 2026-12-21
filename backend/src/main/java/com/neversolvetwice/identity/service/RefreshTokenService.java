
package com.neversolvetwice.identity.service;

import com.neversolvetwice.identity.dto.RefreshResponse;
import com.neversolvetwice.identity.entity.RefreshToken;
import com.neversolvetwice.identity.entity.User;
import com.neversolvetwice.identity.entity.UserStatus;
import com.neversolvetwice.identity.repository.RefreshTokenRepository;
import com.neversolvetwice.identity.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final JwtTokenService jwtTokenService;
    private final Duration refreshTokenTtl;

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            UserRepository userRepository,
            RefreshTokenGenerator refreshTokenGenerator,
            JwtTokenService jwtTokenService,
            @Value("${security.jwt.refresh-token-ttl}") Duration refreshTokenTtl) {

        this.refreshTokenRepository = refreshTokenRepository;
        this.userRepository = userRepository;
        this.refreshTokenGenerator = refreshTokenGenerator;
        this.jwtTokenService = jwtTokenService;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    @Transactional
    public IssuedRefreshToken createInitialToken(User user) {

        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(refreshTokenTtl);

        UUID familyId = UUID.randomUUID();

        String rawToken = refreshTokenGenerator.generateToken();
        String tokenHash = refreshTokenGenerator.hashToken(rawToken);

        RefreshToken refreshToken = new RefreshToken(
                user.getId(),
                familyId,
                tokenHash,
                issuedAt,
                expiresAt);

        refreshTokenRepository.save(refreshToken);

        return new IssuedRefreshToken(rawToken, expiresAt);
    }

    @Transactional
    public RefreshResult rotate(String rawToken) {

        String tokenHash = refreshTokenGenerator.hashToken(rawToken);

        RefreshToken currentToken = refreshTokenRepository
                .findByTokenHashForUpdate(tokenHash)
                .orElse(null);

        if (currentToken == null) {
            return invalidResult();
        }

        Instant now = Instant.now();

        // Reuse detection must happen before expiry checks.
        if (currentToken.getConsumedAt() != null) {
            refreshTokenRepository.revokeActiveTokensByFamilyId(
                    currentToken.getFamilyId());

            return RefreshResult.tokenReuseDetected();
        }

        if (currentToken.getRevokedAt() != null
                || !currentToken.getExpiresAt().isAfter(now)) {
            return invalidResult();
        }

        User user = userRepository.findById(currentToken.getUserId())
                .orElse(null);

        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            refreshTokenRepository.revokeActiveTokensByFamilyId(
                    currentToken.getFamilyId());

            return invalidResult();
        }

        String newRawToken = refreshTokenGenerator.generateToken();
        String newHash = refreshTokenGenerator.hashToken(newRawToken);

        Instant newExpiresAt = now.plus(refreshTokenTtl);

        RefreshToken replacement = new RefreshToken(
                currentToken.getUserId(),
                currentToken.getFamilyId(),
                newHash,
                now,
                newExpiresAt);

        // Save first to obtain its generated UUID.
        replacement = refreshTokenRepository.saveAndFlush(replacement);

        // Then link the old token to the replacement.
        currentToken.consume(replacement.getId(), now);

        IssuedAccessToken accessToken = jwtTokenService.generateAccessToken(user);

        RefreshResponse response = new RefreshResponse(
                accessToken.token(),
                "Bearer",
                accessToken.expiresAt(),
                newRawToken,
                newExpiresAt);

        return RefreshResult.success(response);
    }

    @Transactional
    public void logout(String rawToken) {

        String tokenHash = refreshTokenGenerator.hashToken(rawToken);

        RefreshToken token = refreshTokenRepository
                .findByTokenHashForUpdate(tokenHash)
                .orElse(null);

        // Unknown tokens are treated as an already-completed logout.
        if (token == null) {
            return;
        }

        refreshTokenRepository.revokeActiveTokensByFamilyId(
                token.getFamilyId());
    }

    private RefreshResult invalidResult() {
        return new RefreshResult(null, false);
    }

    public record IssuedRefreshToken(
            String token,
            Instant expiresAt) {
    }
}
