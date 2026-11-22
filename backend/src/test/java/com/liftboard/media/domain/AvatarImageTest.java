package com.liftboard.media.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.id.Ids;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Avatar re-encoding with real image bytes, including hostile files. */
class AvatarImageTest {

    @Test
    void reencodesAJpegToA512SquareJpeg() throws Exception {
        byte[] out = AvatarImage.reencode(image("jpeg", 1600, 1200, Color.RED), "image/jpeg");

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(out));
        assertThat(decoded.getWidth()).isEqualTo(512);
        assertThat(decoded.getHeight()).isEqualTo(512);
        assertThat(AvatarImage.detect(out)).isEqualTo(AvatarImage.Format.JPEG);
    }

    @Test
    void cropsTheCentreSquare() throws Exception {
        // A wide image: blue on the left and right thirds, green in the middle.
        BufferedImage wide = new BufferedImage(300, 100, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 300; x++) {
            for (int y = 0; y < 100; y++) {
                wide.setRGB(x, y, (x >= 100 && x < 200 ? Color.GREEN : Color.BLUE).getRGB());
            }
        }
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(AvatarImage.reencode(encode(wide, "png"), "image/png")));

        Color centre = new Color(decoded.getRGB(256, 256));
        assertThat(centre.getGreen()).isGreaterThan(200);
        assertThat(centre.getBlue()).isLessThan(60);
    }

    @Test
    void stripsExifAndGpsMetadata() throws Exception {
        byte[] withExif = insertExif(image("jpeg", 800, 800, Color.ORANGE), "GPSLatitude 47.6062 SECRET-CAMERA");

        byte[] out = AvatarImage.reencode(withExif, "image/jpeg");

        String text = new String(out, StandardCharsets.ISO_8859_1);
        assertThat(new String(withExif, StandardCharsets.ISO_8859_1)).contains("SECRET-CAMERA");
        assertThat(text).doesNotContain("Exif", "SECRET-CAMERA", "GPSLatitude");
    }

    @Test
    void turnsTransparentPngAreasWhite() throws Exception {
        BufferedImage transparent = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(
                AvatarImage.reencode(encode(transparent, "png"), "image/png")));

        assertThat(new Color(decoded.getRGB(10, 10)).getRed()).isGreaterThan(240);
    }

    @Test
    void refusesFilesThatAreNotJpegOrPng() {
        assertThatThrownBy(() -> AvatarImage.reencode("GIF89a........".getBytes(StandardCharsets.US_ASCII), "image/jpeg"))
                .isInstanceOf(InvalidImageException.class).hasMessageContaining("JPEG or PNG");
        assertThatThrownBy(() -> AvatarImage.detect(new byte[3])).isInstanceOf(InvalidImageException.class);
        assertThatThrownBy(() -> AvatarImage.detect(null)).isInstanceOf(InvalidImageException.class);
    }

    @Test
    void refusesAFileThatDoesNotMatchTheDeclaredType() throws Exception {
        assertThatThrownBy(() -> AvatarImage.reencode(image("png", 100, 100, Color.RED), "image/jpeg"))
                .isInstanceOf(InvalidImageException.class).hasMessageContaining("declared type");
    }

    @Test
    void refusesTinyImages() throws Exception {
        assertThatThrownBy(() -> AvatarImage.reencode(image("png", 32, 32, Color.RED), "image/png"))
                .isInstanceOf(InvalidImageException.class).hasMessageContaining("at least 64 pixels");
    }

    @Test
    void refusesADecompressionBombWithoutDecodingIt() throws Exception {
        // A valid PNG header claiming 60000 x 60000 pixels (3.6 gigapixels) with almost no data.
        byte[] bomb = pngHeaderClaiming(60_000, 60_000);

        assertThatThrownBy(() -> AvatarImage.reencode(bomb, "image/png"))
                .isInstanceOf(InvalidImageException.class).hasMessageContaining("too large");
    }

    @Test
    void refusesCorruptData() {
        byte[] corrupt = new byte[2000];
        corrupt[0] = (byte) 0xFF;
        corrupt[1] = (byte) 0xD8;
        corrupt[2] = (byte) 0xFF;
        assertThatThrownBy(() -> AvatarImage.reencode(corrupt, "image/jpeg")).isInstanceOf(InvalidImageException.class);
    }

    @Test
    void dimensionLimits() throws Exception {
        AvatarImage.checkDimensions(64, 64);
        AvatarImage.checkDimensions(7000, 7000);
        assertThatThrownBy(() -> AvatarImage.checkDimensions(10_001, 100)).isInstanceOf(InvalidImageException.class);
        assertThatThrownBy(() -> AvatarImage.checkDimensions(8000, 8000)).isInstanceOf(InvalidImageException.class);
    }

    @Test
    void anUploadCanOnlyBeFinishedByItsOwnerOnce() {
        var owner = Ids.newId();
        Instant now = Instant.parse("2026-11-22T12:00:00Z");
        MediaUpload upload = new MediaUpload(Ids.newId(), owner, UploadPurpose.AVATAR, "uploads/x", "image/jpeg", 1000,
                now, now.plusSeconds(300));

        assertThat(upload.canBeFinishedBy(owner, UploadPurpose.AVATAR)).isTrue();
        assertThat(upload.canBeFinishedBy(Ids.newId(), UploadPurpose.AVATAR)).isFalse();
        upload.complete(now);
        assertThat(upload.status()).isEqualTo(UploadStatus.COMPLETED);
        assertThat(upload.canBeFinishedBy(owner, UploadPurpose.AVATAR)).isFalse();
        assertThatThrownBy(() -> upload.reject(now)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new MediaUpload(Ids.newId(), owner, UploadPurpose.AVATAR, "k", "image/gif", 10, now, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MediaUpload(Ids.newId(), owner, UploadPurpose.AVATAR, "k", "image/png",
                6 * 1024 * 1024, now, now)).isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] image(String format, int width, int height, Color color) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.dispose();
        return encode(image, format);
    }

    private static byte[] encode(BufferedImage image, String format) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    /** Inserts an APP1 "Exif" segment right after the JPEG start marker. */
    private static byte[] insertExif(byte[] jpeg, String payload) {
        byte[] data = ("Exif\0\0" + payload).getBytes(StandardCharsets.ISO_8859_1);
        ByteBuffer out = ByteBuffer.allocate(jpeg.length + data.length + 4);
        out.put(jpeg, 0, 2);
        out.put((byte) 0xFF).put((byte) 0xE1).putShort((short) (data.length + 2)).put(data);
        out.put(jpeg, 2, jpeg.length - 2);
        return out.array();
    }

    private static byte[] pngHeaderClaiming(int width, int height) {
        ByteBuffer ihdr = ByteBuffer.allocate(13).putInt(width).putInt(height)
                .put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        byte[] type = "IHDR".getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(type);
        crc.update(ihdr.array());
        ByteBuffer png = ByteBuffer.allocate(8 + 4 + 4 + 13 + 4 + 12);
        png.put(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        png.putInt(13).put(type).put(ihdr.array()).putInt((int) crc.getValue());
        png.putInt(0).put("IEND".getBytes(StandardCharsets.US_ASCII)).putInt(0xAE426082);
        return png.array();
    }
}
