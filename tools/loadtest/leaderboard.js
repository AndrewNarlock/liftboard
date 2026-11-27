// k6 load test for leaderboards and lift logging (docs/PLAN.md Phase 3 and section 6.7).
//
// Goals: GET /api/v1/gyms/{id}/leaderboard answers in under 100 ms at p95, and POST /api/v1/lifts
// in under 300 ms at p95, on the 1,000,000-lift seed (tools/seed/seed.sql). See README.md.
//
//   k6 run -e API_URL=http://localhost:8080 -e EMAIL=... -e PASSWORD=... tools/loadtest/leaderboard.js
//
// The account logs 20 lifts at seed gyms (the daily limit), so use an account made for testing.

import http from 'k6/http';
import { check, fail } from 'k6';

const API = __ENV.API_URL || 'http://localhost:8080';

// The seed gyms sit in this square (tools/seed/seed.sql).
const SEED_AREA = '-0.6,-0.6,0.6,0.6';
const BOARDS = ['SQUAT', 'BENCH', 'DEADLIFT', 'OHP', 'TOTAL'];
const DIVISIONS = ['MEN', 'WOMEN', 'OPEN'];
const AGE_GROUPS = ['AGE_18_24', 'AGE_25_29', 'AGE_30_34', 'AGE_35_39', 'AGE_40_44', 'AGE_60_PLUS'];
const RANGES = ['ALL_TIME', 'THIS_YEAR', 'THIS_MONTH'];

export const options = {
  scenarios: {
    browsing: {
      executor: 'ramping-vus',
      exec: 'browse',
      startVUs: 1,
      stages: [
        { duration: '15s', target: 20 },
        { duration: '45s', target: 20 },
        { duration: '10s', target: 0 },
      ],
    },
    logging: {
      executor: 'per-vu-iterations',
      exec: 'logLift',
      vus: 1,
      iterations: 20,
      startTime: '20s',
    },
  },
  thresholds: {
    'http_req_duration{name:leaderboard}': ['p(95)<100'],
    'http_req_duration{name:logLift}': ['p(95)<300'],
    'checks{name:leaderboard}': ['rate>0.99'],
  },
};

/** Signs in, records a body weight so lifts can be logged, and finds the seed gyms. */
export function setup() {
  if (!__ENV.EMAIL || !__ENV.PASSWORD) {
    fail('Set EMAIL and PASSWORD for a test account (see README.md).');
  }
  const json = { 'Content-Type': 'application/json' };
  const login = http.post(`${API}/api/v1/auth/login`, JSON.stringify({ email: __ENV.EMAIL, password: __ENV.PASSWORD }), { headers: json });
  if (login.status !== 200) {
    fail(`login failed: ${login.status} ${login.body}`);
  }
  const token = login.json('accessToken');
  const auth = { ...json, Authorization: `Bearer ${token}` };
  http.post(`${API}/api/v1/users/me/body-weight`, JSON.stringify({ weightKg: 85 }), { headers: auth });
  const gyms = http.get(`${API}/api/v1/gyms?bbox=${SEED_AREA}`, { headers: auth }).json('gyms').map((g) => g.id);
  if (gyms.length === 0) {
    fail('No seed gyms found; run tools/seed/seed.sql first.');
  }
  return { token, gyms };
}

function pick(list) {
  return list[Math.floor(Math.random() * list.length)];
}

/** A random board with random filters, the way people browse a gym page. */
export function browse(data) {
  const params = [`board=${pick(BOARDS)}`, `range=${pick(RANGES)}`];
  if (Math.random() < 0.4) {
    params.push(`division=${pick(DIVISIONS)}`);
  }
  if (Math.random() < 0.3) {
    params.push(`ageGroup=${pick(AGE_GROUPS)}`);
  }
  if (Math.random() < 0.2) {
    params.push('singlesOnly=true');
  }
  const response = http.get(`${API}/api/v1/gyms/${pick(data.gyms)}/leaderboard?${params.join('&')}`, {
    headers: { Authorization: `Bearer ${data.token}` },
    tags: { name: 'leaderboard' },
  });
  check(response, { 'board answered': (r) => r.status === 200 }, { name: 'leaderboard' });
}

/** Logs one lift at a seed gym. */
export function logLift(data) {
  const body = { gymId: pick(data.gyms), liftType: pick(['SQUAT', 'BENCH', 'DEADLIFT', 'OHP']), weightKg: 60 + Math.floor(Math.random() * 40) * 2.5, reps: 1 + Math.floor(Math.random() * 5) };
  const response = http.post(`${API}/api/v1/lifts`, JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${data.token}` },
    tags: { name: 'logLift' },
  });
  check(response, { 'lift logged': (r) => r.status === 201 }, { name: 'logLift' });
}
