package com.liftboard.auth.service;

import com.liftboard.auth.domain.AuthProvider;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * Signature-checking decoders for Apple and Google ID tokens, built on first use from each
 * provider's published key set (cached and refreshed by the library). Tests replace this bean
 * with decoders that trust a local test key.
 */
@Component
public class SocialJwtDecoders {

    static final String APPLE_KEYS = "https://appleid.apple.com/auth/keys";
    static final String GOOGLE_KEYS = "https://www.googleapis.com/oauth2/v3/certs";

    private final Map<AuthProvider, JwtDecoder> decoders = new EnumMap<>(AuthProvider.class);

    /**
     * Returns the decoder for a provider. It checks the RS256 signature against the provider's keys
     * and the token's timestamps; {@link SocialTokenVerifier} checks the rest.
     *
     * @param provider {@link AuthProvider#APPLE} or {@link AuthProvider#GOOGLE}
     * @return the decoder
     */
    public synchronized JwtDecoder forProvider(AuthProvider provider) {
        return decoders.computeIfAbsent(provider, p -> switch (p) {
            case APPLE -> NimbusJwtDecoder.withJwkSetUri(APPLE_KEYS).build();
            case GOOGLE -> NimbusJwtDecoder.withJwkSetUri(GOOGLE_KEYS).build();
            case PASSWORD -> throw new IllegalArgumentException("not a social provider");
        });
    }
}
