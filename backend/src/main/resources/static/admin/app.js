// The admin page (docs/PLAN.md section 5.6, docs/adr/0016). Plain JavaScript, no build step and no
// third-party code. Every piece of text from the API is put on the page as text (textContent),
// never as HTML, and the page's content security policy allows only its own files.
import {
  ago, clearSession, createClient, describeDetails, describeLift, describeReasons, loadSession, overdue,
  query, safeImageUrl, saveSession, REASON_LABELS,
} from './lib.js';

const API = '/api/v1/admin';
const storage = window.sessionStorage;
let session = loadSession(storage, Date.now());

const api = createClient((url, init) => window.fetch(url, init), () => session?.accessToken ?? null, () => {
  signOut('Your session ended. Sign in again.');
});

// ---- tiny DOM helpers ---------------------------------------------------------------------------

/** Makes an element. Children may be elements or strings (added as text, never as HTML). */
function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(attrs)) {
    if (value === null || value === undefined || value === false) continue;
    if (key === 'class') node.className = value;
    else if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
    else node.setAttribute(key, value === true ? '' : String(value));
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}

function image(url, className, alt) {
  const safe = safeImageUrl(url);
  return safe ? el('img', { src: safe, class: className, alt, referrerpolicy: 'no-referrer' }) : null;
}

function show(...nodes) {
  const view = document.getElementById('view');
  view.replaceChildren(...nodes);
}

function setStatus(text, kind = '') {
  const status = document.getElementById('status');
  status.textContent = text;
  status.className = `status ${kind}`;
}

function when(iso) {
  return iso ? el('span', { title: new Date(iso).toLocaleString() }, ago(iso, Date.now())) : '';
}

/** Runs an action button: disables it, reports the result, then refreshes the view. */
async function act(button, label, work, refresh) {
  button.disabled = true;
  try {
    await work();
    setStatus(`${label}: done.`, 'ok');
    await refresh();
  } catch (error) {
    setStatus(`${label}: ${error.message}`, 'error');
    button.disabled = false;
  }
}

function noteField() {
  return el('input', { type: 'text', maxlength: 500, placeholder: 'Note for the audit log (optional)', class: 'grow' });
}

// ---- sign-in ------------------------------------------------------------------------------------

function signOut(message) {
  session = null;
  clearSession(storage);
  render();
  if (message) document.getElementById('sign-in-error').textContent = message;
}

async function signIn(event) {
  event.preventDefault();
  const form = event.target;
  const error = document.getElementById('sign-in-error');
  error.textContent = '';
  const button = form.querySelector('button');
  button.disabled = true;
  try {
    const result = await api.post(`${API}/auth/sign-in`, {
      email: form.email.value.trim(),
      password: form.password.value,
      code: form.code.value.trim(),
    });
    session = result;
    saveSession(storage, result);
    form.reset();
    render();
  } catch (e) {
    error.textContent = e.status === 429 ? 'Too many attempts. Wait a few minutes.' : e.message;
  } finally {
    button.disabled = false;
  }
}

// ---- sections -----------------------------------------------------------------------------------

async function overview() {
  const o = await api.get(`${API}/overview`);
  const late = overdue(o.oldestOpenReportAt, o.responseTargetHours, Date.now());
  show(
    el('h2', {}, 'Overview'),
    el('div', { class: 'stats' },
      el('div', { class: 'card stat' }, el('strong', {}, o.openReports), 'open reports'),
      el('div', { class: 'card stat' }, el('strong', {}, o.flaggedLifts), 'flagged lifts'),
      el('div', { class: 'card stat' }, el('strong', {}, o.pendingGymSubmissions), 'gym submissions')),
    o.oldestOpenReportAt
      ? el('p', { class: late ? 'warn' : 'muted' },
        `Oldest open report: ${ago(o.oldestOpenReportAt, Date.now())}. Aim to answer within ${o.responseTargetHours} hours.`)
      : el('p', { class: 'ok' }, 'No open reports.'));
}

