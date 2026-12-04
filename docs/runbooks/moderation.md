# Moderation

How to make someone a moderator, work the queue, and handle the awkward cases. Design: ADR 0015
(reports and actions) and ADR 0016 (staff access).

## Make someone staff

Staff roles are granted only from the server's command line. The person needs a normal LiftBoard
account first (sign up in the app). Roles: `MODERATOR` (everything on the admin page except the audit
log) and `ADMIN` (moderator plus the audit log).

**Local** (from `backend/`, Windows Command Prompt). Stop the API first, then:

```
gradlew.bat bootRun --args="--spring.profiles.active=local,staff --liftboard.staff.grant=YOUR_USERNAME --liftboard.staff.role=ADMIN"
```

**Production** (on the server, in `/opt/liftboard`):

```bash
docker compose -f docker-compose.prod.yml run --rm -e SPRING_PROFILES_ACTIVE=prod,staff api \
  --liftboard.staff.grant=their_username --liftboard.staff.role=MODERATOR
```

The command prints a TOTP secret and an `otpauth://` link **once**, then exits:

```
their_username is now MODERATOR. Add this to an authenticator app now; it will not be shown again.
  Secret (manual entry): JBSWY3DPEHPK3PXP...
```

Add it to an authenticator app (Google Authenticator, Microsoft Authenticator, Aegis, 1Password:
"enter a setup key", time-based). The secret is stored only encrypted. Running `grant` again gives a
new secret (the old one stops working) and can change the role.

To remove someone: `--liftboard.staff.revoke=their_username`. Their staff token stops working within
30 seconds. Grants and revocations are in the audit log.

## Sign in

Open `/admin/` on the API host (locally `http://localhost:8080/admin/`). Email, password, and the
6-digit code from the app. A session lasts 30 minutes; then sign in again with a new code. Each code
works once. Ten failed attempts from one address in 15 minutes lock that address out for a while.

## The daily routine (aim: every report answered within 24 hours)

1. **Overview** shows open reports, the oldest one's age (orange when past 24 hours), flagged lifts
   and gym submissions.
2. **Reports**, oldest first. Open one to see the content, every report on it, the owner, and what
   moderators did before. Then one of:
   - **Hide post / Hide comment**: hidden from everyone; the author gets a notice. Reversible.
   - **Remove lift**: deletes a fake lift; it leaves every board and its post goes too. Not
     reversible; the audit log keeps what it was.
   - **Clear name, bio and photo** for an offensive profile.
   - **Keep as is (dismiss reports)**: closes the reports. If three reports had hidden it, it comes
     back, and reports can no longer hide it automatically.
   - **Open account** to ban (needs a reason; never shown to others) or unban.
   Add a note when the reason is not obvious; it goes in the audit log.
3. **Flagged lifts** were logged more than 300 m from the gym. Phones are often wrong indoors, so
   keep most of them; remove only what looks impossible.
4. **Gym submissions**: approve a missing gym to add it to the map, or a closed, not-a-gym or
   duplicate report to close the gym. A wrong location or details report is fixed in OpenStreetMap,
   then picked up by the next import (`tools/gym-import`); approving it only marks it done.

## Bans

A ban ends every session at once, blocks sign-in (the person sees "suspended" after entering the
right password), hides their profile, posts, comments and board rows, and sends them an email.
Both the message and the email tell them to write to the support address (`LIFTBOARD_SUPPORT_EMAIL`)
to appeal; answer appeals from that mailbox. Nothing is deleted. **Unban** brings everything back; they sign in again.

Ban for repeated or serious breaches (hate, threats, sexual content, spam accounts, obvious cheating
after a warning). Hiding the content is enough for a one-off.

## Awkward cases

- **Illegal content, especially anything sexual involving a minor**: hide it at once, ban the
  account, do not download or forward it, and get legal advice the same day. In the US, apparent
  child sexual abuse material must be reported to NCMEC (docs/PLAN.md section 13.8).
- **Threats of violence or self-harm**: hide if needed, and consider whether someone is in danger;
  contact local emergency services if so.
- **A staff account may be compromised**: from another admin's session, ban the account (immediate),
  then revoke its staff role from the command line, then check the audit log for what it did.
- **Appeals** arrive by replying to the suspension email. Check the audit history on the account
  page; unban if it was a mistake.

## What is recorded

Every action above, staff sign-ins and failed sign-ins, grants and revocations, and automatic hiding
are in the audit log (admins: **Audit log** tab). The log cannot be edited or deleted, even by the
application (a database trigger refuses). IP addresses are stored only as a keyed hash.
