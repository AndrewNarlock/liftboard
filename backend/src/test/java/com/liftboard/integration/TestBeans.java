package com.liftboard.integration;

import com.liftboard.auth.domain.AuthProvider;
import com.liftboard.auth.service.SocialJwtDecoders;
import com.liftboard.common.email.EmailMessage;
import com.liftboard.common.email.EmailSender;
import com.liftboard.common.outbox.OutboxHandler;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Test doubles for the two things integration tests cannot use for real: an outside mail server
 * and Apple's or Google's signing keys. Everything else (database, HTTP, security) is real.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestBeans {

    /**
     * Records emails instead of sending them.
     *
     * @return the recorder
     */
    @Bean
    @Primary
    public RecordingEmailSender recordingEmailSender() {
        return new RecordingEmailSender();
    }

    /**
     * Apple and Google ID tokens signed with a key made for this test run.
     *
     * @return the fake identity providers
     */
    @Bean
    public FakeIdentityProviders fakeIdentityProviders() {
        return new FakeIdentityProviders();
    }

    /**
     * Decoders that trust the test key instead of Apple's and Google's published keys. The rest of
     * the verification (issuer, audience, nonce) is the production code.
     *
     * @param providers the fake providers
     * @return the decoders
     */
    @Bean
    @Primary
    public SocialJwtDecoders testSocialJwtDecoders(FakeIdentityProviders providers) {
        JwtDecoder decoder = NimbusJwtDecoder.withPublicKey(providers.publicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        return new SocialJwtDecoders() {
            @Override
            public synchronized JwtDecoder forProvider(AuthProvider provider) {
                return decoder;
            }
        };
    }

    /**
     * Counts SQL statements, for the N+1 checks in QueryCountIT (docs/PLAN.md section 6.5).
     *
     * @return the counter
     */
    @Bean
    public static QueryCounter queryCounter() {
        return new QueryCounter();
    }

    /**
     * Wraps the application's DataSource so every statement it prepares is counted. Counting covers
     * JPA and plain SQL alike, which Hibernate's own statistics would not.
     *
     * @param counter the counter
     * @return the post-processor
     */
    @Bean
    public static BeanPostProcessor countingDataSource(QueryCounter counter) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                return bean instanceof DataSource dataSource && !Proxy.isProxyClass(bean.getClass())
                        ? counter.wrap(dataSource) : bean;
            }
        };
    }

    /**
     * Counts the statements prepared on each thread while recording. Integration tests call the API
     * over HTTP, so the request runs on a server thread; the busiest thread in the window is that
     * request.
     */
    public static class QueryCounter {

        private final Map<Long, AtomicInteger> byThread = new ConcurrentHashMap<>();
        private volatile boolean recording;

        /** Starts a fresh count. */
        public void start() {
            byThread.clear();
            recording = true;
        }

        /**
         * Stops counting.
         *
         * @return the statements prepared by the busiest thread since {@link #start()}
         */
        public int stop() {
            recording = false;
            return byThread.values().stream().mapToInt(AtomicInteger::get).max().orElse(0);
        }

        private void count() {
            if (recording) {
                byThread.computeIfAbsent(Thread.currentThread().threadId(), unused -> new AtomicInteger())
                        .incrementAndGet();
            }
        }

        DataSource wrap(DataSource target) {
            return (DataSource) Proxy.newProxyInstance(DataSource.class.getClassLoader(),
                    new Class<?>[] {DataSource.class}, (proxy, method, args) -> {
                        Object result = invoke(method, target, args);
                        return result instanceof Connection connection && method.getName().equals("getConnection")
                                ? wrap(connection) : result;
                    });
        }

        private Connection wrap(Connection target) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                        String name = method.getName();
                        if (name.equals("prepareStatement") || name.equals("prepareCall")
                                || name.equals("createStatement")) {
                            count();
                        }
                        return invoke(method, target, args);
                    });
        }

        private static Object invoke(java.lang.reflect.Method method, Object target, Object[] args) throws Throwable {
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }

    /**
     * An outbox handler for {@code test.event}, so OutboxIT can drive the processor without touching
     * real features. The worker test context does not have it, so it never claims these events.
     *
     * @return the handler
     */
    @Bean
    public RecordingOutboxHandler recordingOutboxHandler() {
        return new RecordingOutboxHandler();
    }

    /** Records {@code test.event} payloads, and fails on purpose when a payload asks it to. */
    public static class RecordingOutboxHandler implements OutboxHandler<RecordingOutboxHandler.TestEvent> {

        /** The event type this handler takes. */
        public static final String TYPE = "test.event";
        private final List<String> handled = new CopyOnWriteArrayList<>();

        @Override
        public String eventType() {
            return TYPE;
        }

        @Override
        public Class<TestEvent> payloadType() {
            return TestEvent.class;
        }

        @Override
        public void handle(TestEvent payload) {
            if (payload.fail()) {
                throw new IllegalStateException("failing on purpose for " + payload.name());
            }
            handled.add(payload.name());
        }

        /**
         * Whether a payload with this name was handled.
         *
         * @param name the payload's name
         * @return how many times
         */
        public long timesHandled(String name) {
            return handled.stream().filter(name::equals).count();
        }

        /**
         * The payload.
         *
         * @param name something unique per test
         * @param fail {@code true} to make the handler throw
         */
        public record TestEvent(String name, boolean fail) {
        }
    }

    /** Keeps every email "sent" during the test run. */
    public static class RecordingEmailSender implements EmailSender {

        private static final Pattern CODE = Pattern.compile("\\b(\\d{6})\\b");
        private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

        @Override
        public void send(EmailMessage message) {
            sent.add(message);
        }

        /**
         * Waits up to five seconds for an email to an address whose subject contains some text.
         * Emails go out on a background thread after the transaction commits, hence the wait.
         *
         * @param to the recipient
         * @param subjectContains part of the subject
         * @return the newest matching email
         */
        public EmailMessage await(String to, String subjectContains) {
            long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            while (System.nanoTime() < deadline) {
                Optional<EmailMessage> found = latest(to, subjectContains);
                if (found.isPresent()) {
                    return found.get();
                }
                try {
                    Thread.sleep(25);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            throw new AssertionError("No email to " + to + " with subject containing '" + subjectContains + "'");
        }

        /**
         * Returns the newest matching email, without waiting.
         *
         * @param to the recipient
         * @param subjectContains part of the subject
         * @return the email, if any
         */
        public Optional<EmailMessage> latest(String to, String subjectContains) {
            List<EmailMessage> copy = new ArrayList<>(sent);
            for (int i = copy.size() - 1; i >= 0; i--) {
                EmailMessage m = copy.get(i);
                if (m.to().equalsIgnoreCase(to) && m.subject().contains(subjectContains)) {
                    return Optional.of(m);
                }
            }
            return Optional.empty();
        }

        /**
         * Counts emails to an address.
         *
         * @param to the recipient
         * @return how many were sent
         */
        public long countTo(String to) {
            return sent.stream().filter(m -> m.to().equalsIgnoreCase(to)).count();
        }

        /**
         * Pulls the 6-digit code out of an email.
         *
         * @param message the email
         * @return the code
         */
        public static String codeIn(EmailMessage message) {
            Matcher matcher = CODE.matcher(message.body());
            if (!matcher.find()) {
                throw new AssertionError("No code in email: " + message.subject());
            }
            return matcher.group(1);
        }
    }

    /** Issues Apple- and Google-shaped ID tokens signed with a key only this test run knows. */
    public static class FakeIdentityProviders {

        /** Audiences configured in application-test.yml. */
        public static final String APPLE_AUDIENCE = "com.liftboard.app";
        /** Audiences configured in application-test.yml. */
        public static final String GOOGLE_AUDIENCE = "test-web-client.apps.googleusercontent.com";

        private final RSAPublicKey publicKey;
        private final JwtEncoder encoder;

        FakeIdentityProviders() {
            KeyPair pair = newRsaKeyPair();
            this.publicKey = (RSAPublicKey) pair.getPublic();
            RSAKey jwk = new RSAKey.Builder(publicKey).privateKey((RSAPrivateKey) pair.getPrivate()).keyID("test").build();
            this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(jwk)));
        }

        RSAPublicKey publicKey() {
            return publicKey;
        }

        /**
         * Makes an ID token.
         *
         * @param issuer the {@code iss} claim
         * @param audience the {@code aud} claim
         * @param subject the provider's user id
         * @param claims extra claims such as email, email_verified and nonce
         * @param expiresIn lifetime; negative for an already-expired token
         * @return the signed token
         */
        public String token(String issuer, String audience, String subject, Map<String, Object> claims,
                Duration expiresIn) {
            Instant now = Instant.now();
            JwtClaimsSet.Builder builder = JwtClaimsSet.builder()
                    .issuer(issuer)
                    .audience(List.of(audience))
                    .subject(subject)
                    .issuedAt(now.minus(Duration.ofMinutes(10)))
                    .expiresAt(now.plus(expiresIn));
            claims.forEach(builder::claim);
            JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId("test").build();
            return encoder.encode(JwtEncoderParameters.from(header, builder.build())).getTokenValue();
        }

        private static KeyPair newRsaKeyPair() {
            try {
                KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
                generator.initialize(2048);
                return generator.generateKeyPair();
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
