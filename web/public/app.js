const $ = (s) => document.querySelector(s);
const $$ = (s) => document.querySelectorAll(s);
const api = (u, o) => fetch(u, o).then((r) => r.json());
const store = { get: (k, d) => localStorage.getItem(k) || d, set: (k, v) => localStorage.setItem(k, v), del: (k) => localStorage.removeItem(k) };
let novel = null, es = null, history = [], ME = null, chat = null;

function toast(m) { const t = $("#toast"); t.textContent = m; t.classList.remove("hidden"); clearTimeout(t._t); t._t = setTimeout(() => t.classList.add("hidden"), 2000); }
function esc(s) { return String(s == null ? "" : s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c])); }
function mode() { return store.get("mobi-mode", "turbo"); }
function cleanName(n) {
  let s = String(n == null ? "" : n).normalize("NFKC").replace(/[̀-ͯ᪰-᫿⃐-⃿︠-︯]/g, "");
  s = s.replace(/[^\p{L}\p{N}\p{Zs}'._-]/gu, " ").replace(/\s+/g, " ").trim();
  return s || String(n == null ? "" : n).trim() || "User";
}
function initial(n) { return (cleanName(n)[0] || "?").toUpperCase(); }
function avatar(name, image, cls = "") {
  const bg = image ? `style="background-image:url('${esc(image)}')"` : "";
  return `<span class="avatar ${cls}" ${bg}>${image ? "" : esc(initial(name))}</span>`;
}
function parseMsg(title) {
  const m = String(title || "").match(/^@\s*([^:：]{1,40}?)\s*[:：]\s*([\s\S]*)$/);
  return m ? { sender: cleanName(m[1]), text: m[2].trim() || m[1] } : { sender: null, text: String(title || "") };
}

/* local library: novels you open or save, kept on this device */
function libStore() { try { return JSON.parse(store.get("mobi-library", '{"saved":{},"recent":[]}')); } catch { return { saved: {}, recent: [] }; } }
function saveLib(l) { store.set("mobi-library", JSON.stringify(l)); }
function rememberRead(n) {
  const l = libStore();
  l.recent = [n, ...l.recent.filter((x) => x.id !== n.id)].slice(0, 24);
  saveLib(l);
}
function isSaved(id) { return !!libStore().saved[id]; }
function toggleSave(n) {
  const l = libStore();
  if (l.saved[n.id]) delete l.saved[n.id]; else l.saved[n.id] = n;
  saveLib(l); return !!l.saved[n.id];
}

/* local chat store: user DMs live here, cloud sync comes later */
function chats() { try { return JSON.parse(store.get("mobi-chats", "{}")); } catch { return {}; } }
function saveChats(c) { store.set("mobi-chats", JSON.stringify(c)); }
function upsertChat(conv) { const c = chats(); c[conv.id] = { ...(c[conv.id] || {}), ...conv }; saveChats(c); return c[conv.id]; }
/* groups whose join request is awaiting admin approval (kept on device) */
function reqSet() { try { return new Set(JSON.parse(store.get("mobi-requested", "[]"))); } catch { return new Set(); } }
function reqAdd(id) { const s = reqSet(); s.add(id); store.set("mobi-requested", JSON.stringify([...s])); }
function reqDel(id) { const s = reqSet(); s.delete(id); store.set("mobi-requested", JSON.stringify([...s])); }
function addLocalMessage(convId, msg) { const c = chats(); if (!c[convId]) return; c[convId].messages = c[convId].messages || []; c[convId].messages.push(msg); c[convId].lastText = msg.text; saveChats(c); }

let iconUid = 0;
async function injectIcons() {
  const names = [...new Set([...$$("[data-icon]")].map((e) => e.dataset.icon))];
  const svgs = {};
  await Promise.all(names.map(async (n) => { try { svgs[n] = await fetch(`/icons/${n}.svg`).then((r) => r.text()); } catch {} }));
  $$("[data-icon]").forEach((e) => {
    const raw = svgs[e.dataset.icon];
    if (!raw) return;
    const u = ++iconUid;
    e.innerHTML = raw.replace(/id="([^"]+)"/g, `id="$1-${u}"`).replace(/url\(#([^)]+)\)/g, `url(#$1-${u})`);
  });
}

function applyBranding() {
  const t = store.get("mobi-title", "mobi");
  $("#brand").textContent = t; $("#auth-title").textContent = t; document.title = t;
  const logo = store.get("mobi-logo", "");
  [$("#brand-mark"), $("#auth-mark"), $("#logo-preview")].forEach((el) => {
    if (!el) return;
    if (logo) { el.style.backgroundImage = `url('${logo}')`; el.textContent = ""; }
    else { el.style.backgroundImage = ""; el.textContent = initial(t); }
  });
}

async function boot() {
  applyBranding();
  applyTheme();
  applyBg("app");
  applyBg("chat");
  const s = await api("/api/session");
  if (s.signedIn) {
    $("#auth").classList.add("hidden"); $("#app").classList.remove("hidden");
    api("/api/me").then((m) => { ME = m.user; renderMeAvatar(); }).catch(() => {});
    restoreRoute();
  } else { $("#auth").classList.remove("hidden"); $("#app").classList.add("hidden"); }
}

function restoreRoute() {
  const h = (location.hash || "").replace("#", "");
  if (h === "chat") {
    let last = null; try { last = JSON.parse(localStorage.getItem("mobi-lastchat") || "null"); } catch {}
    if (last && last.id) { openChat(last, "chats"); return; }
    setView("chats"); return;
  }
  if (["library", "chats", "groups", "profile", "settings", "theme"].includes(h)) setView(h);
  else setView("library");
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
let lastTop = "library";
const ROUTABLE = ["library", "chats", "groups", "profile", "settings", "theme", "chat"];
function switchChatSub(sub) {
  $$("#chats-seg .subseg-btn").forEach((b) => b.classList.toggle("active", b.dataset.sub === sub));
  $("#chats-list").classList.toggle("hidden", sub !== "messages");
  $("#alerts-list").classList.toggle("hidden", sub !== "alerts");
}
function setView(v, push) {
  if (push && history[history.length - 1] !== push) history.push(push);
  $$(".view").forEach((s) => s.classList.add("hidden"));
  $("#view-" + v).classList.remove("hidden");
  $$(".navbtn").forEach((b) => b.classList.toggle("active", b.dataset.view === v));
  const topLevel = ["library", "chats", "groups"].includes(v);
  $("#back-btn").classList.toggle("hidden", topLevel);
  document.body.classList.toggle("chatview", v === "chat");
  if (topLevel) { history = []; lastTop = v; }
  if (ROUTABLE.includes(v)) { try { location.hash = v; } catch {} }
  if (v === "library") { $("#q").value = ""; renderHome(); }
  if (v === "chats") { switchChatSub("messages"); loadChats(); }
  if (v === "groups") loadGroups();
  if (v === "settings") loadSettings();
  if (v === "profile") loadProfile();
  if (v === "editprofile") loadEditProfile();
  if (v === "theme") loadTheme();
}
$$(".navbtn").forEach((b) => b.addEventListener("click", () => setView(b.dataset.view)));
$$("#chats-seg .subseg-btn").forEach((b) => b.addEventListener("click", () => switchChatSub(b.dataset.sub)));
$("#back-btn").addEventListener("click", () => { if (es) { es.close(); es = null; } setView(history.pop() || "library"); });
/* profile avatar menu */
$("#me-btn").addEventListener("click", (e) => { e.stopPropagation(); $("#me-menu").classList.toggle("hidden"); });
document.addEventListener("click", () => $("#me-menu").classList.add("hidden"));
$$(".me-item").forEach((b) => b.addEventListener("click", () => { $("#me-menu").classList.add("hidden"); setView(b.dataset.me, lastTop); }));
$$(".set-row[data-nav]").forEach((r) => r.addEventListener("click", () => setView(r.dataset.nav, "settings")));
$("#chat-back").addEventListener("click", () => { closeChatSearch(); cancelReply(); setView(history.pop() || "chats"); });

/* library / search */
function novelTile(n) {
  const t = document.createElement("div"); t.className = "tile";
  const bg = n.cover ? `style="background-image:url('${esc(n.cover)}')"` : "";
  const badge = isSaved(n.id) ? '<span class="save-badge"><span class="ic" data-icon="bookmark"></span></span>' : "";
  t.innerHTML = `<div class="cover" ${bg}>${badge}<span class="ep">${n.episodes}p</span></div>
    <h3>${esc(n.title)}</h3><div class="sub">${(n.watch || 0).toLocaleString()} reads${n.isEnd ? " · done" : ""}</div>`;
  t.addEventListener("click", () => openNovel(n));
  return t;
}
function libSection(title, novels, clearKey) {
  const sec = document.createElement("div"); sec.className = "lib-section";
  const head = document.createElement("div"); head.className = "lib-head";
  head.innerHTML = `<h2>${title}</h2>${clearKey ? '<button class="clear">clear</button>' : ""}`;
  const grid = document.createElement("div"); grid.className = "grid";
  novels.forEach((n) => grid.appendChild(novelTile(n)));
  sec.appendChild(head); sec.appendChild(grid);
  if (clearKey) head.querySelector(".clear").addEventListener("click", () => { const l = libStore(); l[clearKey] = clearKey === "recent" ? [] : {}; saveLib(l); renderHome(); });
  return sec;
}
function renderHome() {
  if ($("#q").value.trim()) return;
  const box = $("#results"); const l = libStore();
  const saved = Object.values(l.saved), recent = l.recent || [];
  if (!saved.length && !recent.length) { box.className = "grid"; box.innerHTML = '<p class="muted empty">Search a novel to get started.</p>'; return; }
  box.className = ""; box.innerHTML = "";
  if (saved.length) box.appendChild(libSection("Saved", saved, "saved"));
  if (recent.length) box.appendChild(libSection("Recently read", recent, "recent"));
  injectIcons();
}
async function doSearch() {
  const q = $("#q").value.trim(); const box = $("#results");
  if (!q) return renderHome();
  box.className = "grid"; box.innerHTML = '<p class="muted">searching...</p>';
  const r = await api("/api/search?q=" + encodeURIComponent(q));
  if (!r.results || !r.results.length) { box.innerHTML = '<p class="muted">no results.</p>'; return; }
  box.innerHTML = "";
  r.results.forEach((n) => box.appendChild(novelTile(n)));
  injectIcons();
}
$("#q").addEventListener("keydown", (e) => { if (e.key === "Enter") doSearch(); });
let qt; $("#q").addEventListener("input", () => { clearTimeout(qt); qt = setTimeout(doSearch, 450); });

/* novel */
function openNovel(n) {
  novel = n;
  $("#n-title").textContent = n.title;
  const au = $("#n-author"); au.textContent = n.author || "";
  au.classList.toggle("link", !!n.authorId);
  au.onclick = n.authorId ? () => openUser({ id: n.authorId, name: n.author }) : null;
  $("#n-cover").style.backgroundImage = n.cover ? `url('${n.cover}')` : "";
  $("#n-meta").innerHTML = `<span class="chip">${n.episodes} pages</span><span class="chip">${(n.watch || 0).toLocaleString()} reads</span>${n.isEnd ? '<span class="chip ok">completed</span>' : ""}`;
  $("#n-desc").textContent = n.description || "";
  $("#n-follow").classList.toggle("hidden", !n.authorId);
  const sb = $("#n-save"); const saved = isSaved(n.id);
  sb.classList.toggle("saved", saved); sb.lastChild.textContent = saved ? " Saved" : " Save";
  rememberRead(n);
  setView("novel", "library");
  loadComments();
}
$("#n-save").addEventListener("click", () => {
  const saved = toggleSave(novel);
  const sb = $("#n-save"); sb.classList.toggle("saved", saved); sb.lastChild.textContent = saved ? " Saved" : " Save";
  toast(saved ? "saved to library" : "removed from library");
});
$("#n-read").addEventListener("click", () => { if (mode() === "turbo") openSpeed(); else openReader(novel.firstEpisodeId, true); });
$("#n-speed").addEventListener("click", openSpeed);
$("#n-like").addEventListener("click", async () => {
  const r = await api("/api/like", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ contentId: novel.id, episodeId: novel.firstEpisodeId }) });
  toast(r.ok ? "liked" : "could not like" + (r.msg ? ": " + r.msg : ""));
});
$("#n-follow").addEventListener("click", async () => {
  const r = await api("/api/follow", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ userId: novel.authorId }) });
  toast(r.ok ? "following" : "could not follow");
});
$("#n-likeall").addEventListener("click", async () => {
  const btn = $("#n-likeall"); btn.disabled = true; const label = btn.lastChild; const prev = label.textContent;
  label.textContent = " Liking all pages...";
  const r = await api("/api/like-all", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ contentId: novel.id, episode: novel.firstEpisodeId }) });
  label.textContent = prev; btn.disabled = false;
  toast(r.ok ? `liked ${r.liked || 0} pages` : "could not like all" + (r.msg ? ": " + r.msg : ""));
});
$("#n-report").addEventListener("click", async () => {
  if (!confirm("Report this title?")) return;
  const r = await api("/api/report", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ contentId: novel.id }) });
  toast(r.ok ? "reported" : "could not report" + (r.msg ? ": " + r.msg : ""));
});

