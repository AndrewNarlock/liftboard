# auth/domain

Sign-in entities and rules. Plain code, tested without a database.

| Class | Role |
| --- | --- |
| `PendingSignup` | A signup waiting for its emailed code; the account is created only when the code is entered |
| `AuthIdentity` | One way to sign in: a password (Argon2id hash) or an Apple or Google subject |
| `RefreshToken` | One refresh token, stored as a SHA-256 hash, in a family for theft detection |
| `OneTimeCode` | A single-use emailed code for an existing account (password reset) |
| `CodeCheck` | The shared rule for checking a code: expiry, attempt limit, constant-time comparison |
| `PasswordPolicy` | Length 10 to 128, not a common password (`resources/auth/common-passwords.txt`), not the email or username |
| `StaffRole` | Moderator or admin; an admin includes everything a moderator may do |
| `Totp` | Six-digit authenticator codes (RFC 6238), Base32 and the `otpauth://` link; a used step is refused |
