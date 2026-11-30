package com.liftboard.media.domain;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.function.IntBinaryOperator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

/**
 * Turns an uploaded photo into a safe avatar: a fresh 512 x 512 JPEG with no metadata.
 *
 * <p>Safety steps, in order:
 * <ol>
 *   <li>The real format is read from the file's first bytes, not from what the client claimed.
 *   <li>Width and height are read from the header before any pixels are decoded, so a tiny file
 *       that claims to be enormous (a "decompression bomb") is refused without using memory.
 *   <li>Large images are decoded with subsampling, so memory use stays bounded.
 *   <li>The output is drawn onto a new canvas and written by a new encoder, so nothing from the
 *       original file survives: no EXIF, no GPS coordinates, no camera details, no hidden payload.
 * </ol>
 *
 * <p>Pure code with no framework or database, so it is tested directly with real image bytes.
 */
public final class AvatarImage {

    /** Side length of the output square, in pixels. */
    public static final int SIZE = 512;
    /** Smallest accepted side, in pixels. */
    public static final int MIN_SIDE = 64;
    /** Largest accepted side, in pixels. */
    public static final int MAX_SIDE = 10_000;
    /** Largest accepted pixel count (width x height). */
    public static final long MAX_PIXELS = 50_000_000L;

    private static final float JPEG_QUALITY = 0.85f;

    private AvatarImage() {
    }

    /** Image formats accepted for avatars, detected from the first bytes of the file. */
    public enum Format {
        /** JPEG: starts with FF D8 FF. */
        JPEG("image/jpeg"),
        /** PNG: starts with the 8-byte PNG signature. */
        PNG("image/png");

        private final String contentType;

        Format(String contentType) {
            this.contentType = contentType;
        }

        /**
         * Returns the MIME type of this format.
         *
         * @return for example {@code image/jpeg}
         */
        public String contentType() {
            return contentType;
        }
    }

    /**
     * Detects the format from the file's magic bytes.
     *
     * @param bytes the file
     * @return the format
     * @throws InvalidImageException if it is neither JPEG nor PNG
     */
    public static Format detect(byte[] bytes) throws InvalidImageException {
        if (bytes != null && bytes.length >= 8) {
            if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
                return Format.JPEG;
            }
            if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                    && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
                return Format.PNG;
            }
        }
        throw new InvalidImageException("The file must be a JPEG or PNG image.");
    }

    /**
     * Re-encodes an uploaded image as an avatar.
     *
     * @param bytes the uploaded file
     * @param declaredContentType the type the client said it would upload
     * @return a 512 x 512 JPEG with no metadata
     * @throws InvalidImageException if the file is not a valid JPEG or PNG of acceptable size, or
     *     is not the type that was declared
     */
    public static byte[] reencode(byte[] bytes, String declaredContentType) throws InvalidImageException {
        Format format = detect(bytes);
        if (!format.contentType().equals(declaredContentType)) {
            throw new InvalidImageException("The file does not match the declared type.");
        }
        // Decode large images at reduced resolution: never more than needed for the output.
        BufferedImage decoded = decode(bytes, format, (width, height) -> Math.max(1, Math.min(width, height) / (SIZE * 2)));
        BufferedImage square = cropAndScale(decoded);
        return writeJpeg(square);
    }

    /**
     * Decodes an image after checking its dimensions from the header.
     *
     * @param bytes the file
     * @param format its detected format
     * @param subsampling picks the decode step (1 = full size) from the width and height, so large
     *     images never use more memory than the output needs
     * @return the pixels
     * @throws InvalidImageException if the image cannot be read or its size is out of range
     */
    static BufferedImage decode(byte[] bytes, Format format, IntBinaryOperator subsampling)
            throws InvalidImageException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format.name());
            if (input == null || !readers.hasNext()) {
                throw new InvalidImageException("The image could not be read.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                checkDimensions(width, height);
                ImageReadParam param = reader.getDefaultReadParam();
                int step = Math.max(1, subsampling.applyAsInt(width, height));
                param.setSourceSubsampling(step, step, 0, 0);
                BufferedImage image = reader.read(0, param);
                if (image == null) {
                    throw new InvalidImageException("The image could not be read.");
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            // Decoders throw a range of runtime exceptions on corrupt input (for example CMYK JPEGs).
            throw new InvalidImageException("The image could not be read.", e);
        }
    }

    static void checkDimensions(int width, int height) throws InvalidImageException {
        if (width < MIN_SIDE || height < MIN_SIDE) {
            throw new InvalidImageException("The image must be at least " + MIN_SIDE + " pixels on each side.");
        }
        if (width > MAX_SIDE || height > MAX_SIDE || (long) width * height > MAX_PIXELS) {
            throw new InvalidImageException("The image is too large.");
        }
    }

    private static BufferedImage cropAndScale(BufferedImage source) {
        int side = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - side) / 2;
        int y = (source.getHeight() - side) / 2;
        BufferedImage output = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = output.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // Transparent PNG areas become white rather than black.
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, SIZE, SIZE);
            g.drawImage(source, 0, 0, SIZE, SIZE, x, y, x + side, y + side, null);
        } finally {
            g.dispose();
        }
        return output;
    }

    /**
     * Writes pixels as a fresh JPEG with only the minimal JFIF header.
     *
     * @param image the pixels
     * @return the JPEG bytes
     * @throws InvalidImageException if encoding fails
     */
    static byte[] writeJpeg(BufferedImage image) throws InvalidImageException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IllegalStateException("No JPEG encoder in this JVM");
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(64 * 1024);
        try (ImageOutputStream output = ImageIO.createImageOutputStream(buffer)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            // No metadata argument: the file gets only the minimal JFIF header.
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new InvalidImageException("The image could not be processed.", e);
        } finally {
            writer.dispose();
        }
        return buffer.toByteArray();
    }
}
