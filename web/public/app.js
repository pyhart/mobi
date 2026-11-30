const $ = (s) => document.querySelector(s);
const $$ = (s) => document.querySelectorAll(s);
const api = (u, o) => fetch(u, o).then((r) => r.json());
const store = { get: (k, d) => localStorage.getItem(k) || d, set: (k, v) => localStorage.setItem(k, v) };
let novel = null, es = null, history = [];

function toast(m) { const t = $("#toast"); t.textContent = m; t.classList.remove("hidden"); clearTimeout(t._t); t._t = setTimeout(() => t.classList.add("hidden"), 2000); }
function esc(s) { return String(s == null ? "" : s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c])); }
function mode() { return store.get("mobi-mode", "turbo"); }

async function injectIcons() {
  const names = [...new Set([...$$("[data-icon]")].map((e) => e.dataset.icon))];
  const svgs = {};
  await Promise.all(names.map(async (n) => { try { svgs[n] = await fetch(`/icons/${n}.svg`).then((r) => r.text()); } catch {} }));
  $$("[data-icon]").forEach((e) => { if (svgs[e.dataset.icon]) e.innerHTML = svgs[e.dataset.icon]; });
}

function applyBranding() {
  const t = store.get("mobi-title", "mobi");
  $("#brand").textContent = t; $("#auth-title").textContent = t; document.title = t;
}

async function boot() {
  applyBranding();
  const s = await api("/api/session");
  if (s.signedIn) { $("#auth").classList.add("hidden"); $("#app").classList.remove("hidden"); setView("library"); }
  else { $("#auth").classList.remove("hidden"); $("#app").classList.add("hidden"); }
}

/* auth */
$$("[data-authtab]").forEach((b) => b.addEventListener("click", () => {
  $$("[data-authtab]").forEach((x) => x.classList.remove("active")); b.classList.add("active");
  $("#signin-form").classList.toggle("hidden", b.dataset.authtab !== "signin");
  $("#token-form").classList.toggle("hidden", b.dataset.authtab !== "token");
}));
$("#signin-form").addEventListener("submit", async (e) => {
  e.preventDefault(); const m = $("#auth-msg"); m.className = "msg"; m.textContent = "signing in...";
  const r = await api("/api/login", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ email: $("#email").value, password: $("#password").value }) });
  if (r.ok) boot(); else { m.className = "msg err"; m.textContent = r.error || "login failed"; }
});
$("#token-form").addEventListener("submit", async (e) => {
  e.preventDefault();
  const r = await api("/api/token", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ token: $("#token").value.trim() }) });
  if (r.ok) boot();
});

/* nav */
function setView(v) {
  $$(".view").forEach((s) => s.classList.add("hidden"));
  $("#view-" + v).classList.remove("hidden");
  $$(".navbtn").forEach((b) => b.classList.toggle("active", b.dataset.view === v));
  const topLevel = ["library", "groups", "settings"].includes(v);
  $("#back-btn").classList.toggle("hidden", topLevel);
  if (v === "groups") loadGroups();
  if (v === "settings") loadSettings();
}
$$(".navbtn").forEach((b) => b.addEventListener("click", () => setView(b.dataset.view)));
$("#back-btn").addEventListener("click", () => { if (es) { es.close(); es = null; } setView(history.pop() || "library"); });

/* library / search */
async function doSearch() {
  const q = $("#q").value.trim(); const box = $("#results");
  if (!q) return;
  box.innerHTML = '<p class="muted">searching...</p>';
  const r = await api("/api/search?q=" + encodeURIComponent(q));
  if (!r.results || !r.results.length) { box.innerHTML = '<p class="muted">no results.</p>'; return; }
  box.innerHTML = "";
  r.results.forEach((n) => {
    const t = document.createElement("div"); t.className = "tile";
    const bg = n.cover ? `style="background-image:url('${esc(n.cover)}')"` : "";
    t.innerHTML = `<div class="cover" ${bg}><span class="ep">${n.episodes}p</span></div>
      <h3>${esc(n.title)}</h3><div class="sub">${(n.watch || 0).toLocaleString()} reads${n.isEnd ? " · done" : ""}</div>`;
    t.addEventListener("click", () => openNovel(n));
    box.appendChild(t);
  });
}
$("#q").addEventListener("keydown", (e) => { if (e.key === "Enter") doSearch(); });
let qt; $("#q").addEventListener("input", () => { clearTimeout(qt); qt = setTimeout(doSearch, 450); });

/* novel */
function openNovel(n) {
  novel = n; history = ["library"];
  $("#n-title").textContent = n.title;
  $("#n-author").textContent = n.author || "";
  $("#n-cover").style.backgroundImage = n.cover ? `url('${n.cover}')` : "";
  $("#n-meta").innerHTML = `<span class="chip">${n.episodes} pages</span><span class="chip">${(n.watch || 0).toLocaleString()} reads</span>${n.isEnd ? '<span class="chip ok">completed</span>' : ""}`;
  $("#n-desc").textContent = n.description || "";
  setView("novel");
}
$("#n-read").addEventListener("click", () => { if (mode() === "turbo") openSpeed(); else openReader(novel.firstEpisodeId); });
$("#n-speed").addEventListener("click", openSpeed);

