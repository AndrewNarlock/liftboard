package com.liftboard.media.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Media settings, read from {@code liftboard.media.*}.
 *
 * @param storage {@code local} (files on this machine, development only) or {@code r2}
 * @param uploadUrlTtl how long a pre-signed upload URL works; 5 minutes per docs/PLAN.md section 7
 * @param downloadUrlTtl how long a signed download URL works
 * @param local settings for local storage
 * @param r2 settings for Cloudflare R2
 * @param avatarsEnabled whether profile pictures can be uploaded. Off until they are scanned before
 *     they show (docs/PLAN.md section 16, docs/adr/0018)
 */
@ConfigurationProperties("liftboard.media")
@Validated
public record MediaProperties(
        @NotNull @DefaultValue("local") Storage storage,
        @NotNull @DefaultValue("5m") Duration uploadUrlTtl,
        @NotNull @DefaultValue("1h") Duration downloadUrlTtl,
        @Valid @NotNull @DefaultValue Local local,
        @Valid @NotNull @DefaultValue R2 r2,
        @DefaultValue("false") boolean avatarsEnabled) {

    /** Where files are kept. */
    public enum Storage {
        /** On this machine's disk. Refused in production. */
        LOCAL,
        /** In Cloudflare R2. */
        R2
    }

    /**
     * Local storage.
     *
     * @param directory the folder that holds the files; created if missing. Default (in
     *     application.yml): {@code ~/.liftboard/media}
     */
    public record Local(@NotNull Path directory) {
    }

    /**
     * Cloudflare R2. Required when {@code storage=r2}; the keys come from the server environment.
     *
     * @param endpoint the account's S3 endpoint, {@code https://<account-id>.r2.cloudflarestorage.com}
     * @param accessKeyId an R2 API token's access key id
     * @param secretAccessKey that token's secret
     * @param quarantineBucket the private bucket for unchecked uploads
     * @param mediaBucket the private bucket for checked files
     */
    public record R2(
            String endpoint,
            String accessKeyId,
            String secretAccessKey,
            @NotBlank @DefaultValue("liftboard-quarantine") String quarantineBucket,
            @NotBlank @DefaultValue("liftboard-media") String mediaBucket) {

        /** Hides the secret from logs and error messages. */
        @Override
        public String toString() {
            return "R2[endpoint=" + endpoint + ", quarantineBucket=" + quarantineBucket
                    + ", mediaBucket=" + mediaBucket + ", credentials=<hidden>]";
        }
    }
}