async function reports() {
  const queue = await api.get(`${API}/reports${query({ limit: 100 })}`);
  if (!queue.items.length) {
    show(el('h2', {}, 'Reports'), el('p', { class: 'ok' }, 'Nothing to review.'));
    return;
  }
  show(el('h2', {}, 'Reports'), el('p', { class: 'muted' }, 'Longest waiting first.'),
    ...queue.items.map(({ summary, preview }) => el('div', { class: 'card' },
      el('div', { class: 'row' },
        el('span', { class: 'tag' }, summary.type),
        el('strong', {}, `@${summary.targetUsername}`),
        el('span', { class: 'muted' }, `${summary.reporters} reporter(s): ${describeReasons(summary.reasons)}`),
        el('span', { class: 'grow' }),
        when(summary.firstReportedAt)),
      el('p', { class: 'content' }, preview),
      el('button', { type: 'button', class: 'primary', onclick: () => reportCase(summary.type, summary.targetId) },
        'Review'))));
}

function contentBlock(c) {
  if (c.post) {
    const p = c.post;
    return el('div', {},
      el('div', { class: 'row' }, el('strong', {}, `Post by @${p.authorUsername}`),
        p.hiddenAt ? el('span', { class: 'tag hidden' }, `hidden (${p.hiddenReason.toLowerCase()})`) : null,
        el('span', { class: 'muted' }, p.audience === 'PUBLIC' ? 'for everyone' : 'followers only'),
        p.gymName ? el('span', { class: 'muted' }, `at ${p.gymName}`) : null, when(p.createdAt)),
      p.liftType ? el('p', {}, describeLift(p)) : null,
      p.body ? el('p', { class: 'content' }, p.body) : null,
      image(p.photoUrl, 'media', 'Post photo'));
  }
  if (c.comment) {
    const m = c.comment;
    return el('div', {},
      el('div', { class: 'row' }, el('strong', {}, `Comment by @${m.authorUsername}`),
        m.hiddenAt ? el('span', { class: 'tag hidden' }, `hidden (${m.hiddenReason.toLowerCase()})`) : null,
        when(m.createdAt)),
      el('p', { class: 'content' }, m.body));
  }
  if (c.lift) {
    return liftBlock(c.lift);
  }
  if (c.type === 'USER' && c.owner) {
    return accountBlock(c.owner);
  }
  return el('p', { class: 'muted' }, 'This was deleted by its owner.');
}

function liftBlock(l) {
  return el('div', {},
    el('div', { class: 'row' }, el('strong', {}, describeLift(l)), el('span', { class: 'muted' }, `by @${l.username}`),
      el('span', { class: 'tag' }, l.tier.toLowerCase()),
      l.farFromGym ? el('span', { class: 'tag hidden' }, 'logged far from the gym') : null, when(l.performedAt)),
    el('p', { class: 'muted' }, `Estimated 1RM ${Number(l.e1rmKg)} kg.`),
    l.note ? el('p', { class: 'content' }, l.note) : null);
}

function accountBlock(a) {
  return el('div', { class: 'row' },
    image(a.avatarUrl, 'avatar', ''),
    el('div', { class: 'grow' },
      el('div', { class: 'row' }, el('strong', {}, `@${a.username}`), a.displayName ? a.displayName : null,
        a.bannedAt ? el('span', { class: 'tag banned' }, 'banned') : null,
        el('span', { class: 'muted' }, a.profileVisibility === 'PUBLIC' ? 'public' : 'followers only')),
      a.bio ? el('p', { class: 'content' }, a.bio) : null,
      a.bannedAt ? el('p', { class: 'muted' }, `Banned ${ago(a.bannedAt, Date.now())}: ${a.banReason ?? ''}`) : null));
}

function historyTable(entries) {
  if (!entries?.length) return el('p', { class: 'muted' }, 'No moderator history.');
  return el('table', {},
    el('thead', {}, el('tr', {}, el('th', {}, 'When'), el('th', {}, 'Who'), el('th', {}, 'What'), el('th', {}, 'Details'))),
    el('tbody', {}, entries.map((e) => el('tr', {},
      el('td', {}, when(e.createdAt)), el('td', {}, e.actorUsername ? `@${e.actorUsername}` : 'automatic'),
      el('td', {}, e.action), el('td', { class: 'details' }, describeDetails(e.details))))));
}

