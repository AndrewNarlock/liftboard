-- V3: gyms for the map, and what users send about them (Phase 2).
-- Design notes: docs/PLAN.md sections 5.2 and 6.1, docs/adr/0008 (map) and 0009 (area cache).
-- Conventions are listed at the top of V2.

-- Gyms. Most come from OpenStreetMap (source OSM, keyed by OSM element type and id so a re-import
-- updates rows instead of duplicating them); the rest are user suggestions a moderator approved.
--
-- latitude and longitude are what the application reads and writes. location is derived from them
-- by the database, so the two can never disagree, and it is what the spatial indexes use.
CREATE TABLE gyms (
    id         uuid             PRIMARY KEY,
    osm_type   text,
    osm_id     bigint,
    name       text             NOT NULL,
    address    text,
    latitude   double precision NOT NULL,
    longitude  double precision NOT NULL,
    location   geography(Point, 4326)
               GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(longitude, latitude), 4326)::geography) STORED,
    source     text             NOT NULL,
    status     text             NOT NULL DEFAULT 'ACTIVE',
    created_at timestamptz      NOT NULL,
    updated_at timestamptz      NOT NULL,
    version    bigint           NOT NULL DEFAULT 0,

    CONSTRAINT gyms_name_length CHECK (char_length(name) BETWEEN 1 AND 120),
    CONSTRAINT gyms_address_length CHECK (char_length(address) <= 300),
    CONSTRAINT gyms_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT gyms_longitude CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT gyms_source CHECK (source IN ('OSM', 'USER')),
    CONSTRAINT gyms_status CHECK (status IN ('ACTIVE', 'CLOSED')),
    CONSTRAINT gyms_osm_type CHECK (osm_type IN ('NODE', 'WAY', 'RELATION')),
    -- An OSM gym always has its OSM reference, and only OSM gyms have one.
    CONSTRAINT gyms_osm_reference CHECK (
        (source = 'OSM' AND osm_type IS NOT NULL AND osm_id IS NOT NULL)
        OR (source <> 'OSM' AND osm_type IS NULL AND osm_id IS NULL)),
    CONSTRAINT gyms_osm_unique UNIQUE (osm_type, osm_id)
);

-- The map sends its visible rectangle. A planar bounding-box test on the geometry walks this index
-- (O(log n + k)); see GymQueries.inBox.
CREATE INDEX gyms_active_box ON gyms USING gist ((location::geometry)) WHERE status = 'ACTIVE';
-- Radius search ("within 10 km") and nearest-first ordering use true distances on the geography.
CREATE INDEX gyms_active_location ON gyms USING gist (location) WHERE status = 'ACTIVE';
-- Partial-name search ("iron" finds "Iron Temple Gym"), and search by street or town.
CREATE INDEX gyms_active_name_trgm ON gyms USING gin (name gin_trgm_ops) WHERE status = 'ACTIVE';
CREATE INDEX gyms_active_address_trgm ON gyms USING gin (address gin_trgm_ops) WHERE status = 'ACTIVE';

-- What users send about gyms: a missing gym to add (NEW_GYM), or a problem with an existing one
-- (REPORT). A moderator reviews them; the review queue arrives with moderation in Phase 5.
CREATE TABLE gym_submissions (
    id          uuid             PRIMARY KEY,
    user_id     uuid             NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind        text             NOT NULL,
    gym_id      uuid             REFERENCES gyms (id) ON DELETE CASCADE,
    reason      text,
    name        text,
    address     text,
    latitude    double precision,
    longitude   double precision,
    note        text,
    status      text             NOT NULL DEFAULT 'PENDING',
    created_at  timestamptz      NOT NULL,
    reviewed_at timestamptz,

    CONSTRAINT gym_submissions_kind CHECK (kind IN ('NEW_GYM', 'REPORT')),
    CONSTRAINT gym_submissions_reason CHECK (
        reason IN ('CLOSED', 'WRONG_LOCATION', 'WRONG_DETAILS', 'DUPLICATE', 'NOT_A_GYM')),
    CONSTRAINT gym_submissions_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT gym_submissions_name_length CHECK (char_length(name) BETWEEN 1 AND 120),
    CONSTRAINT gym_submissions_address_length CHECK (char_length(address) <= 300),
    CONSTRAINT gym_submissions_note_length CHECK (char_length(note) <= 500),
    CONSTRAINT gym_submissions_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT gym_submissions_longitude CHECK (longitude BETWEEN -180 AND 180),
    -- A new gym has a name and a position and points at no gym; a report points at a gym and says why.
    CONSTRAINT gym_submissions_shape CHECK (
        (kind = 'NEW_GYM' AND gym_id IS NULL AND reason IS NULL
            AND name IS NOT NULL AND latitude IS NOT NULL AND longitude IS NOT NULL)
        OR (kind = 'REPORT' AND gym_id IS NOT NULL AND reason IS NOT NULL
            AND name IS NULL AND address IS NULL AND latitude IS NULL AND longitude IS NULL)),
    CONSTRAINT gym_submissions_reviewed CHECK ((status = 'PENDING') = (reviewed_at IS NULL))
);

-- The moderator queue, oldest first.
CREATE INDEX gym_submissions_queue ON gym_submissions (status, created_at);
-- Data export and account deletion.
CREATE INDEX gym_submissions_user ON gym_submissions (user_id, created_at DESC);
-- Reporting the same problem twice while it is still open does nothing.
CREATE UNIQUE INDEX gym_submissions_one_open_report
    ON gym_submissions (user_id, gym_id, reason) WHERE kind = 'REPORT' AND status = 'PENDING';
