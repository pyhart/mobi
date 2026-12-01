try { require("node:sqlite"); } catch {
  const { spawnSync } = require("node:child_process");
  const r = spawnSync(process.execPath, ["--experimental-sqlite", "--no-warnings", __filename, ...process.argv.slice(2)], { stdio: "inherit" });
  process.exit(r.status == null ? 0 : r.status);
}

const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const { call } = require("../src/mt");
const { login } = require("../src/login");
const { searchNovels, searchUsers, getDetail } = require("../src/search");
const { trackRead } = require("../src/track");
const { listComments, postComment, replyComment } = require("../src/comments");
const { likeContent, followUser, unfollowUser, blockUser, reportContent, userProfile, followersOf, followsOf, topicsOf, dailyCoupon, takeDailyCoupon } = require("../src/social");
const os = require("node:os");
const { getProfile, updateFields, setAvatar } = require("../src/profile");
const { getToken, sessionInfo, saveToken, clearToken } = require("../src/session");
const autograb = require("../src/treasure");
const imdb = require("../src/imdb");

const PORT = Number(process.env.PORT) || 8799;
const PUBLIC = path.join(__dirname, "public");
const MAX_PAGES = 2000;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const MIME = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript", ".svg": "image/svg+xml", ".ico": "image/x-icon", ".json": "application/json", ".webmanifest": "application/manifest+json", ".png": "image/png" };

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

