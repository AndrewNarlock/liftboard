package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * Profile pictures with the switch turned on. They are off in every real environment until each
 * picture is scanned before it shows (docs/PLAN.md section 16); the code stays, so it stays tested
 * here. {@code UserAccountIT} checks that they are refused while switched off.
 */
@TestPropertySource(properties = "liftboard.media.avatars-enabled=true")
class AvatarIT extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void anAvatarUploadIsReencodedAndServedFromASignedUrl() throws Exception {
        TestAccount me = signUp();
        byte[] photo = jpeg(1200, 900);

        String uploadId = uploadToStorage(me, photo, "image/jpeg");
        HttpResponse<String> set = call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", uploadId),
                me.accessToken());

        assertThat(set.statusCode()).isEqualTo(200);
        String avatarUrl = body(set).get("avatarUrl").asString();
        assertThat(avatarUrl).startsWith("/api/v1/media/local/media/avatars/" + me.id() + "/");
        HttpResponse<byte[]> image = HTTP_BYTES(avatarUrl);
        assertThat(image.statusCode()).isEqualTo(200);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(image.body()));
        assertThat(decoded.getWidth()).isEqualTo(512);
        assertThat(decoded.getHeight()).isEqualTo(512);
        assertThat(get(avatarUrl.replaceAll("sig=[0-9a-f]+", "sig=" + "0".repeat(64))).statusCode())
                .as("a tampered signature is refused").isEqualTo(403);
    }

    @Test
    void anUploadUrlAcceptsOnlyTheSignedSizeAndType() throws Exception {
        TestAccount me = signUp();
        byte[] photo = jpeg(300, 300);
        JsonNode ticket = body(call("POST", "/api/v1/media/uploads",
                Map.of("purpose", "AVATAR", "contentType", "image/jpeg", "sizeBytes", photo.length), me.accessToken()));
        String url = ticket.get("url").asString();

        HttpResponse<String> wrongType = send(HttpRequest.newBuilder(uri(url)).header("Content-Type", "image/png")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(photo)));
        byte[] bigger = new byte[photo.length + 10];
        HttpResponse<String> wrongSize = send(HttpRequest.newBuilder(uri(url)).header("Content-Type", "image/jpeg")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(bigger)));

        assertThat(wrongType.statusCode()).isEqualTo(403);
        assertThat(wrongSize.statusCode()).isEqualTo(403);
    }

    @Test
    void uploadsOfTheWrongTypeOrSizeAreRefusedUpFront() throws Exception {
        TestAccount me = signUp();

        assertThat(call("POST", "/api/v1/media/uploads",
                Map.of("purpose", "AVATAR", "contentType", "image/gif", "sizeBytes", 1000), me.accessToken())
                .statusCode()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/media/uploads",
                Map.of("purpose", "AVATAR", "contentType", "image/jpeg", "sizeBytes", 6 * 1024 * 1024),
                me.accessToken()).statusCode()).isEqualTo(400);
    }

    @Test
    void aFileThatIsNotAnImageIsRejectedAndCannotBeRetried() throws Exception {
        TestAccount me = signUp();
        byte[] notAnImage = "this is not a jpeg, just text pretending".getBytes();

        String uploadId = uploadToStorage(me, notAnImage, "image/jpeg");
        HttpResponse<String> first = call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", uploadId),
                me.accessToken());
        HttpResponse<String> retry = call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", uploadId),
                me.accessToken());

        assertThat(first.statusCode()).isEqualTo(400);
        assertThat(retry.statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT status FROM media_uploads WHERE id = ?::uuid", String.class, uploadId))
                .isEqualTo("REJECTED");
    }

    @Test
    void userBCannotUseUserAsUpload() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();
        String alicesUpload = uploadToStorage(alice, jpeg(300, 300), "image/jpeg");

        HttpResponse<String> response = call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", alicesUpload),
                bob.accessToken());

        assertThat(response.statusCode()).as("404, so existence is not revealed").isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT status FROM media_uploads WHERE id = ?::uuid", String.class,
                alicesUpload)).isEqualTo("PENDING");
        assertThat(call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", alicesUpload), alice.accessToken())
                .statusCode()).as("Alice can still use it").isEqualTo(200);
    }

    @Test
    void removingTheAvatarClearsIt() throws Exception {
        TestAccount me = signUp();
        call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", uploadToStorage(me, jpeg(200, 200), "image/jpeg")),
                me.accessToken());

        JsonNode profile = body(call("DELETE", "/api/v1/users/me/avatar", null, me.accessToken()));

        assertThat(profile.has("avatarUrl") && !profile.get("avatarUrl").isNull()).isFalse();
    }

    private String uploadToStorage(TestAccount account, byte[] bytes, String contentType) throws Exception {
        HttpResponse<String> created = call("POST", "/api/v1/media/uploads",
                Map.of("purpose", "AVATAR", "contentType", contentType, "sizeBytes", bytes.length),
                account.accessToken());
        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode ticket = body(created);
        assertThat(ticket.get("method").asString()).isEqualTo("PUT");
        HttpResponse<String> put = send(HttpRequest.newBuilder(uri(ticket.get("url").asString()))
                .header("Content-Type", contentType)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes)));
        assertThat(put.statusCode()).isEqualTo(200);
        return ticket.get("uploadId").asString();
    }

    private HttpResponse<byte[]> HTTP_BYTES(String path) throws Exception {
        return java.net.http.HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static byte[] jpeg(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", out);
        return out.toByteArray();
    }
}
