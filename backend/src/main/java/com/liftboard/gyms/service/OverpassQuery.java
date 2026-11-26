package com.liftboard.gyms.service;

import com.liftboard.gyms.domain.BoundingBox;
import java.util.Locale;

/**
 * Builds the Overpass API query that downloads candidate gyms in a box. Which of them become gyms
 * is decided afterwards by {@code OsmGymRules}.
 */
final class OverpassQuery {

    private OverpassQuery() {
    }

    /**
     * Returns the query for a box.
     *
     * @param box the area; must not cross the antimeridian
     * @param timeoutSeconds how long the Overpass server may work on it
     * @return Overpass QL asking for fitness centres, gyms and lifting sports centres, with the
     *     centre point of ways and relations
     */
    static String forBox(BoundingBox box, long timeoutSeconds) {
        if (box.crossesAntimeridian()) {
            throw new IllegalArgumentException("import boxes must not cross the antimeridian");
        }
        // Overpass wants south,west,north,east.
        String b = String.format(Locale.ROOT, "%.6f,%.6f,%.6f,%.6f", box.south(), box.west(), box.north(), box.east());
        return "[out:json][timeout:" + timeoutSeconds + "];\n"
                + "(\n"
                + "  nwr[\"leisure\"=\"fitness_centre\"](" + b + ");\n"
                + "  nwr[\"amenity\"=\"gym\"](" + b + ");\n"
                + "  nwr[\"leisure\"=\"sports_centre\"][\"sport\"~\"fitness|weightlifting|powerlifting|crossfit|"
                + "bodybuilding|strongman\"](" + b + ");\n"
                + ");\n"
                + "out center tags;\n";
    }
}
