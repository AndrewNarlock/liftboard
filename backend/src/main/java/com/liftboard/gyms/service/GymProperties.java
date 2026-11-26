package com.liftboard.gyms.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Gym and map settings, read from {@code liftboard.gyms.*}.
 *
 * @param mapLimit the most gyms one map request returns (docs/PLAN.md section 5.2)
 * @param searchLimit the most results one search returns
 * @param nearbyLimit the most results one nearby request returns
 * @param nearbyMaxRadiusKm the largest radius a nearby request may ask for
 * @param areaCache the in-memory cache of map answers (docs/adr/0009)
 * @param osmImport the OpenStreetMap import
 */
@ConfigurationProperties("liftboard.gyms")
@Validated
public record GymProperties(
        @Min(1) @Max(1000) @DefaultValue("200") int mapLimit,
        @Min(1) @Max(100) @DefaultValue("20") int searchLimit,
        @Min(1) @Max(200) @DefaultValue("50") int nearbyLimit,
        @Min(1) @Max(200) @DefaultValue("50") int nearbyMaxRadiusKm,
        @Valid @NotNull @DefaultValue AreaCache areaCache,
        @Valid @NotNull @DefaultValue OsmImport osmImport) {

    /**
     * The map cache.
     *
     * @param ttl how long an answer is reused; 5 minutes per docs/PLAN.md section 6.1
     * @param maxEntries the most answers kept, so memory use has a ceiling
     */
    public record AreaCache(
            @NotNull @DefaultValue("5m") Duration ttl,
            @Min(1) @DefaultValue("10000") long maxEntries) {
    }

    /**
     * The OpenStreetMap import (see tools/gym-import/README.md).
     *
     * @param overpassUrl the Overpass API endpoint that answers the download query
     * @param timeout how long to wait for the download
     * @param areas named areas that can be imported, each a {@code west,south,east,north} box
     * @param run {@code true} only in the {@code gym-import} profile: import once at startup
     * @param area the named area to download and import, or {@code null}
     * @param file a saved Overpass response to import instead of downloading, or {@code null}
     */
    public record OsmImport(
            @NotBlank @DefaultValue("https://overpass-api.de/api/interpreter") String overpassUrl,
            @NotNull @DefaultValue("3m") Duration timeout,
            @NotNull @DefaultValue Map<String, String> areas,
            @DefaultValue("false") boolean run,
            String area,
            String file) {

        /** Copies the areas. */
        public OsmImport {
            areas = areas == null ? Map.of() : Map.copyOf(areas);
        }
    }
}
