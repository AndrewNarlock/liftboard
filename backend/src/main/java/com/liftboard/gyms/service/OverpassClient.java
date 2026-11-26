package com.liftboard.gyms.service;

import com.liftboard.gyms.domain.BoundingBox;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/**
 * Downloads candidate gyms from the Overpass API, which serves OpenStreetMap data.
 *
 * <p>The public Overpass servers ask for light use and an identifying User-Agent; the import runs
 * by hand, rarely, one area at a time.
 */
@Component
public class OverpassClient {

    /** Names the software, not a person, as the Overpass usage policy asks. */
    static final String USER_AGENT = "liftboard-gym-import/1.0";

    private final GymProperties properties;
    private final HttpClient http;

    /**
     * Creates the client.
     *
     * @param properties the Overpass URL and timeout
     */
    public OverpassClient(GymProperties properties) {
        this.properties = properties;
        this.http = HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * Downloads the candidates in a box.
     *
     * @param box the area
     * @return the Overpass JSON response; the caller closes it
     * @throws IOException if the download fails or the server does not answer 200
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public InputStream download(BoundingBox box) throws IOException, InterruptedException {
        long timeoutSeconds = properties.osmImport().timeout().toSeconds();
        String form = "data=" + URLEncoder.encode(OverpassQuery.forBox(box, timeoutSeconds), StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.osmImport().overpassUrl()))
                .timeout(properties.osmImport().timeout().plusSeconds(30))
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            throw new IOException("Overpass answered HTTP " + response.statusCode()
                    + "; the public servers are often busy, so try again in a few minutes");
        }
        return response.body();
    }
}
