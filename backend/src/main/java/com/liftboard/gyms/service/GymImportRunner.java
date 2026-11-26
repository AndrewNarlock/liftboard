package com.liftboard.gyms.service;

import com.liftboard.gyms.domain.BoundingBox;
import com.liftboard.gyms.domain.OsmElement;
import com.liftboard.gyms.service.OsmGymImporter.ImportResult;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Runs one OpenStreetMap import at startup and then lets the process end. Switched on by the
 * {@code gym-import} profile (see tools/gym-import/README.md); never active in the API or worker.
 *
 * <p>Set either {@code liftboard.gyms.osm-import.area} (a name from
 * {@code liftboard.gyms.osm-import.areas}) or {@code liftboard.gyms.osm-import.file} (a saved
 * Overpass response, for repeatable imports and offline work).
 */
@Component
@ConditionalOnProperty(name = "liftboard.gyms.osm-import.run", havingValue = "true")
public class GymImportRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(GymImportRunner.class);

    private final GymProperties properties;
    private final OverpassClient overpass;
    private final OverpassResponseParser parser;
    private final OsmGymImporter importer;

    /**
     * Creates the runner.
     *
     * @param properties the named areas
     * @param overpass downloads from OpenStreetMap
     * @param parser reads the download
     * @param importer saves the gyms
     */
    public GymImportRunner(GymProperties properties, OverpassClient overpass, OverpassResponseParser parser,
            OsmGymImporter importer) {
        this.properties = properties;
        this.overpass = overpass;
        this.parser = parser;
        this.importer = importer;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException, InterruptedException {
        String fileName = properties.osmImport().file();
        String area = properties.osmImport().area();
        List<OsmElement> elements;
        if (fileName != null && !fileName.isBlank()) {
            Path file = Path.of(fileName);
            log.info("Importing gyms from {}", file);
            try (InputStream in = Files.newInputStream(file)) {
                elements = parser.parse(in);
            }
        } else if (area != null && !area.isBlank()) {
            BoundingBox box = areaBox(area);
            log.info("Downloading gyms in area '{}' ({}) from {}", area, box,
                    properties.osmImport().overpassUrl());
            try (InputStream in = overpass.download(box)) {
                elements = parser.parse(in);
            }
        } else {
            throw new IllegalArgumentException("Set liftboard.gyms.osm-import.area or "
                    + "liftboard.gyms.osm-import.file. Known areas: " + properties.osmImport().areas().keySet());
        }
        ImportResult result = importer.importElements(elements);
        log.info("Gym import finished: {} downloaded, {} skipped (not gyms; {} of them hidden from an earlier import), "
                + "{} added, {} updated, {} unchanged", result.downloaded(), result.skipped(), result.hidden(),
                result.inserted(), result.updated(), result.unchanged());
    }

    /**
     * Looks up a named area.
     *
     * @param name the area's name
     * @return its box
     * @throws IllegalArgumentException if no area has that name
     */
    BoundingBox areaBox(String name) {
        String box = properties.osmImport().areas().get(name);
        if (box == null) {
            throw new IllegalArgumentException("Unknown area '" + name + "'. Known areas: "
                    + properties.osmImport().areas().keySet());
        }
        return BoundingBox.parse(box);
    }
}