async function loadComments() {
  const box = $("#c-list"); box.innerHTML = '<p class="muted">loading comments...</p>';
  const r = await api(`/api/comments?contentId=${novel.id}&episodeId=${novel.firstEpisodeId || ""}`);
  if (!r.comments || !r.comments.length) { box.innerHTML = '<p class="muted">no comments yet. be the first.</p>'; return; }
  box.innerHTML = "";
  r.comments.forEach((c) => {
    const el = document.createElement("div"); el.className = "comment";
    el.innerHTML = `${avatar(c.user, c.image, "sm")}
      <div class="ri-main">
        <div class="c-user">${esc(c.user)}</div>
        <div class="c-text">${esc(c.content)}</div>
        <div class="c-actions"><button data-reply="${c.id}">Reply</button><span class="muted">${c.likes || 0} likes</span></div>
      </div>`;
    el.querySelector("[data-reply]").addEventListener("click", () => openReply(el, c.id));
    box.appendChild(el);
  });
}
function openReply(afterEl, commentId) {
  if (afterEl.querySelector(".reply-box")) return;
  const box = document.createElement("div"); box.className = "reply-box";
  box.innerHTML = `<input placeholder="Reply..." maxlength="500" /><button class="btn small primary">Send</button>`;
  afterEl.querySelector(".ri-main").appendChild(box);
  const input = box.querySelector("input"); input.focus();
  box.querySelector("button").addEventListener("click", async () => {
    const text = input.value.trim(); if (!text) return;
    const r = await api("/api/comments", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ contentId: novel.id, episodeId: novel.firstEpisodeId, commentId, content: text }) });
    toast(r.ok ? "replied" : "failed"); if (r.ok) loadComments();
  });
}
$("#c-form").addEventListener("submit", async (e) => {
  e.preventDefault(); const input = $("#c-input"); const text = input.value.trim(); if (!text) return;
  const r = await api("/api/comments", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ contentId: novel.id, episodeId: novel.firstEpisodeId, content: text }) });
  if (r.ok) { input.value = ""; toast("posted"); loadComments(); } else toast("failed" + (r.msg ? ": " + r.msg : ""));
});

/* reader (normal mode: real page navigation; licensed pages are not reproduced here) */
let readerStack = [];
async function openReader(epId, reset) {
  if (reset) readerStack = [];
  setView("reader", "novel");
  $("#r-mode").textContent = "Normal";
  $("#r-stage").innerHTML = '<p class="muted">loading page...</p>';
  const r = await api("/api/episode?id=" + epId);
  renderEpisode(r, epId);
  injectIcons();
}
function renderEpisode(r, epId) {
  $("#r-ep").textContent = r.ok ? esc(r.title || `Episode ${r.episode}`) : "Episode";
  $("#r-stage").innerHTML = r.ok
    ? `<div class="read-card">
         <div class="read-page-no">Page ${esc(r.episode)}</div>
         <h2>${esc(r.title || novel.title)}</h2>
         <p class="muted">This page loaded and counts as a read. mobi does not reproduce MangaToon's licensed artwork or chapter text. Open it on MangaToon to read the page itself.</p>
       </div>`
    : '<p class="muted">could not load this page.</p>';
  $("#r-prev").disabled = !readerStack.length;
  $("#r-next").disabled = !r.next;
  $("#r-open").href = `https://h5.mangatoon.mobi/watch/${novel.id}`;
  $("#r-next").onclick = () => { if (r.next) { readerStack.push(epId); openReader(r.next); } };
  $("#r-prev").onclick = () => { const p = readerStack.pop(); if (p != null) openReader(p); };
}

/* speed (turbo): bulk real reads, cycling pages until the target */
let spSame = 0;
function openSpeed() {
  setView("speed", "novel");
  $("#sp-title").textContent = novel.title;
  $("#sp-pages").value = 100;
  spSame = (novel.episodes || 0) <= 1 ? 1 : 0;
  $$("#sp-mode .seg-b").forEach((b) => b.classList.toggle("active", Number(b.dataset.same) === spSame));
  $("#sp-progwrap").classList.add("hidden"); $("#sp-nums").classList.add("hidden"); $("#sp-result").textContent = "";
}
$$("#sp-mode .seg-b").forEach((b) => b.addEventListener("click", () => {
  spSame = Number(b.dataset.same);
  $$("#sp-mode .seg-b").forEach((x) => x.classList.toggle("active", x === b));
}));
$("#sp-go").addEventListener("click", () => {
  const total = Math.max(1, Number($("#sp-pages").value) || 1);
  const count = $("#sp-count").checked ? 1 : 0;
  $("#sp-go").classList.add("hidden"); $("#sp-stop").classList.remove("hidden");
  $("#sp-progwrap").classList.remove("hidden"); $("#sp-nums").classList.remove("hidden"); $("#sp-result").textContent = "";
  $("#sp-bar").style.width = "0%"; $("#sp-done").textContent = "0"; $("#sp-left").textContent = total; $("#sp-rate").textContent = "0";
  const t0 = Date.now();
  const url = `/api/read-stream?episode=${novel.firstEpisodeId}&pages=${total}&delay=0&same=${spSame}&count=${count}`;
  es = new EventSource(url);
  es.onmessage = (ev) => {
    const d = JSON.parse(ev.data);
    if (d.type === "page") {
      const secs = (Date.now() - t0) / 1000;
      $("#sp-bar").style.width = (d.p / total * 100) + "%";
      $("#sp-done").textContent = d.p;
      $("#sp-left").textContent = Math.max(0, total - d.p);
      $("#sp-rate").textContent = secs > 0 ? Math.round(d.p / secs) : 0;
    } else if (d.type === "done") {
      $("#sp-bar").style.width = "100%";
      $("#sp-result").textContent = `Sent ${d.ok} reads in ${(d.totalMs / 1000).toFixed(1)}s${d.fail ? ` (${d.fail} failed)` : ""} · about ${d.per100s}s per 100.`;
      stopSpeed();
    }
  };
  es.onerror = () => { $("#sp-result").textContent = $("#sp-done").textContent > "0" ? "stopped." : "could not start. check your sign-in."; stopSpeed(); };
});
function stopSpeed() { if (es) { es.close(); es = null; } $("#sp-go").classList.remove("hidden"); $("#sp-stop").classList.add("hidden"); }
$("#sp-stop").addEventListener("click", stopSpeed);

