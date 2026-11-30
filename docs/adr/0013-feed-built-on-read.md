# ADR 0013: The feed is built when read, one query per page, with per-author index probes

- Status: accepted
- Date: 2026-11-27

## Context

The plan asks for Following and Nearby tabs with keyset pagination (section 6.4), a fixed number of
queries per page (section 6.5), a p95 under 250 ms on seeded data, and an ADR now on building the
feed when read (fan-out on read) versus writing each post into followers' lists (fan-out on write),
to be acted on later if latency demands.

A simple `WHERE user_id IN (followees) ORDER BY created_at DESC LIMIT 21` walks the global time
index and filters, which is fast when the followed authors post often and slow when they rarely do.
Nearby has the same shape with "gyms within 25 km" instead of followees.

## Decision

- **Fan-out on read.** No feed table and no Redis. A page is one SQL statement:
  a CTE picks the page's post ids, then the same statement joins author, gym, lift and the viewer's
  like. No list endpoint runs a query per row; `QueryCountIT` checks that each list runs the same
  number of statements for one row as for twenty.
- **Per-author (per-gym) probes.** Following reads the newest 21 posts of each followed author (and
  the viewer) with `CROSS JOIN LATERAL` on the `(user_id, created_at DESC, id DESC)` index, then
  merges them. Nearby does the same per gym on `(gym_id, created_at DESC, id DESC)`, for at most the
  500 nearest gyms within 25 km. The cost depends on the number of authors or gyms, never on how
  many posts they have or how old the cursor is.
- **Visibility in the same query.** Who may see a post (the author is public or followed, not
  deleted, and not in a block with the viewer) is decided in SQL inside the page query, so pages are
  never short. The rule mirrors `users.domain.Audience` (ADR 0012); `FeedIT` checks both agree. Like
  the leaderboard store (ADR 0010), `FeedQueries` therefore reads tables of other features
  (`users`, `follows`, `blocks`, `gyms`, `lifts`), read-only; the Java code still goes through
  their services.
- **Cursors** are opaque, versioned and per list (`KeysetCursor`): `(created_at, id)` of the last row.
  The plan suggests signing them. They are not signed: a cursor only moves the start of a list the
  caller may already read, and every page checks access again, so a forged cursor gains nothing.
- **Counts.** Likes and comments write a `post.engagement.changed` outbox event; the handler recounts
  the post from the tables (idempotent). The app updates the count at once, before the server does.
- **Record posts** are made only when the lifter taps "Post it", and keep the rank change at that
  moment (`old_rank`, `new_rank`), so they read the same as the board moves. Deleting the lift
  deletes its post. Only text posts carry photos, so a lift deletion never orphans a file.
- **Nearby without location** uses the gym of the viewer's latest lift; the phone's position is sent
  with the request only and never stored.

## Alternatives considered

- **Fan-out on write into a feed table or Redis lists.** Constant-time reads, but every post writes
  one row per follower, deletes and blocks must be applied to every copy, and it needs a worker and
  storage the app does not need yet.
- **Global time index with a filter.** One index, but its cost grows with how far back the next
  visible post is; rare posters make pages slow.
- **Signed cursors.** Extra key handling for no security benefit here.

## Consequences

- Measured on the social seed (100,000 lifters, 3.0 million follows, 502,000 posts) on the development
  PC: feed p95 32 ms through the API at 8 clients and 68 ms at 20 (saturated), no errors; database
  p95 18 ms for Following (including lifters who follow about 2,000 people) and 17 ms for Nearby.
  Every page matched a plain reference query (tools/loadtest/README.md, `./gradlew seedCheck`).
- A lifter following thousands of people costs one index probe per followee. Switch to fan-out on
  write (a per-follower list written by the outbox) when the weekly load test shows Following pages
  past 300 ms at p95, as the plan says.
- Nearby is capped at the 500 nearest gyms, so in a very dense city the farthest gyms inside 25 km
  can be left out. Revisit with real data.
- Comments by someone in a block with the viewer are hidden, but still counted in the post's
  comment count.
- Since ADR 0014 each post also has an audience: Nearby reads only posts for everyone, and the
  visibility condition is per post rather than per author.