const COIN_KEYS = ["coins", "coin_balance", "coins_balance", "coin", "diamond_balance", "diamonds", "diamond"];
const POINT_KEYS = ["points", "point_balance", "points_balance", "point", "score", "credit", "credits"];
function pickNum(obj, keys, seen) {
  if (!obj || typeof obj !== "object") return null;
  seen = seen || new Set();
  if (seen.has(obj)) return null;
  seen.add(obj);
  for (const k of keys) {
    if (obj[k] != null && !isNaN(Number(obj[k]))) return Number(obj[k]);
  }
  for (const v of Object.values(obj)) {
    if (v && typeof v === "object") { const got = pickNum(v, keys, seen); if (got != null) return got; }
  }
  return null;
}
function walletFrom(obj) {
  return { coins: pickNum(obj, COIN_KEYS), points: pickNum(obj, POINT_KEYS) };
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
    sendJson(res, 200, { signedIn: !!getToken(), email: info && info.email, token: getToken() || null, savedAt: info && info.saved_at });
  },
  "GET /api/autograb": async (req, res) => { sendJson(res, 200, autograb.getStatus()); },
  "POST /api/autograb": async (req, res) => {
    const body = await readBody(req);
    sendJson(res, 200, autograb.setConfig(body));
  },
  "GET /api/treasure/list": async (req, res) => { sendJson(res, 200, await autograb.boxList()); },
  "GET /api/treasure/detail": async (req, res) => {
    const u = new URL(req.url, "http://x").searchParams;
    sendJson(res, 200, await autograb.boxDetail(u.get("id"), u.get("page") || 0));
  },
  "POST /api/treasure/open": async (req, res) => {
    const { id, conversationId } = await readBody(req);
    if (!id) return sendJson(res, 400, { error: "id required" });
    sendJson(res, 200, await autograb.boxOpen(id, conversationId));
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
  "GET /api/comments": async (req, res) => {
    const u = new URL(req.url, "http://x").searchParams;
    try { sendJson(res, 200, { comments: await listComments(u.get("contentId"), u.get("episodeId"), Number(u.get("page")) || 0) }); }
    catch (e) { sendJson(res, 200, { comments: [], error: e.message }); }
  },
  "POST /api/comments": async (req, res) => {
    const { contentId, episodeId, content, commentId } = await readBody(req);
    if (!contentId || !content) return sendJson(res, 400, { error: "contentId and content required" });
    const r = commentId
      ? await replyComment(contentId, episodeId, commentId, content)
      : await postComment(contentId, episodeId, content);
    sendJson(res, 200, r);
  },
  "POST /api/like": async (req, res) => {
    const { contentId, episodeId } = await readBody(req);
    sendJson(res, 200, await likeContent(contentId, episodeId));
  },
  "POST /api/follow": async (req, res) => {
    const { userId, unfollow } = await readBody(req);
    if (!userId) return sendJson(res, 400, { error: "userId required" });
    sendJson(res, 200, unfollow ? await unfollowUser(userId) : await followUser(userId));
  },
  "GET /api/me": async (req, res) => {
    const r = await getProfile();
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    const d = j.data || j;
    let w = walletFrom(d);
    if (w.coins == null && w.points == null) {
      try {
        const token = getToken();
        const mr = await call("/api/v2/mangatoon-api/mine/menu", token ? { _token: token } : {});
        let mj = {}; try { mj = JSON.parse(mr.body); } catch {}
        w = walletFrom(mj.data || mj);
      } catch {}
    }
    sendJson(res, 200, { status: r.status, user: { id: d.id || d.user_id, name: d.nickname || d.name, image: d.image_url || d.imageUrl, gender: d.gender, bio: d.biography || d.bio || "", coins: w.coins, points: w.points } });
  },
  "POST /api/me": async (req, res) => {
    const fields = await readBody(req);
    const allow = {};
    if (fields.name != null) allow.nickname = fields.name;
    if (fields.gender != null) allow.gender = String(fields.gender);
    if (fields.bio != null) allow.biography = fields.bio;
    if (fields.image != null) allow.image_url = fields.image;
    const r = await updateFields(allow);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "" });
  },
  "GET /api/groups/joined": async (req, res) => {
    const token = getToken();
    const r = await call("/api/feeds/getGroupChatList", token ? { _token: token } : {});
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    const out = [];
    (Array.isArray(j.data) ? j.data : []).forEach((sec) => {
      (Array.isArray(sec.list) ? sec.list : []).forEach((g) =>
        out.push({ id: g.conversation_id, name: g.name, image: g.image_url || null, type: g.type }));
    });
    sendJson(res, 200, { groups: out });
  },
  "GET /api/conversations": async (req, res) => {
    if (imdb.available()) {
      try {
        const list = imdb.conversations();
        if (list.length) return sendJson(res, 200, { conversations: list, source: "db", db: imdb.status() });
      } catch {}
    }
    const token = getToken();
    const r = await call("/api/feeds/getGroupChatList", token ? { _token: token } : {});
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    const out = [];
    (Array.isArray(j.data) ? j.data : []).forEach((sec) => {
      (Array.isArray(sec.list) ? sec.list : []).forEach((g) => out.push({
        id: g.conversation_id, name: g.name, image: g.image_url || null,
        type: g.type, kind: g.type === 6 ? "group" : "user", lastText: (g.last_message && (g.last_message.title || g.last_message.text)) || "", at: g.last_message && g.last_message.created_at,
      }));
    });
    sendJson(res, 200, { conversations: out, source: "rest", status: r.status });
  },
  "GET /api/imdb/status": async (req, res) => {
    sendJson(res, 200, imdb.status());
  },
  "GET /api/follows": async (req, res) => {
    const token = getToken();
    const r = await call("/api/relationship/follows", token ? { _token: token } : {});
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { users: (Array.isArray(j.data) ? j.data : []).map((u) => ({ id: u.id, name: u.nickname || u.name, image: u.image_url || null, following: u.is_following !== false })) });
  },
  "GET /api/followers": async (req, res) => {
    const token = getToken();
    const r = await call("/api/relationship/followers", token ? { _token: token } : {});
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { users: (Array.isArray(j.data) ? j.data : []).map((u) => ({ id: u.id, name: u.nickname || u.name, image: u.image_url || null, following: !!u.is_following })) });
  },
  "GET /api/messages": async (req, res) => {
    const u = new URL(req.url, "http://x").searchParams;
    const id = u.get("conversationId");
    if (!id) return sendJson(res, 400, { error: "conversationId required" });
    const limit = Math.min(1000, Math.max(1, Number(u.get("limit")) || 500));
    if (imdb.available()) {
      try {
        const msgs = imdb.messages(id, Math.min(500, limit));
        if (msgs.length) {
          let maxId = 0;
          msgs.forEach((m) => { const n = Number(m.id || 0); if (n > maxId) maxId = n; });
          return sendJson(res, 200, { messages: msgs, hasMore: false, maxId, source: "db" });
        }
      } catch {}
    }
    const token = getToken();
    const body = `conversation_id=${encodeURIComponent(id)}&min_id=${encodeURIComponent(u.get("minId") || "0")}&limit=${limit}`;
    const r = await call("/api/feeds/syncMessage", { _token: token }, body);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    const raw = Array.isArray(j.data) ? j.data : [];
    let maxId = 0;
    raw.forEach((m) => { const n = Number(m.message_id || m.id || 0); if (n > maxId) maxId = n; });
    const msgs = raw.map((m) => {
      let reply = null;
      if (m.extra_data) { try { const e = JSON.parse(m.extra_data); if (e && (e.replied_id || e.replied_text)) reply = { id: e.replied_id, text: e.replied_text, type: e.replied_type }; } catch {} }
      return {
        id: m.message_id || m.id,
        text: m.title || m.content || "",
        type: m.type,
        fromUserId: m.from_user_id || (m.user && m.user.id),
        fromName: (m.user && m.user.nickname) || null,
        fromImage: (m.user && m.user.image_url) || null,
        image: m.image_url || m.original_image_url || null,
        audio: m.media_url || null,
        audioDuration: m.media_duration || 0,
        sticker: m.sticker_url || null,
        reply,
        retracted: m.type === 10 || /retract|撤回/i.test(m.subtitle || ""),
        at: m.created_at,
      };
    });
    sendJson(res, 200, { messages: msgs, hasMore: !!j.has_more, maxId, status: r.status });
  },
  "POST /api/chat/send": async (req, res) => {
    const { conversationId, text, repliedId, repliedText, repliedType } = await readBody(req);
    if (!conversationId || !text) return sendJson(res, 400, { error: "conversationId and text required" });
    const token = getToken();
    let body = `conversation_id=${encodeURIComponent(conversationId)}&type=2&title=${encodeURIComponent(text)}`;
    if (repliedId) {
      body += `&replied_id=${encodeURIComponent(repliedId)}`;
      if (repliedText != null) body += `&replied_text=${encodeURIComponent(repliedText)}`;
      if (repliedType != null) body += `&replied_type=${encodeURIComponent(repliedType)}`;
    }
    const r = await call("/api/feeds/sendMessage", { _token: token }, body);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "", data: j.data || null });
  },
  "POST /api/message/delete": async (req, res) => {
    const { conversationId, messageId } = await readBody(req);
    if (!conversationId || !messageId) return sendJson(res, 400, { error: "conversationId and messageId required" });
    const token = getToken();
    const body = `conversation_id=${encodeURIComponent(conversationId)}&message_id=${encodeURIComponent(messageId)}`;
    const r = await call("/api/feeds/retractMessage", { _token: token }, body);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "" });
  },
  "POST /api/chat/markRead": async (req, res) => {
    const { conversationId, messageId } = await readBody(req);
    if (!conversationId) return sendJson(res, 400, { error: "conversationId required" });
    const token = getToken();
    const body = `conversation_id=${encodeURIComponent(conversationId)}&message_id=${encodeURIComponent(messageId || 0)}`;
    const r = await call("/api/feeds/markRead", { _token: token }, body);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "" });
  },
  "POST /api/chat/sendImage": async (req, res) => {
    const { conversationId, imageUrl, width, height } = await readBody(req);
    if (!conversationId || !imageUrl) return sendJson(res, 400, { error: "conversationId and imageUrl required" });
    const token = getToken();
    let body = `conversation_id=${encodeURIComponent(conversationId)}&type=3&image_url=${encodeURIComponent(imageUrl)}`;
    if (width) body += `&image_width=${encodeURIComponent(width)}`;
    if (height) body += `&image_height=${encodeURIComponent(height)}`;
    const r = await call("/api/feeds/sendMessage", { _token: token }, body);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "" });
  },
  "POST /api/chat/sendSticker": async (req, res) => {
    const { conversationId, stickerUrl } = await readBody(req);
    if (!conversationId || !stickerUrl) return sendJson(res, 400, { error: "conversationId and stickerUrl required" });
    const token = getToken();
    const body = `conversation_id=${encodeURIComponent(conversationId)}&type=4&sticker_url=${encodeURIComponent(stickerUrl)}`;
    const r = await call("/api/feeds/sendMessage", { _token: token }, body);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "" });
  },
  "POST /api/chat/sendVoice": async (req, res) => {
    const { conversationId, audioUrl, duration } = await readBody(req);
    if (!conversationId || !audioUrl) return sendJson(res, 400, { error: "conversationId and audioUrl required" });
    const token = getToken();
    const body = `conversation_id=${encodeURIComponent(conversationId)}&type=5&media_url=${encodeURIComponent(audioUrl)}&media_duration=${encodeURIComponent(duration || 0)}`;
    const r = await call("/api/feeds/sendMessage", { _token: token }, body);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "" });
  },
  "POST /api/upload/image": async (req, res) => {
    const { dataUrl } = await readBody(req);
    if (!dataUrl) return sendJson(res, 400, { error: "dataUrl required" });
    try {
      const b64 = String(dataUrl).replace(/^data:[^;]+;base64,/, "");
      const buf = Buffer.from(b64, "base64");
      const tmp = path.join(os.tmpdir(), "mobi-up-" + Date.now() + ".img");
      fs.writeFileSync(tmp, buf);
      const up = await require("../src/profile").uploadImage(tmp);
      try { fs.unlinkSync(tmp); } catch {}
      sendJson(res, 200, { ok: !!up.url, url: up.url, status: up.status });
    } catch (e) { sendJson(res, 200, { ok: false, error: e.message }); }
  },
  "POST /api/me/avatar": async (req, res) => {
    const { dataUrl } = await readBody(req);
    if (!dataUrl) return sendJson(res, 400, { error: "dataUrl required" });
    try {
      const b64 = String(dataUrl).replace(/^data:[^;]+;base64,/, "");
      const buf = Buffer.from(b64, "base64");
      const tmp = path.join(os.tmpdir(), "mobi-pfp-" + Date.now() + ".img");
      fs.writeFileSync(tmp, buf);
      const r = await setAvatar(tmp);
      try { fs.unlinkSync(tmp); } catch {}
      let j = {}; try { j = JSON.parse(r.body); } catch {}
      sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || r.body && String(r.body).slice(0, 160) });
    } catch (e) { sendJson(res, 200, { ok: false, error: e.message }); }
  },
  "POST /api/treasure/send": async (req, res) => {
    const { conversationId, type, amount, count, desc } = await readBody(req);
    if (!conversationId) return sendJson(res, 400, { error: "conversationId required" });
    const t = Number(type) === 2 ? 2 : 1;
    const amt = Math.max(1, Math.floor(Number(amount) || 1));
    const cnt = Math.max(1, Math.floor(Number(count) || 1));
    const token = getToken();
    const body = `type=${t}&total_amount=${amt}&total_count=${cnt}&conversation_id=${encodeURIComponent(conversationId)}&desc=${encodeURIComponent(desc || "")}`;
    const r = await call("/api/treasureBox/exchangeAndSend", { _token: token }, body);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    sendJson(res, 200, { ok: j.status === "success", status: r.status, msg: j.message || "", data: j.data || null });
  },
  "GET /api/group/members": async (req, res) => {
    const u = new URL(req.url, "http://x").searchParams;
    const id = u.get("conversationId");
    if (!id) return sendJson(res, 400, { error: "conversationId required" });
    const word = u.get("word") || "";
    const page = u.get("page") || "0";
    const token = getToken();
    const extra = { _token: token, conversation_id: id, page };
    const path = word ? "/api/feeds/searchParticipants" : "/api/feeds/getParticipants";
    if (word) { extra.word = word; extra.limit = "100"; }
    const r = await call(path, extra);
    let j = {}; try { j = JSON.parse(r.body); } catch {}
    const users = (Array.isArray(j.data) ? j.data : []).map((m) => ({
      id: m.id, name: m.nickname || "Member", image: m.image_url || null, role: m.role || 0,
    }));
    sendJson(res, 200, { users, status: r.status, nextPage: j.next_page || null });
  },
  "GET /api/users/search": async (req, res) => {
    const q = new URL(req.url, "http://x").searchParams.get("q") || "";
    if (!q) return sendJson(res, 200, { users: [] });
    try { sendJson(res, 200, { users: await searchUsers(q) }); }
    catch (e) { sendJson(res, 200, { users: [], error: e.message }); }
  },
  "GET /api/user": async (req, res) => {
    const id = new URL(req.url, "http://x").searchParams.get("userId");
    if (!id) return sendJson(res, 400, { error: "userId required" });
    const [profile, followers, follows, topics] = await Promise.all([
      userProfile(id), followersOf(id), followsOf(id), topicsOf(id),
    ]);
    sendJson(res, 200, { profile, followers, follows, topics });
  },
  "POST /api/block": async (req, res) => {
    const { userId } = await readBody(req);
    if (!userId) return sendJson(res, 400, { error: "userId required" });
    sendJson(res, 200, await blockUser(userId));
  },
  "POST /api/report": async (req, res) => {
    const { contentId, reason } = await readBody(req);
    if (!contentId) return sendJson(res, 400, { error: "contentId required" });
    sendJson(res, 200, await reportContent(contentId, reason || ""));
  },
  "GET /api/coupon": async (req, res) => {
    try {
      const d = await dailyCoupon();
      sendJson(res, 200, { ok: true, taken: !!d.received, reward: d.count ? `${d.count} reading coupon${d.count > 1 ? "s" : ""}` : "" });
    } catch (e) { sendJson(res, 200, { ok: false, msg: e.message }); }
  },
  "POST /api/coupon/take": async (req, res) => {
    const r = await takeDailyCoupon();
    const d = (r && r.raw && (r.raw.data || r.raw)) || {};
    sendJson(res, 200, { ok: !!r.ok, msg: r.msg || "", got: d.count || d.coupon_count ? `${d.count || d.coupon_count} coupon(s)` : "" });
  },
  "POST /api/like-all": async (req, res) => {
    const { contentId, episode, max } = await readBody(req);
    if (!contentId || !episode) return sendJson(res, 400, { error: "contentId and episode required" });
    let ep = episode, liked = 0, tried = 0;
    const cap = Math.min(Number(max) || 50, 200);
    for (let i = 0; i < cap && ep; i++) {
      tried++;
      const lr = await likeContent(contentId, ep);
      if (lr.ok) liked++;
      const pg = await fetchPage(ep);
      if (!pg.nextId) break;
      ep = pg.nextId;
      await sleep(300);
    }
    sendJson(res, 200, { ok: liked > 0, liked, tried });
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
    if (!r.ok) {
      fail++; emit({ type: "page", p, ok: false, status: r.status, ms: dt });
      if (!same) episodeId = startEp;
    } else {
      ok++;
      let marked = null;
      if (count) { const tr = await trackRead(r.contentId, r.episodeId); marked = tr.ok ? "counted" : `${tr.status}`; }
      emit({ type: "page", p, ok: true, title: r.title, episode: r.episodeId, next: r.nextId, ms: dt, marked });
      if (!same) episodeId = r.nextId || startEp;
    }
    if (p < pages) await sleep(delay === 0 ? 400 : delay * 1000);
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
  autograb.init();
});