/* layout toggles */
function layout(sec) { return store.get("mobi-layout-" + sec, "grid"); }
$$(".viewtoggle").forEach((vt) => {
  const sec = vt.dataset.for;
  vt.querySelectorAll(".vt").forEach((b) => b.addEventListener("click", () => {
    store.set("mobi-layout-" + sec, b.dataset.layout);
    vt.querySelectorAll(".vt").forEach((x) => x.classList.toggle("active", x === b));
    sec === "chats" ? loadChats() : loadGroups();
  }));
});
function syncToggle(sec) {
  const vt = document.querySelector(`.viewtoggle[data-for="${sec}"]`);
  vt && vt.querySelectorAll(".vt").forEach((b) => b.classList.toggle("active", b.dataset.layout === layout(sec)));
}

/* chats (local-first user DMs) */
function renderChats() {
  const box = $("#chats-list");
  const list = Object.values(chats()).filter((c) => c.kind === "user").sort((a, b) => (b.at || 0) - (a.at || 0));
  if (!list.length) {
    box.className = "";
    box.innerHTML = `<div class="empty"><b>No chats yet</b>Start a conversation with someone you follow.<br><button class="btn primary" onclick="document.getElementById('chats-add').click()"><span class="ic" data-icon="plus"></span> Find people</button></div>`;
    injectIcons();
  } else renderConvList(box, list, "chats");
  renderAlerts();
}
function renderAlerts() {
  const box = $("#alerts-list");
  const list = Object.values(chats()).filter((c) => c.kind === "system").sort((a, b) => (b.at || 0) - (a.at || 0));
  if (!list.length) {
    box.className = "";
    box.innerHTML = `<div class="empty"><b>No notifications</b>Likes, followers and system messages show up here.</div>`;
    return;
  }
  renderConvList(box, list, "chats");
}
function isGroupType(t) { return Number(t) === 6; }
async function loadChats() {
  syncToggle("chats");
  renderChats();
  try {
    const conv = await api("/api/conversations");
    const store0 = chats(); let changed = false;
    (conv.conversations || []).forEach((c) => {
      if (!c.id || isGroupType(c.type)) return;
      const kind = c.kind === "user" ? "user" : "system";
      const prev = store0[c.id] || {};
      upsertChat({ id: c.id, name: c.name || prev.name, image: c.image || prev.image, kind, lastText: c.lastText || prev.lastText, at: c.at || prev.at || Date.now() });
      changed = true;
    });
    if (changed) renderChats();
  } catch {}
}

/* groups (joined, from the server) */
async function loadGroups() {
  syncToggle("groups");
  const box = $("#groups-list"); box.className = ""; box.innerHTML = '<p class="muted">loading...</p>';
  const r = await api("/api/groups/joined");
  const rows = r.groups || [];
  const list = (rows.some((g) => g.type != null) ? rows.filter((g) => isGroupType(g.type)) : rows).map((g) => ({ id: g.id, name: g.name, image: g.image, kind: "group" }));
  if (!list.length) {
    box.innerHTML = `<div class="empty"><b>No groups joined</b>Browse the ranking and join a few.<br><button class="btn primary" onclick="document.getElementById('groups-add').click()"><span class="ic" data-icon="plus"></span> Find groups</button></div>`;
    injectIcons(); return;
  }
  renderConvList(box, list, "groups");
}

function renderConvList(box, list, sec) {
  const grid = layout(sec) === "grid";
  box.className = grid ? "grid" : "rowlist";
  box.innerHTML = "";
  list.forEach((c) => {
    const el = document.createElement("div");
    const nm = cleanName(c.name) || c.id;
    if (grid) {
      el.className = "tile";
      const bg = c.image ? `style="background-image:url('${esc(c.image)}')"` : "";
      el.innerHTML = `<div class="cover round" ${bg}>${c.image ? "" : `<span style="font-size:30px;color:#bbb">${esc(initial(c.name))}</span>`}</div>
        <h3>${esc(nm)}</h3><div class="sub">${c.kind === "group" ? "group" : (c.lastText ? esc(c.lastText).slice(0, 30) : "tap to chat")}</div>`;
    } else {
      el.className = "rowitem";
      el.innerHTML = `${avatar(c.name, c.image)}<div class="ri-main"><div class="ri-title">${esc(nm)}</div><div class="ri-sub">${c.kind === "group" ? "group chat" : (c.lastText ? esc(c.lastText) : "tap to chat")}</div></div>`;
    }
    el.addEventListener("click", () => openChat(c, sec));
    box.appendChild(el);
  });
}

/* chat view */
let curMsgs = [], replyTo = null, searchHits = [], searchIdx = -1;

async function openChat(conv, from) {
  chat = conv;
  try { localStorage.setItem("mobi-lastchat", JSON.stringify({ id: conv.id, name: conv.name, image: conv.image, kind: conv.kind, userId: conv.userId })); } catch {}
  upsertChat({ id: conv.id, name: conv.name, image: conv.image, kind: conv.kind, userId: conv.userId, at: conv.at || Date.now() });
  const ov = contactOv(conv.id);
  const av = $("#chat-avatar");
  const img = ov.photo || conv.image;
  av.style.backgroundImage = img ? `url('${img}')` : ""; av.textContent = img ? "" : initial(ov.nick || conv.name);
  $("#chat-name").textContent = ov.nick || cleanName(conv.name) || conv.id;
  $("#chat-sub").textContent = conv.kind === "group" ? "group chat · tap for members" : "direct message · tap to view profile";
  const head = $(".chat-head-main");
  head.classList.add("link");
  head.onclick = () => {
    if (chat.kind === "user" && chat.userId) openUser({ id: chat.userId, name: chat.name, image: chat.image });
    else if (chat.kind === "group") openMembers(chat);
  };
  cancelReply(); closeChatSearch();
  setView("chat", from || "chats");
  await loadMessages();
}

function mapServerMsg(m, i) {
  const mine = !!(ME && String(m.fromUserId) === String(ME.id));
  if (m.type === 1 && !m.text && !m.image && !m.sticker && !m.audio) return { mid: i, serverId: m.id, who: "sys", text: m.text || "", retracted: false };
  const p = parseMsg(m.text || "");
  return {
    mid: i, serverId: m.id,
    who: mine ? "me" : "them",
    sender: mine ? null : (m.fromName || p.sender || null),
    userId: mine ? null : m.fromUserId,
    text: m.text != null && m.fromName ? m.text : p.text,
    image: m.image || null, audio: m.audio || null, audioDuration: m.audioDuration || 0, sticker: m.sticker || null,
    box: m.box || null,
    quote: m.reply ? { text: m.reply.text || "", serverId: m.reply.id } : null,
    retracted: !!m.retracted,
  };
}
function cachedMessages() {
  return ((chats()[chat.id] || {}).messages || []).map((m, i) => (m.who ? { ...m, mid: i } : { mid: i, who: m.sys ? "sys" : (m.mine ? "me" : "them"), sender: m.sender || null, text: m.text, quote: m.quote || null }));
}
async function loadMessages() {
  const box = $("#chat-messages");
  const cached = cachedMessages();
  if (cached.length) renderMessages(cached);
  else box.innerHTML = '<p class="muted">loading...</p>';
  const r = await api("/api/messages?conversationId=" + encodeURIComponent(chat.id));
  const server = r.messages || [];
  if (server.length) {
    const list = server.map(mapServerMsg).filter((m) => !m.retracted);
    const c = chats(); if (!c[chat.id]) c[chat.id] = { id: chat.id };
    c[chat.id].messages = list.map((m) => ({ who: m.who, sender: m.sender, userId: m.userId, text: m.text, image: m.image, audio: m.audio, audioDuration: m.audioDuration, sticker: m.sticker, box: m.box, quote: m.quote, serverId: m.serverId }));
    const last = list[list.length - 1];
    if (last) c[chat.id].lastText = last.box ? "gift box" : last.sticker ? "sticker" : last.image ? "photo" : last.audio ? "voice message" : last.text;
    saveChats(c);
    renderMessages(list);
  } else if (!cached.length) {
    box.innerHTML = `<p class="muted">no messages yet${chat.kind === "group" ? "." : ", say hi."}</p>`;
  }
}

