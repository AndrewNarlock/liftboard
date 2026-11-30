# features/social

Following, follow requests, friends, blocks and finding lifters (docs/PLAN.md section 14,
docs/adr/0012).

| File | Role |
| --- | --- |
| `socialApi.ts` | Calls to the follow, block, people-list, search and suggestion endpoints |
| `useSocial.ts` | Follow and block mutations, list actions, paged lists, and the Follow button's state |
| `FollowButton.tsx` | Follow, Requested, Following, Friends (and Follow back) |
| `FollowCounts.tsx` | Followers, following and friends counts that open their lists when allowed |
| `PersonRow.tsx` | One lifter in a list; blocked lifters are not linked |
| `PeopleListScreen.tsx` | Followers, following, friends, follow requests (accept, decline) and blocked lifters (unblock) |
| `PeopleSearchScreen.tsx` | Search by name, and "Lifters at your gyms" before typing |
| `routeParams.ts` | Reads the list kind from the route |