/* reader (normal mode: page navigation, no licensed content is rendered) */
async function openReader(epId) {
  history = ["library", "novel"];
  setView("reader");
  $("#r-mode").textContent = "Normal";
  $("#r-stage").innerHTML = '<p class="muted">loading...</p>';
  const r = await api("/api/episode?id=" + epId);
  renderEpisode(r);
}
function renderEpisode(r) {
  $("#r-ep").textContent = `Episode ${r.episode}`;
  $("#r-stage").innerHTML = r.ok
    ? `<div><h2>${esc(r.title || novel.title)}</h2><p class="muted">Page ${r.episode} loaded. Normal mode counts this as read.</p></div>`
    : '<p class="muted">could not load this page.</p>';
  $("#r-next").disabled = !r.next;
  $("#r-next").onclick = () => r.next && openReader(r.next);
}

/* speed (turbo): progress, not logs */
function openSpeed() {
  history = ["library", "novel"];
  setView("speed");
  $("#sp-title").textContent = novel.title;
  $("#sp-pages").value = Math.min(novel.episodes || 100, 100) || 100;
  $("#sp-progwrap").classList.add("hidden"); $("#sp-nums").classList.add("hidden"); $("#sp-result").textContent = "";
}
$("#sp-go").addEventListener("click", () => {
  const pages = Math.max(1, Number($("#sp-pages").value) || 1);
  const loops = Math.max(1, Number($("#sp-loops").value) || 1);
  const total = pages * loops;
  const count = $("#sp-count").checked ? 1 : 0;
  const same = novel.episodes <= 1 ? 1 : 0;
  $("#sp-go").classList.add("hidden"); $("#sp-stop").classList.remove("hidden");
  $("#sp-progwrap").classList.remove("hidden"); $("#sp-nums").classList.remove("hidden"); $("#sp-result").textContent = "";
  const t0 = Date.now(); let done = 0;
  const url = `/api/read-stream?episode=${novel.firstEpisodeId}&pages=${total}&delay=0&same=${same}&count=${count}`;
  es = new EventSource(url);
  es.onmessage = (ev) => {
    const d = JSON.parse(ev.data);
    if (d.type === "page") {
      done = d.p;
      const secs = (Date.now() - t0) / 1000;
      $("#sp-bar").style.width = (d.p / total * 100) + "%";
      $("#sp-done").textContent = d.p;
      $("#sp-time").textContent = secs.toFixed(1);
      $("#sp-rate").textContent = secs > 0 ? Math.round(d.p / secs) : 0;
    } else if (d.type === "done") {
      $("#sp-result").textContent = `Read ${d.ok} pages in ${(d.totalMs / 1000).toFixed(2)}s · avg ${d.avgMs}ms · about ${d.per100s}s per 100.`;
      stopSpeed();
    }
  };
  es.onerror = () => { $("#sp-result").textContent = "stopped."; stopSpeed(); };
});
function stopSpeed() { if (es) { es.close(); es = null; } $("#sp-go").classList.remove("hidden"); $("#sp-stop").classList.add("hidden"); }
$("#sp-stop").addEventListener("click", stopSpeed);

/* groups */
async function loadGroups() {
  const box = $("#groups"); box.innerHTML = '<p class="muted">loading...</p>';
  const r = await api("/api/groups");
  if (!r.groups || !r.groups.length) { box.innerHTML = '<p class="muted">no groups.</p>'; return; }
  box.innerHTML = "";
  r.groups.forEach((g) => {
    const t = document.createElement("div"); t.className = "tile";
    t.innerHTML = `<div class="cover" style="display:grid;place-items:center;font-size:30px;color:#bbb">#${g.rank}</div>
      <h3>${esc(g.name || g.id)}</h3><div class="sub">${g.members} members${g.joined ? " · joined" : g.full ? " · full" : ""}</div>`;
    if (!g.joined && !g.full) t.addEventListener("click", async () => { const res = await api("/api/groups/join", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ id: g.id }) }); toast(res.ok ? "joined" : "failed"); if (res.ok) loadGroups(); });
    box.appendChild(t);
  });
}

/* settings */
function loadSettings() {
  $$(".mode").forEach((m) => m.classList.toggle("active", m.dataset.mode === mode()));
  $("#set-title").value = store.get("mobi-title", "mobi");
  api("/api/session").then((s) => $("#tok").textContent = s.token || "(none)");
}
$$(".mode").forEach((m) => m.addEventListener("click", () => { store.set("mobi-mode", m.dataset.mode); $$(".mode").forEach((x) => x.classList.toggle("active", x === m)); toast(m.dataset.mode + " mode on"); }));
$("#set-title").addEventListener("input", (e) => { store.set("mobi-title", e.target.value || "mobi"); applyBranding(); });
$("#copy-tok").addEventListener("click", () => { navigator.clipboard?.writeText($("#tok").textContent); toast("copied"); });
$("#logout").addEventListener("click", async () => { await api("/api/logout", { method: "POST" }); boot(); });

injectIcons();
boot();
