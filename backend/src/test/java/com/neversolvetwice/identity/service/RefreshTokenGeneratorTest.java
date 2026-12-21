
package com.neversolvetwice.identity.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RefreshTokenGeneratorTest {

    private final RefreshTokenGenerator generator = new RefreshTokenGenerator();

    @Test
    void generateTokenShouldReturnUniqueTokens() {
        String first = generator.generateToken();
        String second = generator.generateToken();

        assertNotNull(first);
        assertNotNull(second);
        assertNotEquals(first, second);

        assertEquals(43, first.length());
    }

    @Test
    void hashTokenShouldReturn64CharacterHexString() {
        String rawToken = generator.generateToken();

        String hash = generator.hashToken(rawToken);

        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"));
    }

    @Test
    void sameTokenShouldAlwaysProduceSameHash() {
        String rawToken = generator.generateToken();

        String firstHash = generator.hashToken(rawToken);
        String secondHash = generator.hashToken(rawToken);

        assertEquals(firstHash, secondHash);
    }

    @Test
    void differentTokensShouldProduceDifferentHashes() {
        String firstToken = generator.generateToken();
        String secondToken = generator.generateToken();

        assertNotEquals(
                generator.hashToken(firstToken),
                generator.hashToken(secondToken));
    }
}
