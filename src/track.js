const crypto = require("node:crypto");
const { toonData } = require("./sign");
const { common, makeSign, HOST, SALT } = require("./mt");

const TOKEN = process.env.MT_TOKEN || null;
const UA = "Dalvik/2.1.0 (Linux; U; Android 13; Pixel 6)";

function uriEncode(s) {
  return String(s).replace(/[^A-Za-z0-9_\-!.~'()*]/g, (c) =>
    encodeURIComponent(c).replace(/%[a-f0-9]{2}/gi, (h) => h.toUpperCase())
  );
}

async function callEncrypted(path, innerParams) {
  const ts = Math.floor(Date.now() / 1000);

  const outer = Object.assign(common(), TOKEN ? { _token: TOKEN } : {});
  outer.sign = makeSign(outer, path);
  const outerTd = toonData(JSON.stringify(outer), BigInt(ts));
  const url = `${HOST}${path}?toon_data=${encodeURIComponent(outerTd)}&toon_s=${ts}`;

  const data = toonData(JSON.stringify(innerParams), BigInt(ts));
  const body = `s=${ts}&data=${uriEncode(data)}`;

  const headers = {
    "user-agent": UA,
    "toon-network-state": "true",
    "accept-encoding": "identity",
    "content-type": "application/x-www-form-urlencoded",
    "X-Encryption": "on",
  };
  if (process.env.TOON_COOKIE) headers.cookie = process.env.TOON_COOKIE;

  const res = await fetch(url, { method: "POST", headers, body });
  const text = await res.text();
  let ok = false, msg = text.slice(0, 140);
  try { const j = JSON.parse(text); ok = j.status === "success"; msg = j.message || j.error_code || msg; } catch {}
  return { status: res.status, ok, msg, body: text };
}

function trackRead(contentId, episodeId, readToken) {
  const inner = { content_id: String(contentId), episode_id: String(episodeId) };
  if (readToken) inner.read_token = String(readToken);
  return callEncrypted("/api/track/read", inner);
}

function readingDuration(seconds) {
  return callEncrypted("/api/v2/mangatoon-api/event/readingDuration", { duration: String(seconds) });
}

module.exports = { trackRead, readingDuration, callEncrypted };

if (require.main === module) {
  const [, , cid, eid] = process.argv;
  if (!cid || !eid) { console.log("usage: node src/track.js <content_id> <episode_id>"); process.exit(0); }
  trackRead(cid, eid).then((r) => console.log("track/read ->", r.status, r.ok ? "OK" : r.msg));
}
