# ADR 0014: Each post is for everyone or for followers only; a post for everyone is pinned to a gym

- Status: accepted
- Date: 2026-11-30

## Context

After the Phase 4 phone test, the user asked to choose, when posting, whether a post goes on the
public Nearby feed or only to followers. Until then a post had no audience of its own: who saw it
followed the author's profile setting. Nearby lists posts about gyms within 25 km (ADR 0013), so a
post written from the Feed screen, which had no gym, could never appear there.

## Decision

- **`posts.audience` is `PUBLIC` or `FOLLOWERS`**, chosen per post in the app ("Everyone" or
  "Followers only"), for text posts and for "Post it" record posts alike. It never changes after
  posting, like the rest of a post.
- **A post for everyone names a gym** (a database check). Nearby works by gym, so this is where it
  shows. The app suggests the gym the user came from, otherwise the nearest one, and the user can change
  it. No location of the user is stored, only a public place.
- **Who sees a post** (`users.domain.Audience#canSeePost`, mirrored in the feed's SQL and checked by
  FeedIT over every combination): never across a block; always the author; accepted followers; and
  everyone else only when the post is for everyone *and* the profile is public.
- **Nearby shows only posts for everyone**, even to followers, so it means one thing: the public
  posts around you. Followers see followers-only posts in Following and on the profile.
- **A followers-only profile can only post for followers.** The API refuses `PUBLIC` from one
  (`VALIDATION_FAILED` on `audience`), and the app shows a note instead of the choice. Letting a
  private profile post publicly would show activity the profile setting promises to hide.
- **Default without a choice** (older clients): for everyone if the profile is public and the post
  has a gym, otherwise for followers.
- **Existing posts** (V6): posts with a gym by public profiles became `PUBLIC`; the rest became
  `FOLLOWERS`, which only ever narrows who sees them.

## Alternatives considered

- **Store a rough location on the post** (for example rounded to 1 km) so gymless posts can show on
  Nearby. Posting from home would reveal roughly where someone lives; a gym is a public place the
  app is built around.
- **Use the gym of the latest lift silently.** Simpler, but the lifter would not know where the post
  shows, and new lifters have no lift.
- **Let followers-only profiles post publicly.** Matches some apps, but contradicts the profile's
  promise and section 14's rules; revisit only if users ask.

## Consequences

- One more condition in the visibility SQL and in the Nearby probe; the probe index
  `(gym_id, created_at DESC, id DESC)` still serves it, as nearly all gym posts are public.
- If a public profile turns followers-only, its posts for everyone become followers-only through the
  rule (the profile check), and become public again if it turns public again.
- A followers-only post can still name a gym (posted from a gym's page); it shows the gym's name to
  followers but stays off Nearby.
