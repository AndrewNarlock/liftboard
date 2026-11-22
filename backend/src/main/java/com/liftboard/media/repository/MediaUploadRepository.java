package com.liftboard.media.repository;

import com.liftboard.media.domain.MediaUpload;
import com.liftboard.media.domain.UploadStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Database access for pre-signed uploads. */
public interface MediaUploadRepository extends JpaRepository<MediaUpload, UUID> {

    /**
     * Lists uploads that are still pending after a cut-off, oldest first, for clean-up.
     *
     * @param status the status to look for (pending)
     * @param cutoff uploads whose URL expired before this time
     * @param page how many to return (use the first page)
     * @return the uploads
     */
    @Query("select u from MediaUpload u where u.status = :status and u.expiresAt < :cutoff order by u.expiresAt")
    List<MediaUpload> findStale(@Param("status") UploadStatus status, @Param("cutoff") Instant cutoff, Pageable page);
}
