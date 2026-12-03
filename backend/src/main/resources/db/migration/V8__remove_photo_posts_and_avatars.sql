-- Photo posts are removed and profile pictures are switched off until each one is scanned before it
-- shows (docs/PLAN.md section 16, docs/adr/0018). Only test accounts exist at this point.

-- Files waiting to be deleted from storage. SQL cannot reach R2 or the disk, so the worker's clean-up
-- job deletes each file and then its row. Anything that removes a stored file can queue it here.
CREATE TABLE media_deletions (
    area       text        NOT NULL,
    object_key text        NOT NULL,
    queued_at  timestamptz NOT NULL DEFAULT now(),

    PRIMARY KEY (area, object_key),
    CONSTRAINT media_deletions_area CHECK (area IN ('QUARANTINE', 'MEDIA'))
);

-- Post photos and their unfinished uploads.
INSERT INTO media_deletions (area, object_key)
SELECT 'MEDIA', photo_key FROM posts WHERE photo_key IS NOT NULL
ON CONFLICT DO NOTHING;

INSERT INTO media_deletions (area, object_key)
SELECT 'QUARANTINE', object_key FROM media_uploads WHERE purpose = 'POST_PHOTO' AND status = 'PENDING'
ON CONFLICT DO NOTHING;

-- A text post that had only a photo has nothing left to show. Its likes, comments and notifications
-- go with it (ON DELETE CASCADE).
DELETE FROM posts WHERE kind = 'TEXT' AND body IS NULL;

ALTER TABLE posts DROP CONSTRAINT posts_record_no_photo;
ALTER TABLE posts DROP CONSTRAINT posts_text_has_content;
ALTER TABLE posts DROP COLUMN photo_key;
ALTER TABLE posts ADD CONSTRAINT posts_text_has_body CHECK (kind <> 'TEXT' OR body IS NOT NULL);

DELETE FROM media_uploads WHERE purpose = 'POST_PHOTO';
ALTER TABLE media_uploads DROP CONSTRAINT media_uploads_purpose;
ALTER TABLE media_uploads ADD CONSTRAINT media_uploads_purpose CHECK (purpose IN ('AVATAR'));

-- Everyone shows the default picture. The avatar column and code stay for when pictures come back.
INSERT INTO media_deletions (area, object_key)
SELECT 'MEDIA', avatar_key FROM users WHERE avatar_key IS NOT NULL
ON CONFLICT DO NOTHING;

UPDATE users SET avatar_key = NULL WHERE avatar_key IS NOT NULL;
