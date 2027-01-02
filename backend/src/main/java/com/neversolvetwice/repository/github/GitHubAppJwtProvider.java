package com.neversolvetwice.repository.github;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPrivateCrtKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;

import org.bouncycastle.asn1.ASN1Sequence;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "github.app", name = "enabled", havingValue = "true")
public class GitHubAppJwtProvider {

    private static final long MAX_JWT_LIFETIME_SECONDS = 600L;
    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();
    private static final String HEADER_JSON = "{\"alg\":\"RS256\",\"typ\":\"JWT\"}";
    private static final String HEADER_ENCODED =
            BASE64_URL.encodeToString(HEADER_JSON.getBytes(StandardCharsets.UTF_8));

    private static final String PKCS8_BEGIN = "-----BEGIN PRIVATE KEY-----";
    private static final String PKCS8_END = "-----END PRIVATE KEY-----";
    private static final String PKCS1_BEGIN = "-----BEGIN RSA PRIVATE KEY-----";
    private static final String PKCS1_END = "-----END RSA PRIVATE KEY-----";

    private final long appId;
    private final RSAPrivateKey privateKey;
    private final long jwtTtlSeconds;
    private final long jwtClockSkewSeconds;
    private final Clock clock;

    public GitHubAppJwtProvider(GitHubAppProperties properties, Clock clock) {
        Objects.requireNonNull(properties, "GitHubAppProperties is required.");
        this.clock = Objects.requireNonNull(clock, "Clock is required.");

        if (properties.getAppId() <= 0L) {
            throw new GitHubAuthenticationException(
                    "INVALID_APP_ID",
                    "GitHub App ID must be positive.");
        }

        this.appId = properties.getAppId();
        this.jwtTtlSeconds = properties.getJwtTtl().toSeconds();
        this.jwtClockSkewSeconds = properties.getJwtClockSkew().toSeconds();

        if (this.jwtTtlSeconds <= 0L || this.jwtClockSkewSeconds < 0L) {
            throw new GitHubAuthenticationException(
                    "INVALID_JWT_LIFETIME",
                    "GitHub App JWT TTL must be positive and clock skew must be non-negative.");
        }
        try {
            long totalLifetimeSeconds = Math.addExact(this.jwtTtlSeconds, this.jwtClockSkewSeconds);
            if (totalLifetimeSeconds > MAX_JWT_LIFETIME_SECONDS) {
                throw new GitHubAuthenticationException(
                        "INVALID_JWT_LIFETIME",
                        "GitHub App JWT lifetime (exp - iat) cannot exceed 600 seconds.");
            }
        } catch (ArithmeticException exception) {
            throw new GitHubAuthenticationException(
                    "INVALID_JWT_LIFETIME",
                    "GitHub App JWT lifetime (exp - iat) overflows supported bounds.");
        }

        this.privateKey = parseRsaPrivateKey(properties.getPrivateKey());
    }

