package com.liftboard.auth.service;

import com.liftboard.auth.domain.StaffRole;
import com.liftboard.common.crypto.SecretKeys;
import com.liftboard.common.web.StaffTokens;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Beans for signing and checking access tokens, and for hashing passwords.
 *
 * <p>Access tokens are HS256 JWTs (docs/adr/0006). The decoder accepts only HS256, our issuer, our
 * audience, and unexpired tokens (30 seconds of clock skew), so a token for another service, an
 * unsigned token or an algorithm-confusion attempt is refused.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthProperties.class)
public class TokenConfig {

    /** Clock skew tolerated when checking expiry. */
    static final Duration CLOCK_SKEW = Duration.ofSeconds(30);

    /**
     * Signs access tokens.
     *
     * @param keys the server's keys
     * @return the encoder
     */
    @Bean
    public JwtEncoder accessTokenEncoder(SecretKeys keys) {
        OctetSequenceKey jwk = new OctetSequenceKey.Builder(keys.tokenSigningKey())
                .keyID(keys.tokenSigningKeyId())
                .keyUse(KeyUse.SIGNATURE)
                .build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(jwk)));
    }

    /**
     * Checks access tokens on every authenticated request. Spring Security's resource server picks
     * this bean up automatically.
     *
     * @param keys the server's keys
     * @param properties issuer and audience
     * @return the decoder
     */
    @Bean
    public JwtDecoder accessTokenDecoder(SecretKeys keys, AuthProperties properties, AccessGate gate) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(keys.tokenSigningSecretKey())
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(List.of(
                new JwtTimestampValidator(CLOCK_SKEW),
                new JwtIssuerValidator(properties.issuer()),
                new JwtClaimValidator<List<String>>("aud",
                        aud -> aud != null && aud.contains(properties.audience())),
                new JwtClaimValidator<Object>("sub", sub -> sub instanceof String s && !s.isBlank()),
                // Last, so only well-formed tokens of ours cost a lookup.
                accountStillAllowed(gate)));
        decoder.setJwtValidator(validator);
        return decoder;
    }

    /**
     * Refuses a token whose account was banned or deleted since it was issued, or whose staff role
     * was taken away (docs/adr/0016).
     *
     * @param gate decides per account
     * @return the validator
     */
    static OAuth2TokenValidator<Jwt> accountStillAllowed(AccessGate gate) {
        OAuth2Error refused = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "The account may no longer use this token.",
                null);
        return jwt -> {
            UUID userId;
            StaffRole role;
            try {
                userId = UUID.fromString(jwt.getSubject());
                role = StaffTokens.isStaffToken(jwt) ? StaffRole.valueOf(jwt.getClaimAsString(StaffTokens.ROLE_CLAIM)) : null;
            } catch (IllegalArgumentException | NullPointerException e) {
                return OAuth2TokenValidatorResult.failure(refused);
            }
            return gate.permits(userId, role) ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(refused);
        };
    }

    /**
     * Hashes passwords with Argon2id at the OWASP minimum: 19 MiB of memory, 2 iterations, 1 lane,
     * 16-byte salt, 32-byte hash.
     *
     * @return the encoder
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 1, 19 * 1024, 2);
    }
}