function renderMessages(list) {
  curMsgs = list; const box = $("#chat-messages"); box.innerHTML = "";
  list.forEach((m) => box.appendChild(renderMsg(m)));
  box.scrollTop = box.scrollHeight;
}
function renderMsg(m) {
  const wrap = document.createElement("div"); wrap.className = "msg-wrap " + m.who; wrap.dataset.mid = m.mid;
  if (m.who === "sys") { const b = document.createElement("div"); b.className = "bubble sys"; b.textContent = m.text; wrap.appendChild(b); return wrap; }
  if (m.box) return renderGiftBox(m, wrap);
  if (m.who === "them" && m.sender) {
    const s = document.createElement("div"); s.className = "msg-sender"; s.textContent = m.sender;
    if (m.userId) { s.classList.add("link"); s.addEventListener("click", (e) => { e.stopPropagation(); openUser({ id: m.userId, name: m.sender }); }); }
    wrap.appendChild(s);
  }
  const b = document.createElement("div"); b.className = "bubble " + m.who;
  if (m.quote) {
    const q = document.createElement("span"); q.className = "q jump";
    q.textContent = (m.quote.sender ? m.quote.sender + ": " : "") + (m.quote.text || "message");
    q.addEventListener("click", (e) => { e.stopPropagation(); jumpTo(m.quote.mid != null ? m.quote.mid : midForServerId(m.quote.serverId)); });
    b.appendChild(q);
  }
  if (m.sticker) { const img = document.createElement("img"); img.className = "msg-sticker"; img.src = m.sticker; b.appendChild(img); b.classList.add("media"); }
  else if (m.image) { const img = document.createElement("img"); img.className = "msg-image"; img.src = m.image; img.addEventListener("click", (e) => { e.stopPropagation(); window.open(m.image, "_blank"); }); b.appendChild(img); b.classList.add("media"); }
  else if (m.audio) {
    const au = document.createElement("audio"); au.className = "msg-audio"; au.controls = true; au.src = m.audio;
    b.appendChild(au); b.classList.add("media");
    if (m.audioDuration) { const d = document.createElement("span"); d.className = "msg-dur"; d.textContent = Math.round(m.audioDuration / 1000) + "s"; b.appendChild(d); }
  }
  if (m.text) { const tx = document.createElement("span"); tx.textContent = m.text; b.appendChild(tx); }
  wrap.appendChild(b); attachSwipe(wrap, m);
  if (m.who === "me" && m.serverId) {
    wrap.addEventListener("contextmenu", (e) => { e.preventDefault(); deleteMessage(m); });
    let lt; wrap.addEventListener("pointerdown", () => { lt = setTimeout(() => deleteMessage(m), 650); });
    ["pointerup", "pointerleave", "pointermove"].forEach((ev) => wrap.addEventListener(ev, () => clearTimeout(lt)));
  }
  return wrap;
}
function renderGiftBox(m, wrap) {
  wrap.classList.add("giftbox-wrap");
  const card = document.createElement("div"); card.className = "giftbox";
  const icon = document.createElement("span"); icon.className = "gb-icon"; icon.textContent = "🎁";
  const info = document.createElement("div"); info.className = "gb-info";
  const t = document.createElement("div"); t.className = "gb-title";
  t.textContent = (m.who === "me" ? "You" : (m.sender || "Someone")) + " sent a gift box";
  const d = document.createElement("div"); d.className = "gb-desc"; d.textContent = m.text || "Tap claim to open";
  info.appendChild(t); info.appendChild(d);
  const btn = document.createElement("button"); btn.className = "gb-claim"; btn.textContent = "Claim";
  btn.addEventListener("click", () => claimBox(m.box, btn, d));
  card.appendChild(icon); card.appendChild(info); card.appendChild(btn);
  wrap.appendChild(card);
  return wrap;
}
async function claimBox(boxId, btn, descEl) {
  btn.disabled = true; const label = btn.textContent; btn.textContent = "…";
  const r = await api("/api/treasure/open", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ id: boxId, conversationId: chat.id }) }) || {};
  const ok = r.status === "success";
  const value = r.data && (r.data.value || r.data.amount || r.data.point || r.data.coin);
  if (ok) {
    btn.textContent = value != null ? ("+" + value) : "Claimed";
    btn.classList.add("done");
    if (value != null) descEl.textContent = "You got " + value;
  } else {
    btn.textContent = "Empty"; btn.classList.add("gone");
    if (r.message) descEl.textContent = r.message;
    toast(r.message || "could not claim");
  }
}
function midForServerId(sid) { const m = curMsgs.find((x) => String(x.serverId) === String(sid)); return m ? m.mid : -1; }
async function deleteMessage(m) {
  if (!m.serverId || !confirm("Delete this message?")) return;
  const r = await api("/api/message/delete", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ conversationId: chat.id, messageId: m.serverId }) });
  if (r.ok) {
    const c = chats(); if (c[chat.id] && c[chat.id].messages) { c[chat.id].messages = c[chat.id].messages.filter((x) => String(x.serverId) !== String(m.serverId)); saveChats(c); }
    curMsgs = curMsgs.filter((x) => x.mid !== m.mid); renderMessages(curMsgs.map((x, i) => ({ ...x, mid: i }))); toast("deleted");
  } else toast("could not delete" + (r.msg ? ": " + r.msg : ""));
}
function attachSwipe(wrap, m) {
  let sx = 0, sy = 0, drag = false, decided = false, horiz = false, dx = 0;
  const down = (e) => { sx = e.clientX; sy = e.clientY; drag = true; decided = false; horiz = false; dx = 0; wrap.style.transition = "none"; };
  const move = (e) => {
    if (!drag) return; const mx = e.clientX - sx, my = e.clientY - sy;
    if (!decided) { if (Math.abs(mx) < 6 && Math.abs(my) < 6) return; decided = true; horiz = Math.abs(mx) > Math.abs(my); if (horiz) { wrap.classList.add("swiping"); wrap.setPointerCapture && wrap.setPointerCapture(e.pointerId); } }
    if (!horiz) { drag = false; return; }
    e.preventDefault();
    dx = Math.max(0, Math.min(80, mx)); wrap.style.transform = `translateX(${dx}px)`;
  };
  const up = () => { if (!drag) return; drag = false; wrap.classList.remove("swiping"); wrap.style.transition = "transform .15s"; wrap.style.transform = ""; if (dx > 46) setReply(m); dx = 0; };
  wrap.addEventListener("pointerdown", down); wrap.addEventListener("pointermove", move);
  wrap.addEventListener("pointerup", up); wrap.addEventListener("pointercancel", up); wrap.addEventListener("pointerleave", up);
  wrap.addEventListener("dblclick", () => setReply(m));
}
function jumpTo(mid) {
  const el = $(`#chat-messages .msg-wrap[data-mid="${mid}"]`); if (!el) return;
  el.scrollIntoView({ behavior: "smooth", block: "center" });
  el.classList.remove("flash"); void el.offsetWidth; el.classList.add("flash");
}

/* reply */
function setReply(m) {
  replyTo = { mid: m.mid, serverId: m.serverId, sender: m.who === "me" ? "You" : (m.sender || ""), text: m.text || (m.image ? "photo" : m.sticker ? "sticker" : m.audio ? "voice message" : "") };
  $("#reply-bar-text").textContent = (replyTo.sender ? replyTo.sender + ": " : "") + replyTo.text;
  $("#reply-bar").classList.remove("hidden"); $("#chat-input").focus();
}
function cancelReply() { replyTo = null; $("#reply-bar").classList.add("hidden"); }
$("#reply-cancel").addEventListener("click", cancelReply);

$("#chat-form").addEventListener("submit", async (e) => {
  e.preventDefault(); const input = $("#chat-input"); const text = input.value.trim(); if (!text || !chat) return;
  input.value = "";
  const repliedId = replyTo ? replyTo.serverId : null;
  const quote = replyTo ? { mid: replyTo.mid, serverId: replyTo.serverId, sender: replyTo.sender, text: replyTo.text } : null;
  const mid = curMsgs.length;
  const msg = { mid, who: "me", sender: null, text, quote };
  curMsgs.push(msg); $("#chat-messages").appendChild(renderMsg(msg));
  $("#chat-messages").scrollTop = $("#chat-messages").scrollHeight;
  addLocalMessage(chat.id, { text, mine: true, at: Date.now(), quote });
  upsertChat({ id: chat.id, at: Date.now() });
  cancelReply();
  const r = await api("/api/chat/send", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ conversationId: chat.id, text, repliedId, repliedText: quote ? quote.text : null }) });
  if (r.ok) { loadMessages(); }
  else toast("send failed" + (r.msg ? ": " + r.msg : ""));
});

/* per-contact local overrides: nickname and photo, this device only */
function contactOv(id) { try { return JSON.parse(store.get("mobi-contact-" + id, "null")) || {}; } catch { return {}; } }
function setContactOv(id, o) { if (o && (o.nick || o.photo)) store.set("mobi-contact-" + id, JSON.stringify(o)); else store.del("mobi-contact-" + id); }
function applyContactOv() {
  if (!chat) return;
  const ov = contactOv(chat.id);
  const av = $("#chat-avatar");
  const img = ov.photo || chat.image;
  av.style.backgroundImage = img ? `url('${img}')` : ""; av.textContent = img ? "" : initial(ov.nick || chat.name);
  $("#chat-name").textContent = ov.nick || cleanName(chat.name) || chat.id;
}

