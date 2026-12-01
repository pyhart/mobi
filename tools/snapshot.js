const { execFileSync } = require("node:child_process");
const fs = require("node:fs");
const path = require("node:path");
const imdb = require("../src/imdb");
const { call } = require("../src/mt");
const { getToken } = require("../src/session");

const ADB = imdb.adb;
const PKG = imdb.pkg;
const DEVDATA = imdb.dir;
const STAGE = "/sdcard/Download/mobi_snap";

const DBS = ["toon_im_db", "common_toon_db", "mangatoon.db.en", "mangatoon.db.en.room", "mgtdownload.db.en", "toon_event_db", "KVStorage"];
const PREFS = ["mangatoon.xml", "mobi.mangatoon.comics.aphone_preferences.xml"];

const API = [
  ["groups", "/api/feeds/getGroupChatList", {}],
  ["treasureList", "/api/treasureBox/list", {}],
  ["follows", "/api/relationship/follows", {}],
  ["followers", "/api/relationship/followers", {}],
];

function adb(args, timeout) {
  return execFileSync(ADB, args, { encoding: "utf8", timeout: timeout || 60000, stdio: ["ignore", "pipe", "pipe"] });
}

function pullDevice() {
  if (!imdb.deviceReady()) { console.log("no device connected, skipping device pull"); return { db: [], prefs: [] }; }
  const dbGlobs = DBS.map((n) => `databases/${n}*`).join(" ");
  const prefCps = PREFS.map((n) => `cp shared_prefs/${n} ${STAGE}/prefs/ 2>/dev/null`).join("; ");
  const script = `rm -rf ${STAGE}; mkdir -p ${STAGE}/db ${STAGE}/prefs; cd /data/data/${PKG}; for f in ${dbGlobs}; do [ -e "$f" ] && cp "$f" ${STAGE}/db/; done; ${prefCps}; chmod -R 666 ${STAGE}/db/* ${STAGE}/prefs/* 2>/dev/null; echo done`;
  adb(["shell", `su -c '${script}'`]);
  const appDir = path.join(DEVDATA, "app");
  fs.rmSync(appDir, { recursive: true, force: true });
  fs.mkdirSync(appDir, { recursive: true });
  adb(["pull", `${STAGE}/db`, appDir], 120000);
  adb(["pull", `${STAGE}/prefs`, appDir], 60000);
  adb(["shell", `su -c 'rm -rf ${STAGE}'`]);
  const dbFiles = fs.existsSync(path.join(appDir, "db")) ? fs.readdirSync(path.join(appDir, "db")) : [];
  const prefFiles = fs.existsSync(path.join(appDir, "prefs")) ? fs.readdirSync(path.join(appDir, "prefs")) : [];
  const imdbDir = path.join(DEVDATA, "imdb");
  fs.mkdirSync(imdbDir, { recursive: true });
  for (const f of dbFiles) if (f.startsWith("toon_im_db")) fs.copyFileSync(path.join(appDir, "db", f), path.join(imdbDir, f));
  return { db: dbFiles, prefs: prefFiles };
}

async function captureApi() {
  const token = getToken();
  const apiDir = path.join(DEVDATA, "api");
  fs.mkdirSync(apiDir, { recursive: true });
  const saved = [];
  for (const [name, p, extra] of API) {
    try {
      const r = await call(p, Object.assign(token ? { _token: token } : {}, extra));
      let body; try { body = JSON.parse(r.body); } catch { body = r.body; }
      fs.writeFileSync(path.join(apiDir, name + ".json"), JSON.stringify({ path: p, status: r.status, body }, null, 2));
      saved.push(name);
    } catch (e) { saved.push(name + ":err"); }
  }
  return saved;
}

(async () => {
  fs.mkdirSync(DEVDATA, { recursive: true });
  const dev = pullDevice();
  const api = await captureApi();
  const manifest = { at: new Date().toISOString(), pkg: PKG, databases: dev.db, prefs: dev.prefs, api };
  fs.writeFileSync(path.join(DEVDATA, "manifest.json"), JSON.stringify(manifest, null, 2));
  console.log("snapshot written to", DEVDATA);
  console.log("  databases:", dev.db.length, "| prefs:", dev.prefs.length, "| api:", api.join(","));
})();
