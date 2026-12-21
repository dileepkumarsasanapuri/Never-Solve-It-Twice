
package com.neversolvetwice.identity.service;

import com.neversolvetwice.identity.entity.RefreshToken;
import com.neversolvetwice.identity.entity.User;
import com.neversolvetwice.identity.repository.RefreshTokenRepository;
import com.neversolvetwice.identity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenGenerator refreshTokenGenerator;

    @Mock
    private JwtTokenService jwtTokenService;

    private RefreshTokenService refreshTokenService;

    @BeforeEach
    void setUp() {
        refreshTokenService = new RefreshTokenService(
                refreshTokenRepository,
                userRepository,
                refreshTokenGenerator,
                jwtTokenService,
                Duration.ofDays(7));
    }

    @Test
    void logoutShouldRevokeEntireTokenFamily() {

        String rawToken = "test-refresh-token";
        String tokenHash = "a".repeat(64);

        UUID userId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();

        Instant now = Instant.now();

        RefreshToken token = new RefreshToken(
                userId,
                familyId,
                tokenHash,
                now,
                now.plus(Duration.ofDays(7)));

        when(refreshTokenGenerator.hashToken(rawToken))
                .thenReturn(tokenHash);

        when(refreshTokenRepository.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(token));

        refreshTokenService.logout(rawToken);

        verify(refreshTokenGenerator).hashToken(rawToken);
        verify(refreshTokenRepository)
                .findByTokenHashForUpdate(tokenHash);
        verify(refreshTokenRepository)
                .revokeActiveTokensByFamilyId(familyId);

        verifyNoInteractions(userRepository, jwtTokenService);
    }

    @Test
    void logoutShouldDoNothingForUnknownToken() {

        String rawToken = "unknown-refresh-token";
        String tokenHash = "b".repeat(64);

        when(refreshTokenGenerator.hashToken(rawToken))
                .thenReturn(tokenHash);

        when(refreshTokenRepository.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.empty());

        assertDoesNotThrow(
                () -> refreshTokenService.logout(rawToken));

        verify(refreshTokenRepository, never())
                .revokeActiveTokensByFamilyId(any(UUID.class));
    }

    @Test
    void repeatedLogoutShouldRemainSafe() {

        String rawToken = "test-refresh-token";
        String tokenHash = "c".repeat(64);

        UUID userId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();

        Instant now = Instant.now();

        RefreshToken token = new RefreshToken(
                userId,
                familyId,
                tokenHash,
                now,
                now.plus(Duration.ofDays(7)));

        when(refreshTokenGenerator.hashToken(rawToken))
                .thenReturn(tokenHash);

        when(refreshTokenRepository.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(token));

        assertDoesNotThrow(() -> {
            refreshTokenService.logout(rawToken);
            refreshTokenService.logout(rawToken);
        });

        verify(refreshTokenRepository, times(2))
                .revokeActiveTokensByFamilyId(familyId);
    }

    @Test
    void rotateShouldCreateReplacementAndConsumeOldToken() {

        String oldRawToken = "old-refresh-token";
        String newRawToken = "new-refresh-token";

        String oldHash = "d".repeat(64);
        String newHash = "e".repeat(64);

        UUID userId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();
        UUID replacementId = UUID.randomUUID();

        Instant now = Instant.now();
        Instant accessExpiry = now.plus(Duration.ofMinutes(10));

        User user = new User(
                "developer@example.com",
                "password-hash",
                "Developer");

        ReflectionTestUtils.setField(user, "id", userId);

        RefreshToken oldToken = new RefreshToken(
                userId,
                familyId,
                oldHash,
                now.minusSeconds(60),
                now.plus(Duration.ofDays(7)));

        when(refreshTokenGenerator.hashToken(oldRawToken))
                .thenReturn(oldHash);

        when(refreshTokenGenerator.generateToken())
                .thenReturn(newRawToken);

        when(refreshTokenGenerator.hashToken(newRawToken))
                .thenReturn(newHash);

        when(refreshTokenRepository.findByTokenHashForUpdate(oldHash))
                .thenReturn(Optional.of(oldToken));

        when(userRepository.findById(userId))
                .thenReturn(Optional.of(user));

        when(refreshTokenRepository.saveAndFlush(any(RefreshToken.class)))
                .thenAnswer(invocation -> {
                    RefreshToken replacement = invocation.getArgument(0);

                    ReflectionTestUtils.setField(
                            replacement,
                            "id",
                            replacementId);

                    return replacement;
                });

        when(jwtTokenService.generateAccessToken(user))
                .thenReturn(new IssuedAccessToken(
                        "new-access-token",
                        accessExpiry));

        RefreshResult result = refreshTokenService.rotate(oldRawToken);

        assertFalse(result.reuseDetected());
        assertNotNull(result.response());

        assertEquals(
                "new-access-token",
                result.response().accessToken());

        assertEquals(
                newRawToken,
                result.response().refreshToken());

        assertNotNull(oldToken.getConsumedAt());

        assertEquals(
                replacementId,
                oldToken.getReplacedByTokenId());

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);

        verify(refreshTokenRepository).saveAndFlush(captor.capture());

        RefreshToken replacement = captor.getValue();

        assertEquals(userId, replacement.getUserId());
        assertEquals(familyId, replacement.getFamilyId());
        assertEquals(newHash, replacement.getTokenHash());

        verify(refreshTokenRepository, never())
                .revokeActiveTokensByFamilyId(any(UUID.class));
    }

    @Test
    void rotateShouldRevokeFamilyWhenConsumedTokenIsReused() {

        String rawToken = "already-consumed-token";
        String tokenHash = "f".repeat(64);

        UUID userId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();

        Instant now = Instant.now();

        RefreshToken token = new RefreshToken(
                userId,
                familyId,
                tokenHash,
                now.minusSeconds(120),
                now.plus(Duration.ofDays(7)));

        ReflectionTestUtils.setField(
                token,
                "consumedAt",
                now.minusSeconds(60));

        ReflectionTestUtils.setField(
                token,
                "replacedByTokenId",
                UUID.randomUUID());

        when(refreshTokenGenerator.hashToken(rawToken))
                .thenReturn(tokenHash);

        when(refreshTokenRepository.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(token));

        RefreshResult result = refreshTokenService.rotate(rawToken);

        assertTrue(result.reuseDetected());
        assertNull(result.response());

        verify(refreshTokenRepository)
                .revokeActiveTokensByFamilyId(familyId);

        verifyNoInteractions(userRepository, jwtTokenService);
    }

    @Test
    void rotateShouldRejectUnknownToken() {

        String rawToken = "unknown-refresh-token";
        String tokenHash = "1".repeat(64);

        when(refreshTokenGenerator.hashToken(rawToken))
                .thenReturn(tokenHash);

        when(refreshTokenRepository.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.empty());

        RefreshResult result = refreshTokenService.rotate(rawToken);

        assertNull(result.response());
        assertFalse(result.reuseDetected());

        verify(refreshTokenRepository, never())
                .revokeActiveTokensByFamilyId(any(UUID.class));
    }
}
