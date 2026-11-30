const readline = require("node:readline");
const path = require("node:path");
const { spawnSync } = require("node:child_process");
const { login } = require("./login");
const { searchNovels, printResults } = require("./search");
const { getToken, sessionInfo, saveToken, clearToken } = require("./session");

const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
const ask = (q) => new Promise((res) => rl.question(q, (a) => res(a.trim())));

function run(script, args, token) {
  spawnSync(process.execPath, [path.join(__dirname, script), ...args], {
    stdio: "inherit",
    env: Object.assign({}, process.env, token ? { MT_TOKEN: token } : {}),
  });
}

async function doLogin() {
  const mail = await ask("Email: ");
  const password = await ask("Password: ");
  console.log("\nsigning in...");
  const r = await login(mail, password);
  if (r.ok) { saveToken(r.token, mail); console.log("signed in."); }
  else console.log("login failed:", r.status, r.msg);
}

async function pasteToken() {
  const t = await ask("Paste access_token: ");
  if (t) { saveToken(t, null); console.log("token saved."); }
}

async function signedOutMenu() {
  console.log("\nNot signed in. What do you want to do?");
  console.log("  1) Sign in");
  console.log("  2) Register a new account");
  console.log("  3) Paste an access_token I already have");
  console.log("  4) Quit");
  const c = await ask("> ");
  if (c === "1") await doLogin();
  else if (c === "2") run("account.js", [], null);
  else if (c === "3") await pasteToken();
  else if (c === "4") return false;
  return true;
}

async function readFlow(token) {
  const word = await ask("Search a novel by name: ");
  if (!word) return;
  console.log("searching...");
  const rows = await searchNovels(word);
  if (!rows.length) { console.log("no results."); return; }
  console.log("");
  printResults(rows);
  const pick = Number(await ask("\nPick a number: "));
  const novel = rows[pick - 1];
  if (!novel) { console.log("nothing picked."); return; }
  if (!novel.firstEpisodeId) { console.log("couldn't find its first episode."); return; }
  console.log(`\n"${novel.title}" has ${novel.episodes} pages.`);
  const pages = (await ask(`How many to read (default ${novel.episodes || 5}): `)) || String(novel.episodes || 5);
  const delay = (await ask("Seconds per page (default 0 for max speed): ")) || "0";
  const loop = (await ask("Repeat how many times (default 1): ")) || "1";
  const count = (await ask("Also mark them as read? (y/N): ")).toLowerCase() === "y";
  const args = [String(novel.firstEpisodeId), "--pages", pages, "--delay", delay, "--loop", loop, "--force"];
  if (count) args.push("--count");
  run("read.js", args, token);
}

async function signedInMenu() {
  const info = sessionInfo();
  console.log(`\nSigned in${info && info.email ? " as " + info.email : ""}. What next?`);
  console.log("  1) My profile");
  console.log("  2) Groups (list, join, chat)");
  console.log("  3) Search a novel and read it");
  console.log("  4) Show my access_token");
  console.log("  5) Log out");
  console.log("  6) Quit");
  const c = await ask("> ");
  const token = getToken();
  if (c === "1") run("profile.js", ["get"], token);
  else if (c === "2") run("groups.js", [], token);
  else if (c === "3") await readFlow(token);
  else if (c === "4") console.log("\naccess_token:", token, "\n");
  else if (c === "5") { clearToken(); console.log("logged out."); }
  else if (c === "6") return false;
  return true;
}

(async () => {
  console.log("=== mobi: MangaToon from the terminal ===");
  for (;;) {
    const keepGoing = getToken() ? await signedInMenu() : await signedOutMenu();
    if (keepGoing === false) break;
  }
  rl.close();
})();
