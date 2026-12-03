-- Boards rank by the weight actually lifted, then by reps, and only the big three remain
-- (docs/adr/0020). The estimated one-rep max stays on each lift, shown for interest only.

-- Overhead press is no longer a lift. Its logs are deleted, with their record posts, likes, comments
-- (ON DELETE CASCADE on posts.lift_id) and gym records (gym_records.best_lift_id). Its notifications
-- and any outbox events about it go too, so no handler reads a lift type that no longer exists.
DELETE FROM notifications WHERE lift_type = 'OHP';
DELETE FROM outbox_events WHERE payload ->> 'liftType' = 'OHP';
DELETE FROM lifts WHERE lift_type = 'OHP';
DELETE FROM gym_records WHERE lift_type = 'OHP';

ALTER TABLE lifts DROP CONSTRAINT lifts_lift_type;
ALTER TABLE lifts ADD CONSTRAINT lifts_lift_type CHECK (lift_type IN ('SQUAT', 'BENCH', 'DEADLIFT'));
ALTER TABLE gym_records DROP CONSTRAINT gym_records_lift_type;
ALTER TABLE gym_records ADD CONSTRAINT gym_records_lift_type CHECK (lift_type IN ('SQUAT', 'BENCH', 'DEADLIFT'));
ALTER TABLE notifications DROP CONSTRAINT notifications_lift_type;
ALTER TABLE notifications ADD CONSTRAINT notifications_lift_type CHECK (lift_type IN ('SQUAT', 'BENCH', 'DEADLIFT'));

-- Every board reads one slice: one gym, one lift, one tier, heaviest first, then most reps.
DROP INDEX lifts_board;
CREATE INDEX lifts_board ON lifts (gym_id, lift_type, verification_status, weight_kg DESC, reps DESC);

-- Each lifter's best per gym, lift and tier is now their heaviest set (then most reps). The table
-- is derived from lifts, so it is rebuilt here rather than converted.
DELETE FROM gym_records;
DROP INDEX gym_records_rank;
ALTER TABLE gym_records RENAME COLUMN best_e1rm_kg TO best_weight_kg;
ALTER TABLE gym_records ADD COLUMN best_reps smallint NOT NULL;
ALTER TABLE gym_records ADD CONSTRAINT gym_records_best_reps CHECK (best_reps BETWEEN 1 AND 10);

INSERT INTO gym_records (gym_id, lift_type, user_id, verification_status, best_lift_id, best_weight_kg, best_reps,
                         achieved_at, updated_at)
SELECT DISTINCT ON (gym_id, lift_type, user_id, verification_status)
       gym_id, lift_type, user_id, verification_status, id, weight_kg, reps, performed_at, now()
FROM lifts
ORDER BY gym_id, lift_type, user_id, verification_status, weight_kg DESC, reps DESC, performed_at, id;

-- Record holders at a gym: heaviest first, then most reps, then the earlier lift.
CREATE INDEX gym_records_rank
    ON gym_records (gym_id, lift_type, verification_status, best_weight_kg DESC, best_reps DESC, achieved_at);
