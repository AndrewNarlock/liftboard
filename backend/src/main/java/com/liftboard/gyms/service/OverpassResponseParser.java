package com.liftboard.gyms.service;

import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.domain.OsmElement;
import com.liftboard.gyms.domain.OsmElementType;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads an Overpass JSON response ({@code out center tags}) into {@link OsmElement}s.
 * Elements it cannot read (unknown type, no id) are skipped, not fatal.
 */
@Component
public class OverpassResponseParser {

    private final JsonMapper json;

    /**
     * Creates the parser.
     *
     * @param json the application's JSON mapper
     */
    public OverpassResponseParser(JsonMapper json) {
        this.json = json;
    }

    /**
     * Parses a response.
     *
     * @param body the response body
     * @return the elements, in the order they appeared
     * @throws IllegalArgumentException if the body is not an Overpass JSON response, or the server
     *     reported that it gave up (a {@code remark} with a timeout or memory error)
     */
    public List<OsmElement> parse(InputStream body) {
        JsonNode root = json.readTree(body);
        JsonNode elements = root.path("elements");
        if (!elements.isArray()) {
            throw new IllegalArgumentException("not an Overpass JSON response");
        }
        String remark = root.path("remark").asString("");
        if (remark.contains("runtime error")) {
            // Overpass answers 200 with partial data when it runs out of time or memory. Importing
            // a partial answer would be misleading, so stop.
            throw new IllegalArgumentException("Overpass did not finish: " + remark);
        }
        List<OsmElement> result = new ArrayList<>();
        for (JsonNode element : elements) {
            parseElement(element).ifPresent(result::add);
        }
        return result;
    }

    private static Optional<OsmElement> parseElement(JsonNode element) {
        Optional<OsmElementType> type = OsmElementType.fromOverpass(element.path("type").asString(null));
        JsonNode id = element.path("id");
        if (type.isEmpty() || !id.isIntegralNumber()) {
            return Optional.empty();
        }
        // Nodes carry lat/lon; ways and relations carry a "center" object.
        JsonNode coordinates = element.has("lat") ? element : element.path("center");
        GeoPoint position = null;
        if (coordinates.path("lat").isNumber() && coordinates.path("lon").isNumber()) {
            try {
                position = new GeoPoint(coordinates.path("lat").asDouble(), coordinates.path("lon").asDouble());
            } catch (IllegalArgumentException e) {
                position = null;
            }
        }
        Map<String, String> tags = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> tag : element.path("tags").properties()) {
            if (tag.getValue().isString()) {
                tags.put(tag.getKey(), tag.getValue().asString());
            }
        }
        return Optional.of(new OsmElement(type.get(), id.asLong(), position, tags));
    }
}
