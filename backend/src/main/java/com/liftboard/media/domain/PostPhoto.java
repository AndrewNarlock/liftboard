package com.liftboard.media.domain;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * Turns an uploaded photo into a safe photo for a post: a fresh JPEG at most {@value #MAX_SIDE}
 * pixels on its long side, keeping its shape, with no metadata.
 *
 * <p>It takes the same safety steps as {@link AvatarImage}: the real format is read from the
 * file's first bytes, the size is checked from the header before any pixels are decoded, large
 * images are decoded with subsampling, and the output is drawn onto a new canvas and written by a
 * new encoder, so no EXIF, GPS or hidden payload survives.
 */
public final class PostPhoto {

    /** Longest side of the output, in pixels. Smaller photos are not enlarged. */
    public static final int MAX_SIDE = 1600;

    private PostPhoto() {
    }

    /**
     * Re-encodes an uploaded image for a post.
     *
     * @param bytes the uploaded file
     * @param declaredContentType the type the client said it would upload
     * @return a JPEG with no metadata
     * @throws InvalidImageException if the file is not a valid JPEG or PNG of acceptable size, or is
     *     not the type that was declared
     */
    public static byte[] reencode(byte[] bytes, String declaredContentType) throws InvalidImageException {
        AvatarImage.Format format = AvatarImage.detect(bytes);
        if (!format.contentType().equals(declaredContentType)) {
            throw new InvalidImageException("The file does not match the declared type.");
        }
        BufferedImage decoded = AvatarImage.decode(bytes, format,
                (width, height) -> Math.max(1, Math.max(width, height) / (MAX_SIDE * 2)));
        return AvatarImage.writeJpeg(scale(decoded));
    }

    /**
     * Returns the output size for a source size: the long side at most {@value #MAX_SIDE}, the shape
     * kept, never enlarged.
     *
     * @param width the source width
     * @param height the source height
     * @return {width, height}
     */
    static int[] outputSize(int width, int height) {
        int longSide = Math.max(width, height);
        if (longSide <= MAX_SIDE) {
            return new int[] {width, height};
        }
        double factor = (double) MAX_SIDE / longSide;
        return new int[] {Math.max(1, (int) Math.round(width * factor)), Math.max(1, (int) Math.round(height * factor))};
    }

    private static BufferedImage scale(BufferedImage source) {
        int[] size = outputSize(source.getWidth(), source.getHeight());
        BufferedImage output = new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_RGB);
        Graphics2D g = output.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // Transparent PNG areas become white rather than black.
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, size[0], size[1]);
            g.drawImage(source, 0, 0, size[0], size[1], null);
        } finally {
            g.dispose();
        }
        return output;
    }
}
