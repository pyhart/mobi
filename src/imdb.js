const { execFileSync } = require("node:child_process");
const fs = require("node:fs");
const path = require("node:path");
const os = require("node:os");

let DatabaseSync = null;
try { ({ DatabaseSync } = require("node:sqlite")); } catch {}

function findAdb() {
  if (process.env.ADB) return process.env.ADB;
  try {
    const base = path.join(os.homedir(), "AppData", "Local", "Microsoft", "WinGet", "Packages");
    for (const d of fs.readdirSync(base)) {
      if (!/scrcpy/i.test(d)) continue;
      for (const sub of fs.readdirSync(path.join(base, d))) {
        const p = path.join(base, d, sub, "adb.exe");
        if (fs.existsSync(p)) return p;
      }
    }
  } catch {}
  return "adb";
}
const ADB = findAdb();
const PKG = "mobi.mangatoon.comics.aphone";
const REMOTE = `/data/data/${PKG}/databases`;
const DB = "toon_im_db";
const DEVDATA = path.join(__dirname, "..", "devdata");
const DIR = path.join(DEVDATA, "imdb");
const LOCAL = path.join(DIR, DB);
const TTL = 1200;
const CLEAN = process.env.MOBI_NO_DEVDATA === "1" || process.argv.includes("--clean") || process.argv.includes("--no-devdata");

let lastPull = 0, lastErr = null, pulling = false;

function run(args, timeout) {
  return execFileSync(ADB, args, { encoding: "utf8", timeout: timeout || 15000, stdio: ["ignore", "pipe", "pipe"] });
}
function deviceReady() {
  try { return run(["get-state"], 6000).trim() === "device"; } catch { return false; }
}
function pull(force) {
  if (CLEAN) { lastErr = "devdata disabled (MOBI_NO_DEVDATA)"; return false; }
  if (!DatabaseSync) { lastErr = "node:sqlite unavailable (start node with --experimental-sqlite)"; return false; }
  const now = Date.now();
  if (!force && now - lastPull < TTL && fs.existsSync(LOCAL)) return true;
  if (pulling) return fs.existsSync(LOCAL);
  if (!deviceReady()) { lastErr = "no adb device connected"; return fs.existsSync(LOCAL); }
  pulling = true;
  try {
    fs.mkdirSync(DIR, { recursive: true });
    run(["shell", `su -c 'cp ${REMOTE}/${DB} /sdcard/Download/${DB}; cp ${REMOTE}/${DB}-wal /sdcard/Download/${DB}-wal 2>/dev/null; cp ${REMOTE}/${DB}-shm /sdcard/Download/${DB}-shm 2>/dev/null; chmod 666 /sdcard/Download/${DB}*'`]);
    for (const suf of ["", "-wal", "-shm"]) {
      try { run(["pull", `/sdcard/Download/${DB}${suf}`, path.join(DIR, DB + suf)]); } catch {}
    }
    lastPull = now; lastErr = null; return true;
  } catch (e) { lastErr = String(e.message || e).slice(0, 160); return fs.existsSync(LOCAL); }
  finally { pulling = false; }
}
function query(sql, params) {
  if (CLEAN || !DatabaseSync || !fs.existsSync(LOCAL)) return [];
  const db = new DatabaseSync(LOCAL, { readOnly: true });
  try { return db.prepare(sql).all(...(params || [])); }
  catch (e) { lastErr = String(e.message || e).slice(0, 160); return []; }
  finally { try { db.close(); } catch {} }
}

function kindOf(type) { return type === 6 ? "group" : type === 5 ? "user" : "system"; }

function conversations() {
  pull();
  const rows = query(
    "SELECT c.id,c.type,c.title,c.imageUrl,c.latestMessageId,c.unreadCount,c.ownerUserId,c.userCount,c.markReadId,c.date,m.title AS lastText,m.type AS lastType,m.createAt AS lastAt FROM im_conversation c LEFT JOIN im_message m ON m.conversationId=c.id AND m.messageId=c.latestMessageId WHERE c.latestMessageId>0 ORDER BY c.date DESC"
  );
  const seen = new Set();
  const out = [];
  for (const r of rows) {
    if (seen.has(r.id)) continue; seen.add(r.id);
    out.push({ id: r.id, type: r.type, kind: kindOf(r.type), name: r.title, image: r.imageUrl || null, unread: r.unreadCount || 0, latestId: String(r.latestMessageId), markReadId: String(r.markReadId || 0), owner: r.ownerUserId || null, userCount: r.userCount || 0, lastText: r.lastText || "", lastType: r.lastType || 0, at: r.lastAt || r.date });
  }
  return out;
}

function userMap() {
  const m = {};
  for (const u of query("SELECT userId,nickname,imageUrl FROM im_user")) m[String(u.userId)] = u;
  return m;
}

function parseExtra(s) { try { return s ? JSON.parse(s) : null; } catch { return null; } }

function messages(convId, limit) {
  pull();
  const users = userMap();
  const rows = query(
    "SELECT messageId,senderUid,type,title,subtitle,imageUrl,originalImageUrl,mediaUrl,mediaDuration,extraData,createAt FROM im_message WHERE conversationId=? ORDER BY createAt DESC, messageId DESC LIMIT ?",
    [convId, Math.min(500, Math.max(1, Number(limit) || 150))]
  );
  rows.reverse();
  return rows.map((m) => {
    const e = parseExtra(m.extraData);
    let reply = null;
    if (e && (e.replied_id || e.replied_text)) reply = { id: e.replied_id, text: e.replied_text, type: e.replied_type };
    const u = users[String(m.senderUid)];
    return {
      id: String(m.messageId),
      fromUserId: m.senderUid,
      fromName: (u && u.nickname) || null,
      fromImage: (u && u.imageUrl) || null,
      type: m.type,
      text: m.title || "",
      image: m.imageUrl || m.originalImageUrl || null,
      audio: m.mediaUrl || null,
      audioDuration: m.mediaDuration || 0,
      sticker: e && e.sticker_url ? e.sticker_url : null,
      box: e && (e.treasure_box_id || e.treasureBoxId) ? String(e.treasure_box_id || e.treasureBoxId) : null,
      reply,
      at: m.createAt,
    };
  });
}

function liveBoxes(limit) {
  pull();
  const rows = query("SELECT conversationId,messageId,extraData,createAt FROM im_message WHERE type=7 ORDER BY createAt DESC LIMIT ?", [Math.min(100, Number(limit) || 40)]);
  const out = [];
  for (const r of rows) {
    const e = parseExtra(r.extraData);
    const boxId = e && (e.treasure_box_id || e.treasureBoxId);
    if (!boxId) continue;
    out.push({ conversationId: r.conversationId, boxId: String(boxId), status: e.status != null ? String(e.status) : null, at: r.createAt });
  }
  return out;
}

function latestAt() {
  pull();
  const rows = query("SELECT MAX(createAt) AS m FROM im_message");
  const m = rows[0] && rows[0].m;
  if (!m) return 0;
  return m > 1e12 ? Math.floor(m / 1000) : m;
}

function status() {
  return { sqlite: !!DatabaseSync, clean: CLEAN, device: CLEAN ? false : deviceReady(), lastPull, lastErr, haveDb: fs.existsSync(LOCAL) };
}

module.exports = { conversations, messages, liveBoxes, userMap, status, pull, latestAt, dir: DEVDATA, adb: ADB, pkg: PKG, remote: REMOTE, deviceReady, available: () => !CLEAN && !!DatabaseSync };