/* chat options menu */
$("#chat-menu-btn").addEventListener("click", (e) => { e.stopPropagation(); $("#chat-menu").classList.toggle("hidden"); });
document.addEventListener("click", () => $("#chat-menu").classList.add("hidden"));
$$("#chat-menu .pm-item").forEach((b) => b.addEventListener("click", async () => {
  $("#chat-menu").classList.add("hidden");
  const cm = b.dataset.cm;
  if (cm === "nickname") {
    const cur = contactOv(chat.id).nick || "";
    const n = prompt("Nickname for this chat (only you see it)", cur);
    if (n === null) return;
    const o = contactOv(chat.id); o.nick = n.trim() || undefined; setContactOv(chat.id, o); applyContactOv(); toast("nickname saved");
  } else if (cm === "photo") {
    $("#chat-photo-file").click();
  } else if (cm === "mark") {
    const last = curMsgs.filter((m) => m.serverId).slice(-1)[0];
    const r = await api("/api/chat/markRead", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ conversationId: chat.id, messageId: last ? last.serverId : 0 }) });
    toast(r.ok ? "marked as read" : "could not mark read" + (r.msg ? ": " + r.msg : ""));
  } else if (cm === "gift") {
    sendGiftBox();
  } else if (cm === "clear") {
    setContactOv(chat.id, {}); applyContactOv(); toast("reset");
  }
}));
async function sendGiftBox() {
  if (!chat || chat.kind !== "group") return toast("gift boxes go to groups");
  const amount = parseInt(prompt("Points to put in the box", "3") || "", 10);
  if (!amount || amount < 1) return;
  const count = parseInt(prompt("How many people can claim it", "3") || "", 10);
  if (!count || count < 1) return;
  if (!confirm(`Send a gift box of ${amount} point${amount > 1 ? "s" : ""} for ${count} to this group?`)) return;
  toast("sending gift box...");
  const r = await api("/api/treasure/send", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ conversationId: chat.id, type: 1, amount, count, desc: "" }) });
  if (r.ok) { toast("gift box sent"); loadMessages(); }
  else toast("send failed" + (r.msg ? ": " + r.msg : ""));
}
$("#chat-photo-file").addEventListener("change", (e) => {
  const f = e.target.files[0]; if (!f) return; e.target.value = "";
  readFileAsDataURL(f, (d) => { const o = contactOv(chat.id); o.photo = d; setContactOv(chat.id, o); applyContactOv(); toast("photo set for this chat"); });
});

/* send image */
$("#chat-attach").addEventListener("click", () => $("#chat-image-file").click());
$("#chat-image-file").addEventListener("change", (e) => {
  const f = e.target.files[0]; if (!f || !chat) return; e.target.value = "";
  toast("uploading image...");
  readFileAsDataURL(f, async (d) => {
    const up = await api("/api/upload/image", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ dataUrl: d }) });
    if (!up.ok || !up.url) return toast("upload failed" + (up.msg ? ": " + up.msg : ""));
    const r = await api("/api/chat/sendImage", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ conversationId: chat.id, imageUrl: up.url }) });
    if (r.ok) loadMessages(); else toast("send failed" + (r.msg ? ": " + r.msg : ""));
  });
});

/* stickers: emoji presets send as text, custom upload sends as sticker */
const EMOJI = ["😀", "😂", "❤️", "👍", "🔥", "🥰", "😎", "😭", "🎉", "💀", "✨", "🙏", "😅", "😍", "😡", "🤔"];
$("#chat-sticker-btn").addEventListener("click", (e) => {
  e.stopPropagation();
  const s = $("#sticker-sheet"); s.classList.toggle("hidden");
  if (!s.classList.contains("hidden")) renderStickers();
});
function renderStickers() {
  const g = $("#ss-grid"); if (g.childElementCount) return;
  EMOJI.forEach((em) => {
    const btn = document.createElement("button"); btn.type = "button"; btn.className = "ss-emoji"; btn.textContent = em;
    btn.addEventListener("click", () => { $("#sticker-sheet").classList.add("hidden"); $("#chat-input").value = em; $("#chat-form").requestSubmit(); });
    g.appendChild(btn);
  });
}
$("#chat-sticker-file").addEventListener("change", (e) => {
  const f = e.target.files[0]; if (!f || !chat) return; e.target.value = "";
  $("#sticker-sheet").classList.add("hidden"); toast("uploading sticker...");
  readFileAsDataURL(f, async (d) => {
    const up = await api("/api/upload/image", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ dataUrl: d }) });
    if (!up.ok || !up.url) return toast("upload failed" + (up.msg ? ": " + up.msg : ""));
    const r = await api("/api/chat/sendSticker", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ conversationId: chat.id, stickerUrl: up.url }) });
    if (r.ok) loadMessages(); else toast("send failed" + (r.msg ? ": " + r.msg : ""));
  });
});

/* hold to record voice, whatsapp style */
let mediaRec = null, recChunks = [], recStart = 0, recSend = true;
const micBtn = $("#chat-mic");
async function startRec() {
  if (mediaRec || !chat) return;
  if (!navigator.mediaDevices || !window.MediaRecorder) return toast("recording not supported here");
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    recChunks = []; recSend = true; recStart = Date.now();
    mediaRec = new MediaRecorder(stream);
    mediaRec.ondataavailable = (ev) => { if (ev.data.size) recChunks.push(ev.data); };
    mediaRec.onstop = async () => {
      stream.getTracks().forEach((t) => t.stop());
      const rec = mediaRec; mediaRec = null; micBtn.classList.remove("recording");
      const dur = Date.now() - recStart;
      if (!recSend || dur < 500) return;
      const blob = new Blob(recChunks, { type: "audio/webm" });
      const d = await new Promise((res) => { const fr = new FileReader(); fr.onload = () => res(fr.result); fr.readAsDataURL(blob); });
      toast("sending voice...");
      const up = await api("/api/upload/image", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ dataUrl: d }) });
      if (!up.ok || !up.url) return toast("voice upload failed" + (up.msg ? ": " + up.msg : ""));
      const r = await api("/api/chat/sendVoice", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ conversationId: chat.id, audioUrl: up.url, duration: dur }) });
      if (r.ok) loadMessages(); else toast("voice send failed" + (r.msg ? ": " + r.msg : ""));
    };
    mediaRec.start(); micBtn.classList.add("recording"); toast("recording, release to send");
  } catch { toast("mic blocked"); }
}
function stopRec(send) { recSend = send; if (mediaRec && mediaRec.state !== "inactive") mediaRec.stop(); }
micBtn.addEventListener("pointerdown", (e) => { e.preventDefault(); startRec(); });
micBtn.addEventListener("pointerup", () => stopRec(true));
micBtn.addEventListener("pointerleave", () => stopRec(false));
micBtn.addEventListener("pointercancel", () => stopRec(false));

/* in-chat search (telegram style) */
$("#chat-search-btn").addEventListener("click", () => {
  const bar = $("#chat-search");
  if (bar.classList.contains("hidden")) { bar.classList.remove("hidden"); $("#chat-search-input").focus(); }
  else closeChatSearch();
});
function closeChatSearch() {
  $("#chat-search").classList.add("hidden"); $("#chat-search-input").value = ""; $("#chat-search-count").textContent = "";
  searchHits = []; searchIdx = -1; $$("#chat-messages .bubble.hit").forEach((b) => b.classList.remove("hit"));
  closeSearchResults();
}
function closeSearchResults() { $("#chat-search-results").classList.add("hidden"); $("#chat-messages").classList.remove("hidden"); }
$("#chat-search-input").addEventListener("input", (e) => {
  const q = e.target.value.trim().toLowerCase();
  searchHits = []; searchIdx = -1; $$("#chat-messages .bubble.hit").forEach((b) => b.classList.remove("hit"));
  if (!q) { $("#chat-search-count").textContent = ""; if (!$("#chat-search-results").classList.contains("hidden")) renderSearchResults(""); return; }
  curMsgs.forEach((m) => { if ((m.text || "").toLowerCase().includes(q) || (m.sender || "").toLowerCase().includes(q)) searchHits.push(m.mid); });
  if (searchHits.length) { searchIdx = 0; focusHit(); } else $("#chat-search-count").textContent = "0";
  if (!$("#chat-search-results").classList.contains("hidden")) renderSearchResults(q);
});
$("#chat-search-list").addEventListener("click", () => {
  const panel = $("#chat-search-results");
  if (panel.classList.contains("hidden")) { renderSearchResults($("#chat-search-input").value.trim().toLowerCase()); panel.classList.remove("hidden"); $("#chat-messages").classList.add("hidden"); }
  else closeSearchResults();
});
function renderSearchResults(q) {
  const panel = $("#chat-search-results");
  if (!q) { panel.innerHTML = '<p class="muted">Type to list every matching message.</p>'; return; }
  const hits = curMsgs.filter((m) => (m.text || "").toLowerCase().includes(q) || (m.sender || "").toLowerCase().includes(q));
  if (!hits.length) { panel.innerHTML = '<p class="muted">no matches.</p>'; return; }
  panel.innerHTML = `<div class="sr-head">${hits.length} message${hits.length === 1 ? "" : "s"}</div>`;
  hits.forEach((m) => {
    const who = m.who === "me" ? "You" : (m.sender || (m.who === "sys" ? "" : "Member"));
    const row = document.createElement("div"); row.className = "sr-row";
    row.innerHTML = `${who ? `<div class="sr-who">${esc(who)}</div>` : ""}<div class="sr-text">${hl(m.text || "", q)}</div>`;
    row.addEventListener("click", () => { closeSearchResults(); jumpTo(m.mid); const el = $(`#chat-messages .msg-wrap[data-mid="${m.mid}"]`); if (el) el.querySelector(".bubble") && el.querySelector(".bubble").classList.add("hit"); });
    panel.appendChild(row);
  });
}
function hl(text, q) {
  const s = String(text); const i = s.toLowerCase().indexOf(q);
  if (i < 0) return esc(s);
  return esc(s.slice(0, i)) + "<mark>" + esc(s.slice(i, i + q.length)) + "</mark>" + esc(s.slice(i + q.length));
}
function focusHit() {
  $$("#chat-messages .bubble.hit").forEach((b) => b.classList.remove("hit"));
  const mid = searchHits[searchIdx]; const el = $(`#chat-messages .msg-wrap[data-mid="${mid}"]`);
  if (el) { el.querySelector(".bubble").classList.add("hit"); el.scrollIntoView({ behavior: "smooth", block: "center" }); }
  $("#chat-search-count").textContent = `${searchIdx + 1}/${searchHits.length}`;
}
$("#chat-search-next").addEventListener("click", () => { if (searchHits.length) { searchIdx = (searchIdx + 1) % searchHits.length; focusHit(); } });
$("#chat-search-prev").addEventListener("click", () => { if (searchHits.length) { searchIdx = (searchIdx - 1 + searchHits.length) % searchHits.length; focusHit(); } });

