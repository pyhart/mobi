const fs = require("node:fs");
const path = require("node:path");
const { call } = require("./mt");
const { getToken } = require("./session");
const imdb = require("./imdb");
const keepalive = require("./keepalive");

const STATE_FILE = path.join(__dirname, "..", ".mt-autograb.json");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const auth = () => {
  const token = getToken();
  return token ? { _token: token } : {};
};

function parseJson(body) {
  try { return JSON.parse(body); } catch { return {}; }
}

async function boxList() {
  const r = await call("/api/treasureBox/list", auth());
  return parseJson(r.body);
}

async function boxDetail(id, page) {
  const r = await call("/api/treasureBox/detail", Object.assign(auth(), { id: String(id), page: String(page || 0) }));
  return parseJson(r.body);
}

async function boxOpen(id, conversationId) {
  const body = `id=${encodeURIComponent(id)}&conversation_id=${encodeURIComponent(conversationId || "")}`;
  const r = await call("/api/treasureBox/open", auth(), body);
  return parseJson(r.body);
}

async function receiveRewards() {
  const r = await call("/api/treasureBox/receiveRewards", auth(), "");
  return parseJson(r.body);
}

async function boxTrigger(conversationId) {
  const body = conversationId ? `conversation_id=${encodeURIComponent(conversationId)}` : "";
  const r = await call("/api/treasureBox/trigger", auth(), body);
  return parseJson(r.body);
}

async function groupChatList() {
  const r = await call("/api/feeds/getGroupChatList", auth());
  const j = parseJson(r.body);
  if (j && j.status === "error") {
    runtime.authError = j.message || "not signed in";
    if (!authWarned) { pushLog({ result: "auth-error", note: j.message || "please login first" }); authWarned = true; }
    return [];
  }
  runtime.authError = null; authWarned = false;
  const out = [];
  (Array.isArray(j.data) ? j.data : []).forEach((sec) => {
    (Array.isArray(sec.list) ? sec.list : []).forEach((g) => out.push({ id: g.conversation_id, name: g.name }));
  });
  return out;
}

async function syncMessages(conversationId, minId) {
  const body = `conversation_id=${encodeURIComponent(conversationId)}&min_id=${encodeURIComponent(minId || 0)}`;
  const r = await call("/api/feeds/syncMessage", auth(), body);
  const j = parseJson(r.body);
  return Array.isArray(j.data) ? j.data : [];
}

function deepFindBoxId(node, seen) {
  if (!node || typeof node !== "object") return null;
  seen = seen || new Set();
  if (seen.has(node)) return null;
  seen.add(node);
  for (const [k, v] of Object.entries(node)) {
    if (k === "treasure_box_id" && v != null && String(v).length) return String(v);
    if (typeof v === "string" && v.length > 1 && (v[0] === "{" || v[0] === "[")) {
      const sub = deepFindBoxId(parseJson(v), seen);
      if (sub) return sub;
    }
    if (v && typeof v === "object") { const sub = deepFindBoxId(v, seen); if (sub) return sub; }
  }
  return null;
}

function findBoxesInMessages(msgs) {
  const found = [];
  let maxId = 0;
  msgs.forEach((m) => {
    const mid = Number(m.message_id || m.id || 0);
    if (mid > maxId) maxId = mid;
    const boxId = deepFindBoxId(m);
    if (boxId) found.push({ boxId, messageId: mid });
  });
  return { found, maxId };
}

const defaults = { enabled: false, strategy: "instant", lastGrab: null, grabbedTotal: 0, log: [] };
let state = Object.assign({}, defaults);
const minIds = {};
const handled = new Set();
const watching = new Set();
let runtime = { watchingCount: 0, scanning: false, scanStartedAt: 0, groups: 0, authError: null };
let authWarned = false;
let loopTimer = null;
const CONCURRENCY = 5;
const TICK_MS = 1000;
const FULL_SCAN_EVERY = 5;
const SCAN_WATCHDOG_MS = 25000;
let scanN = 0;
let groupCache = [];

async function mapLimit(items, limit, fn) {
  const it = items[Symbol.iterator]();
  const run = () => { const n = it.next(); return n.done ? null : Promise.resolve(fn(n.value)).then(run); };
  const workers = [];
  for (let i = 0; i < Math.min(limit, items.length); i++) workers.push(run());
  await Promise.all(workers);
}

function loadState() {
  try { state = Object.assign({}, defaults, JSON.parse(fs.readFileSync(STATE_FILE, "utf8"))); }
  catch { state = Object.assign({}, defaults); }
  if (!Array.isArray(state.log)) state.log = [];
}

function saveState() {
  try { fs.writeFileSync(STATE_FILE, JSON.stringify({ enabled: state.enabled, strategy: state.strategy, lastGrab: state.lastGrab, grabbedTotal: state.grabbedTotal || 0, log: state.log.slice(0, 20) }, null, 2)); } catch {}
}

function pushLog(entry) {
  state.log.unshift(Object.assign({ at: new Date().toISOString() }, entry));
  state.log = state.log.slice(0, 20);
  saveState();
}

function counts(detail) {
  const d = (detail && detail.data) || {};
  return { total: Number(d.total_count || 0), opened: Number(d.opened_count || 0), title: d.title || "" };
}

