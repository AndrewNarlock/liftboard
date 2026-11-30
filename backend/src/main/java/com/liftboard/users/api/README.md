# users/api

HTTP endpoints for profiles, settings, avatars, body weight, data export, account deletion, and
the follow graph (follows, requests, friends, blocks, people search).

| Class | Role |
| --- | --- |
| `UserController` | Profile and settings endpoints. `/users/me/...` always acts on the caller from the token |
| `SocialController` | Follow, unfollow, requests, followers and following lists, friends, block and unblock, search (docs/adr/0012) |
| `MyProfileResponse` | The caller's own profile, with private fields and follow counts. Only ever returned to its owner |
| `PublicProfileResponse` | What another user may see: never email, birth date, height or weight. Includes counts and the relationship |
| `RelationshipResponse` | Following, followed by, friends, blocking. Never says whether the other person blocked the caller |
| `PeopleResponses` | A person in a list, a page of people, search results |
| `*Request, *Response` | Other request and response records |
