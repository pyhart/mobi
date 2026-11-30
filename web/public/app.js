const $ = (s) => document.querySelector(s);
const $$ = (s) => document.querySelectorAll(s);
const api = (u, opts) => fetch(u, opts).then((r) => r.json());
let currentNovel = null, es = null;

function toast(msg) {
  const t = $("#toast");
  t.textContent = msg; t.classList.remove("hidden");
  clearTimeout(t._t); t._t = setTimeout(() => t.classList.add("hidden"), 2200);
}

function show(el) { el.classList.remove("hidden"); }
function hide(el) { el.classList.add("hidden"); }

async function boot() {
  const s = await api("/api/session");
  if (s.signedIn) enterApp(s); else showAuth();
}

function showAuth() {
  show($("#auth")); hide($("#app"));
}

function enterApp(session) {
  hide($("#auth")); show($("#app"));
  $("#who").textContent = session.email || "signed in";
  setView("novels");
}

/* auth */
$$("[data-authtab]").forEach((b) => b.addEventListener("click", () => {
  $$("[data-authtab]").forEach((x) => x.classList.remove("active"));
  b.classList.add("active");
  const t = b.dataset.authtab;
  $("#signin-form").classList.toggle("hidden", t !== "signin");
  $("#token-form").classList.toggle("hidden", t !== "token");
}));

$("#signin-form").addEventListener("submit", async (e) => {
  e.preventDefault();
  const msg = $("#auth-msg"); msg.className = "msg"; msg.textContent = "signing in...";
  const r = await api("/api/login", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ email: $("#email").value, password: $("#password").value }) });
  if (r.ok) { boot(); } else { msg.className = "msg err"; msg.textContent = r.error || "login failed"; }
});

$("#token-form").addEventListener("submit", async (e) => {
  e.preventDefault();
  const r = await api("/api/token", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ token: $("#token").value.trim() }) });
  if (r.ok) boot();
});

$("#logout").addEventListener("click", async () => { await api("/api/logout", { method: "POST" }); if (es) es.close(); showAuth(); });

/* nav */
const TITLES = { novels: "Novels", groups: "Groups", profile: "Profile", settings: "Settings", reader: "Reader" };
function setView(v) {
  $$(".view").forEach((s) => hide(s));
  show($("#view-" + v));
  $("#view-title").textContent = TITLES[v];
  $$(".navitem[data-view]").forEach((b) => b.classList.toggle("active", b.dataset.view === v));
  $("#back-btn").classList.toggle("hidden", v !== "reader");
  closeSidebar();
  if (v === "groups") loadGroups();
  if (v === "profile") loadProfile();
  if (v === "settings") loadSettings();
}
$$(".navitem[data-view]").forEach((b) => b.addEventListener("click", () => setView(b.dataset.view)));
$("#back-btn").addEventListener("click", () => { if (es) es.close(); setView("novels"); });

/* mobile sidebar */
function openSidebar() { $("#sidebar").classList.add("open"); $("#scrim").classList.add("show"); }
function closeSidebar() { $("#sidebar").classList.remove("open"); $("#scrim").classList.remove("show"); }
$("#menu-btn").addEventListener("click", openSidebar);
$("#scrim").addEventListener("click", closeSidebar);

/* novels */
async function doSearch() {
  const q = $("#q").value.trim();
  const box = $("#results");
  if (!q) return;
  box.innerHTML = '<p class="muted">searching...</p>';
  const r = await api("/api/search?q=" + encodeURIComponent(q));
  if (!r.results.length) { box.innerHTML = '<p class="muted">no results.</p>'; return; }
  box.innerHTML = "";
  r.results.forEach((n) => {
    const c = document.createElement("div");
    c.className = "card";
    c.innerHTML = `<h3>${esc(n.title)}</h3>
      <div class="meta"><span class="badge">${n.episodes} pages</span>
      <span>${n.watch.toLocaleString()} reads</span>${n.isEnd ? '<span class="badge ok">completed</span>' : ""}</div>`;
    c.addEventListener("click", () => openReader(n));
    box.appendChild(c);
  });
}
$("#search-btn").addEventListener("click", doSearch);
$("#q").addEventListener("keydown", (e) => { if (e.key === "Enter") doSearch(); });

