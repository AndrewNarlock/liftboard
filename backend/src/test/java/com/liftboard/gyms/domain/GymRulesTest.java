package com.liftboard.gyms.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The gym feature's plain rules: map boxes, search text, OSM filtering and submissions. */
class GymRulesTest {

    private static final GeoPoint UNIVERSITY_PLACE = new GeoPoint(47.2357, -122.5504);
    private static final Instant NOW = Instant.parse("2026-11-25T12:00:00Z");

    @Nested
    class BoundingBoxes {

        @Test
        void parsesWestSouthEastNorth() {
            BoundingBox box = BoundingBox.parse(" -122.6, 47.2,-122.5 ,47.3");

            assertThat(box).isEqualTo(new BoundingBox(-122.6, 47.2, -122.5, 47.3));
            assertThat(box.crossesAntimeridian()).isFalse();
            assertThat(box.parts()).containsExactly(box);
            assertThat(box.toString()).isEqualTo("-122.60000,47.20000,-122.50000,47.30000");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "1,2,3", "1,2,3,4,5", "a,b,c,d", "-122.6,47.3,-122.5,47.2", "-122.6,47.2,-122.6,47.3",
            "-181,47,-122,48", "-122,47,181,48", "-122,-91,-121,47", "-122,47,-121,91", "NaN,47,-121,48"})
        void rejectsAnythingElse(String text) {
            assertThatThrownBy(() -> BoundingBox.parse(text)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsMissingAndOverlongText() {
            assertThatThrownBy(() -> BoundingBox.parse(null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> BoundingBox.parse("1".repeat(101))).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void aBoxAcrossLongitude180SplitsIntoTwo() {
            BoundingBox box = new BoundingBox(179, -17, -179, -16);

            assertThat(box.crossesAntimeridian()).isTrue();
            assertThat(box.span()).isEqualTo(2);
            assertThat(box.parts()).containsExactly(new BoundingBox(179, -17, 180, -16),
                    new BoundingBox(-180, -17, -179, -16));
        }

        @Test
        void snappingGrowsTheBoxOutwardAndNeighbouringBoxesShareTheResult() {
            BoundingBox a = new BoundingBox(-122.61, 47.21, -122.51, 47.31);
            // Slightly different, but its edges fall in the same grid cells (step 1/64 degree).
            BoundingBox b = new BoundingBox(-122.62, 47.205, -122.505, 47.312);

            BoundingBox snapped = a.snappedToGrid();

            assertThat(snapped.west()).isLessThanOrEqualTo(a.west());
            assertThat(snapped.south()).isLessThanOrEqualTo(a.south());
            assertThat(snapped.east()).isGreaterThanOrEqualTo(a.east());
            assertThat(snapped.north()).isGreaterThanOrEqualTo(a.north());
            assertThat(b.snappedToGrid()).isEqualTo(snapped);
        }

        @Test
        void snappingNeverLeavesTheWorld() {
            assertThat(new BoundingBox(-179.9, -89.9, 179.9, 89.9).snappedToGrid())
                    .isEqualTo(new BoundingBox(-180, -90, 180, 90));
            assertThat(new BoundingBox(178.5, 10, -178.5, 11).snappedToGrid().crossesAntimeridian()).isTrue();
            // Crossing 180 and covering almost everything: rounding makes the edges overlap.
            assertThat(new BoundingBox(0.5, -10, 0.4, 10).snappedToGrid())
                    .isEqualTo(new BoundingBox(-180, -64, 180, 64));
        }
    }

    @Nested
    class Points {

        @Test
        void acceptsTheValidRange() {
            assertThat(new GeoPoint(-90, -180)).isNotNull();
            assertThat(new GeoPoint(90, 180)).isNotNull();
        }

        @Test
        void rejectsOutOfRangeAndNaN() {
            assertThatThrownBy(() -> new GeoPoint(91, 0)).hasMessageStartingWith("latitude");
            assertThatThrownBy(() -> new GeoPoint(0, -181)).hasMessageStartingWith("longitude");
            assertThatThrownBy(() -> new GeoPoint(Double.NaN, 0)).hasMessageStartingWith("latitude");
        }
    }

    @Nested
    class SearchText {

        @Test
        void trimsAndCollapsesSpaces() {
            assertThat(GymSearchText.of("  Iron   Temple ").value()).isEqualTo("Iron Temple");
            assertThat(GymSearchText.of("Iron Temple").lowercase()).isEqualTo("iron temple");
        }

        @Test
        void escapesLikeWildcardsSoTheyMatchLiterally() {
            GymSearchText text = GymSearchText.of("100%_gym\\");

            assertThat(text.containsPattern()).isEqualTo("%100\\%\\_gym\\\\%");
            assertThat(text.prefixPattern()).isEqualTo("100\\%\\_gym\\\\%");
        }

        @Test
        void needsTwoToOneHundredCharacters() {
            assertThatThrownBy(() -> GymSearchText.of(" a ")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> GymSearchText.of(null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> GymSearchText.of("x".repeat(101))).isInstanceOf(IllegalArgumentException.class);
            assertThat(GymSearchText.of("x".repeat(100)).value()).hasSize(100);
        }
    }

    @Nested
    class OsmImportRules {

        @Test
        void aNamedPublicFitnessCentreBecomesAGym() {
            OsmElement element = element(OsmElementType.WAY, Map.of("leisure", "fitness_centre", "name", " Iron Temple ",
                    "addr:housenumber", "3810", "addr:street", "Bridgeport Way W", "addr:city", "University Place",
                    "addr:state", "WA", "addr:postcode", "98466"));

            OsmGym gym = OsmGymRules.toGym(element).orElseThrow();

            assertThat(gym.type()).isEqualTo(OsmElementType.WAY);
            assertThat(gym.osmId()).isEqualTo(42);
            assertThat(gym.name()).isEqualTo("Iron Temple");
            assertThat(gym.address()).isEqualTo("3810 Bridgeport Way W, University Place, WA 98466");
            assertThat(gym.position()).isEqualTo(UNIVERSITY_PLACE);
        }

        @Test
        void fallsBackToTheBrandWhenThereIsNoName() {
            assertThat(OsmGymRules.toGym(element(Map.of("brand", "Planet Fitness"))).orElseThrow().name())
                    .isEqualTo("Planet Fitness");
        }

        @Test
        void skipsElementsWithoutANameOrPosition() {
            assertThat(OsmGymRules.toGym(element(Map.of("leisure", "fitness_centre")))).isEmpty();
            assertThat(OsmGymRules.toGym(new OsmElement(OsmElementType.NODE, 1, null, Map.of("name", "Gym"))))
                    .isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"private", "no", "PRIVATE"})
        void skipsPrivateGyms(String access) {
            assertThat(OsmGymRules.toGym(element(Map.of("name", "Apartment Gym", "access", access)))).isEmpty();
        }

        @Test
        void keepsMembersOnlyGyms() {
            assertThat(OsmGymRules.toGym(element(Map.of("name", "Club Gym", "access", "customers")))).isPresent();
        }

        @ParameterizedTest
        @ValueSource(strings = {"Expand Yoga", "Club Pilates", "Pure Barre", "NASA Gymnastics", "Tacoma Dance Studio",
            "Elite Martial Arts", "Korean Tae Kwon Do", "The Little Gym", "Puyallup Cheer Academy",
            "The Handlebar Cycling Studio", "Super Jump Party Zone"})
        void skipsPlacesWhereNobodyLiftsByName(String name) {
            assertThat(OsmGymRules.toGym(element(Map.of("leisure", "fitness_centre", "name", name)))).isEmpty();
        }

        @Test
        void skipsPlacesWhoseSportsAreAllNonLifting() {
            assertThat(OsmGymRules.toGym(element(Map.of("name", "Studio 9", "sport", "yoga;pilates")))).isEmpty();
            // "fitness" alone is too general to rescue a yoga studio.
            assertThat(OsmGymRules.toGym(element(Map.of("name", "Studio 9", "sport", "fitness;yoga")))).isEmpty();
        }

        @Test
        void aLiftingSportWinsOverANonLiftingName() {
            assertThat(OsmGymRules.toGym(element(Map.of("name", "CrossFit & Yoga Loft", "sport", "crossfit;yoga"))))
                    .isPresent();
            assertThat(OsmGymRules.toGym(element(Map.of("name", "Calpians", "sport", "weightlifting")))).isPresent();
        }

        @Test
        void unknownSportsDoNotDropAGym() {
            assertThat(OsmGymRules.toGym(element(Map.of("name", "Strong Gym", "sport", "fitness")))).isPresent();
            assertThat(OsmGymRules.toGym(element(Map.of("name", "Strong Gym", "sport", "functional_training"))))
                    .isPresent();
        }

        @Test
        void buildsAddressesFromWhatIsThere() {
            assertThat(OsmGymRules.address(element(Map.of("addr:full", "1 Main St, Tacoma")))).contains("1 Main St, Tacoma");
            assertThat(OsmGymRules.address(element(Map.of("addr:city", "Kent", "addr:state", "WA"))))
                    .contains("Kent, WA");
            assertThat(OsmGymRules.address(element(Map.of("addr:street", "Main St")))).contains("Main St");
            // OSM separates several values with semicolons; the first is used.
            assertThat(OsmGymRules.address(element(Map.of("addr:housenumber", "27072;27073",
                    "addr:street", "Pacific Highway South", "addr:postcode", "98049;98198"))))
                    .contains("27072 Pacific Highway South, 98049");
        }

        @Test
        void aHouseNumberOrStateAloneIsNoAddress() {
            assertThat(OsmGymRules.address(element(Map.of("addr:housenumber", "22016", "addr:state", "WA")))).isEmpty();
            assertThat(OsmGymRules.address(element(Map.of()))).isEmpty();
        }

        @Test
        void overlongNamesAndAddressesAreShortened() {
            Map<String, String> tags = new HashMap<>();
            tags.put("name", "G".repeat(200));
            tags.put("addr:full", "A".repeat(400));

            OsmGym gym = OsmGymRules.toGym(element(tags)).orElseThrow();

            assertThat(gym.name()).hasSize(Gym.MAX_NAME_LENGTH);
            assertThat(gym.address()).hasSize(Gym.MAX_ADDRESS_LENGTH);
        }

        @Test
        void readsOverpassElementTypes() {
            assertThat(OsmElementType.fromOverpass("node")).contains(OsmElementType.NODE);
            assertThat(OsmElementType.fromOverpass("WAY")).contains(OsmElementType.WAY);
            assertThat(OsmElementType.fromOverpass("relation")).contains(OsmElementType.RELATION);
            assertThat(OsmElementType.fromOverpass("area")).isEmpty();
            assertThat(OsmElementType.fromOverpass(null)).isEmpty();
        }

        @Test
        void blankTagsCountAsMissing() {
            OsmElement element = new OsmElement(OsmElementType.NODE, 1, UNIVERSITY_PLACE, null);

            assertThat(element.tags()).isEmpty();
            assertThat(element(Map.of("name", "  ")).tag("name")).isEmpty();
        }

        private static OsmElement element(Map<String, String> tags) {
            return element(OsmElementType.NODE, tags);
        }

        private static OsmElement element(OsmElementType type, Map<String, String> tags) {
            return new OsmElement(type, 42, UNIVERSITY_PLACE, tags);
        }
    }

    @Nested
    class Submissions {

        private final UUID user = UUID.randomUUID();

        @Test
        void aMissingGymKeepsItsDetailsAndWaitsForReview() {
            GymSubmission s = GymSubmission.newGym(UUID.randomUUID(), user, " Iron Temple ", " ", UNIVERSITY_PLACE,
                    " near the mall ", NOW);

            assertThat(s.kind()).isEqualTo(SubmissionKind.NEW_GYM);
            assertThat(s.name()).contains("Iron Temple");
            assertThat(s.address()).isEmpty();
            assertThat(s.position()).contains(UNIVERSITY_PLACE);
            assertThat(s.note()).contains("near the mall");
            assertThat(s.gymId()).isEmpty();
            assertThat(s.reason()).isEmpty();
            assertThat(s.status()).isEqualTo(SubmissionStatus.PENDING);
            assertThat(s.userId()).isEqualTo(user);
            assertThat(s.createdAt()).isEqualTo(NOW);
        }

        @Test
        void aReportPointsAtAGymAndSaysWhy() {
            UUID gym = UUID.randomUUID();
            GymSubmission s = GymSubmission.report(UUID.randomUUID(), user, gym, ReportReason.CLOSED, null, NOW);

            assertThat(s.kind()).isEqualTo(SubmissionKind.REPORT);
            assertThat(s.gymId()).contains(gym);
            assertThat(s.reason()).contains(ReportReason.CLOSED);
            assertThat(s.name()).isEmpty();
            assertThat(s.position()).isEmpty();
            assertThat(s.note()).isEmpty();
        }

        @Test
        void stripsControlAndInvisibleCharacters() {
            GymSubmission s = GymSubmission.newGym(UUID.randomUUID(), user, "Iron\u0000 Temple​",
                    "1 Main\u0007 St", UNIVERSITY_PLACE, "line one\nline two\u0000", NOW);

            assertThat(s.name()).contains("Iron Temple");
            assertThat(s.address()).contains("1 Main St");
            assertThat(s.note()).contains("line one\nline two");
            assertThatThrownBy(() -> GymSubmission.newGym(UUID.randomUUID(), user, "\u0000​", null,
                    UNIVERSITY_PLACE, null, NOW)).hasMessageStartingWith("name");
        }

        @Test
        void rejectsBadValues() {
            assertThatThrownBy(() -> GymSubmission.newGym(UUID.randomUUID(), user, " ", null, UNIVERSITY_PLACE, null,
                    NOW)).hasMessageStartingWith("name");
            assertThatThrownBy(() -> GymSubmission.newGym(UUID.randomUUID(), user, "Gym", "a".repeat(301),
                    UNIVERSITY_PLACE, null, NOW)).hasMessageStartingWith("address");
            assertThatThrownBy(() -> GymSubmission.report(UUID.randomUUID(), user, UUID.randomUUID(),
                    ReportReason.CLOSED, "n".repeat(501), NOW)).hasMessageStartingWith("note");
        }
    }
}
