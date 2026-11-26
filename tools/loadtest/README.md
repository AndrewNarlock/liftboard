# loadtest

[k6](https://k6.io) scripts that check the latency targets in docs/PLAN.md section 6.7. k6 is free
and open source; install it once with `winget install k6` (Windows) or see k6.io.

## map.js (Phase 2)

Twenty simulated users pan and zoom around the seeded area for a minute. Passes when
`GET /api/v1/gyms` answers in under 150 ms at p95 with fewer than 1% errors.

1. Start the API with gyms imported (`tools/gym-import/README.md`).
2. Create an account to sign in with (any account works; use one made only for testing).
3. Run:

   ```bash
   k6 run -e API_URL=http://localhost:8080 -e EMAIL=you@example.com -e PASSWORD=... tools/loadtest/map.js
   ```

Results so far: on a development PC (2026-11-25), with 108 gyms and the same traffic shape driven
by a Node script instead of k6: p50 6 ms, p95 11.5 ms, p99 19 ms, no errors, about 2,800 requests a
second. Production numbers come from the weekly run planned for Phase 6.
