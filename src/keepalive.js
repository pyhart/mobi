const { execFileSync } = require("node:child_process");
const imdb = require("./imdb");

const ADB = imdb.adb;
const PKG = imdb.pkg;
const WATCH_MS = 10000;
const NUDGE_COOLDOWN_MS = 8000;
const WAKELOCK = "mobigrab";

let timer = null, active = false, lastNudge = 0, lastErr = null, nudges = 0, relaunches = 0, appUid = null, sockets = null, foregroundMode = true;

function su(cmd, timeout) {
  try { return execFileSync(ADB, ["shell", `su -c '${cmd}'`], { encoding: "utf8", timeout: timeout || 15000, stdio: ["ignore", "pipe", "pipe"] }); }
  catch (e) { lastErr = String(e.message || e).slice(0, 140); return ""; }
}
function appAlive() {
  try { return execFileSync(ADB, ["shell", `pidof ${PKG}`], { encoding: "utf8", timeout: 8000 }).trim().length > 0; }
  catch { return false; }
}
function uid() {
  if (appUid != null) return appUid;
  const o = su(`stat -c %u /data/data/${PKG}`).trim();
  appUid = /^\d+$/.test(o) ? Number(o) : null;
  return appUid;
}
function establishedSockets() {
  const u = uid();
  if (u == null) return null;
  const out = su(`cat /proc/net/tcp6 /proc/net/tcp`);
  let n = 0;
  for (const ln of out.split("\n")) {
    const p = ln.trim().split(/\s+/);
    if (p.length < 10) continue;
    if (p[3] === "01" && Number(p[7]) === u) n++;
  }
  return n;
}
function isForeground() {
  const o = su(`dumpsys activity activities | grep mResumedActivity`);
  return new RegExp(PKG.replace(/\./g, "\\.")).test(o);
}
function foreground() {
  su(`monkey -p ${PKG} -c android.intent.category.LAUNCHER 1`);
  lastNudge = Date.now();
}

function setup() {
  su(`dumpsys deviceidle whitelist +${PKG}; cmd deviceidle whitelist +${PKG}`);
  su(`cmd appops set ${PKG} RUN_IN_BACKGROUND allow; cmd appops set ${PKG} RUN_ANY_IN_BACKGROUND allow; cmd appops set ${PKG} WAKE_LOCK allow`);
  su(`am set-inactive ${PKG} false`);
  su(`settings put global cached_apps_freezer disabled`);
  su(`device_config put activity_manager use_freezer false`);
  su(`dumpsys deviceidle disable`);
  su(`echo ${WAKELOCK} > /sys/power/wake_lock`);
}

function watch() {
  if (!active) return;
  if (!imdb.deviceReady()) { lastErr = "no device"; return; }
  if (!appAlive()) { relaunches++; foreground(); sockets = 0; return; }
  sockets = establishedSockets();
  if (foregroundMode && !isForeground() && Date.now() - lastNudge > NUDGE_COOLDOWN_MS) { nudges++; foreground(); }
}

function enable(opts) {
  if (opts && opts.foreground != null) foregroundMode = !!opts.foreground;
  if (active) return status();
  active = true;
  setup();
  if (foregroundMode) foreground();
  watch();
  timer = setInterval(watch, WATCH_MS);
  return status();
}
function setMode(fg) { foregroundMode = !!fg; if (active && foregroundMode) foreground(); return status(); }

function disable() {
  active = false;
  if (timer) { clearInterval(timer); timer = null; }
  su(`echo ${WAKELOCK} > /sys/power/wake_unlock`);
  su(`dumpsys deviceidle enable`);
  return status();
}

function status() {
  const at = imdb.latestAt ? imdb.latestAt() : 0;
  return { active, foregroundMode, lastNudge: lastNudge || null, nudges, relaunches, sockets, lastErr, appAlive: active ? appAlive() : null, dbAgeSec: at ? Math.round(Date.now() / 1000 - at) : null };
}

module.exports = { enable, disable, status, setMode, foreground };