/* discovery (+) */
$("#chats-add").addEventListener("click", () => openDiscovery("users"));
$("#groups-add").addEventListener("click", () => openDiscovery("groups"));
function openDiscovery(tab) {
  setView("discovery", tab === "groups" ? "groups" : "chats");
  $("#disc-q").value = "";
  switchDisc(tab);
}
function switchDisc(tab) {
  $$(".dtab").forEach((b) => b.classList.toggle("active", b.dataset.disc === tab));
  $("#disc-users").classList.toggle("hidden", tab !== "users");
  $("#disc-groups").classList.toggle("hidden", tab !== "groups");
  $("#disc-q").placeholder = tab === "users" ? "Search a user..." : "Search a group...";
  if (tab === "users") loadDiscUsers("follows"); else loadDiscGroups();
}
$$(".dtab").forEach((b) => b.addEventListener("click", () => switchDisc(b.dataset.disc)));
let discUsers = [], discGroups = [], discRel = "follows", discT;
$$(".sst").forEach((b) => b.addEventListener("click", () => { $$(".sst").forEach((x) => x.classList.toggle("active", x === b)); discRel = b.dataset.rel; loadDiscUsers(discRel); }));
$("#disc-q").addEventListener("input", () => {
  if (!$("#disc-groups").classList.contains("hidden")) return renderDiscGroups();
  if (discRel === "global") { clearTimeout(discT); discT = setTimeout(globalUserSearch, 400); }
  else renderDiscUsers();
});
async function loadDiscUsers(rel) {
  const box = $("#disc-users-list");
  if (rel === "global") { if ($("#disc-q").value.trim()) return globalUserSearch(); box.innerHTML = '<p class="muted">Type a name to search all users.</p>'; discUsers = []; return; }
  box.innerHTML = '<p class="muted">loading...</p>';
  const r = await api("/api/" + rel);
  discUsers = (r.users || []).map((u) => ({ ...u, rel }));
  renderDiscUsers();
}
async function globalUserSearch() {
  const q = $("#disc-q").value.trim(); const box = $("#disc-users-list");
  if (!q) { box.innerHTML = '<p class="muted">Type a name to search all users.</p>'; discUsers = []; return; }
  box.innerHTML = '<p class="muted">searching...</p>';
  const r = await api("/api/users/search?q=" + encodeURIComponent(q));
  discUsers = (r.users || []).map((u) => ({ ...u, rel: "global" }));
  renderDiscUsers();
}
function renderDiscUsers() {
  const box = $("#disc-users-list"); const q = $("#disc-q").value.trim().toLowerCase();
  const list = discRel === "global" ? discUsers : discUsers.filter((u) => !q || (u.name || "").toLowerCase().includes(q));
  if (!list.length) { box.innerHTML = '<p class="muted">nobody here.</p>'; return; }
  box.innerHTML = "";
  list.forEach((u) => {
    const el = document.createElement("div"); el.className = "user-row";
    el.innerHTML = `${avatar(u.name, u.image)}<div class="ri-main"><div class="ri-title">${esc(cleanName(u.name))}</div><div class="ri-sub">${esc(u.description || (u.following ? "following" : "tap to view"))}</div></div>
      <div class="u-actions">
        <button class="btn small" data-act="follow">${u.following ? "Unfollow" : "Follow"}</button>
        <button class="btn small primary" data-act="chat">Chat</button>
      </div>`;
    el.querySelector(".ri-main").addEventListener("click", () => openUser(u));
    el.querySelector(".avatar").addEventListener("click", () => openUser(u));
    el.querySelector('[data-act="follow"]').addEventListener("click", async (e) => {
      e.stopPropagation();
      const r = await api("/api/follow", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ userId: u.id, unfollow: u.following }) });
      if (r.ok) { u.following = !u.following; toast(u.following ? "following" : "unfollowed"); renderDiscUsers(); } else toast("failed");
    });
    el.querySelector('[data-act="chat"]').addEventListener("click", (e) => {
      e.stopPropagation();
      const conv = upsertChat({ id: "u_" + u.id, name: u.name, image: u.image, kind: "user", userId: u.id, at: Date.now() });
      openChat(conv, "chats");
    });
    box.appendChild(el);
  });
}

/* user / author profile */
let curUser = null, upRel = "follows";
async function openUser(u) {
  if (!u || !u.id) { toast("no profile for this user"); return; }
  curUser = { id: u.id, name: cleanName(u.name), image: u.image, following: !!u.following, lists: {} };
  const av = $("#up-avatar"); av.style.backgroundImage = u.image ? `url('${u.image}')` : ""; av.textContent = u.image ? "" : initial(u.name);
  $("#up-name").textContent = curUser.name;
  $("#up-bio").textContent = u.description || "";
  $("#up-stats").innerHTML = "";
  $("#up-follow").textContent = curUser.following ? "Unsubscribe" : "Subscribe";
  $$(".ust").forEach((x, i) => x.classList.toggle("active", i === 0)); upRel = "follows";
  $("#up-list").innerHTML = '<p class="muted">loading...</p>';
  setView("user", history[history.length - 1] || "discovery");
  const r = await api("/api/user?userId=" + encodeURIComponent(u.id));
  if (r.profile) {
    if (r.profile.image) { av.style.backgroundImage = `url('${r.profile.image}')`; av.textContent = ""; }
    if (r.profile.bio) $("#up-bio").textContent = r.profile.bio;
    curUser.following = r.profile.following; $("#up-follow").textContent = curUser.following ? "Unsubscribe" : "Subscribe";
  }
  curUser.lists = { follows: r.follows || [], followers: r.followers || [], topics: r.topics || [] };
  $("#up-stats").innerHTML = `<span><b>${curUser.lists.follows.length}</b> following</span><span><b>${curUser.lists.followers.length}</b> followers</span><span><b>${curUser.lists.topics.length}</b> topics</span>`;
  renderUpList();
}
function renderUpList() {
  const box = $("#up-list"); const list = (curUser.lists || {})[upRel] || [];
  box.className = "rowlist";
  if (!list.length) { box.innerHTML = '<p class="muted">nothing here.</p>'; return; }
  box.innerHTML = "";
  list.forEach((u) => {
    const el = document.createElement("div"); el.className = "rowitem";
    el.innerHTML = `${avatar(u.name, u.image)}<div class="ri-main"><div class="ri-title">${esc(cleanName(u.name || u.id))}</div></div>`;
    if (u.id) el.addEventListener("click", () => openUser(u));
    box.appendChild(el);
  });
}
$$(".ust").forEach((b) => b.addEventListener("click", () => { $$(".ust").forEach((x) => x.classList.toggle("active", x === b)); upRel = b.dataset.up; renderUpList(); }));
$("#up-follow").addEventListener("click", async () => {
  const r = await api("/api/follow", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ userId: curUser.id, unfollow: curUser.following }) });
  if (r.ok) { curUser.following = !curUser.following; $("#up-follow").textContent = curUser.following ? "Unsubscribe" : "Subscribe"; toast(curUser.following ? "subscribed" : "unsubscribed"); } else toast("failed");
});
$("#up-chat").addEventListener("click", () => { const c = upsertChat({ id: "u_" + curUser.id, name: curUser.name, image: curUser.image, kind: "user", userId: curUser.id, at: Date.now() }); openChat(c, "chats"); });
$("#up-block").addEventListener("click", async () => {
  const r = await api("/api/block", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ userId: curUser.id }) });
  toast(r.ok ? "blocked" : "could not block" + (r.msg ? ": " + r.msg : ""));
});
/* group members (all members, with search, like the app) */
let memConv = null, memT;
function openMembers(conv) {
  memConv = conv;
  $("#mem-title").textContent = cleanName(conv.name) || "Members";
  $("#mem-count").textContent = ""; $("#mem-q").value = "";
  setView("members", "chat");
  loadMembers("");
}
async function loadMembers(word) {
  const box = $("#mem-list"); box.innerHTML = '<p class="muted">loading members...</p>';
  const r = await api(`/api/group/members?conversationId=${encodeURIComponent(memConv.id)}${word ? `&word=${encodeURIComponent(word)}` : ""}`);
  const list = r.users || [];
  $("#mem-count").textContent = word ? `${list.length} match${list.length === 1 ? "" : "es"}` : (list.length ? `${list.length} members` : "");
  if (!list.length) { box.innerHTML = `<p class="muted">${word ? "no members match that." : "no members to show."}</p>`; return; }
  box.innerHTML = "";
  list.forEach((u) => {
    const el = document.createElement("div"); el.className = "rowitem";
    const role = u.role >= 2 ? '<span class="badge joined">owner</span>' : u.role === 1 ? '<span class="badge">admin</span>' : "";
    el.innerHTML = `${avatar(u.name, u.image)}<div class="ri-main"><div class="ri-title">${esc(cleanName(u.name))}</div><div class="ri-sub">tap to view profile</div></div>${role}`;
    el.addEventListener("click", () => openUser(u));
    box.appendChild(el);
  });
}
$("#mem-q").addEventListener("input", (e) => { clearTimeout(memT); memT = setTimeout(() => loadMembers(e.target.value.trim()), 350); });

