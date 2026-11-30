// k6 load test for the feed (docs/PLAN.md Phase 4 and section 6.7).
//
// Goal: GET /api/v1/feed answers in under 250 ms at p95 on the social seed (tools/seed/seed.sql,
// then tools/seed/seed-social.sql). See README.md.
//
//   k6 run -e API_URL=http://localhost:8080 -e EMAIL=... -e PASSWORD=... tools/loadtest/feed.js
//
// Setup follows up to 150 seed lifters with the test account (within the daily limit), so its
// Following tab has real fan-in. Use an account made only for testing.

import http from 'k6/http';
import { check, fail } from 'k6';

const API = __ENV.API_URL || 'http://localhost:8080';
const SEED_LIFTERS = 100000;

export const options = {
  scenarios: {
    reading: {
      executor: 'ramping-vus',
      startVUs: 1,
      stages: [
        { duration: '15s', target: 20 },
        { duration: '45s', target: 20 },
        { duration: '10s', target: 0 },
      ],
    },
  },
  thresholds: {
    'http_req_duration{name:feed}': ['p(95)<250'],
    'http_req_duration{name:userPosts}': ['p(95)<250'],
    'http_req_duration{name:comments}': ['p(95)<250'],
    'checks{name:feed}': ['rate>0.99'],
  },
};

function randomLifter() {
  return `seed_${1 + Math.floor(Math.random() * SEED_LIFTERS)}`;
}

/** Signs in and follows seed lifters, so the Following tab has many authors. */
export function setup() {
  if (!__ENV.EMAIL || !__ENV.PASSWORD) {
    fail('Set EMAIL and PASSWORD for a test account (see README.md).');
  }
  const json = { 'Content-Type': 'application/json' };
  const login = http.post(`${API}/api/v1/auth/login`, JSON.stringify({ email: __ENV.EMAIL, password: __ENV.PASSWORD }), { headers: json });
  if (login.status !== 200) {
    fail(`login failed: ${login.status} ${login.body}`);
  }
  const headers = { ...json, Authorization: `Bearer ${login.json('accessToken')}` };
  for (let i = 0; i < 150; i++) {
    // 429 once the daily limit is reached is fine: the account keeps the follows it has.
    http.post(`${API}/api/v1/users/${randomLifter()}/follow`, null, { headers });
  }
  return { headers };
}

/** One reader: mostly the feed tabs, sometimes a profile's posts or a post's comments. */
export default function (data) {
  const roll = Math.random();
  if (roll < 0.4) {
    const first = http.get(`${API}/api/v1/feed?tab=FOLLOWING`, { headers: data.headers, tags: { name: 'feed' } });
    check(first, { 'feed 200': (r) => r.status === 200 }, { name: 'feed' });
    const cursor = first.status === 200 ? first.json('nextCursor') : null;
    if (cursor) {
      const next = http.get(`${API}/api/v1/feed?tab=FOLLOWING&cursor=${cursor}`, { headers: data.headers, tags: { name: 'feed' } });
      check(next, { 'feed 200': (r) => r.status === 200 }, { name: 'feed' });
    }
  } else if (roll < 0.7) {
    // The seed gyms sit in a 1-degree square around 0, 0.
    const lat = -0.5 + Math.random();
    const lon = -0.5 + Math.random();
    const nearby = http.get(`${API}/api/v1/feed?tab=NEARBY&latitude=${lat}&longitude=${lon}`, {
      headers: data.headers,
      tags: { name: 'feed' },
    });
    check(nearby, { 'feed 200': (r) => r.status === 200 }, { name: 'feed' });
    const posts = nearby.status === 200 ? nearby.json('posts') : [];
    if (posts.length > 0 && Math.random() < 0.3) {
      const comments = http.get(`${API}/api/v1/posts/${posts[0].id}/comments`, { headers: data.headers, tags: { name: 'comments' } });
      check(comments, { 'comments 200': (r) => r.status === 200 });
    }
  } else if (roll < 0.85) {
    const friends = http.get(`${API}/api/v1/feed?tab=FRIENDS`, { headers: data.headers, tags: { name: 'feed' } });
    check(friends, { 'feed 200': (r) => r.status === 200 }, { name: 'feed' });
  } else {
    // A followers-only profile answers 403; that is a correct answer, not an error.
    const profile = http.get(`${API}/api/v1/users/${randomLifter()}/posts`, { headers: data.headers, tags: { name: 'userPosts' } });
    check(profile, { 'posts 200 or 403': (r) => r.status === 200 || r.status === 403 });
  }
}