async function reportCase(type, targetId) {
  const c = await api.get(`${API}/reports/${type}/${targetId}`);
  const note = noteField();
  const refresh = () => reportCase(type, targetId);
  const buttons = [];
  const add = (label, cls, work) => {
    const b = el('button', { type: 'button', class: cls });
    b.textContent = label;
    b.addEventListener('click', () => act(b, label, work, refresh));
    buttons.push(b);
  };
  const open = c.reports.some((r) => r.status === 'OPEN');
  if (c.post && !c.post.hiddenAt) add('Hide post', 'danger', () => api.post(`${API}/posts/${c.post.id}/hide`, { note: note.value }));
  if (c.post?.hiddenAt) add('Restore post', '', () => api.post(`${API}/posts/${c.post.id}/restore`, { note: note.value }));
  if (c.comment && !c.comment.hiddenAt) add('Hide comment', 'danger', () => api.post(`${API}/comments/${c.comment.id}/hide`, { note: note.value }));
  if (c.comment?.hiddenAt) add('Restore comment', '', () => api.post(`${API}/comments/${c.comment.id}/restore`, { note: note.value }));
  if (c.lift) {
    add('Remove lift', 'danger', () => {
      if (!window.confirm('Remove this lift from every board? Its record post goes too.')) return Promise.reject(new Error('cancelled'));
      return api.post(`${API}/lifts/${c.lift.id}/remove`, { note: note.value });
    });
    add('Keep lift', '', () => api.post(`${API}/lifts/${c.lift.id}/keep`, { note: note.value }));
  }
  if (c.type === 'USER' && c.owner) add('Clear name, bio and photo', 'danger', () => api.post(`${API}/users/${c.owner.id}/clear-profile`, { note: note.value }));
  if (open) add('Keep as is (dismiss reports)', '', () => api.post(`${API}/reports/${type}/${targetId}/dismiss`, { note: note.value }));

  show(
    el('button', { type: 'button', class: 'link', onclick: () => navigate('reports') }, '← Back to the queue'),
    el('h2', {}, `Reported ${type.toLowerCase()}`),
    el('div', { class: 'card' }, contentBlock(c),
      el('div', { class: 'actions' }, note, ...buttons)),
    c.owner ? el('div', { class: 'card' },
      el('h3', {}, 'Owner'), accountBlock(c.owner),
      el('p', { class: 'muted' }, `Moderators acted on ${c.ownerPriorActions} of their things before.`),
      el('button', { type: 'button', onclick: () => userCase(c.owner.id) }, 'Open account (ban, unban)')) : null,
    el('div', { class: 'card' }, el('h3', {}, 'Reports'),
      ...c.reports.map((r) => el('div', { class: 'row' },
        el('strong', {}, REASON_LABELS[r.reason] ?? r.reason), el('span', { class: 'muted' }, `by @${r.reporterUsername}`),
        el('span', { class: 'tag' }, r.status.toLowerCase()), when(r.createdAt),
        r.details ? el('p', { class: 'content grow' }, r.details) : null))),
    el('div', { class: 'card' }, el('h3', {}, 'History'), historyTable(c.history)));
}