function openReader(n) {
  if (!n.firstEpisodeId) { toast("couldn't find its first episode"); return; }
  currentNovel = n;
  $("#reader-title").textContent = n.title;
  $("#reader-sub").textContent = `${n.episodes} pages available, starting at episode ${n.firstEpisodeId}`;
  $("#r-pages").value = Math.min(n.episodes || 10, 50) || 10;
  resetStats(); $("#log").innerHTML = "";
  setView("reader");
}

function resetStats() { ["done", "ok", "fail", "avg", "100"].forEach((k) => $("#s-" + k).textContent = "0"); }
function logLine(html, cls) { const d = document.createElement("div"); d.className = cls || ""; d.innerHTML = html; const l = $("#log"); l.appendChild(d); l.scrollTop = l.scrollHeight; }

$("#read-btn").addEventListener("click", () => {
  if (!currentNovel) return;
  const pages = Math.max(1, Number($("#r-pages").value) || 1);
  const delay = Math.max(0, Number($("#r-delay").value) || 0);
  const same = $("#r-same").checked ? 1 : 0;
  const count = $("#r-count").checked ? 1 : 0;
  resetStats(); $("#log").innerHTML = "";
  $("#read-btn").classList.add("hidden"); $("#stop-btn").classList.remove("hidden");
  const url = `/api/read-stream?episode=${currentNovel.firstEpisodeId}&pages=${pages}&delay=${delay}&same=${same}&count=${count}`;
  es = new EventSource(url);
  es.onmessage = (ev) => {
    const d = JSON.parse(ev.data);
    if (d.type === "page") {
      $("#s-done").textContent = d.p;
      if (d.ok) {
        const m = d.marked ? ` <span class="pg-mark">[${d.marked}]</span>` : "";
        logLine(`page ${d.p}: <span class="pg-ok">read</span> ep ${d.episode} (${d.ms}ms)${m}`, "");
      } else logLine(`page ${d.p}: <span class="pg-bad">failed</span> (HTTP ${d.status})`, "");
    } else if (d.type === "info") logLine(`<span class="muted">${esc(d.msg)}</span>`);
    else if (d.type === "done") {
      $("#s-ok").textContent = d.ok; $("#s-fail").textContent = d.fail;
      $("#s-avg").textContent = d.avgMs; $("#s-100").textContent = d.per100s;
      logLine(`<b>done. ${d.ok} read in ${(d.totalMs / 1000).toFixed(2)}s, avg ${d.avgMs}ms. 100 pages ~ ${d.per100s}s.</b>`);
      stopRead();
    }
  };
  es.onerror = () => { logLine('<span class="pg-bad">stream ended</span>'); stopRead(); };
});
function stopRead() { if (es) { es.close(); es = null; } $("#read-btn").classList.remove("hidden"); $("#stop-btn").classList.add("hidden"); }
$("#stop-btn").addEventListener("click", stopRead);

/* groups */
async function loadGroups() {
  const box = $("#groups"); box.innerHTML = '<p class="muted">loading ranking...</p>';
  const r = await api("/api/groups");
  if (!r.groups || !r.groups.length) { box.innerHTML = '<p class="muted">no groups.</p>'; return; }
  box.innerHTML = "";
  r.groups.forEach((g) => {
    const c = document.createElement("div"); c.className = "card";
    c.innerHTML = `<h3>${esc(g.name || g.id)}</h3>
      <div class="meta"><span class="badge">#${g.rank}</span><span>${g.members} members</span>
      ${g.joined ? '<span class="badge ok">joined</span>' : g.full ? '<span class="badge">full</span>' : ""}</div>`;
    if (!g.joined && !g.full) {
      const b = document.createElement("button"); b.className = "btn small"; b.textContent = "Join"; b.style.marginTop = "12px";
      b.addEventListener("click", async (e) => { e.stopPropagation(); b.disabled = true; b.textContent = "joining..."; const res = await api("/api/groups/join", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ id: g.id }) }); toast(res.ok ? "joined" : "failed: " + res.msg); b.textContent = res.ok ? "joined" : "retry"; b.disabled = !res.ok; });
      c.appendChild(b);
    }
    box.appendChild(c);
  });
}

/* profile + settings */
async function loadProfile() {
  const r = await api("/api/profile");
  $("#profile").textContent = JSON.stringify(r.data, null, 2);
}
async function loadSettings() {
  const s = await api("/api/session");
  $("#tok").textContent = s.token || "(none)";
}
$("#copy-tok").addEventListener("click", () => { navigator.clipboard?.writeText($("#tok").textContent); toast("copied"); });

function esc(s) { return String(s == null ? "" : s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c])); }

boot();