async function loadDiscGroups() {
  const box = $("#disc-groups"); box.innerHTML = '<p class="muted">loading ranking...</p>';
  const r = await api("/api/groups");
  discGroups = r.groups || [];
  renderDiscGroups();
}
function renderDiscGroups() {
  const box = $("#disc-groups"); const q = $("#disc-q").value.trim().toLowerCase();
  const reqs = reqSet();
  const list = discGroups.filter((g) => !q || (g.name || "").toLowerCase().includes(q));
  if (!list.length) { box.innerHTML = '<p class="muted">no groups.</p>'; return; }
  box.className = "rowlist"; box.innerHTML = "";
  list.forEach((g) => {
    const requested = !g.joined && reqs.has(g.id);
    const el = document.createElement("div"); el.className = "rowitem";
    let right;
    if (g.joined) right = '<span class="badge member">joined</span>';
    else if (requested) right = '<span class="badge member">requested</span>';
    else if (g.full) right = '<span class="badge">full</span>';
    else right = '<button class="btn small primary" data-join>Join</button>';
    el.innerHTML = `${avatar(g.name, g.image)}<div class="ri-main"><div class="ri-title">${esc(cleanName(g.name) || g.id)}</div><div class="ri-sub">#${g.rank} · ${g.members} members</div></div>${right}`;
    const jb = el.querySelector("[data-join]");
    if (jb) jb.addEventListener("click", async () => {
      jb.disabled = true; jb.textContent = "...";
      const r = await api("/api/groups/join", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ id: g.id }) });
      if (!r.ok) { jb.disabled = false; jb.textContent = "Join"; toast("could not join" + (r.msg ? ": " + r.msg : "")); return; }
      const chk = await api("/api/groups");
      const fresh = (chk.groups || []).find((x) => x.id === g.id);
      if (fresh && fresh.joined) { g.joined = true; reqDel(g.id); toast("joined"); }
      else { reqAdd(g.id); toast("request sent, waiting for approval"); }
      renderDiscGroups();
    });
    box.appendChild(el);
  });
}
function filterDisc() { $("#disc-users").classList.contains("hidden") ? renderDiscGroups() : renderDiscUsers(); }

/* settings */
function setSeg(seg, val, attr) { $$("#" + seg + " .seg-b").forEach((b) => b.classList.toggle("active", b.dataset[attr] === val)); }
function loadSettings() {
  setSeg("set-mode", mode(), "mode");
  api("/api/session").then((s) => {
    $("#tok").textContent = s.token || "(none)";
    $("#set-signedin").textContent = s.savedAt ? ("since " + new Date(s.savedAt).toLocaleString()) : "(not signed in)";
  });
  loadAutograb();
  api("/api/me").then((m) => {
    ME = m.user || ME;
    renderMeAvatar();
    const nm = ME && ME.name ? cleanName(ME.name) : "Your account";
    $("#set-pf-name").textContent = nm;
    const a = $("#set-avatar");
    if (ME && ME.image) { a.style.backgroundImage = `url('${ME.image}')`; a.textContent = ""; }
    else a.textContent = ME ? initial(ME.name) : "?";
  });
  loadReward();
  refreshInstallUI();
}
function renderMeAvatar() {
  const a = $("#me-avatar"); if (!a) return;
  if (ME && ME.image) { a.style.backgroundImage = `url('${ME.image}')`; a.textContent = ""; }
  else a.textContent = ME ? initial(ME.name) : "?";
}
function loadEditProfile() {
  $("#set-title").value = store.get("mobi-title", "mobi");
  api("/api/me").then((m) => {
    ME = m.user || ME;
    if (!ME) return;
    $("#pf-name").value = ME.name || "";
    $("#pf-bio").value = ME.bio || "";
    if (ME.gender != null) $("#pf-gender").value = String(ME.gender);
    const a = $("#pf-avatar"); if (ME.image) { a.style.backgroundImage = `url('${ME.image}')`; a.textContent = ""; } else a.textContent = initial(ME.name);
  });
  applyBranding();
}
let meTab = "saved";
function loadProfile() {
  api("/api/me").then((m) => {
    ME = m.user || ME;
    renderMeAvatar();
    const a = $("#me-pf-avatar");
    if (ME && ME.image) { a.style.backgroundImage = `url('${ME.image}')`; a.textContent = ""; }
    else a.textContent = ME ? initial(ME.name) : "?";
    $("#me-pf-name").textContent = ME && ME.name ? cleanName(ME.name) : "Your account";
    $("#me-pf-bio").textContent = (ME && ME.bio) || "";
    const coins = ME && ME.coins != null ? ME.coins : null;
    const points = ME && ME.points != null ? ME.points : null;
    $("#me-pf-stats").innerHTML =
      `<span class="stat"><b>${coins == null ? "--" : coins.toLocaleString()}</b>coins</span>` +
      `<span class="stat"><b>${points == null ? "--" : points.toLocaleString()}</b>points</span>`;
  });
  renderMeBooks();
}
function renderMeBooks() {
  $$(".mst").forEach((b) => b.classList.toggle("active", b.dataset.mst === meTab));
  const box = $("#me-books"); const l = libStore();
  const list = meTab === "saved" ? Object.values(l.saved) : (l.recent || []);
  box.className = "grid"; box.innerHTML = "";
  if (!list.length) { box.innerHTML = `<p class="muted empty">${meTab === "saved" ? "Nothing saved yet." : "Nothing read yet."}</p>`; return; }
  list.forEach((n) => box.appendChild(novelTile(n)));
  injectIcons();
}
$$(".mst").forEach((b) => b.addEventListener("click", () => { meTab = b.dataset.mst; renderMeBooks(); }));
$("#me-edit").addEventListener("click", () => setView("editprofile", "profile"));
function loadReward() {
  const st = $("#reward-state"); const btn = $("#reward-take");
  st.textContent = "checking...";
  api("/api/coupon").then((r) => {
    if (!r.ok) { st.textContent = r.msg || "sign in to collect your daily reward"; btn.disabled = true; return; }
    if (r.taken) { st.textContent = "Collected today. Come back tomorrow."; btn.disabled = true; }
    else { st.textContent = r.reward ? `Available: ${r.reward}` : "A reading coupon is waiting."; btn.disabled = false; }
  });
}
$("#reward-take").addEventListener("click", async () => {
  const btn = $("#reward-take"); btn.disabled = true;
  const r = await api("/api/coupon/take", { method: "POST" });
  if (r.ok) { toast(r.got ? `received ${r.got}` : "coupon received"); loadReward(); }
  else { toast(r.msg || "could not collect"); btn.disabled = false; }
});
$$("#set-mode .seg-b").forEach((m) => m.addEventListener("click", () => { store.set("mobi-mode", m.dataset.mode); setSeg("set-mode", m.dataset.mode, "mode"); toast(m.dataset.mode + " mode on"); }));
$("#set-title").addEventListener("input", (e) => { store.set("mobi-title", e.target.value || "mobi"); applyBranding(); });
$("#copy-tok").addEventListener("click", () => { navigator.clipboard?.writeText($("#tok").textContent); toast("copied"); });
$("#logout").addEventListener("click", async () => { await api("/api/logout", { method: "POST" }); boot(); });
$("#export-chats").addEventListener("click", () => {
  const data = JSON.stringify(chats(), null, 2);
  const url = URL.createObjectURL(new Blob([data], { type: "application/json" }));
  const a = document.createElement("a"); a.href = url; a.download = "mobi-chats.json"; a.click();
  URL.revokeObjectURL(url); toast("chats exported");
});

$("#pf-save").addEventListener("click", async () => {
  const msg = $("#pf-msg"); msg.textContent = "saving...";
  const body = { name: $("#pf-name").value.trim(), bio: $("#pf-bio").value.trim(), gender: $("#pf-gender").value };
  const r = await api("/api/me", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body) });
  msg.textContent = r.ok ? "saved" : (r.msg || "failed"); if (r.ok) toast("profile saved");
});