async function flaggedLifts(cursor = null) {
  const page = await api.get(`${API}/lifts/flagged${query({ cursor, limit: 50 })}`);
  show(el('h2', {}, 'Flagged lifts'),
    el('p', { class: 'muted' }, 'Logged more than 300 m from the gym (a soft signal: phones can be wrong).'),
    page.lifts.length ? null : el('p', { class: 'ok' }, 'Nothing flagged.'),
    ...page.lifts.map((l) => {
      const note = noteField();
      const keep = el('button', { type: 'button' }, 'Keep');
      const remove = el('button', { type: 'button', class: 'danger' }, 'Remove');
      keep.addEventListener('click', () => act(keep, 'Keep lift', () => api.post(`${API}/lifts/${l.id}/keep`, { note: note.value }), () => flaggedLifts(cursor)));
      remove.addEventListener('click', () => act(remove, 'Remove lift', () => {
        if (!window.confirm('Remove this lift from every board?')) return Promise.reject(new Error('cancelled'));
        return api.post(`${API}/lifts/${l.id}/remove`, { note: note.value });
      }, () => flaggedLifts(cursor)));
      return el('div', { class: 'card' }, liftBlock(l), el('div', { class: 'actions' }, note, keep, remove));
    }),
    page.nextCursor ? el('button', { type: 'button', onclick: () => flaggedLifts(page.nextCursor) }, 'Older') : null);
}

async function gymSubmissions() {
  const result = await api.get(`${API}/gym-submissions${query({ limit: 100 })}`);
  show(el('h2', {}, 'Gym submissions'),
    result.items.length ? null : el('p', { class: 'ok' }, 'Nothing waiting.'),
    ...result.items.map((s) => {
      const approve = el('button', { type: 'button', class: 'primary' }, 'Approve');
      const reject = el('button', { type: 'button' }, 'Reject');
      approve.addEventListener('click', () => act(approve, 'Approve', () => api.post(`${API}/gym-submissions/${s.id}/approve`), gymSubmissions));
      reject.addEventListener('click', () => act(reject, 'Reject', () => api.post(`${API}/gym-submissions/${s.id}/reject`), gymSubmissions));
      const title = s.kind === 'NEW_GYM' ? `Missing gym: ${s.suggestedName}` : `Report on ${s.gymName ?? 'a gym'}: ${s.reason}`;
      const map = s.latitude !== null && s.latitude !== undefined
        ? el('a', { href: `https://www.openstreetmap.org/?mlat=${s.latitude}&mlon=${s.longitude}#map=18/${s.latitude}/${s.longitude}`, target: '_blank', rel: 'noopener noreferrer' }, 'See on the map')
        : null;
      return el('div', { class: 'card' },
        el('div', { class: 'row' }, el('strong', {}, title), el('span', { class: 'grow' }), when(s.createdAt)),
        s.address ? el('p', {}, s.address) : null, map,
        s.note ? el('p', { class: 'content' }, s.note) : null,
        s.kind === 'REPORT' && (s.reason === 'WRONG_LOCATION' || s.reason === 'WRONG_DETAILS')
          ? el('p', { class: 'muted' }, 'Approving only marks this done: fix the gym in OpenStreetMap, then re-run the import.')
          : null,
        el('div', { class: 'actions' }, approve, reject));
    }));
}

async function users() {
  const input = el('input', { type: 'search', placeholder: 'Start of a username', maxlength: 20, class: 'grow' });
  const results = el('div', {});
  const search = async () => {
    const q = input.value.trim();
    if (!q) { results.replaceChildren(); return; }
    const found = await api.get(`${API}/users${query({ q })}`);
    results.replaceChildren(...(found.items.length ? found.items.map((a) => el('div', { class: 'card' },
      accountBlock(a), el('button', { type: 'button', onclick: () => userCase(a.id) }, 'Open'))) : [el('p', { class: 'muted' }, 'No one found.')]));
  };
  const form = el('form', { class: 'row', onsubmit: (e) => { e.preventDefault(); search().catch((err) => setStatus(err.message, 'error')); } },
    input, el('button', { type: 'submit' }, 'Search'));
  show(el('h2', {}, 'Users'), form, results);
  input.focus();
}

