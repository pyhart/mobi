const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const { call } = require("../src/mt");
const { login } = require("../src/login");
const { searchNovels, getDetail } = require("../src/search");
const { trackRead } = require("../src/track");
const { getToken, sessionInfo, saveToken, clearToken } = require("../src/session");

const PORT = Number(process.env.PORT) || 8787;
const PUBLIC = path.join(__dirname, "public");
const MAX_PAGES = 2000;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const MIME = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript", ".svg": "image/svg+xml", ".ico": "image/x-icon", ".json": "application/json" };

function sendJson(res, code, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(code, { "content-type": "application/json", "cache-control": "no-store" });
  res.end(body);
}

function readBody(req) {
  return new Promise((resolve) => {
    let d = "";
    req.on("data", (c) => (d += c));
    req.on("end", () => { try { resolve(d ? JSON.parse(d) : {}); } catch { resolve({}); } });
  });
}

function serveStatic(req, res) {
  let p = decodeURIComponent(req.url.split("?")[0]);
  if (p === "/") p = "/index.html";
  const file = path.join(PUBLIC, path.normalize(p).replace(/^(\.\.[/\\])+/, ""));
  if (!file.startsWith(PUBLIC)) return sendJson(res, 403, { error: "nope" });
  fs.readFile(file, (err, data) => {
    if (err) return sendJson(res, 404, { error: "not found" });
    res.writeHead(200, { "content-type": MIME[path.extname(file)] || "application/octet-stream" });
    res.end(data);
  });
}

async function fetchPage(episodeId) {
  const token = getToken();
  const extra = { id: String(episodeId), prefetch: "1" };
  if (token) extra._token = token;
  let r;
  for (let a = 1; a <= 3; a++) {
    try { r = await call("/api/fictions/content", extra); } catch (e) { r = { status: 0, body: String(e.message) }; }
    if (r.status && r.status < 500) break;
    if (a < 3) await sleep(600 * a);
  }
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  return {
    ok: j.status === "success",
    status: r.status,
    title: j.content_title,
    contentId: j.content_id,
    episodeId: j.episode_id ?? episodeId,
    nextId: j.next && j.next.id,
    isEnd: j.is_end === 1,
  };
}

const routes = {
  "GET /api/session": async (req, res) => {
    const info = sessionInfo();
    sendJson(res, 200, { signedIn: !!getToken(), email: info && info.email, token: getToken() || null });
  },
  "POST /api/login": async (req, res) => {
    const { email, password } = await readBody(req);
    if (!email || !password) return sendJson(res, 400, { error: "email and password required" });
    const r = await login(email, password);
    if (r.ok) { saveToken(r.token, email); sendJson(res, 200, { ok: true, email }); }
    else sendJson(res, 200, { ok: false, error: r.msg });
  },
  "POST /api/token": async (req, res) => {
    const { token } = await readBody(req);
    if (!token) return sendJson(res, 400, { error: "token required" });
    saveToken(token, null);
    sendJson(res, 200, { ok: true });
  },
  "POST /api/logout": async (req, res) => { clearToken(); sendJson(res, 200, { ok: true }); },
  "GET /api/profile": async (req, res) => {
    const token = getToken();
    const r = await call("/api/v2/mangatoon-api/mine/menu", token ? { _token: token } : {});
    let j = {};
    try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { status: r.status, data: j.data || j });
  },
  "GET /api/search": async (req, res) => {
    const q = new URL(req.url, "http://x").searchParams.get("q") || "";
    if (!q) return sendJson(res, 200, { results: [] });
    try { sendJson(res, 200, { results: await searchNovels(q) }); }
    catch (e) { sendJson(res, 200, { results: [], error: e.message }); }
  },
  "GET /api/novel": async (req, res) => {
    const id = new URL(req.url, "http://x").searchParams.get("id");
    try { sendJson(res, 200, { novel: await getDetail(id) }); }
    catch (e) { sendJson(res, 200, { error: e.message }); }
  },
  "GET /api/episode": async (req, res) => {
    const id = new URL(req.url, "http://x").searchParams.get("id");
    const r = await fetchPage(id);
    sendJson(res, 200, { ok: r.ok, title: r.title, episode: r.episodeId, next: r.nextId, isEnd: r.isEnd });
  },
  "GET /api/groups": async (req, res) => {
    const token = getToken();
    const r = await call("/api/groupChat/groupChatRank", token ? { _token: token } : {});
    let j = {};
    try { j = JSON.parse(r.body); } catch {}
    const data = Array.isArray(j.data) ? j.data : [];
    sendJson(res, 200, { groups: data.map((g) => ({ rank: g.index, id: g.group_id, name: g.name, members: Number(g.chat_user_count) || 0, full: !!g.is_full, joined: !!g.is_joined })) });
  },
  "POST /api/groups/join": async (req, res) => {
    const { id } = await readBody(req);
    const token = getToken();
    const r = await call("/api/feeds/join", { _token: token }, `conversation_id=${encodeURIComponent(id)}&remarks=`);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "" });
  },
  "POST /api/groups/send": async (req, res) => {
    const { id, text } = await readBody(req);
    const token = getToken();
    const body = `conversation_id=${encodeURIComponent(id)}&type=2&title=${encodeURIComponent(text)}`;
    const r = await call("/api/feeds/sendMessage", { _token: token }, body);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "" });
  },
};

