package com.liftboard.gyms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liftboard.gyms.domain.BoundingBox;
import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.domain.OsmElement;
import com.liftboard.gyms.domain.OsmElementType;
import com.liftboard.gyms.service.OsmGymImporter.ImportResult;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/** Downloading, reading and running the OpenStreetMap import, without a database. */
class OsmImportTest {

    private static final BoundingBox AREA = new BoundingBox(-122.88, 47.01, -122.22, 47.46);
    private static final OverpassResponseParser PARSER = new OverpassResponseParser(JsonMapper.builder().build());

    private static GymProperties properties(String overpassUrl, Map<String, String> areas, String area, String file) {
        return new GymProperties(200, 20, 50, 50, new GymProperties.AreaCache(Duration.ofMinutes(5), 100),
                new GymProperties.OsmImport(overpassUrl, Duration.ofSeconds(30), areas, true, area, file));
    }

    private static InputStream sample() {
        return OsmImportTest.class.getResourceAsStream("/gyms/overpass-sample.json");
    }

    @Nested
    class Query {

        @Test
        void asksForGymsInTheBoxInOverpassOrder() {
            String query = OverpassQuery.forBox(AREA, 90);

            assertThat(query).startsWith("[out:json][timeout:90];")
                    .contains("nwr[\"leisure\"=\"fitness_centre\"](47.010000,-122.880000,47.460000,-122.220000);")
                    .contains("nwr[\"amenity\"=\"gym\"]")
                    .contains("[\"sport\"~\"fitness|weightlifting|powerlifting|crossfit|bodybuilding|strongman\"]")
                    .endsWith("out center tags;\n");
        }

        @Test
        void refusesABoxAcrossLongitude180() {
            assertThatThrownBy(() -> OverpassQuery.forBox(new BoundingBox(179, 0, -179, 1), 90))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class Parser {

        @Test
        void readsNodesAndWayCentresAndSkipsWhatItCannotRead() {
            List<OsmElement> elements = PARSER.parse(sample());

            assertThat(elements).extracting(OsmElement::id).containsExactly(1001L, 2002L, 3003L, 5005L, 6006L);
            OsmElement node = elements.get(0);
            assertThat(node.type()).isEqualTo(OsmElementType.NODE);
            assertThat(node.position()).isEqualTo(new GeoPoint(47.2357, -122.5504));
            assertThat(node.tag("addr:city")).contains("University Place");
            OsmElement way = elements.get(1);
            assertThat(way.type()).isEqualTo(OsmElementType.WAY);
            assertThat(way.position()).isEqualTo(new GeoPoint(47.25, -122.45));
            // Only string tags are kept.
            assertThat(way.tags()).doesNotContainKey("levels").containsEntry("sport", "powerlifting");
            assertThat(elements.get(3).position()).isNull();
            assertThat(elements.get(4).position()).isNull();
        }

        @Test
        void refusesSomethingThatIsNotAnOverpassResponse() {
            assertThatThrownBy(() -> PARSER.parse(stream("{\"hello\": 1}")))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void refusesAPartialAnswer() {
            String partial = "{\"elements\": [], \"remark\": \"runtime error: Query timed out in \\\"query\\\"\"}";

            assertThatThrownBy(() -> PARSER.parse(stream(partial))).hasMessageContaining("did not finish");
        }

        private static InputStream stream(String text) {
            return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Nested
    class Client {

        private HttpServer server;

        @AfterEach
        void stop() {
            if (server != null) {
                server.stop(0);
            }
        }

        private String serve(int status, byte[] body, AtomicReference<String> request,
                AtomicReference<String> userAgent) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/interpreter", exchange -> {
                request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/interpreter";
        }

        @Test
        void postsTheQueryAndReturnsTheResponse() throws Exception {
            AtomicReference<String> request = new AtomicReference<>();
            AtomicReference<String> userAgent = new AtomicReference<>();
            byte[] body = sample().readAllBytes();
            OverpassClient client = new OverpassClient(properties(serve(200, body, request, userAgent), Map.of(), null,
                    null));

            try (InputStream in = client.download(AREA)) {
                assertThat(PARSER.parse(in)).hasSize(5);
            }
            String query = URLDecoder.decode(request.get().substring("data=".length()), StandardCharsets.UTF_8);
            assertThat(query).isEqualTo(OverpassQuery.forBox(AREA, 30));
            assertThat(userAgent.get()).isEqualTo(OverpassClient.USER_AGENT);
        }

        @Test
        void aBusyServerIsAnError() throws Exception {
            OverpassClient client = new OverpassClient(properties(serve(429, "busy".getBytes(StandardCharsets.UTF_8),
                    new AtomicReference<>(), new AtomicReference<>()), Map.of(), null, null));

            assertThatThrownBy(() -> client.download(AREA)).isInstanceOf(IOException.class)
                    .hasMessageContaining("HTTP 429");
        }
    }

    @Nested
    class Runner {

        private final OverpassClient overpass = mock(OverpassClient.class);
        private final OsmGymImporter importer = mock(OsmGymImporter.class);

        @TempDir
        Path folder;

        @Test
        void importsASavedFile() throws Exception {
            Path file = folder.resolve("saved.json");
            try (InputStream in = sample()) {
                Files.copy(in, file);
            }
            when(importer.importElements(anyList())).thenReturn(new ImportResult(5, 3, 0, 2, 0, 0));

            new GymImportRunner(properties("http://unused", Map.of(), null, file.toString()), overpass, PARSER, importer)
                    .run(null);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<OsmElement>> elements = ArgumentCaptor.forClass(List.class);
            verify(importer).importElements(elements.capture());
            assertThat(elements.getValue()).hasSize(5);
        }

        @Test
        void downloadsANamedArea() throws Exception {
            when(overpass.download(AREA)).thenReturn(sample());
            when(importer.importElements(anyList())).thenReturn(new ImportResult(5, 3, 0, 2, 0, 0));
            GymProperties props = properties("http://unused", Map.of("south-puget-sound", "-122.88,47.01,-122.22,47.46"),
                    "south-puget-sound", null);

            new GymImportRunner(props, overpass, PARSER, importer).run(null);

            verify(overpass).download(AREA);
        }

        @Test
        void needsAnAreaOrAFile() {
            GymImportRunner runner = new GymImportRunner(properties("http://unused", Map.of("a", "1,2,3,4"), " ", null),
                    overpass, PARSER, importer);

            assertThatThrownBy(() -> runner.run(null)).hasMessageContaining("Known areas: [a]");
            assertThatThrownBy(() -> runner.areaBox("nowhere")).hasMessageContaining("Unknown area 'nowhere'");
        }
    }
}
