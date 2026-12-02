// Tests for the admin page's helpers. Run with: node --test backend/src/test/admin/
// They use only Node's built-in test runner, so nothing needs installing.
import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
  ago, ApiError, clearSession, createClient, describeDetails, describeLift, describeReasons, loadSession,
  overdue, query, safeImageUrl, saveSession, SESSION_KEY,
} from '../../main/resources/static/admin/lib.js';

/** A Storage stand-in. */
function memoryStorage() {
  const values = new Map();
  return {
    getItem: (key) => (values.has(key) ? values.get(key) : null),
    setItem: (key, value) => values.set(key, String(value)),
    removeItem: (key) => values.delete(key),
  };
}

/** A Response stand-in. */
function response(status, body) {
  return { status, ok: status >= 200 && status < 300, text: async () => (body === undefined ? '' : JSON.stringify(body)) };
}

const NOW = Date.parse('2026-11-30T12:00:00Z');

describe('the staff session', () => {
  it('is saved and read back while it is valid', () => {
    const storage = memoryStorage();
    const session = { accessToken: 't', expiresAt: '2026-11-30T12:30:00Z', username: 'mod', role: 'MODERATOR' };
    saveSession(storage, session);
    assert.deepEqual(loadSession(storage, NOW), session);
  });

  it('is dropped a minute before it expires', () => {
    const storage = memoryStorage();
    saveSession(storage, { accessToken: 't', expiresAt: '2026-11-30T12:00:30Z' });
    assert.equal(loadSession(storage, NOW), null);
    assert.equal(storage.getItem(SESSION_KEY), null);
  });

  it('ignores missing, broken or incomplete data', () => {
    const storage = memoryStorage();
    assert.equal(loadSession(storage, NOW), null);
    storage.setItem(SESSION_KEY, '{not json');
    assert.equal(loadSession(storage, NOW), null);
    storage.setItem(SESSION_KEY, JSON.stringify({ username: 'x' }));
    assert.equal(loadSession(storage, NOW), null);
  });

  it('can be cleared', () => {
    const storage = memoryStorage();
    saveSession(storage, { accessToken: 't', expiresAt: '2026-11-30T13:00:00Z' });
    clearSession(storage);
    assert.equal(loadSession(storage, NOW), null);
  });
});

describe('the API client', () => {
  it('sends the token and JSON, and never cookies', async () => {
    const calls = [];
    const client = createClient(async (url, init) => { calls.push({ url, init }); return response(200, { ok: 1 }); },
      () => 'token-1', () => assert.fail('not unauthorized'));
    assert.deepEqual(await client.post('/api/v1/admin/x', { note: 'n' }), { ok: 1 });
    assert.equal(calls[0].init.method, 'POST');
    assert.equal(calls[0].init.headers.Authorization, 'Bearer token-1');
    assert.equal(calls[0].init.headers['Content-Type'], 'application/json');
    assert.equal(calls[0].init.credentials, 'omit');
    assert.equal(calls[0].init.body, '{"note":"n"}');
  });

  it('returns null for 204 and sends no token when signed out', async () => {
    let seen;
    const client = createClient(async (url, init) => { seen = init; return response(204); }, () => null, () => {});
    assert.equal(await client.get('/x'), null);
    assert.equal(seen.headers.Authorization, undefined);
    assert.equal(seen.body, undefined);
  });

  it('turns error bodies into ApiError and signs out on 401', async () => {
    let signedOut = false;
    const client = createClient(async () => response(401, { code: 'UNAUTHENTICATED', detail: 'Expired.' }),
      () => 't', () => { signedOut = true; });
    await assert.rejects(client.get('/x'), (error) => {
      assert.ok(error instanceof ApiError);
      assert.equal(error.status, 401);
      assert.equal(error.code, 'UNAUTHENTICATED');
      assert.equal(error.message, 'Expired.');
      return true;
    });
    assert.equal(signedOut, true);
  });

  it('keeps field errors and does not sign out on other errors', async () => {
    const client = createClient(async () => response(400, { title: 'Validation failed', errors: [{ field: 'reason', message: 'required' }] }),
      () => 't', () => assert.fail('not unauthorized'));
    await assert.rejects(client.post('/x'), (error) => error.fields[0].field === 'reason' && error.message === 'Validation failed');
  });
});

describe('formatting', () => {
  it('builds query strings without empty values', () => {
    assert.equal(query({ q: 'sam_1', limit: 50, cursor: null, x: '' }), '?q=sam_1&limit=50');
    assert.equal(query({ q: 'a&b' }), '?q=a%26b');
    assert.equal(query({}), '');
  });

  it('says how long ago things happened', () => {
    assert.equal(ago('2026-11-30T11:59:40Z', NOW), 'just now');
    assert.equal(ago('2026-11-30T11:55:00Z', NOW), '5 min ago');
    assert.equal(ago('2026-11-30T09:00:00Z', NOW), '3 h ago');
    assert.equal(ago('2026-11-27T12:00:00Z', NOW), '3 days ago');
  });

  it('flags reports past the response target', () => {
    assert.equal(overdue('2026-11-29T11:00:00Z', 24, NOW), true);
    assert.equal(overdue('2026-11-29T13:00:00Z', 24, NOW), false);
    assert.equal(overdue(null, 24, NOW), false);
  });

  it('describes lifts, reasons and audit details', () => {
    assert.equal(describeLift({ liftType: 'SQUAT', weightKg: '200.00', reps: 3, gymName: 'Iron Gym' }), 'Squat 200 kg × 3 at Iron Gym');
    assert.equal(describeLift({ liftType: 'OHP', weightKg: 60, reps: 1 }), 'Overhead press 60 kg × 1');
    assert.equal(describeReasons(['SPAM', 'HATE', 'NEW']), 'Spam, Hate, NEW');
    assert.equal(describeReasons(null), '');
    assert.equal(describeDetails('{"note":"spam","reportsResolved":3}'), 'note: spam · reportsResolved: 3');
    assert.equal(describeDetails('{"a":{"b":1}}'), 'a: {"b":1}');
    assert.equal(describeDetails(null), '');
    assert.equal(describeDetails('not json'), 'not json');
  });
});

describe('image URLs', () => {
  it('allows this server, HTTPS, and local development addresses', () => {
    assert.equal(safeImageUrl('/api/v1/media/local/x?sig=1'), '/api/v1/media/local/x?sig=1');
    assert.equal(safeImageUrl('https://media.example/x'), 'https://media.example/x');
    assert.equal(safeImageUrl('http://192.168.1.20:8080/api/v1/media/local/x'), 'http://192.168.1.20:8080/api/v1/media/local/x');
  });

  it('refuses anything else', () => {
    for (const url of ['javascript:alert(1)', 'data:image/png;base64,x', '//evil.example/x', 'http://evil.example/x', '', null, undefined, 42]) {
      assert.equal(safeImageUrl(url), null, String(url));
    }
  });
});
