# feed/service

Feed use cases (docs/PLAN.md sections 5.5 and 6.4, docs/adr/0013).

| Class | Role |
| --- | --- |
| `FeedService` | The Following, Friends and Nearby tabs |
| `PostService` | Make (record or text and photo, for everyone or followers only), read, list by author, and delete posts |
| `EngagementService` | Likes and comments: add, remove, list |
| `SuggestionService` | "Lifters at your gyms" |
| `EngagementHandler` | Runs `post.engagement.changed` outbox events: recounts the post |
| `FeedRepairJob` | Worker job: nightly recount of drifted like and comment counts |
| `FeedAccountData` | Posts, comments and likes in the data export, and removed with the account |
| `FeedProperties` | Radius, page sizes and rate limits (`liftboard.feed.*`) |
| `PostViewMapper` | Turns rows into views (signed URLs) and runs the shared paging steps |
| `FeedViews` | What the services take and return |
| `FeedModeration` | Who may report a post or comment, reading them hidden or not, hiding and restoring them (docs/adr/0015) |
