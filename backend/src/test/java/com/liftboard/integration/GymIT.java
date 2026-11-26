package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.domain.OsmElement;
import com.liftboard.gyms.domain.OsmElementType;
import com.liftboard.gyms.service.OsmGymImporter;
import com.liftboard.gyms.service.OsmGymImporter.ImportResult;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/**
 * Gyms end to end: the import, the map, search, nearby, one gym, suggestions and reports.
 *
 * <p>Each test places its gyms in its own random spot on Earth with unique names and OSM ids, so
 * tests never see each other's gyms in the shared database.
 */
class GymIT extends IntegrationTest {

    @Autowired
    private OsmGymImporter importer;

    @Autowired
    private JdbcClient jdbc;

    private TestAccount user;
    private double baseLat;
    private double baseLon;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        user = signUp();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        // Away from the poles and from longitude 180, so a 1-degree box around the base is ordinary.
        baseLat = -60 + random.nextDouble() * 120;
        baseLon = -170 + random.nextDouble() * 340;
        token = randomLetters(10);
    }

    @Test
    void theMapShowsImportedGymsInTheVisibleArea() throws Exception {
        importGyms(gym("Alpha " + token, 0.001, 0.001), gym("Bravo " + token, -0.002, 0.003),
                gym("Far " + token, 0.9, 0.9));

        HttpResponse<String> response = call("GET", "/api/v1/gyms?bbox=" + box(0.01), null, user.accessToken());

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = body(response);
        assertThat(names(body.get("gyms"))).containsExactlyInAnyOrder("Alpha " + token, "Bravo " + token);
        assertThat(body.get("truncated").asBoolean()).isFalse();
        JsonNode alpha = find(body.get("gyms"), "Alpha " + token);
        assertThat(alpha.get("latitude").asDouble()).isCloseTo(baseLat + 0.001, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(alpha.get("address").asString()).isEqualTo("1 Test Street, Testville");
        assertThat(alpha.get("distanceMeters").isNull()).isTrue();
    }

    @Test
    void aCrowdedAreaIsTruncatedAtTheLimit() throws Exception {
        List<OsmElement> many = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            many.add(gym("Crowd " + i + " " + token, 0.0001 * i, 0.0001 * i));
        }
        importGyms(many.toArray(OsmElement[]::new));

        JsonNode body = body(call("GET", "/api/v1/gyms?bbox=" + box(0.01), null, user.accessToken()));

        // The test profile sets the limit to 5.
        assertThat(body.get("gyms").size()).isEqualTo(5);
        assertThat(body.get("truncated").asBoolean()).isTrue();
    }

    @Test
    void aBoxAcrossLongitude180FindsGymsOnBothSides() throws Exception {
        double lat = baseLat;
        importGyms(element(OsmElementType.NODE, lat, 179.999, "East " + token),
                element(OsmElementType.NODE, lat, -179.999, "West " + token));
        String bbox = String.format(Locale.ROOT, "179.99,%f,-179.99,%f", lat - 0.001, lat + 0.001);

        JsonNode body = body(call("GET", "/api/v1/gyms?bbox=" + bbox, null, user.accessToken()));

        assertThat(names(body.get("gyms"))).contains("East " + token, "West " + token);
    }

    @Test
    void theMapNeedsAValidBoxAndASignedInUser() throws Exception {
        assertThat(call("GET", "/api/v1/gyms?bbox=" + box(0.01), null, null).statusCode()).isEqualTo(401);

        HttpResponse<String> bad = call("GET", "/api/v1/gyms?bbox=1,2,3", null, user.accessToken());
        assertThat(bad.statusCode()).isEqualTo(400);
        assertThat(body(bad).get("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(body(bad).get("errors").get(0).get("field").asString()).isEqualTo("bbox");

        assertThat(call("GET", "/api/v1/gyms", null, user.accessToken()).statusCode()).isEqualTo(400);
    }

    @Test
    void searchFindsPartialNamesTyposAndAddressesNearestFirst() throws Exception {
        // A random word, so gyms left in the database by earlier runs never look similar.
        String word = Character.toUpperCase(token.charAt(0)) + token.substring(1);
        String street = randomLetters(10);
        importGyms(gym(word + " North", 0.05, 0), gym(word + " South", -0.01, 0),
                element(OsmElementType.NODE, baseLat + 0.02, baseLon, "Plain Gym",
                        Map.of("addr:street", street + " Avenue")));

        JsonNode partial = body(call("GET", "/api/v1/gyms/search?q=" + enc(word.substring(0, 7)) + "&latitude="
                + baseLat + "&longitude=" + baseLon, null, user.accessToken()));
        assertThat(names(partial.get("gyms"))).containsExactly(word + " South", word + " North");
        assertThat(partial.get("gyms").get(0).get("distanceMeters").asDouble()).isBetween(1000.0, 1300.0);

        // One letter missing still matches, thanks to trigram similarity.
        String typo = word.substring(0, 5) + word.substring(6);
        JsonNode fuzzy = body(call("GET", "/api/v1/gyms/search?q=" + enc(typo), null, user.accessToken()));
        assertThat(names(fuzzy.get("gyms"))).contains(word + " North", word + " South");
        assertThat(fuzzy.get("gyms").get(0).get("distanceMeters").isNull()).isTrue();

        JsonNode byStreet = body(call("GET", "/api/v1/gyms/search?q=" + enc(street), null, user.accessToken()));
        assertThat(names(byStreet.get("gyms"))).containsExactly("Plain Gym");
    }

    @Test
    void searchTreatsWildcardsLiterallyAndChecksItsInput() throws Exception {
        importGyms(gym("Percent " + token, 0, 0));

        JsonNode wildcard = body(call("GET", "/api/v1/gyms/search?q=" + enc("%%"), null, user.accessToken()));
        assertThat(names(wildcard.get("gyms"))).doesNotContain("Percent " + token);

        assertThat(call("GET", "/api/v1/gyms/search?q=a", null, user.accessToken()).statusCode()).isEqualTo(400);
        HttpResponse<String> half = call("GET", "/api/v1/gyms/search?q=gym&latitude=10", null, user.accessToken());
        assertThat(half.statusCode()).isEqualTo(400);
        assertThat(body(half).get("errors").get(0).get("field").asString()).isEqualTo("latitude");
        HttpResponse<String> badPoint = call("GET", "/api/v1/gyms/search?q=gym&latitude=10&longitude=200", null,
                user.accessToken());
        assertThat(body(badPoint).get("errors").get(0).get("field").asString()).isEqualTo("longitude");
    }

    @Test
    void nearbyListsGymsInsideTheRadiusNearestFirst() throws Exception {
        importGyms(gym("Near " + token, 0.01, 0), gym("Nearer " + token, 0.001, 0), gym("Outside " + token, 0.5, 0));

        JsonNode body = body(call("GET", "/api/v1/gyms/nearby?latitude=" + baseLat + "&longitude=" + baseLon
                + "&radiusKm=5", null, user.accessToken()));

        assertThat(names(body.get("gyms"))).containsExactly("Nearer " + token, "Near " + token);
        assertThat(body.get("gyms").get(0).get("distanceMeters").asDouble()).isBetween(100.0, 120.0);

        assertThat(call("GET", "/api/v1/gyms/nearby?latitude=0&longitude=0&radiusKm=0", null, user.accessToken())
                .statusCode()).isEqualTo(400);
        assertThat(call("GET", "/api/v1/gyms/nearby?latitude=0&longitude=0&radiusKm=51", null, user.accessToken())
                .statusCode()).isEqualTo(400);
        assertThat(call("GET", "/api/v1/gyms/nearby?latitude=91&longitude=0", null, user.accessToken())
                .statusCode()).isEqualTo(400);
    }

    @Test
    void reImportingAddsNoDuplicatesUpdatesChangesAndHidesRejectedPlaces() throws Exception {
        long id = newOsmId();
        OsmElement original = element(OsmElementType.WAY, id, baseLat, baseLon, "Rerun " + token, Map.of());

        assertThat(importer.importElements(List.of(original))).isEqualTo(new ImportResult(1, 0, 0, 1, 0, 0));
        assertThat(importer.importElements(List.of(original))).isEqualTo(new ImportResult(1, 0, 0, 0, 0, 1));
        OsmElement renamed = element(OsmElementType.WAY, id, baseLat, baseLon, "Renamed " + token, Map.of());
        assertThat(importer.importElements(List.of(renamed))).isEqualTo(new ImportResult(1, 0, 0, 0, 1, 0));
        assertThat(jdbc.sql("SELECT count(*) FROM gyms WHERE osm_type = 'WAY' AND osm_id = :id").param("id", id)
                .query(Long.class).single()).isEqualTo(1);
        UUID gymId = jdbc.sql("SELECT id FROM gyms WHERE osm_type = 'WAY' AND osm_id = :id").param("id", id)
                .query(UUID.class).single();

        // The same OSM element, now recognisably a yoga studio: hidden, but still readable by id.
        OsmElement yoga = element(OsmElementType.WAY, id, baseLat, baseLon, "Renamed " + token,
                Map.of("sport", "yoga"));
        assertThat(importer.importElements(List.of(yoga))).isEqualTo(new ImportResult(1, 1, 1, 0, 0, 0));

        JsonNode map = body(call("GET", "/api/v1/gyms?bbox=" + box(0.01), null, user.accessToken()));
        assertThat(names(map.get("gyms"))).doesNotContain("Renamed " + token);
        JsonNode gym = body(call("GET", "/api/v1/gyms/" + gymId, null, user.accessToken()));
        assertThat(gym.get("status").asString()).isEqualTo("CLOSED");
        assertThat(gym.get("source").asString()).isEqualTo("OSM");
    }

    @Test
    void oneGymCanBeReadByIdAndUnknownIdsAreNotFound() throws Exception {
        importGyms(gym("Single " + token, 0, 0));
        UUID id = gymId("Single " + token);

        JsonNode gym = body(call("GET", "/api/v1/gyms/" + id, null, user.accessToken()));

        assertThat(gym.get("name").asString()).isEqualTo("Single " + token);
        assertThat(gym.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(gym.get("latitude").asDouble()).isEqualTo(baseLat);
        assertThat(call("GET", "/api/v1/gyms/" + UUID.randomUUID(), null, user.accessToken()).statusCode())
                .isEqualTo(404);
        assertThat(call("GET", "/api/v1/gyms/not-a-uuid", null, user.accessToken()).statusCode()).isEqualTo(400);
    }

    @Test
    void aSuggestedGymWaitsForAModerator() throws Exception {
        Map<String, Object> form = new HashMap<>();
        form.put("name", "Garage Gym " + token);
        form.put("address", "12 Elm St");
        form.put("latitude", baseLat);
        form.put("longitude", baseLon);
        form.put("note", "Opened last month");

        HttpResponse<String> response = call("POST", "/api/v1/gyms/suggestions", form, user.accessToken());

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(body(response).get("kind").asString()).isEqualTo("NEW_GYM");
        assertThat(body(response).get("status").asString()).isEqualTo("PENDING");
        // Not on the map until approved.
        JsonNode map = body(call("GET", "/api/v1/gyms?bbox=" + box(0.01), null, user.accessToken()));
        assertThat(names(map.get("gyms"))).doesNotContain("Garage Gym " + token);
    }

    @Test
    void suggestionsAreCheckedAndLimited() throws Exception {
        Map<String, Object> blank = new HashMap<>(Map.of("name", " ", "latitude", 1, "longitude", 1));
        assertThat(call("POST", "/api/v1/gyms/suggestions", blank, user.accessToken()).statusCode()).isEqualTo(400);
        Map<String, Object> offEarth = new HashMap<>(Map.of("name", "Gym", "latitude", 91, "longitude", 1));
        assertThat(call("POST", "/api/v1/gyms/suggestions", offEarth, user.accessToken()).statusCode()).isEqualTo(400);
        Map<String, Object> unknownField = new HashMap<>(Map.of("name", "Gym", "latitude", 1, "longitude", 1,
                "status", "APPROVED"));
        assertThat(call("POST", "/api/v1/gyms/suggestions", unknownField, user.accessToken()).statusCode())
                .isEqualTo(400);

        Map<String, Object> ok = Map.of("name", "Gym " + token, "latitude", baseLat, "longitude", baseLon);
        for (int i = 0; i < 10; i++) {
            assertThat(call("POST", "/api/v1/gyms/suggestions", ok, user.accessToken()).statusCode()).isEqualTo(201);
        }
        assertThat(call("POST", "/api/v1/gyms/suggestions", ok, user.accessToken()).statusCode()).isEqualTo(429);
    }

    @Test
    void reportingTheSameProblemTwiceKeepsOneOpenReport() throws Exception {
        importGyms(gym("Reported " + token, 0, 0));
        UUID id = gymId("Reported " + token);
        Map<String, Object> report = Map.of("reason", "CLOSED", "note", "Sign on the door says closed");

        assertThat(call("POST", "/api/v1/gyms/" + id + "/reports", report, user.accessToken()).statusCode())
                .isEqualTo(202);
        assertThat(call("POST", "/api/v1/gyms/" + id + "/reports", report, user.accessToken()).statusCode())
                .isEqualTo(202);
        assertThat(call("POST", "/api/v1/gyms/" + id + "/reports", Map.of("reason", "WRONG_LOCATION"),
                user.accessToken()).statusCode()).isEqualTo(202);

        assertThat(jdbc.sql("SELECT count(*) FROM gym_submissions WHERE gym_id = :id AND user_id = :user")
                .param("id", id).param("user", user.id()).query(Long.class).single()).isEqualTo(2);
        assertThat(call("POST", "/api/v1/gyms/" + UUID.randomUUID() + "/reports", report, user.accessToken())
                .statusCode()).isEqualTo(404);
        assertThat(call("POST", "/api/v1/gyms/" + id + "/reports", Map.of("reason", "BORING"), user.accessToken())
                .statusCode()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/gyms/" + id + "/reports", Map.of("reason", "CLOSED",
                "note", "n".repeat(501)), user.accessToken()).statusCode()).isEqualTo(400);
    }

    @Test
    void submissionsAreExportedAndDeletedWithTheAccount() throws Exception {
        importGyms(gym("Exported " + token, 0, 0));
        UUID id = gymId("Exported " + token);
        call("POST", "/api/v1/gyms/" + id + "/reports", Map.of("reason", "DUPLICATE"), user.accessToken());
        call("POST", "/api/v1/gyms/suggestions", Map.of("name", "Mine " + token, "latitude", baseLat,
                "longitude", baseLon), user.accessToken());

        JsonNode export = body(call("GET", "/api/v1/users/me/export", null, user.accessToken()));
        JsonNode section = export.get("other").get("gymSubmissions");
        assertThat(section.size()).isEqualTo(2);
        assertThat(section.findValuesAsString("kind")).containsExactlyInAnyOrder("REPORT", "NEW_GYM");

        assertThat(call("DELETE", "/api/v1/users/me", null, user.accessToken()).statusCode()).isEqualTo(204);
        assertThat(jdbc.sql("SELECT count(*) FROM gym_submissions WHERE user_id = :user").param("user", user.id())
                .query(Long.class).single()).isZero();
    }

    // --- helpers ---

    private void importGyms(OsmElement... elements) {
        importer.importElements(List.of(elements));
    }

    /** A gym at an offset (in degrees) from this test's base point, with a test address. */
    private OsmElement gym(String name, double dLat, double dLon) {
        return element(OsmElementType.NODE, baseLat + dLat, baseLon + dLon, name,
                Map.of("addr:housenumber", "1", "addr:street", "Test Street", "addr:city", "Testville"));
    }

    private OsmElement element(OsmElementType type, double lat, double lon, String name) {
        return element(type, lat, lon, name, Map.of());
    }

    private OsmElement element(OsmElementType type, double lat, double lon, String name, Map<String, String> extra) {
        return element(type, newOsmId(), lat, lon, name, extra);
    }

    private static OsmElement element(OsmElementType type, long id, double lat, double lon, String name,
            Map<String, String> extra) {
        Map<String, String> tags = new HashMap<>(extra);
        tags.put("leisure", "fitness_centre");
        tags.put("name", name);
        return new OsmElement(type, id, new GeoPoint(lat, lon), tags);
    }

    private String box(double halfSize) {
        return String.format(Locale.ROOT, "%f,%f,%f,%f", baseLon - halfSize, baseLat - halfSize, baseLon + halfSize,
                baseLat + halfSize);
    }

    private UUID gymId(String name) {
        return jdbc.sql("SELECT id FROM gyms WHERE name = :name").param("name", name).query(UUID.class).single();
    }

    private static long newOsmId() {
        return ThreadLocalRandom.current().nextLong(1L << 40, Long.MAX_VALUE);
    }

    private static List<String> names(JsonNode gyms) {
        List<String> names = new ArrayList<>();
        gyms.forEach(g -> names.add(g.get("name").asString()));
        return names;
    }

    private static JsonNode find(JsonNode gyms, String name) {
        for (JsonNode g : gyms) {
            if (g.get("name").asString().equals(name)) {
                return g;
            }
        }
        throw new AssertionError("no gym named " + name);
    }

    private static String enc(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private static String randomLetters(int length) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < length; i++) {
            s.append((char) ('a' + ThreadLocalRandom.current().nextInt(26)));
        }
        return s.toString();
    }
}
