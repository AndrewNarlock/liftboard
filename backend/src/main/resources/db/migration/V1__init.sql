-- V1: database extensions that later migrations rely on.
--
-- postgis  : geography points and spatial indexes for the gym map (docs/PLAN.md section 6.1).
-- pg_trgm  : trigram indexes for partial-name search on gyms and usernames.
--
-- Rule for this folder: a migration that has been merged is never edited. Every change to the
-- schema is a new file with the next version number.

CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS pg_trgm;