async function readStream(req, res) {
  const q = new URL(req.url, "http://x").searchParams;
  const startEp = q.get("episode");
  let pages = Math.min(Number(q.get("pages")) || 5, MAX_PAGES);
  const delay = Math.max(Number(q.get("delay")) || 0, 0);
  const same = q.get("same") === "1";
  const count = q.get("count") === "1";
  if (!startEp) return sendJson(res, 400, { error: "episode required" });

  res.writeHead(200, { "content-type": "text/event-stream", "cache-control": "no-store", connection: "keep-alive" });
  const emit = (obj) => res.write(`data: ${JSON.stringify(obj)}\n\n`);

  let closed = false;
  req.on("close", () => (closed = true));
  let episodeId = startEp, reads = 0, totalMs = 0, ok = 0, fail = 0;

  for (let p = 1; p <= pages && !closed; p++) {
    const t0 = Date.now();
    const r = await fetchPage(episodeId);
    const dt = Date.now() - t0;
    reads++; totalMs += dt;
    if (!r.ok) { fail++; emit({ type: "page", p, ok: false, status: r.status, ms: dt }); }
    else {
      ok++;
      let marked = null;
      if (count) { const tr = await trackRead(r.contentId, r.episodeId); marked = tr.ok ? "counted" : `${tr.status}`; }
      emit({ type: "page", p, ok: true, title: r.title, episode: r.episodeId, next: r.nextId, ms: dt, marked });
      if (!same) { if (!r.nextId) { emit({ type: "info", msg: "no next episode" }); break; } episodeId = r.nextId; }
    }
    if (p < pages) await sleep(!same && delay === 0 ? 400 : delay * 1000);
  }
  const avg = reads ? totalMs / reads : 0;
  emit({ type: "done", reads, ok, fail, totalMs, avgMs: Math.round(avg), per100s: +((avg * 100) / 1000).toFixed(1) });
  res.end();
}

const server = http.createServer(async (req, res) => {
  const key = `${req.method} ${req.url.split("?")[0]}`;
  try {
    if (req.url.startsWith("/api/read-stream")) return readStream(req, res);
    if (routes[key]) return routes[key](req, res);
    if (req.url.startsWith("/api/")) return sendJson(res, 404, { error: "no route" });
    return serveStatic(req, res);
  } catch (e) {
    sendJson(res, 500, { error: e.message });
  }
});

server.listen(PORT, () => {
  console.log(`mobi web UI running at http://localhost:${PORT}`);
  console.log("open that in a browser. Ctrl+C to stop.");
});
