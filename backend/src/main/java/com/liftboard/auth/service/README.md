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
