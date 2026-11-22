package com.liftboard.media.domain;

/** Where an upload is in its life. */
public enum UploadStatus {
    /** A pre-signed URL was handed out; the file may or may not have arrived yet. */
    PENDING,
    /** The file was checked and moved to the media bucket. */
    COMPLETED,
    /** The file failed a check, or never arrived before the URL expired. */
    REJECTED
}
