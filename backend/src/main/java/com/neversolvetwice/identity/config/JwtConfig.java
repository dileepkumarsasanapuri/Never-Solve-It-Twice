
package com.neversolvetwice.identity.config;

import com.neversolvetwice.identity.entity.User;
import com.neversolvetwice.identity.entity.UserStatus;
import com.neversolvetwice.identity.repository.UserRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;
import java.util.UUID;

@Configuration
public class JwtConfig {

    @Bean
    public SecretKey jwtSecretKey(
            @Value("${security.jwt.secret}") String secret) {
        byte[] keyBytes;

        try {
            keyBytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "JWT secret must be valid Base64.", exception);
        }

        if (keyBytes.length < 32) {
            throw new IllegalStateException(
                    "JWT secret must contain at least 32 decoded bytes.");
        }

        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(
                new ImmutableSecret<>(jwtSecretKey));
    }

    @Bean
    public JwtDecoder jwtDecoder(
            SecretKey jwtSecretKey,
            @Value("${security.jwt.issuer}") String issuer,
            UserRepository userRepository) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        OAuth2TokenValidator<Jwt> issuerValidator = JwtValidators.createDefaultWithIssuer(issuer);

        OAuth2TokenValidator<Jwt> accountValidator = jwt -> {
            try {
                UUID userId = UUID.fromString(jwt.getSubject());
                Object rawVersion = jwt.getClaim("ver");
                if (!(rawVersion instanceof Number versionNumber)) {
                    return invalidToken();
                }

                long tokenVersion = versionNumber.longValue();

                User user = userRepository.findById(userId).orElse(null);

                if (user == null
                        || user.getStatus() != UserStatus.ACTIVE
                        || user.getTokenVersion() != tokenVersion) {
                    return invalidToken();
                }

                return OAuth2TokenValidatorResult.success();

            } catch (IllegalArgumentException exception) {
                return invalidToken();
            }
        };

        decoder.setJwtValidator(jwt -> combineValidators(jwt, issuerValidator, accountValidator));

        return decoder;
    }

    private static OAuth2TokenValidatorResult combineValidators(
            Jwt jwt,
            OAuth2TokenValidator<Jwt> first,
            OAuth2TokenValidator<Jwt> second) {
        OAuth2TokenValidatorResult firstResult = first.validate(jwt);

        if (firstResult.hasErrors()) {
            return firstResult;
        }

        return second.validate(jwt);
    }

    private static OAuth2TokenValidatorResult invalidToken() {
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error(
                        "invalid_token",
                        "Access token is invalid or no longer active.",
                        null));
    }
}
