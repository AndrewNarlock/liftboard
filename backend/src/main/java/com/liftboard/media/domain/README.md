# media/domain

Upload records and image checks. Plain code, tested with real image bytes.

| Class | Role |
| --- | --- |
| `AvatarImage` | Checks and re-encodes avatars: real type from magic bytes, dimension limits before decoding, 512 px JPEG with no metadata |
| `PostPhoto` | Checks and re-encodes post photos with the same safety steps: at most 1600 px on the long side, shape kept, no metadata |
| `MediaUpload` | A pre-signed upload tied to its owner, type and exact size |
| `UploadPurpose, UploadStatus` | Enumerations stored by name |
