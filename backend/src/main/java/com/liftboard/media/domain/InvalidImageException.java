package com.liftboard.media.domain;

/**
 * The uploaded bytes are not an acceptable image. The message is safe to show to the uploader.
 */
public class InvalidImageException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message why the image was rejected, safe to show the user
     */
    public InvalidImageException(String message) {
        super(message);
    }

    /**
     * Creates the exception with the decoder's failure attached for the server log.
     *
     * @param message why the image was rejected, safe to show the user
     * @param cause the underlying failure
     */
    public InvalidImageException(String message, Throwable cause) {
        super(message, cause);
    }
}
