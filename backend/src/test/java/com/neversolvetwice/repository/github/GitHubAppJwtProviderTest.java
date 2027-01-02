package com.neversolvetwice.repository.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class GitHubAppJwtProviderTest {

    private static final Instant FIXED_NOW = Instant.parse("2027-01-02T10:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static RSAPublicKey publicKey;
    private static String pkcs8Pem;
    private static String pkcs1Pem;

    @BeforeAll
    static void generateKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        publicKey = (RSAPublicKey) pair.getPublic();
        RSAPrivateKey privateKey = (RSAPrivateKey) pair.getPrivate();

        pkcs8Pem = wrapPem("PRIVATE KEY", privateKey.getEncoded());

        // Extract inner PKCS#1 RSAPrivateKey DER from PKCS#8 PrivateKeyInfo via BouncyCastle.
        PrivateKeyInfo info = PrivateKeyInfo.getInstance(privateKey.getEncoded());
        byte[] pkcs1Der = info.parsePrivateKey().toASN1Primitive().getEncoded();
        pkcs1Pem = wrapPem("RSA PRIVATE KEY", pkcs1Der);
    }

    @Test
    void signsVerifiableRs256JwtFromPkcs8Key() throws Exception {
        GitHubAppProperties properties = validProperties(pkcs8Pem);
        GitHubAppJwtProvider provider = new GitHubAppJwtProvider(properties, FIXED_CLOCK);

        String jwt = provider.createAppJwt();
        verifyJwt(jwt, 123456L, FIXED_NOW.getEpochSecond() - 60L, FIXED_NOW.getEpochSecond() + 540L);
    }

    @Test
    void signsVerifiableRs256JwtFromPkcs1KeyWithEscapedNewlines() throws Exception {
        String singleLineEscaped = pkcs1Pem.replace("\n", "\\n");
        GitHubAppProperties properties = validProperties(singleLineEscaped);
        GitHubAppJwtProvider provider = new GitHubAppJwtProvider(properties, FIXED_CLOCK);

        String jwt = provider.createAppJwt();
        verifyJwt(jwt, 123456L, FIXED_NOW.getEpochSecond() - 60L, FIXED_NOW.getEpochSecond() + 540L);
    }

    @Test
    void rejectsMalformedPrivateKeyWithoutLeakingKeyMaterial() {
        String secretPayload = "PRIVATE_KEY_GARBAGE_SENTINEL_XYZ";
        GitHubAppProperties properties = validProperties(
                "-----BEGIN PRIVATE KEY-----\n" + secretPayload + "\n-----END PRIVATE KEY-----");

        assertThatThrownBy(() -> new GitHubAppJwtProvider(properties, FIXED_CLOCK))
                .isInstanceOf(GitHubAuthenticationException.class)
                .hasMessageNotContaining(secretPayload);
    }

    @Test
    void rejectsEcKeyFormatWithoutLeakingKeyMaterial() {
        String ecSentinel = "EC_PRIVATE_KEY_SENTINEL_999";
        GitHubAppProperties properties = validProperties(
                "-----BEGIN EC PRIVATE KEY-----\n" + ecSentinel + "\n-----END EC PRIVATE KEY-----");

        assertThatThrownBy(() -> new GitHubAppJwtProvider(properties, FIXED_CLOCK))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> assertThat(((GitHubAuthenticationException) ex).getErrorCategory())
                        .isEqualTo("UNSUPPORTED_PRIVATE_KEY_FORMAT"))
                .hasMessageNotContaining(ecSentinel);
    }

    @Test
    void rejectsCombinedLifetimeExceedingSixHundredSeconds() {
        GitHubAppProperties properties = validProperties(pkcs8Pem);
        properties.setJwtClockSkew(Duration.ofSeconds(61));
        properties.setJwtTtl(Duration.ofMinutes(9));

        assertThatThrownBy(() -> new GitHubAppJwtProvider(properties, FIXED_CLOCK))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> assertThat(((GitHubAuthenticationException) ex).getErrorCategory())
                        .isEqualTo("INVALID_JWT_LIFETIME"));
    }

    @Test
    void rejectsOverflowingLifetimeDurations() {
        GitHubAppProperties properties = validProperties(pkcs8Pem);
        properties.setJwtClockSkew(Duration.ofSeconds(Long.MAX_VALUE));
        properties.setJwtTtl(Duration.ofSeconds(10));

        assertThatThrownBy(() -> new GitHubAppJwtProvider(properties, FIXED_CLOCK))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> assertThat(((GitHubAuthenticationException) ex).getErrorCategory())
                        .isEqualTo("INVALID_JWT_LIFETIME"));
    }

    @Test
    void rejectsAmbiguousPemWithSurroundingContentOrMultipleBlocks() {
        String surrounding = "prefix\n" + pkcs8Pem + "\nsuffix";
        String duplicate = pkcs8Pem + "\n" + pkcs8Pem;

        assertThatThrownBy(() -> new GitHubAppJwtProvider(validProperties(surrounding), FIXED_CLOCK))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> assertThat(((GitHubAuthenticationException) ex).getErrorCategory())
                        .isEqualTo("AMBIGUOUS_PRIVATE_KEY_FORMAT"));

        assertThatThrownBy(() -> new GitHubAppJwtProvider(validProperties(duplicate), FIXED_CLOCK))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> assertThat(((GitHubAuthenticationException) ex).getErrorCategory())
                        .isEqualTo("AMBIGUOUS_PRIVATE_KEY_FORMAT"));
    }

    @Test
    void rejectsPkcs1KeyWithUnsupportedVersionOrNonPositiveCrtParameters() throws Exception {
        java.math.BigInteger one = java.math.BigInteger.ONE;
        org.bouncycastle.asn1.ASN1EncodableVector badVersionVec = new org.bouncycastle.asn1.ASN1EncodableVector();
        badVersionVec.add(new org.bouncycastle.asn1.ASN1Integer(1)); // non-zero version
        for (int i = 0; i < 8; i++) {
            badVersionVec.add(new org.bouncycastle.asn1.ASN1Integer(one));
        }
        String badVersionPem = wrapPem("RSA PRIVATE KEY",
                new org.bouncycastle.asn1.DERSequence(badVersionVec).getEncoded());

        assertThatThrownBy(() -> new GitHubAppJwtProvider(validProperties(badVersionPem), FIXED_CLOCK))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> assertThat(((GitHubAuthenticationException) ex).getErrorCategory())
                        .isEqualTo("INVALID_PRIVATE_KEY"));

        org.bouncycastle.asn1.ASN1EncodableVector badCrtVec = new org.bouncycastle.asn1.ASN1EncodableVector();
        badCrtVec.add(new org.bouncycastle.asn1.ASN1Integer(0));
        badCrtVec.add(new org.bouncycastle.asn1.ASN1Integer(one));
        badCrtVec.add(new org.bouncycastle.asn1.ASN1Integer(one));
        badCrtVec.add(new org.bouncycastle.asn1.ASN1Integer(one));
        badCrtVec.add(new org.bouncycastle.asn1.ASN1Integer(java.math.BigInteger.ZERO)); // non-positive prime1
        for (int i = 0; i < 4; i++) {
            badCrtVec.add(new org.bouncycastle.asn1.ASN1Integer(one));
        }
        String badCrtPem = wrapPem("RSA PRIVATE KEY",
                new org.bouncycastle.asn1.DERSequence(badCrtVec).getEncoded());

        assertThatThrownBy(() -> new GitHubAppJwtProvider(validProperties(badCrtPem), FIXED_CLOCK))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> assertThat(((GitHubAuthenticationException) ex).getErrorCategory())
                        .isEqualTo("INVALID_PRIVATE_KEY"));
    }

    private static GitHubAppProperties validProperties(String pem) {
        GitHubAppProperties properties = new GitHubAppProperties();
        properties.setEnabled(true);
        properties.setAppId(123456L);
        properties.setPrivateKey(pem);
        properties.setJwtTtl(Duration.ofMinutes(9));
        properties.setJwtClockSkew(Duration.ofSeconds(60));
        return properties;
    }

    private static void verifyJwt(String jwt, long expectedAppId, long expectedIat, long expectedExp)
            throws Exception {
        String[] parts = jwt.split("\\.");
        assertThat(parts).hasSize(3);

        Base64.Decoder decoder = Base64.getUrlDecoder();
        JsonNode header = OBJECT_MAPPER.readTree(decoder.decode(parts[0]));
        assertThat(header.get("alg").asText()).isEqualTo("RS256");
        assertThat(header.get("typ").asText()).isEqualTo("JWT");

        JsonNode payload = OBJECT_MAPPER.readTree(decoder.decode(parts[1]));
        assertThat(payload.get("iss").asText()).isEqualTo(String.valueOf(expectedAppId));
        assertThat(payload.get("iat").asLong()).isEqualTo(expectedIat);
        assertThat(payload.get("exp").asLong()).isEqualTo(expectedExp);
        assertThat(payload.get("exp").asLong() - payload.get("iat").asLong()).isLessThanOrEqualTo(600L);

        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(publicKey);
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verifier.verify(decoder.decode(parts[2]))).isTrue();
    }

    private static String wrapPem(String type, byte[] der) {
        String encoded = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(der);
        return "-----BEGIN " + type + "-----\n" + encoded + "\n-----END " + type + "-----";
    }
}
