# media/service

Storage and upload use cases. See docs/adr/0007.

| Class | Role |
| --- | --- |
| `ObjectStorage` | The storage interface: pre-signed upload and download URLs, read, write, delete |
| `R2ObjectStorage` | Cloudflare R2 through the S3 API (production) |
| `LocalObjectStorage` | Files on disk behind HMAC-signed URLs (development) |
| `StorageConfig` | Picks the implementation; production refuses local storage |
| `UploadService` | Creates uploads and turns a finished avatar upload into a media file |
| `MediaUrls` | Signs download URLs for stored keys |
| `MediaCleanupJob` | Worker job: removes uploads that were never finished and deletes files queued in `media_deletions` |