async function userCase(userId) {
  const c = await api.get(`${API}/users/${userId}`);
  const a = c.account;
  const refresh = () => userCase(userId);
  const actions = [];
  if (a.bannedAt) {
    const note = noteField();
    const unban = el('button', { type: 'button' }, 'Lift the ban');
    unban.addEventListener('click', () => act(unban, 'Unban', () => api.post(`${API}/users/${a.id}/unban`, { note: note.value }), refresh));
    actions.push(note, unban);
  } else {
    const reason = el('input', { type: 'text', maxlength: 500, placeholder: 'Why (required, never shown to others)', class: 'grow' });
    const ban = el('button', { type: 'button', class: 'danger' }, 'Ban');
    ban.addEventListener('click', () => act(ban, 'Ban', () => {
      if (!reason.value.trim()) return Promise.reject(new Error('write why first'));
      if (!window.confirm(`Ban @${a.username}? Their sessions end now and everything they made is hidden.`)) return Promise.reject(new Error('cancelled'));
      return api.post(`${API}/users/${a.id}/ban`, { reason: reason.value });
    }, refresh));
    const note = noteField();
    const clear = el('button', { type: 'button' }, 'Clear name, bio and photo');
    clear.addEventListener('click', () => act(clear, 'Clear profile', () => api.post(`${API}/users/${a.id}/clear-profile`, { note: note.value }), refresh));
    actions.push(el('div', { class: 'row grow' }, reason, ban), el('div', { class: 'row grow' }, note, clear));
  }
  show(
    el('button', { type: 'button', class: 'link', onclick: () => navigate('users') }, '← Back to search'),
    el('h2', {}, `@${a.username}`),
    el('div', { class: 'card' }, accountBlock(a), el('p', { class: 'muted' },
      `Joined ${new Date(a.createdAt).toLocaleDateString()}. Moderators acted on ${c.priorActions} of their things.`),
    el('div', { class: 'actions' }, ...actions)),
    el('div', { class: 'card' }, el('h3', {}, 'Reports about this profile'),
      c.reports.length ? null : el('p', { class: 'muted' }, 'None.'),
      ...c.reports.map((r) => el('div', { class: 'row' }, el('strong', {}, REASON_LABELS[r.reason] ?? r.reason),
        el('span', { class: 'muted' }, `by @${r.reporterUsername}`), el('span', { class: 'tag' }, r.status.toLowerCase()),
        when(r.createdAt), r.details ? el('p', { class: 'content grow' }, r.details) : null))),
    el('div', { class: 'card' }, el('h3', {}, 'History'), historyTable(c.history)));
}

async function auditLog(cursor = null) {
  const page = await api.get(`${API}/audit-log${query({ cursor, limit: 100 })}`);
  show(el('h2', {}, 'Audit log'), el('p', { class: 'muted' }, 'Every moderator action and security event, newest first.'),
    el('div', { class: 'card' }, historyTable(page.entries)),
    page.nextCursor ? el('button', { type: 'button', onclick: () => auditLog(page.nextCursor) }, 'Older') : null);
}

// ---- navigation ---------------------------------------------------------------------------------

const SECTIONS = { overview, reports, lifts: flaggedLifts, gyms: gymSubmissions, users, audit: auditLog };

async function navigate(tab) {
  for (const button of document.querySelectorAll('.tabs button')) {
    if (button.dataset.tab === tab) button.setAttribute('aria-current', 'page');
    else button.removeAttribute('aria-current');
  }
  setStatus('');
  try {
    await SECTIONS[tab]();
  } catch (error) {
    if (session) setStatus(error.message, 'error');
  }
}

function render() {
  const signedIn = session !== null;
  document.getElementById('sign-in').hidden = signedIn;
  document.getElementById('app').hidden = !signedIn;
  document.getElementById('sign-out').hidden = !signedIn;
  document.getElementById('who').textContent = signedIn ? `@${session.username} (${session.role.toLowerCase()})` : '';
  for (const button of document.querySelectorAll('[data-admin-only]')) {
    button.hidden = !signedIn || session.role !== 'ADMIN';
  }
  if (signedIn) navigate('overview');
}

document.getElementById('sign-in-form').addEventListener('submit', signIn);
document.getElementById('sign-out').addEventListener('click', () => signOut(''));
for (const button of document.querySelectorAll('.tabs button')) {
  button.addEventListener('click', () => navigate(button.dataset.tab));
}
render();
