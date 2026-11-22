# ADR 0006: In-house authentication with Spring Security

- Status: accepted
- Date: 2026-11-22

## Context

The plan (section 2) asks for a decision before building accounts: build sign-in ourselves with
Spring Security, or use a managed identity provider such as Auth0 or Cognito. The project has to
stay as close to free as possible, runs on one small server, and must support email and password,
Sign in with Apple and Sign in with Google.

## Decision

Build it in-house in the `auth` feature, with these design choices:

- **Access tokens** are JWTs signed with HS256 using a 256-bit key from the server environment,
  valid for 15 minutes. One server issues and checks them, so a shared secret is enough and there
  is no public key to publish. Tokens carry a key id, so the key can be rotated.
- **Refresh tokens** are opaque 256-bit random values. Only a SHA-256 hash is stored. They last 30
  days, rotate on every use, and belong to a family; using a rotated token again revokes the family.
- **Email ownership is proven before an account exists.** Signup stores a pending request and
  emails a 6-digit code; entering the code creates the account and signs the user in. So every
  password account has a verified email, and an attacker cannot squat an address.
- **Codes instead of links** for signup and password reset. A code typed into the app needs no
  domain, no universal links and no web page, and works the same on iOS and Android. Codes are
  limited to 5 attempts and 15 minutes, which keeps guessing a 6-digit code impractical.
- **Social sign-in** verifies the provider's ID token on the server against the provider's
  published keys. A first-time social user is asked for the profile fields we need (username,
  birth date, division) before an account is created. A social login is never linked
  automatically to an existing password account with the same email.
- **Rate limits** use Bucket4j token buckets in memory, plus exponential back-off per email after
  failed logins, applied whether or not the account exists.

## Alternatives considered

- **Auth0 or Cognito:** removes most of the security code, but costs money per active user after
  a free tier, adds a hosted sign-in page or SDK, and makes user data live with a third party.
  Rejected on cost and simplicity; revisit if the security burden becomes too large.
- **Asymmetric JWT keys (RS256, ES256):** useful when other services verify tokens. Nothing else
  does, so it would add key management without benefit.
- **Magic links instead of codes:** need a domain and universal links before the app has either.
- **Server-side sessions with cookies:** awkward for a mobile client and needs CSRF protection.

## Consequences

- The whole security burden is on our tests and on the penetration test before launch
  (docs/security.md lists every control and its test).
- Adding Apple or Google needs their client ids in configuration; the code is in place.
- Rate-limit state is in memory: it resets on restart and must move to a shared store before
  running more than one API instance.
- Access tokens cannot be revoked before they expire. Phase 5 (bans) adds a check for that.
