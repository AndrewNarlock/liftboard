// Pure helpers for the admin page (docs/adr/0016). No DOM here, so Node's test runner can check
// them: see backend/src/test/admin/lib.test.mjs.

/** Where the staff session is kept. sessionStorage: gone when the tab closes. */
export const SESSION_KEY = 'liftboard.admin.session';

/** Report reasons as moderators read them. */
export const REASON_LABELS = {
  SPAM: 'Spam',
  HARASSMENT: 'Harassment',
  HATE: 'Hate',
  SEXUAL: 'Sexual content',
  VIOLENCE: 'Violence',
  SELF_HARM: 'Self-harm',
  FAKE_LIFT: 'Fake lift',
  IMPERSONATION: 'Impersonation',
  OTHER: 'Other',
};

/** Lift names. */
export const LIFT_LABELS = {
  SQUAT: 'Squat',
  BENCH: 'Bench press',
  DEADLIFT: 'Deadlift',
  OHP: 'Overhead press',
};

/**
 * Reads a saved staff session, if it is still valid.
 *
 * @param {Storage} storage where it was saved
 * @param {number} now the current time in milliseconds
 * @returns {{accessToken: string, expiresAt: string, username: string, role: string} | null}
 */
export function loadSession(storage, now) {
  let session;
  try {
    session = JSON.parse(storage.getItem(SESSION_KEY) ?? 'null');
  } catch {
    return null;
  }
  if (!session || typeof session.accessToken !== 'string' || typeof session.expiresAt !== 'string') {
    return null;
  }
  // Leave a minute's margin, so a call never starts with a token about to expire.
  if (Date.parse(session.expiresAt) - 60_000 <= now) {
    storage.removeItem(SESSION_KEY);
    return null;
  }
  return session;
}

/**
 * Saves a staff session.
 *
 * @param {Storage} storage where to save it
 * @param {object} session the sign-in response
 */
export function saveSession(storage, session) {
  storage.setItem(SESSION_KEY, JSON.stringify(session));
}

/**
 * Forgets the staff session.
 *
 * @param {Storage} storage where it was saved
 */
export function clearSession(storage) {
  storage.removeItem(SESSION_KEY);
}

/** An error from the API, in the shared error format (docs/adr/0002). */
export class ApiError extends Error {
  /**
   * @param {number} status the HTTP status
   * @param {object|null} body the problem body
   */
  constructor(status, body) {
    super(body?.detail || body?.title || `Request failed (${status})`);
    this.status = status;
    this.code = body?.code ?? null;
    this.fields = Array.isArray(body?.errors) ? body.errors : [];
  }
}

/**
 * Makes an API client bound to a token.
 *
 * @param {(url: string, init: object) => Promise<Response>} fetchImpl the fetch function
 * @param {() => string | null} token reads the current staff token
 * @param {() => void} onUnauthorized called when the API says the token is no longer good
 * @returns {{get: Function, post: Function}} the client
 */
export function createClient(fetchImpl, token, onUnauthorized) {
  async function call(method, path, body) {
    const headers = { Accept: 'application/json, application/problem+json' };
    const current = token();
    if (current) {
      headers.Authorization = `Bearer ${current}`;
    }
    const init = { method, headers, credentials: 'omit', cache: 'no-store' };
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
      init.body = JSON.stringify(body);
    }
    const response = await fetchImpl(path, init);
    if (response.status === 204) {
      return null;
    }
    const text = await response.text();
    const parsed = text ? JSON.parse(text) : null;
    if (!response.ok) {
      if (response.status === 401 && current) {
        onUnauthorized();
      }
      throw new ApiError(response.status, parsed);
    }
    return parsed;
  }
  return {
    get: (path) => call('GET', path),
    post: (path, body) => call('POST', path, body ?? {}),
  };
}

/**
 * Builds a query string, leaving out empty values.
 *
 * @param {Record<string, string|number|null|undefined>} params the values
 * @returns {string} for example "?q=sam&limit=50", or "" when nothing is set
 */
export function query(params) {
  const parts = Object.entries(params)
    .filter(([, value]) => value !== null && value !== undefined && value !== '')
    .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(String(value))}`);
  return parts.length ? `?${parts.join('&')}` : '';
}

/**
 * Says how long ago something happened, roughly.
 *
 * @param {string} iso an ISO time
 * @param {number} now the current time in milliseconds
 * @returns {string} for example "just now", "5 min ago", "3 h ago", "2 days ago"
 */
export function ago(iso, now) {
  const minutes = Math.floor((now - Date.parse(iso)) / 60_000);
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 48) return `${hours} h ago`;
  return `${Math.floor(hours / 24)} days ago`;
}

/**
 * Says whether the oldest open report is past the response target.
 *
 * @param {string|null} oldestIso when the oldest open report came in
 * @param {number} targetHours the target
 * @param {number} now the current time in milliseconds
 * @returns {boolean} true if a report has waited longer than the target
 */
export function overdue(oldestIso, targetHours, now) {
  return oldestIso !== null && oldestIso !== undefined
    && now - Date.parse(oldestIso) > targetHours * 3_600_000;
}

/**
 * Describes a lift in one line.
 *
 * @param {{liftType: string, weightKg: number|string, reps: number, gymName?: string}} lift the lift
 * @returns {string} for example "Squat 200 kg × 3 at Iron Gym"
 */
export function describeLift(lift) {
  const name = LIFT_LABELS[lift.liftType] ?? lift.liftType;
  const where = lift.gymName ? ` at ${lift.gymName}` : '';
  return `${name} ${Number(lift.weightKg)} kg × ${lift.reps}${where}`;
}

/**
 * Lists report reasons as words.
 *
 * @param {string[]} reasons reason codes
 * @returns {string} for example "Spam, Hate"
 */
export function describeReasons(reasons) {
  return (reasons ?? []).map((r) => REASON_LABELS[r] ?? r).join(', ');
}

/**
 * Turns an audit entry's details into short text.
 *
 * @param {string|null} details the details as JSON text
 * @returns {string} "key: value" pairs, or ""
 */
export function describeDetails(details) {
  if (!details) return '';
  try {
    const parsed = JSON.parse(details);
    return Object.entries(parsed)
      .map(([key, value]) => `${key}: ${typeof value === 'object' ? JSON.stringify(value) : value}`)
      .join(' · ');
  } catch {
    return details;
  }
}

/**
 * Only lets image URLs through that come from this server or over HTTPS.
 *
 * @param {string|null|undefined} url an avatar or photo URL from the API
 * @returns {string|null} the URL, or null if it is not safe to load
 */
export function safeImageUrl(url) {
  if (typeof url !== 'string' || url === '') return null;
  if (url.startsWith('/') && !url.startsWith('//')) return url;
  if (url.startsWith('https://')) return url;
  // Local development serves media over plain HTTP from this machine.
  if (/^http:\/\/(localhost|127\.0\.0\.1|10\.|192\.168\.)/.test(url)) return url;
  return null;
}
