# ADR 0007: Media storage behind one interface, avatars re-encoded on the server

- Status: accepted
- Date: 2026-11-22

## Context

Avatars (Phase 1), then photos and videos, are stored in Cloudflare R2 (docs/PLAN.md section 12).
Files must never pass through the API on the way in, must be stripped of hidden data such as GPS
coordinates, and must be served only through signed URLs. Development happens on a PC without
Docker, so a local S3 server such as MinIO is not available, and an R2 account is not needed yet.

## Decision

- An `ObjectStorage` interface in the `media` feature with two implementations, picked by
  `liftboard.media.storage`:
  - `r2`: the AWS S3 SDK pointed at R2's S3-compatible endpoint. Pre-signed `PUT` URLs sign the
    object key, content type and exact content length and expire in 5 minutes. Downloads use
    pre-signed `GET` URLs.
  - `local`: files on disk, with upload and download URLs signed by an HMAC and served by a
    controller that exists only in this mode. Production refuses to start with it.
- Every upload is recorded in `media_uploads` with its owner, purpose, key, type and size limit.
  Finishing an upload checks the owner, so one user cannot claim another's file.
- Uploads land in the `quarantine` bucket. For avatars the API then reads the file (size-capped),
  checks its real type from the first bytes, reads the dimensions before decoding, crops it
  square, resizes it to 512 px, and writes a fresh JPEG with no metadata to the `media` bucket.
  The quarantine copy is deleted. Avatars are small, so this runs in the request; videos (Phase 7)
  go to a sandboxed worker instead.
- Signed URLs returned by the API may be relative (local mode). The app resolves them against its
  API base URL.

## Alternatives considered

- **Upload through the API:** simpler, but every byte would cross the small server.
- **Public bucket for avatars:** simpler URLs, but anyone could list or scrape them, and the plan
  requires private buckets.
- **MinIO for development:** needs Docker.

## Consequences

- The R2 code path is only unit-tested until an R2 bucket exists; the first real use should be
  checked by hand (open risk in the Phase 1 report).
- Image re-encoding uses Java's built-in ImageIO, so only JPEG and PNG are accepted. The app
  converts photos to JPEG before upload, which covers HEIC from iPhones.
