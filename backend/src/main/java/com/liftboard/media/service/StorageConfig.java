package com.liftboard.media.service;

import com.liftboard.common.crypto.SecretKeys;
import java.net.URI;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** Picks the storage implementation from {@code liftboard.media.storage}. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MediaProperties.class)
public class StorageConfig {

    /**
     * Builds the storage.
     *
     * @param properties media settings
     * @param keys signs local URLs
     * @param clock the application clock
     * @param secretsRequired {@code true} in production, where local storage is refused
     * @return the configured storage
     * @throws IllegalStateException if production asks for local storage, or R2 settings are missing
     */
    @Bean
    public ObjectStorage objectStorage(MediaProperties properties, SecretKeys keys, Clock clock,
            @Value("${liftboard.secrets.required:false}") boolean secretsRequired) {
        if (properties.storage() == MediaProperties.Storage.LOCAL) {
            if (secretsRequired) {
                throw new IllegalStateException("liftboard.media.storage=local is for development only; use r2");
            }
            return new LocalObjectStorage(properties.local().directory(), keys.hmacKey(), clock);
        }
        MediaProperties.R2 r2 = properties.r2();
        if (isBlank(r2.endpoint()) || isBlank(r2.accessKeyId()) || isBlank(r2.secretAccessKey())) {
            throw new IllegalStateException(
                    "liftboard.media.storage=r2 needs liftboard.media.r2.endpoint, access-key-id and secret-access-key");
        }
        StaticCredentialsProvider credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(r2.accessKeyId(), r2.secretAccessKey()));
        URI endpoint = URI.create(r2.endpoint());
        // R2 ignores the region but the SDK needs one; "auto" is what Cloudflare documents.
        Region region = Region.of("auto");
        S3Configuration s3 = S3Configuration.builder().pathStyleAccessEnabled(true).build();
        S3Client client = S3Client.builder()
                .endpointOverride(endpoint)
                .region(region)
                .credentialsProvider(credentials)
                .serviceConfiguration(s3)
                .httpClient(UrlConnectionHttpClient.create())
                .build();
        S3Presigner presigner = S3Presigner.builder()
                .endpointOverride(endpoint)
                .region(region)
                .credentialsProvider(credentials)
                .serviceConfiguration(s3)
                .build();
        return new R2ObjectStorage(client, presigner, r2.quarantineBucket(), r2.mediaBucket());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
