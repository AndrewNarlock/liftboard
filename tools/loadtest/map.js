// k6 load test for the gym map (docs/PLAN.md Phase 2 and section 6.7).
//
// Goal: GET /api/v1/gyms answers in under 150 ms at p95 while people pan and zoom around the
// seeded metro area. See tools/loadtest/README.md for how to run it.
//
//   k6 run -e API_URL=http://localhost:8080 -e EMAIL=... -e PASSWORD=... tools/loadtest/map.js

import http from 'k6/http';
import { check, fail } from 'k6';

const API = __ENV.API_URL || 'http://localhost:8080';

// The seeded area (liftboard.gyms.osm-import.areas.south-puget-sound).
const AREA = { west: -122.88, south: 47.01, east: -122.22, north: 47.46 };

export const options = {
  scenarios: {
    panning: {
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
    'http_req_duration{name:map}': ['p(95)<150'],
    'checks{name:map}': ['rate>0.99'],
  },
};

/** Signs in once and shares the access token with every virtual user. */
export function setup() {
  if (!__ENV.EMAIL || !__ENV.PASSWORD) {
    fail('Set EMAIL and PASSWORD for an existing account (see README.md).');
  }
  const response = http.post(`${API}/api/v1/auth/login`, JSON.stringify({ email: __ENV.EMAIL, password: __ENV.PASSWORD }), {
    headers: { 'Content-Type': 'application/json' },
  });
  if (response.status !== 200) {
    fail(`login failed: ${response.status} ${response.body}`);
  }
  return { token: response.json('accessToken') };
}

/** A random visible map rectangle inside the area, at a random zoom between city and street level. */
function randomBox() {
  const span = [0.4, 0.2, 0.1, 0.05, 0.02][Math.floor(Math.random() * 5)];
  const west = AREA.west + Math.random() * (AREA.east - AREA.west - span);
  const south = AREA.south + Math.random() * (AREA.north - AREA.south - span * 0.6);
  return [west, south, west + span, south + span * 0.6].map((v) => v.toFixed(5)).join(',');
}

export default function (data) {
  const response = http.get(`${API}/api/v1/gyms?bbox=${randomBox()}`, {
    headers: { Authorization: `Bearer ${data.token}` },
    tags: { name: 'map' },
  });
  check(response, { 'map answered 200': (r) => r.status === 200 }, { name: 'map' });
}
