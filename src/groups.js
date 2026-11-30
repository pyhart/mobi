const readline = require("node:readline");
const { call } = require("./mt");

const TOKEN = process.env.MT_TOKEN;
if (!TOKEN) {
  console.error("Set MT_TOKEN to your own account's access_token first (PowerShell: $env:MT_TOKEN = \"...\").");
  process.exit(1);
}
const auth = () => ({ _token: TOKEN });
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const form = (obj) =>
  Object.entries(obj)
    .map(([k, v]) => `${k}=${encodeURIComponent(v)}`)
    .join("&");

const MAX_JOIN = 10;

async function fetchRanking() {
  const r = await call("/api/groupChat/groupChatRank", auth());
  let j;
  try {
    j = JSON.parse(r.body);
  } catch {
    throw new Error(`ranking: HTTP ${r.status}, not JSON: ${r.body.slice(0, 160)}`);
  }
  if (!Array.isArray(j.data)) throw new Error(`ranking: unexpected shape: ${r.body.slice(0, 160)}`);
  return j.data.map((g) => ({
    rank: g.index,
    id: g.group_id,
    name: g.name,
    members: Number(g.chat_user_count) || 0,
    full: !!g.is_full,
    joined: !!g.is_joined,
  }));
}

async function joinGroup(id, remarks = "") {
  const r = await call("/api/feeds/join", auth(), form({ conversation_id: id, remarks }));
  let ok = false, msg = r.body.slice(0, 120);
  try { const j = JSON.parse(r.body); ok = j.status === "success"; msg = j.message || msg; } catch {}
  return { ok, status: r.status, msg };
}

async function sendMessage(id, text, type = 2) {
  const r = await call("/api/feeds/sendMessage", auth(), form({ conversation_id: id, type, title: text }));
  let ok = false, msg = r.body.slice(0, 120);
  try { const j = JSON.parse(r.body); ok = j.status === "success"; msg = j.message || msg; } catch {}
  return { ok, status: r.status, msg };
}

function printTable(groups) {
  const w = String(groups.length).length;
  console.log(`\n  #   ${"GROUP".padEnd(28)} ${"MEMBERS".padStart(7)}  ID`);
  console.log("  " + "-".repeat(60));
  for (const g of groups) {
    const tag = g.joined ? " (joined)" : g.full ? " (full)" : "";
    const name = (g.name || "").replace(/\s+/g, " ").slice(0, 26);
    console.log(
      `  ${String(g.rank).padStart(w)}  ${name.padEnd(28)} ${String(g.members).padStart(7)}  ${g.id}${tag}`
    );
  }
  console.log("");
}

async function cmdList() {
  printTable(await fetchRanking());
}

async function cmdJoin(ids) {
  if (ids.length > MAX_JOIN) {
    console.error(`Refusing to join ${ids.length} at once (cap ${MAX_JOIN}). Joining fewer at a time is the point.`);
    process.exit(1);
  }
  for (const id of ids) {
    const r = await joinGroup(id);
    console.log(`${r.ok ? "joined " : "FAILED "} ${id}  (HTTP ${r.status}${r.msg ? " - " + r.msg : ""})`);
    await sleep(600);
  }
}

async function cmdSend(id, text) {
  const r = await sendMessage(id, text);
  console.log(`${r.ok ? "sent" : "FAILED"} to ${id}  (HTTP ${r.status}${r.msg ? " - " + r.msg : ""})`);
}

