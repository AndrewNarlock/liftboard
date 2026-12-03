package com.liftboard.media.repository;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Stored files waiting to be deleted ({@code media_deletions}). SQL migrations cannot reach the
 * storage service, so they queue files here, and the worker's clean-up job deletes them.
 */
@Repository
public class MediaDeletionQueue {

    private final JdbcClient jdbc;

    /**
     * Creates the queue.
     *
     * @param jdbc database access
     */
    public MediaDeletionQueue(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Lists the oldest queued files.
     *
     * @param limit at most this many
     * @return the files, oldest first
     */
    public List<QueuedFile> oldest(int limit) {
        return jdbc.sql("SELECT area, object_key FROM media_deletions ORDER BY queued_at, object_key LIMIT :limit")
                .param("limit", limit)
                .query((rs, row) -> new QueuedFile(rs.getString("area"), rs.getString("object_key")))
                .list();
    }

    /**
     * Removes a file from the queue once it has been deleted from storage.
     *
     * @param file the file
     */
    public void remove(QueuedFile file) {
        jdbc.sql("DELETE FROM media_deletions WHERE area = :area AND object_key = :key")
                .param("area", file.area())
                .param("key", file.objectKey())
                .update();
    }

    /**
     * A queued file.
     *
     * @param area {@code QUARANTINE} or {@code MEDIA}
     * @param objectKey the key in that area
     */
    public record QueuedFile(String area, String objectKey) {
    }
}
