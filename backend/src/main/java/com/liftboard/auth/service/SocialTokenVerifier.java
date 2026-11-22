package com.liftboard.auth.service;

import com.liftboard.auth.domain.AuthProvider;
import com.liftboard.common.crypto.Hashing;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * Checks Apple and Google ID tokens sent by the app.
 *
 * <p>The signature and expiry are checked by a decoder that trusts only the provider's published
 * keys ({@link SocialJwtDecoders}). This class then checks the issuer, that the audience is one of
 * our configured client ids, and, for Apple, that the token carries the SHA-256 of the nonce the
 * app generated for this sign-in, which stops a captured token from being replayed.
 */
@Component
public class SocialTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(SocialTokenVerifier.class);

    static final Set<String> APPLE_ISSUERS = Set.of("https://appleid.apple.com");
    static final Set<String> GOOGLE_ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");

    private final SocialJwtDecoders decoders;
    private final AuthProperties properties;

    /**
     * Creates the verifier.
     *
     * @param decoders signature-checking decoders per provider
     * @param properties accepted audiences
     */
    public SocialTokenVerifier(SocialJwtDecoders decoders, AuthProperties properties) {
        this.decoders = decoders;
        this.properties = properties;
    }

    /**
     * Verifies an ID token.
     *
     * @param provider {@link AuthProvider#APPLE} or {@link AuthProvider#GOOGLE}
     * @param idToken the token from the provider's SDK
     * @param rawNonce the nonce the app generated (required for Apple, checked for Google if the
     *     token has one)
     * @return who the provider says the person is
     * @throws ApiException {@code SERVICE_UNAVAILABLE} if the provider is not configured;
     *     {@code UNAUTHENTICATED} if the token fails any check
     */
    public VerifiedIdentity verify(AuthProvider provider, String idToken, String rawNonce) {
        AuthProperties.Provider settings = switch (provider) {
            case APPLE -> properties.apple();
            case GOOGLE -> properties.google();
            case PASSWORD -> throw new IllegalArgumentException("not a social provider");
        };
        if (!settings.enabled()) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE,
                    "Signing in with " + displayName(provider) + " is not available yet.");
        }
        Jwt jwt;
        try {
            jwt = decoders.forProvider(provider).decode(idToken);
        } catch (JwtException e) {
            log.info("{} ID token rejected: {}", provider, e.getMessage());
            throw rejected(provider);
        }

        Set<String> issuers = provider == AuthProvider.APPLE ? APPLE_ISSUERS : GOOGLE_ISSUERS;
        String issuer = jwt.getClaimAsString("iss");
        List<String> audience = jwt.getAudience();
        String subject = jwt.getSubject();
        if (issuer == null || !issuers.contains(issuer)
                || audience == null || audience.stream().noneMatch(settings.audiences()::contains)
                || subject == null || subject.isBlank() || subject.length() > 255) {
            log.info("{} ID token rejected: wrong issuer, audience or subject", provider);
            throw rejected(provider);
        }

        String nonceClaim = jwt.getClaimAsString("nonce");
        boolean nonceRequired = provider == AuthProvider.APPLE;
        if (nonceRequired || nonceClaim != null) {
            if (rawNonce == null || nonceClaim == null || !nonceClaim.equals(sha256Hex(rawNonce))) {
                log.info("{} ID token rejected: nonce mismatch", provider);
                throw rejected(provider);
            }
        }

        String email = jwt.getClaimAsString("email");
        // Apple only gives addresses it has verified, and sends the flag as a string.
        boolean emailVerified = provider == AuthProvider.APPLE
                ? !"false".equalsIgnoreCase(String.valueOf(jwt.getClaims().get("email_verified")))
                : "true".equalsIgnoreCase(String.valueOf(jwt.getClaims().get("email_verified")));
        return new VerifiedIdentity(provider, subject, email, emailVerified);
    }

    static String sha256Hex(String value) {
        return HexFormat.of().formatHex(Hashing.sha256(value));
    }

    private static ApiException rejected(AuthProvider provider) {
        return new ApiException(ErrorCode.UNAUTHENTICATED,
                "We could not confirm your " + displayName(provider) + " sign-in. Please try again.");
    }

    private static String displayName(AuthProvider provider) {
        return provider == AuthProvider.APPLE ? "Apple" : "Google";
    }

    /**
     * A person as vouched for by Apple or Google.
     *
     * @param provider who vouched
     * @param subject the provider's stable id for the person
     * @param email the email address, or {@code null}
     * @param emailVerified whether the provider verified the address
     */
    public record VerifiedIdentity(AuthProvider provider, String subject, String email, boolean emailVerified) {

        /** Never prints the email. */
        @Override
        public String toString() {
            return "VerifiedIdentity[provider=" + provider + "]";
        }
    }
}
