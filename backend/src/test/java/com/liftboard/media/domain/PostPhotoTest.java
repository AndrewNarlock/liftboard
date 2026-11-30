package com.liftboard.media.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Post photos: shape kept, size capped, metadata stripped, real type checked. */
class PostPhotoTest {

    @Test
    void shrinksALargePhotoToTheMaximumKeepingItsShape() throws Exception {
        byte[] out = PostPhoto.reencode(image("jpeg", 3200, 1800), "image/jpeg");

        BufferedImage read = ImageIO.read(new ByteArrayInputStream(out));
        assertThat(AvatarImage.detect(out)).isEqualTo(AvatarImage.Format.JPEG);
        assertThat(read.getWidth()).isEqualTo(1600);
        assertThat(read.getHeight()).isEqualTo(900);
    }

    @Test
    void neverEnlargesASmallPhoto() throws Exception {
        BufferedImage read = ImageIO.read(new ByteArrayInputStream(PostPhoto.reencode(image("png", 640, 480), "image/png")));
        assertThat(read.getWidth()).isEqualTo(640);
        assertThat(read.getHeight()).isEqualTo(480);
    }

    @Test
    void outputSizeKeepsTallPhotosTall() {
        assertThat(PostPhoto.outputSize(1000, 4000)).containsExactly(400, 1600);
        assertThat(PostPhoto.outputSize(1600, 1600)).containsExactly(1600, 1600);
        assertThat(PostPhoto.outputSize(64, 9000)).containsExactly(11, 1600);
    }

    @Test
    void stripsExifAndGpsMetadata() throws Exception {
        byte[] withExif = insertExif(image("jpeg", 800, 600), "GPSLatitude 47.2529 SECRET-CAMERA");

        byte[] out = PostPhoto.reencode(withExif, "image/jpeg");

        assertThat(new String(out, StandardCharsets.ISO_8859_1)).doesNotContain("Exif", "SECRET-CAMERA", "GPSLatitude");
    }

    @Test
    void refusesAFileThatDoesNotMatchTheDeclaredType() throws Exception {
        byte[] png = image("png", 200, 200);
        assertThatThrownBy(() -> PostPhoto.reencode(png, "image/jpeg")).isInstanceOf(InvalidImageException.class);
    }

    @Test
    void refusesFilesThatAreNotImages() {
        byte[] text = "<html>not an image</html>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> PostPhoto.reencode(text, "image/jpeg")).isInstanceOf(InvalidImageException.class);
    }

    @Test
    void refusesTinyImages() throws Exception {
        byte[] tiny = image("png", 32, 32);
        assertThatThrownBy(() -> PostPhoto.reencode(tiny, "image/png")).isInstanceOf(InvalidImageException.class);
    }

    @Test
    void photoUploadsAcceptLargerFilesThanAvatars() {
        assertThat(UploadPurpose.POST_PHOTO.maxBytes()).isGreaterThan(UploadPurpose.AVATAR.maxBytes());
        assertThat(UploadPurpose.POST_PHOTO.accepts("image/jpeg")).isTrue();
        assertThat(UploadPurpose.POST_PHOTO.accepts("image/gif")).isFalse();
    }

    private static byte[] image(String format, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, width, height);
        g.dispose();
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
}