function pickGroups(groups) {
  return new Promise((resolve) => {
    if (!process.stdin.isTTY) {
      console.error("Interactive picker needs a real terminal. Use: node src/groups.js list | join <id> | send <id> <msg>");
      process.exit(1);
    }
    let filter = "";
    let cursor = 0;
    const selected = new Set();
    const visible = () => {
      const f = filter.toLowerCase();
      return groups.filter((g) => !f || (g.name || "").toLowerCase().includes(f) || g.id.includes(f));
    };
    const render = () => {
      const list = visible();
      if (cursor >= list.length) cursor = Math.max(0, list.length - 1);
      let out = "\x1b[2J\x1b[H";
      out += "MangaToon group ranking. Pick groups to join.\n";
      out += "up/down move, SPACE tick, type to search, ENTER confirm, ESC cancel\n";
      out += `Search: ${filter}\n\n`;
      list.slice(0, 20).forEach((g, i) => {
        const box = selected.has(g.id) ? "[x]" : "[ ]";
        const point = i === cursor ? ">" : " ";
        const tag = g.joined ? " (already joined)" : g.full ? " (full)" : "";
        const name = (g.name || "").replace(/\s+/g, " ").slice(0, 30);
        out += `${point} ${box} ${String(g.rank).padStart(2)}. ${name.padEnd(32)} ${String(g.members).padStart(5)}  ${g.id}${tag}\n`;
      });
      if (list.length > 20) out += `   ... ${list.length - 20} more (narrow with search)\n`;
      out += `\nSelected: ${selected.size}\n`;
      process.stdout.write(out);
    };

    readline.emitKeypressEvents(process.stdin);
    process.stdin.setRawMode(true);
    process.stdin.resume();
    render();

    const onKey = (str, key) => {
      const list = visible();
      if (key.name === "up") cursor = Math.max(0, cursor - 1);
      else if (key.name === "down") cursor = Math.min(list.length - 1, cursor + 1);
      else if (key.name === "space") {
        const g = list[cursor];
        if (g) selected.has(g.id) ? selected.delete(g.id) : selected.add(g.id);
      } else if (key.name === "return") return finish(groups.filter((g) => selected.has(g.id)));
      else if (key.name === "escape" || (key.ctrl && key.name === "c")) return finish([]);
      else if (key.name === "backspace") { filter = filter.slice(0, -1); cursor = 0; }
      else if (str && str.length === 1 && !key.ctrl && str >= " ") { filter += str; cursor = 0; }
      render();
    };
    const finish = (result) => {
      process.stdin.off("keypress", onKey);
      process.stdin.setRawMode(false);
      process.stdin.pause();
      process.stdout.write("\x1b[2J\x1b[H");
      resolve(result);
    };
    process.stdin.on("keypress", onKey);
  });
}

function prompt(q) {
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
  return new Promise((res) => rl.question(q, (a) => { rl.close(); res(a.trim()); }));
}

async function chatLoop(group) {
  console.log(`\n--- chat: ${group.name} (${group.id}) ---`);
  console.log("Type a message and press Enter to send. Blank line to leave.\n");
  for (;;) {
    const text = await prompt("you > ");
    if (!text) break;
    const r = await sendMessage(group.id, text);
    console.log(`    ${r.ok ? "sent" : "failed"}${r.msg && !r.ok ? " - " + r.msg : ""}`);
  }
}

async function interactive() {
  console.log("Loading group ranking...");
  const groups = await fetchRanking();
  const chosen = await pickGroups(groups);

  const toJoin = chosen.filter((g) => !g.joined && !g.full);
  const already = chosen.filter((g) => g.joined);
  if (already.length) console.log(`Skipping ${already.length} already-joined.`);

  if (toJoin.length) {
    if (toJoin.length > MAX_JOIN) {
      console.log(`You picked ${toJoin.length}; the cap is ${MAX_JOIN}. Pick fewer.`);
      return;
    }
    console.log(`\nAbout to JOIN ${toJoin.length} group(s):`);
    toJoin.forEach((g) => console.log(`  - ${g.name}  (${g.id})`));
    const ok = (await prompt(`\nType "yes" to join these ${toJoin.length}: `)).toLowerCase() === "yes";
    if (!ok) { console.log("Cancelled."); }
    else {
      for (const g of toJoin) {
        const r = await joinGroup(g.id);
        console.log(`  ${r.ok ? "joined " : "FAILED "} ${g.name} (HTTP ${r.status}${r.msg ? " - " + r.msg : ""})`);
        await sleep(600);
      }
    }
  } else {
    console.log("No new groups to join.");
  }

  const chatable = [...chosen];
  if (chatable.length) {
    const pick = await prompt(`\nSend a message to one of them? Enter its id (gc_...) or blank to skip: `);
    const g = chatable.find((x) => x.id === pick) || groups.find((x) => x.id === pick);
    if (g) await chatLoop(g);
  }
  console.log("\nDone.");
}

(async () => {
  const [, , cmd, ...rest] = process.argv;
  try {
    if (!cmd) await interactive();
    else if (cmd === "list") await cmdList();
    else if (cmd === "join") {
      if (!rest.length) return console.log("usage: node src/groups.js join gc_123 [gc_456 ...]");
      await cmdJoin(rest);
    } else if (cmd === "send") {
      if (rest.length < 2) return console.log("usage: node src/groups.js send gc_123 your message here");
      await cmdSend(rest[0], rest.slice(1).join(" "));
    } else {
      console.log("usage: node src/groups.js [list | join <id...> | send <id> <msg>]  (no args = interactive)");
    }
  } catch (e) {
    console.error("error:", e.message);
    process.exit(1);
  }
  process.exit(0);
})();
