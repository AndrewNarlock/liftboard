# features/feed

The feed, posts, likes and comments (docs/PLAN.md section 5.5, docs/adr/0013).

| File | Role |
| --- | --- |
| `feedApi.ts` | Calls to `/api/v1/feed`, `/api/v1/posts/...`, `/api/v1/comments/...` and `/api/v1/users/{username}/posts` |
| `useFeed.ts` | Queries and mutations; likes update every cached copy of a post at once and roll back if refused |
| `FeedScreen.tsx` | The Feed tab: Following, Friends and Nearby, 20 posts a page, pull to refresh; Nearby uses the phone's location only if already allowed |
| `PostCard.tsx` | One post: author, time, gym, "Followers only" when it is, a record post's lift and rank change on the lift's color, text, like and comment buttons, delete |
| `PostDetailScreen.tsx` | A post with its comments, oldest first, and a comment box |
| `NewPostScreen.tsx` | Write a text post for everyone (on Nearby around a gym) or followers only |
| `AudienceChoice.tsx` | "Who can see it": Everyone or Followers only; a note instead for followers-only profiles (docs/adr/0014) |
| `UserPosts.tsx` | A lifter's posts on their profile |

The "Post it" button that makes a record post is on the lift-logged screen (`features/lifts`).