    public String createAppJwt() {
        Instant now = clock.instant();
        long iat;
        long exp;
        long actualLifetime;
        try {
            long epochSecond = now.getEpochSecond();
            iat = Math.subtractExact(epochSecond, jwtClockSkewSeconds);
            exp = Math.addExact(epochSecond, jwtTtlSeconds);
            actualLifetime = Math.subtractExact(exp, iat);
        } catch (ArithmeticException exception) {
            throw new GitHubAuthenticationException(
                    "INVALID_JWT_LIFETIME",
                    "Computed GitHub App JWT timestamps overflow supported bounds.");
        }

        if (actualLifetime <= 0L || actualLifetime > MAX_JWT_LIFETIME_SECONDS) {
            throw new GitHubAuthenticationException(
                    "INVALID_JWT_LIFETIME",
                    "Computed GitHub App JWT lifetime (exp - iat) must be between 1 and 600 seconds.");
        }

        String payloadJson = "{\"iat\":" + iat + ",\"exp\":" + exp + ",\"iss\":\"" + appId + "\"}";
        String payloadEncoded =
                BASE64_URL.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signingInput = HEADER_ENCODED + "." + payloadEncoded;

        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            String signatureEncoded = BASE64_URL.encodeToString(signature.sign());
            return signingInput + "." + signatureEncoded;
        } catch (GeneralSecurityException exception) {
            throw new GitHubAuthenticationException(
                    "JWT_SIGNING_FAILED",
                    "Failed to sign GitHub App JWT.");
        }
    }

    private static RSAPrivateKey parseRsaPrivateKey(String rawPem) {
        if (rawPem == null || rawPem.isBlank()) {
            throw new GitHubAuthenticationException(
                    "MISSING_PRIVATE_KEY",
                    "GitHub App private key is not configured.");
        }

        // Normalize literal "\n" escapes commonly produced by single-line .env entries.
        String normalized = rawPem.replace("\\r\\n", "\n")
                .replace("\\n", "\n")
                .replace("\r\n", "\n")
                .trim();

        if (normalized.startsWith(PKCS8_BEGIN) && normalized.endsWith(PKCS8_END)) {
            byte[] der = decodeSinglePemBlock(normalized, PKCS8_BEGIN, PKCS8_END);
            try {
                KeyFactory keyFactory = KeyFactory.getInstance("RSA");
                return (RSAPrivateKey) keyFactory.generatePrivate(new PKCS8EncodedKeySpec(der));
            } catch (GeneralSecurityException | ClassCastException exception) {
                throw new GitHubAuthenticationException(
                        "INVALID_PRIVATE_KEY",
                        "Failed to parse PKCS#8 RSA private key for GitHub App authentication.");
            }
        }

        if (normalized.startsWith(PKCS1_BEGIN) && normalized.endsWith(PKCS1_END)) {
            byte[] der = decodeSinglePemBlock(normalized, PKCS1_BEGIN, PKCS1_END);
            try {
                org.bouncycastle.asn1.pkcs.RSAPrivateKey bcKey =
                        org.bouncycastle.asn1.pkcs.RSAPrivateKey.getInstance(
                                ASN1Sequence.getInstance(der));
                validatePkcs1RsaKey(bcKey);
                RSAPrivateCrtKeySpec spec = new RSAPrivateCrtKeySpec(
                        bcKey.getModulus(),
                        bcKey.getPublicExponent(),
                        bcKey.getPrivateExponent(),
                        bcKey.getPrime1(),
                        bcKey.getPrime2(),
                        bcKey.getExponent1(),
                        bcKey.getExponent2(),
                        bcKey.getCoefficient());
                KeyFactory keyFactory = KeyFactory.getInstance("RSA");
                return (RSAPrivateKey) keyFactory.generatePrivate(spec);
            } catch (GitHubAuthenticationException exception) {
                throw exception;
            } catch (RuntimeException | GeneralSecurityException exception) {
                throw new GitHubAuthenticationException(
                        "INVALID_PRIVATE_KEY",
                        "Failed to parse PKCS#1 RSA private key for GitHub App authentication.");
            }
        }

        if (normalized.contains(PKCS8_BEGIN) || normalized.contains(PKCS1_BEGIN)) {
            throw new GitHubAuthenticationException(
                    "AMBIGUOUS_PRIVATE_KEY_FORMAT",
                    "GitHub App private key must contain exactly one PEM block with no surrounding content.");
        }

        throw new GitHubAuthenticationException(
                "UNSUPPORTED_PRIVATE_KEY_FORMAT",
                "GitHub App private key must be a PKCS#1 or PKCS#8 RSA PEM.");
    }

    private static void validatePkcs1RsaKey(org.bouncycastle.asn1.pkcs.RSAPrivateKey bcKey) {
        if (bcKey == null || bcKey.getVersion() == null || bcKey.getVersion().intValueExact() != 0) {
            throw new GitHubAuthenticationException(
                    "INVALID_PRIVATE_KEY",
                    "PKCS#1 RSA private key must use standard two-prime version 0.");
        }
        requirePositive(bcKey.getModulus());
        requirePositive(bcKey.getPublicExponent());
        requirePositive(bcKey.getPrivateExponent());
        requirePositive(bcKey.getPrime1());
        requirePositive(bcKey.getPrime2());
        requirePositive(bcKey.getExponent1());
        requirePositive(bcKey.getExponent2());
        requirePositive(bcKey.getCoefficient());
    }

    private static void requirePositive(BigInteger value) {
        if (value == null || value.signum() <= 0) {
            throw new GitHubAuthenticationException(
                    "INVALID_PRIVATE_KEY",
                    "PKCS#1 RSA private key CRT parameters must be positive.");
        }
    }

    private static byte[] decodeSinglePemBlock(String pem, String beginMarker, String endMarker) {
        if (pem.indexOf(beginMarker, beginMarker.length()) >= 0
                || pem.indexOf(endMarker) != pem.length() - endMarker.length()) {
            throw new GitHubAuthenticationException(
                    "AMBIGUOUS_PRIVATE_KEY_FORMAT",
                    "GitHub App private key must contain exactly one PEM block with no surrounding content.");
        }

        String inner = pem.substring(beginMarker.length(), pem.length() - endMarker.length());
        if (inner.contains("-----BEGIN ") || inner.contains("-----END ")) {
            throw new GitHubAuthenticationException(
                    "AMBIGUOUS_PRIVATE_KEY_FORMAT",
                    "GitHub App private key must contain exactly one PEM block.");
        }

        String base64Body = inner.replaceAll("\\s+", "");
        if (base64Body.isEmpty()) {
            throw new GitHubAuthenticationException(
                    "INVALID_PRIVATE_KEY",
                    "GitHub App private key PEM body is empty.");
        }

        try {
            return Base64.getDecoder().decode(base64Body);
        } catch (IllegalArgumentException exception) {
            throw new GitHubAuthenticationException(
                    "INVALID_PRIVATE_KEY",
                    "GitHub App private key PEM body is not valid Base64.");
        }
    }
}
