# feed/domain

Posts and comments, and the values the feed queries return. Plain code, tested without a database.

| Class | Role |
| --- | --- |
| `Post` | A record post (from a lift, with its rank change) or a text post (body, photo or both). Never changes after it is made |
| `Comment` | A comment, one level deep |
| `PostKind, PostAudience, FeedTab` | Enumerations: record or text; everyone or followers only (docs/adr/0014); each tab has its own cursor kind |
| `FeedPost` | A post with everything a feed row shows, read in one query |
| `CommentRow` | A comment with its author and its post's author |
| `Suggestion` | A lifter at the viewer's gyms, to follow |
| `PostEngagementChanged` | Outbox payload: recount a post's likes and comments |
