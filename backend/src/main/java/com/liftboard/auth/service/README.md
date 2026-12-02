# auth/service

Sign-in use cases. See docs/adr/0006 for the design and docs/security.md for every control.

| Class | Role |
| --- | --- |
| `SignupService` | Two-step email signup: pending request plus emailed code, then account creation |
| `LoginService` | Password login with a dummy hash for unknown emails, back-off and rate limits |
| `SocialSignInService` | Apple and Google sign-in; never links to an existing password account |
| `SocialTokenVerifier` | Checks issuer, audience and nonce of provider ID tokens |
| `SocialJwtDecoders` | Signature checks against Apple and Google published keys |
| `SessionService` | Issues access tokens, rotates refresh tokens, detects reuse, logs out |
| `PasswordResetService` | Forgotten-password flow with an emailed code |
| `LoginThrottle` | Exponential back-off per email after failed logins |
| `AuthRateLimits` | The per-IP and per-email limits on every sign-in endpoint |
| `Codes` | Makes 6-digit codes and their HMACs |
| `AuthAccountData` | Removes sign-in data when an account is deleted; adds the sign-in section to the data export |
| `TokenConfig` | JWT encoder and decoder, and the Argon2id password encoder |
| `AuthCleanupJob` | Worker job: deletes expired tokens, pending signups and codes |
| `AccessGate` | Checks every access token's account (live, not banned, staff role still held); cached 30 s, cleared at once on a ban or deletion (docs/adr/0016) |
| `StaffSignInService` | Staff sign-in: password plus TOTP code, same answer for every failure, issues the 30-minute staff token |
| `StaffDirectory` | Grants and revokes staff roles (command line only) and reads a role |
| `StaffCommandRunner` | The `staff` profile: grant or revoke once, print the new TOTP secret, then exit |
| `TotpCipher` | Encrypts TOTP secrets for storage (AES-256-GCM) |
