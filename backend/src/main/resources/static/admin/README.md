# The admin page

The moderators' web page, served by the API at `/admin/` (docs/adr/0016). Plain HTML, CSS and
JavaScript modules: no build step and no third-party code. It runs under a strict content security
policy (its own scripts and styles only, calls to this server only), set in `SecurityConfig`.

| File | Role |
| --- | --- |
| `index.html` | The page skeleton: sign-in form and the sections |
| `app.js` | Sign-in and the sections (overview, reports, flagged lifts, gym submissions, users, audit log). Text from the API is always set as text, never HTML |
| `lib.js` | Pure helpers (API client, session storage, formatting), tested by `backend/src/test/admin/lib.test.mjs` |
| `admin.css` | Styles, light and dark |

Test the helpers from `backend/` with `node --test "src/test/admin/*.test.mjs"`. How to get staff
access and use the page: docs/runbooks/moderation.md. This README is left out of the packaged jar.
