-- Local development without Docker: creates the databases the API and its tests use on this computer.
--
-- Needs PostgreSQL 16 with PostGIS installed directly on the computer (see backend/README.md).
-- Run it once, as the PostgreSQL superuser. On Windows:
--
--   & "C:\Program Files\PostgreSQL\16\bin\psql.exe" -U postgres -f infra\local-postgres-setup.sql
--
-- The role and password match the defaults in backend/src/main/resources/application-local.yml.
-- The password is not a secret: the database accepts connections from this computer only and holds
-- throwaway data. Never use it anywhere else.
--
-- The extensions are created here, by the superuser, because the liftboard role is deliberately not
-- a superuser. The migrations' "CREATE EXTENSION IF NOT EXISTS" then finds them and moves on.

-- Stop at the first error instead of carrying on, so a missing PostGIS is reported plainly. Re-running
-- after a partial run fails at CREATE ROLE: drop the role and databases first (see backend/README.md).
\set ON_ERROR_STOP on

CREATE ROLE liftboard LOGIN PASSWORD 'liftboard_local_only';

-- liftboard: what the running API uses. liftboard_test: what the integration tests use.
CREATE DATABASE liftboard OWNER liftboard;
CREATE DATABASE liftboard_test OWNER liftboard;

\connect liftboard
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

\connect liftboard_test
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS pg_trgm;
