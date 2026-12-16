// Shared helpers for the demo pages. No frameworks, no third-party scripts.

/** Calls the API with JSON. Returns the parsed body (or null). Throws an Error with .status on a bad answer. */
async function api(path, options) {
  const opts = Object.assign({ credentials: 'same-origin', headers: {} }, options || {});
  if (opts.body !== undefined && typeof opts.body !== 'string') {
    opts.body = JSON.stringify(opts.body);
    opts.headers['Content-Type'] = 'application/json';
  }
  const res = await fetch(path, opts);
  if (!res.ok) {
    const err = new Error('Request failed');
    err.status = res.status;
    throw err;
  }
  if (res.status === 204) return null;
  const text = await res.text();
  return text ? JSON.parse(text) : null;
}

/** Makes an element. The text is set as text, never as HTML. */
function el(tag, text, className) {
  const node = document.createElement(tag);
  if (text !== undefined && text !== null) node.textContent = text;
  if (className) node.className = className;
  return node;
}

/** Appends children (skipping null) and returns the parent. */
function add(parent, ...children) {
  for (const c of children) if (c) parent.appendChild(c);
  return parent;
}

function chip(text, kind) {
  return el('span', text, 'chip ' + kind);
}

function showError(box, text) {
  box.textContent = text || '';
  box.hidden = !text;
}

/** Sends the user to the login page when the session is gone. Returns true when it did. */
function backToLogin(err) {
  if (err && err.status === 401) {
    window.location.href = 'index.html';
    return true;
  }
  return false;
}

async function switchUser(event) {
  event.preventDefault();
  try { await api('/api/session', { method: 'DELETE' }); } catch (e) { /* go back anyway */ }
  window.location.href = 'index.html';
}

/** A student's name for the teacher: "nickname (username)", or the username alone. */
function nameOf(nickname, username) {
  return nickname ? nickname + ' (' + username + ')' : username;
}

/**
 * A sent item's AI result as a project card, never its code (D41). title: the card's first words; states maps each
 * publish state to [chip text, chip kind]. A live project shows a demo link, not a real one.
 */
function projectCard(it, title, states) {
  const [label, kind] = states[it.publishState] || [it.publishState, 'proto'];
  const box = add(el('div', null, 'project'), el('span', title), el('strong', it.projectName), chip(label, kind));
  if (it.publishState === 'PUBLISHED') box.appendChild(el('div', 'Live link: /p/' + it.id.slice(0, 8) + ' (demo link)', 'muted link'));
  return box;
}

function fmtTime(iso) {
  const d = new Date(iso);
  return isNaN(d) ? '' : d.toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
}

/**
 * Runs fn now and then every 3 seconds, one run at a time. While the tab is hidden the timed runs are skipped;
 * the tab becoming visible again runs fn once.
 */
function poll(fn) {
  let busy = false;
  const run = async () => {
    if (busy) return;
    busy = true;
    try { await fn(); } finally { busy = false; }
  };
  run();
  setInterval(() => { if (!document.hidden) run(); }, 3000);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) run(); });
  return run;
}

/**
 * Draws a row of tabs with a count each, one list shown at a time. defs: [{ id, label, count, alert }].
 * Calls onPick(id) when a tab is chosen. Arrow keys move between tabs.
 */
function drawTabs(bar, defs, current, onPick) {
  bar.replaceChildren();
  defs.forEach((d, i) => {
    const b = el('button', null, 'tab' + (d.alert && d.count ? ' alert' : ''));
    b.type = 'button';
    b.id = 'tab-' + d.id;
    b.setAttribute('role', 'tab');
    b.setAttribute('aria-selected', String(d.id === current));
    b.tabIndex = d.id === current ? 0 : -1;
    add(b, el('span', d.label), el('span', String(d.count), 'n'));
    b.addEventListener('click', () => onPick(d.id));
    b.addEventListener('keydown', e => {
      const step = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
      if (!step) return;
      const next = defs[(i + step + defs.length) % defs.length].id;
      onPick(next);
      document.getElementById('tab-' + next).focus();
    });
    bar.appendChild(b);
  });
}