async function watchBox(boxId, conversationId) {
  if (handled.has(boxId) || watching.has(boxId)) return;
  watching.add(boxId);
  runtime.watchingCount = watching.size;
  try {
    if (state.strategy === "instant") {
      await grab(boxId, conversationId, "instant");
      return;
    }
    const deadline = Date.now() + 45000;
    while (Date.now() < deadline) {
      if (!state.enabled) return;
      const detail = await boxDetail(boxId, 0);
      const c = counts(detail);
      if (c.total > 0 && c.opened >= c.total) {
        pushLog({ boxId, result: "missed", note: "already fully claimed", total: c.total, opened: c.opened });
        handled.add(boxId);
        return;
      }
      if (c.total > 0 && c.opened >= c.total - 1) {
        await grab(boxId, conversationId, "last-slot", c);
        return;
      }
      await sleep(1200);
    }
    const detail = await boxDetail(boxId, 0);
    const c = counts(detail);
    if (!(c.total > 0 && c.opened >= c.total)) await grab(boxId, conversationId, "timeout-fallback", c);
    else handled.add(boxId);
  } catch (e) {
    pushLog({ boxId, result: "error", note: e.message });
  } finally {
    watching.delete(boxId);
    runtime.watchingCount = watching.size;
  }
}

async function grab(boxId, conversationId, reason, c) {
  if (handled.has(boxId)) return;
  const r = await boxOpen(boxId, conversationId);
  const ok = r.status === "success";
  handled.add(boxId);
  const value = (r.data && (r.data.value || r.data.amount || r.data.point || r.data.coin)) || null;
  if (ok) state.grabbedTotal = (state.grabbedTotal || 0) + 1;
  state.lastGrab = { at: new Date().toISOString(), boxId, ok, value, reason };
  pushLog({ boxId, result: ok ? "grabbed" : "failed", reason, value, msg: r.message || "", total: c && c.total, opened: c && c.opened });
  if (ok) { try { await receiveRewards(); } catch {} }
  return r;
}

async function scanGroup(g, full) {
  if (!state.enabled) return;
  try {
    const trig = await boxTrigger(g.id);
    if (trig && trig.status === "success") {
      const boxId = deepFindBoxId(trig.data || trig);
      if (boxId && !handled.has(boxId)) watchBox(boxId, g.id);
    }
    if (full) {
      const msgs = await syncMessages(g.id, minIds[g.id] || 0);
      const { found, maxId } = findBoxesInMessages(msgs);
      if (maxId) minIds[g.id] = Math.max(minIds[g.id] || 0, maxId);
      found.forEach((f) => { if (!handled.has(f.boxId)) watchBox(f.boxId, g.id); });
    }
  } catch (e) {
    pushLog({ result: "group-error", group: g.id, note: e.message });
  }
}

async function scanOnce() {
  if (runtime.scanning || !state.enabled || !getToken()) return;
  runtime.scanning = true; runtime.scanStartedAt = Date.now();
  const full = (scanN++ % FULL_SCAN_EVERY) === 0;
  try {
    if (full || !groupCache.length) {
      groupCache = await groupChatList();
      runtime.groups = groupCache.length;
    }
    await mapLimit(groupCache, CONCURRENCY, (g) => scanGroup(g, full));
  } catch (e) {
    pushLog({ result: "scan-error", note: e.message });
  } finally {
    runtime.scanning = false;
  }
}

const DB_BOX_MAX_AGE_SEC = 600;

function boxAgeSec(at) {
  if (!at) return Infinity;
  const sec = at > 1e12 ? Math.floor(at / 1000) : at;
  return Date.now() / 1000 - sec;
}

function scanDb() {
  if (!state.enabled || !getToken() || !imdb.available()) return;
  let boxes = [];
  try { boxes = imdb.liveBoxes(50); } catch { return; }
  runtime.dbBoxes = boxes.length;
  for (const b of boxes) {
    if (b.status === "-1") continue;
    if (handled.has(b.boxId) || watching.has(b.boxId)) continue;
    if (boxAgeSec(b.at) > DB_BOX_MAX_AGE_SEC) continue;
    watchBox(b.boxId, b.conversationId);
  }
}

function tick() {
  if (runtime.scanning && runtime.scanStartedAt && Date.now() - runtime.scanStartedAt > SCAN_WATCHDOG_MS) runtime.scanning = false;
  scanDb();
  scanOnce();
}

function startLoop() {
  if (loopTimer) return;
  try { keepalive.enable(); } catch {}
  loopTimer = setInterval(tick, TICK_MS);
  scanDb();
  scanOnce();
}

function stopLoop() {
  if (loopTimer) { clearInterval(loopTimer); loopTimer = null; }
  try { keepalive.disable(); } catch {}
}

function setConfig({ enabled, strategy }) {
  if (enabled != null) state.enabled = !!enabled;
  if (strategy === "last" || strategy === "instant") state.strategy = strategy;
  saveState();
  if (state.enabled) startLoop(); else stopLoop();
  return getStatus();
}

function getStatus() {
  return {
    enabled: state.enabled,
    strategy: state.strategy,
    watching: runtime.watchingCount,
    groups: runtime.groups,
    authError: runtime.authError || null,
    grabbedTotal: state.grabbedTotal || 0,
    lastGrab: state.lastGrab,
    db: imdb.status(),
    dbBoxes: runtime.dbBoxes || 0,
    keepalive: keepalive.status(),
    log: state.log.slice(0, 10),
  };
}

function init() {
  loadState();
  if (state.enabled) startLoop();
}

module.exports = { init, setConfig, getStatus, boxList, boxDetail, boxOpen, receiveRewards };