/* local app logo */
function readFileAsDataURL(file, cb) { const fr = new FileReader(); fr.onload = () => cb(fr.result); fr.readAsDataURL(file); }
$("#logo-file").addEventListener("change", (e) => {
  const f = e.target.files[0]; if (!f) return;
  readFileAsDataURL(f, (d) => { store.set("mobi-logo", d); applyBranding(); toast("logo set on this device"); });
});
$("#logo-clear").addEventListener("click", () => { store.del("mobi-logo"); applyBranding(); toast("logo removed"); });
$("#pf-avatar-file").addEventListener("change", (e) => {
  const f = e.target.files[0]; if (!f) return;
  const a = $("#pf-avatar");
  readFileAsDataURL(f, async (d) => {
    a.style.backgroundImage = `url('${d}')`; a.textContent = ""; toast("uploading...");
    const r = await api("/api/me/avatar", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ dataUrl: d }) });
    if (r.ok) { toast("profile photo updated"); api("/api/me").then((m) => { ME = m.user || ME; renderMeAvatar(); }); }
    else toast("upload failed" + (r.msg ? ": " + r.msg : ""));
  });
});

/* pwa install */
let deferredPrompt = null;
if ("serviceWorker" in navigator) {
  window.addEventListener("load", () => navigator.serviceWorker.register("/sw.js").catch(() => {}));
}
function isStandalone() { return window.matchMedia("(display-mode: standalone)").matches || navigator.standalone === true; }
function isIOS() { return /iphone|ipad|ipod/i.test(navigator.userAgent); }
function refreshInstallUI() {
  const btn = $("#install-app"), hint = $("#install-hint");
  if (!btn) return;
  if (isStandalone()) { btn.classList.add("hidden"); hint.textContent = "Installed on this device."; return; }
  if (deferredPrompt) { btn.classList.remove("hidden"); btn.disabled = false; hint.textContent = ""; return; }
  if (isIOS()) { btn.classList.add("hidden"); hint.textContent = "On iPhone or iPad: tap Share, then Add to Home Screen."; return; }
  btn.classList.add("hidden"); hint.textContent = "Open this page in Chrome to install, or use your browser's Add to Home screen.";
}
window.addEventListener("beforeinstallprompt", (e) => { e.preventDefault(); deferredPrompt = e; refreshInstallUI(); });
window.addEventListener("appinstalled", () => { deferredPrompt = null; refreshInstallUI(); toast("app installed"); });
$("#install-app").addEventListener("click", async () => {
  if (!deferredPrompt) return;
  deferredPrompt.prompt();
  await deferredPrompt.userChoice;
  deferredPrompt = null; refreshInstallUI();
});

/* auto grab gift boxes */
function fmtTime(iso) { try { return new Date(iso).toLocaleTimeString(); } catch { return ""; } }
function renderAutograbStatus(s) {
  const el = $("#autograb-status"); if (!el) return;
  if (!s.enabled) { el.textContent = "off"; return; }
  if (s.authError) { el.textContent = "on · signed out, re-login needed"; return; }
  let t = `on · ${s.strategy === "instant" ? "instant" : "last slot"}`;
  if (s.groups) t += ` · ${s.groups} groups`;
  if (s.watching) t += ` · watching ${s.watching}`;
  if (s.grabbedTotal) t += ` · ${s.grabbedTotal} grabbed`;
  if (s.lastGrab) t += ` · last ${s.lastGrab.ok ? "grabbed" : "failed"} ${fmtTime(s.lastGrab.at)}`;
  el.textContent = t;
}
let autograbPoll = null;
function loadAutograb() {
  const apply = (s) => {
    $("#autograb-toggle").checked = !!s.enabled;
    setSeg("autograb-strategy", s.strategy || "instant", "strat");
    renderAutograbStatus(s);
    if (autograbPoll) { clearInterval(autograbPoll); autograbPoll = null; }
    if (s.enabled) autograbPoll = setInterval(() => api("/api/autograb").then(renderAutograbStatus), 4000);
  };
  api("/api/autograb").then(apply);
}
$("#autograb-toggle").addEventListener("change", async (e) => {
  await api("/api/autograb", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ enabled: e.target.checked }) });
  loadAutograb();
  toast(e.target.checked ? "auto grab on" : "auto grab off");
});
$$("#autograb-strategy .seg-b").forEach((b) => b.addEventListener("click", async () => {
  const s = await api("/api/autograb", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ strategy: b.dataset.strat }) });
  setSeg("autograb-strategy", s.strategy, "strat");
  renderAutograbStatus(s);
}));

/* themes */
const THEMES = [
  { id: "light", name: "Mono", sw: "#ffffff" },
  { id: "dark", name: "Dark", sw: "#15171b" },
  { id: "ocean", name: "Ocean", sw: "#0f2d4a" },
  { id: "night", name: "Night", sw: "#0b0b14" },
  { id: "rose", name: "Rose", sw: "#5b1133" },
];
function applyTheme() {
  const t = store.get("mobi-theme", "light");
  if (t === "light") document.body.removeAttribute("data-theme");
  else document.body.setAttribute("data-theme", t);
}
function loadTheme() {
  const grid = $("#theme-grid"); grid.innerHTML = "";
  const cur = store.get("mobi-theme", "light");
  THEMES.forEach((th) => {
    const b = document.createElement("button");
    b.className = "theme-sw" + (th.id === cur ? " active" : "");
    b.innerHTML = `<span class="dots"><span class="dot" style="background:${th.sw}"></span></span><span class="tname">${th.name}</span>`;
    b.addEventListener("click", () => { store.set("mobi-theme", th.id); applyTheme(); loadTheme(); });
    grid.appendChild(b);
  });
  bgScope = "app";
  setSeg("bg-scope", bgScope, "scope");
  loadBgControls();
  renderBgPresets();
}

/* backgrounds */
let bgScope = "app";
function bgKey(scope) { return "mobi-bg-" + scope; }
function getBg(scope) { return store.get(bgKey(scope), null); }
function setBg(scope, val) { if (val) store.set(bgKey(scope), val); else store.del(bgKey(scope)); }
function applyBg(scope) {
  const cfg = getBg(scope);
  if (scope === "app") {
    const layer = $("#bg-layer");
    if (cfg && cfg.img) {
      layer.classList.add("on");
      layer.style.setProperty("--bg-img", `url('${cfg.img}')`);
      layer.style.setProperty("--bg-blur", (cfg.blur || 0) + "px");
      layer.style.setProperty("--bg-dim", ((cfg.dim || 0) / 100).toFixed(2));
      document.body.classList.add("has-bg");
    } else {
      layer.classList.remove("on"); document.body.classList.remove("has-bg");
    }
  } else {
    const m = $("#messages") || document.querySelector(".messages");
    if (!m) return;
    if (cfg && cfg.img) {
      m.classList.add("has-bg");
      m.style.setProperty("--bg-img", `url('${cfg.img}')`);
      m.style.setProperty("--bg-blur", (cfg.blur || 0) + "px");
      m.style.setProperty("--bg-dim", ((cfg.dim || 0) / 100).toFixed(2));
    } else { m.classList.remove("has-bg"); }
  }
}
function loadBgControls() {
  const cfg = getBg(bgScope) || {};
  $("#bg-blur").value = cfg.blur != null ? cfg.blur : 8;
  $("#bg-dim").value = cfg.dim != null ? cfg.dim : 30;
}
function currentBgDraft(img) {
  const prev = getBg(bgScope) || {};
  return { img: img != null ? img : prev.img, blur: Number($("#bg-blur").value), dim: Number($("#bg-dim").value) };
}
function renderBgPresets() {
  const box = $("#bg-presets"); box.innerHTML = "";
  const presets = store.get("mobi-bg-presets", []);
  presets.forEach((p, i) => {
    const el = document.createElement("button");
    el.className = "bg-preset"; el.style.backgroundImage = `url('${p.img}')`;
    el.title = "Apply preset";
    el.addEventListener("click", () => {
      setBg(bgScope, { img: p.img, blur: p.blur, dim: p.dim });
      loadBgControls(); applyBg(bgScope); toast("background applied");
    });
    const del = document.createElement("span"); del.className = "x"; del.textContent = "×";
    del.addEventListener("click", (ev) => { ev.stopPropagation(); const a = store.get("mobi-bg-presets", []); a.splice(i, 1); store.set("mobi-bg-presets", a); renderBgPresets(); });
    el.appendChild(del);
    box.appendChild(el);
  });
  const add = document.createElement("label");
  add.className = "bg-preset add"; add.innerHTML = `<span>+</span><input type="file" id="bg-file" accept="image/*" hidden />`;
  box.appendChild(add);
  add.querySelector("#bg-file").addEventListener("change", (e) => {
    const f = e.target.files[0]; if (!f) return;
    readFileAsDataURL(f, (d) => { setBg(bgScope, currentBgDraft(d)); applyBg(bgScope); toast("background set"); });
  });
}
$$("#bg-scope .seg-b").forEach((b) => b.addEventListener("click", () => { bgScope = b.dataset.scope; setSeg("bg-scope", bgScope, "scope"); loadBgControls(); }));
["bg-blur", "bg-dim"].forEach((id) => $("#" + id).addEventListener("input", () => {
  const cur = getBg(bgScope); if (cur && cur.img) { setBg(bgScope, currentBgDraft()); applyBg(bgScope); }
}));
$("#bg-save").addEventListener("click", () => {
  const cur = getBg(bgScope);
  if (!cur || !cur.img) return toast("add a background first");
  const a = store.get("mobi-bg-presets", []);
  a.unshift({ img: cur.img, blur: cur.blur || 0, dim: cur.dim || 0 });
  store.set("mobi-bg-presets", a.slice(0, 5));
  renderBgPresets(); toast("saved as preset");
});
$("#bg-clear").addEventListener("click", () => { setBg(bgScope, null); applyBg(bgScope); loadBgControls(); toast("background removed"); });

injectIcons();
boot();
