const $ = (s) => document.querySelector(s);
const $$ = (s) => document.querySelectorAll(s);
const api = (u, o) => fetch(u, o).then((r) => r.json());
const store = { get: (k, d) => localStorage.getItem(k) || d, set: (k, v) => localStorage.setItem(k, v), del: (k) => localStorage.removeItem(k) };
let novel = null, es = null, history = [], ME = null, chat = null;

function toast(m) { const t = $("#toast"); t.textContent = m; t.classList.remove("hidden"); clearTimeout(t._t); t._t = setTimeout(() => t.classList.add("hidden"), 2000); }
function esc(s) { return String(s == null ? "" : s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c])); }
function mode() { return store.get("mobi-mode", "turbo"); }
function initial(n) { return (String(n || "?").trim()[0] || "?").toUpperCase(); }
function avatar(name, image, cls = "") {
  const bg = image ? `style="background-image:url('${esc(image)}')"` : "";
  return `<span class="avatar ${cls}" ${bg}>${image ? "" : esc(initial(name))}</span>`;
}

/* local chat store: user DMs live here, cloud sync comes later */
function chats() { try { return JSON.parse(store.get("mobi-chats", "{}")); } catch { return {}; } }
function saveChats(c) { store.set("mobi-chats", JSON.stringify(c)); }
function upsertChat(conv) { const c = chats(); c[conv.id] = { ...(c[conv.id] || {}), ...conv }; saveChats(c); return c[conv.id]; }
function addLocalMessage(convId, msg) { const c = chats(); if (!c[convId]) return; c[convId].messages = c[convId].messages || []; c[convId].messages.push(msg); c[convId].lastText = msg.text; saveChats(c); }

async function injectIcons() {
  const names = [...new Set([...$$("[data-icon]")].map((e) => e.dataset.icon))];
  const svgs = {};
  await Promise.all(names.map(async (n) => { try { svgs[n] = await fetch(`/icons/${n}.svg`).then((r) => r.text()); } catch {} }));
  $$("[data-icon]").forEach((e) => { if (svgs[e.dataset.icon]) e.innerHTML = svgs[e.dataset.icon]; });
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
  const s = await api("/api/session");
  if (s.signedIn) {
    $("#auth").classList.add("hidden"); $("#app").classList.remove("hidden");
    api("/api/me").then((m) => { ME = m.user; }).catch(() => {});
    setView("library");
  } else { $("#auth").classList.remove("hidden"); $("#app").classList.add("hidden"); }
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
function setView(v, push) {
  if (push && history[history.length - 1] !== push) history.push(push);
  $$(".view").forEach((s) => s.classList.add("hidden"));
  $("#view-" + v).classList.remove("hidden");
  $$(".navbtn").forEach((b) => b.classList.toggle("active", b.dataset.view === v));
  const topLevel = ["library", "chats", "groups", "settings"].includes(v);
  $("#back-btn").classList.toggle("hidden", topLevel);
  if (topLevel) history = [];
  if (v === "chats") loadChats();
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
  novel = n;
  $("#n-title").textContent = n.title;
  $("#n-author").textContent = n.author || "";
  $("#n-cover").style.backgroundImage = n.cover ? `url('${n.cover}')` : "";
  $("#n-meta").innerHTML = `<span class="chip">${n.episodes} pages</span><span class="chip">${(n.watch || 0).toLocaleString()} reads</span>${n.isEnd ? '<span class="chip ok">completed</span>' : ""}`;
  $("#n-desc").textContent = n.description || "";
  $("#n-follow").classList.toggle("hidden", !n.authorId);
  setView("novel", "library");
  loadComments();
}
$("#n-read").addEventListener("click", () => { if (mode() === "turbo") openSpeed(); else openReader(novel.firstEpisodeId); });
$("#n-speed").addEventListener("click", openSpeed);
$("#n-like").addEventListener("click", async () => {
  const r = await api("/api/like", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ contentId: novel.id, episodeId: novel.firstEpisodeId }) });
  toast(r.ok ? "liked" : "could not like" + (r.msg ? ": " + r.msg : ""));
});
$("#n-follow").addEventListener("click", async () => {
  const r = await api("/api/follow", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ userId: novel.authorId }) });
  toast(r.ok ? "following" : "could not follow");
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

/* reader (normal mode: page navigation, no licensed content is rendered) */
async function openReader(epId) {
  setView("reader", "novel");
  $("#r-mode").textContent = "Normal";
  $("#r-stage").innerHTML = '<p class="muted">loading...</p>';
  const r = await api("/api/episode?id=" + epId);
  renderEpisode(r);
}
function renderEpisode(r) {
  $("#r-ep").textContent = `Episode ${r.episode}`;
  $("#r-stage").innerHTML = r.ok
    ? `<div><h2>${esc(r.title || novel.title)}</h2><p class="muted">Page ${r.episode} loaded and counted as read. Content stays on MangaToon; mobi only makes the read request.</p></div>`
    : '<p class="muted">could not load this page.</p>';
  $("#r-next").disabled = !r.next;
  $("#r-next").onclick = () => r.next && openReader(r.next);
}

/* speed (turbo): progress, not logs */
function openSpeed() {
  setView("speed", "novel");
  $("#sp-title").textContent = novel.title;
  $("#sp-pages").value = Math.min(novel.episodes || 100, 100) || 100;
  $("#sp-progwrap").classList.add("hidden"); $("#sp-nums").classList.add("hidden"); $("#sp-result").textContent = "";
}
$("#sp-go").addEventListener("click", () => {
  const total = Math.max(1, Number($("#sp-pages").value) || 1);
  const count = $("#sp-count").checked ? 1 : 0;
  const same = $("#sp-same").checked || novel.episodes <= 1 ? 1 : 0;
  $("#sp-go").classList.add("hidden"); $("#sp-stop").classList.remove("hidden");
  $("#sp-progwrap").classList.remove("hidden"); $("#sp-nums").classList.remove("hidden"); $("#sp-result").textContent = "";
  const t0 = Date.now();
  const url = `/api/read-stream?episode=${novel.firstEpisodeId}&pages=${total}&delay=0&same=${same}&count=${count}`;
  es = new EventSource(url);
  es.onmessage = (ev) => {
    const d = JSON.parse(ev.data);
    if (d.type === "page") {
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
function loadChats() {
  syncToggle("chats");
  const box = $("#chats-list");
  const list = Object.values(chats()).filter((c) => c.kind === "user").sort((a, b) => (b.at || 0) - (a.at || 0));
  if (!list.length) {
    box.className = "";
    box.innerHTML = `<div class="empty"><b>No chats yet</b>Start a conversation with someone you follow.<br><button class="btn primary" onclick="document.getElementById('chats-add').click()"><span class="ic" data-icon="plus"></span> Find people</button></div>`;
    injectIcons(); return;
  }
  renderConvList(box, list, "chats");
}

/* groups (joined, from the server) */
async function loadGroups() {
  syncToggle("groups");
  const box = $("#groups-list"); box.className = ""; box.innerHTML = '<p class="muted">loading...</p>';
  const r = await api("/api/groups/joined");
  const list = (r.groups || []).map((g) => ({ id: g.id, name: g.name, image: g.image, kind: "group" }));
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
    if (grid) {
      el.className = "tile";
      const bg = c.image ? `style="background-image:url('${esc(c.image)}')"` : "";
      el.innerHTML = `<div class="cover round" ${bg}>${c.image ? "" : `<span style="font-size:30px;color:#bbb">${esc(initial(c.name))}</span>`}</div>
        <h3>${esc(c.name || c.id)}</h3><div class="sub">${c.kind === "group" ? "group" : (c.lastText ? esc(c.lastText).slice(0, 30) : "tap to chat")}</div>`;
    } else {
      el.className = "rowitem";
      el.innerHTML = `${avatar(c.name, c.image)}<div class="ri-main"><div class="ri-title">${esc(c.name || c.id)}</div><div class="ri-sub">${c.kind === "group" ? "group chat" : (c.lastText ? esc(c.lastText) : "tap to chat")}</div></div>`;
    }
    el.addEventListener("click", () => openChat(c, sec));
    box.appendChild(el);
  });
}

/* chat view */
async function openChat(conv, from) {
  chat = conv;
  upsertChat({ id: conv.id, name: conv.name, image: conv.image, kind: conv.kind, userId: conv.userId, at: conv.at || Date.now() });
  $("#chat-avatar").outerHTML = avatar(conv.name, conv.image).replace("avatar", "avatar") ;
  const av = $("#view-chat .chat-head .avatar"); if (av) { av.style.backgroundImage = conv.image ? `url('${conv.image}')` : ""; av.textContent = conv.image ? "" : initial(conv.name); av.id = "chat-avatar"; }
  $("#chat-name").textContent = conv.name || conv.id;
  $("#chat-sub").textContent = conv.kind === "group" ? "group chat" : "direct message (saved on this device)";
  setView("chat", from || "chats");
  await loadMessages();
}
async function loadMessages() {
  const box = $("#chat-messages"); box.innerHTML = "";
  if (chat.kind === "group") {
    box.innerHTML = '<p class="muted">loading...</p>';
    const r = await api("/api/messages?conversationId=" + encodeURIComponent(chat.id));
    box.innerHTML = "";
    const mirror = [];
    (r.messages || []).forEach((m) => {
      const mine = !!(ME && m.fromUserId === ME.id);
      const who = m.type === 1 ? "sys" : (mine ? "me" : "them");
      addBubble(m.text, who);
      mirror.push({ text: m.text, mine, at: m.at, sys: m.type === 1 });
    });
    if (mirror.length) { const c = chats(); if (c[chat.id]) { c[chat.id].messages = mirror; c[chat.id].lastText = mirror[mirror.length - 1].text; saveChats(c); } }
    if (!(r.messages || []).length) {
      const cached = (chats()[chat.id] || {}).messages || [];
      cached.forEach((m) => addBubble(m.text, m.sys ? "sys" : (m.mine ? "me" : "them")));
      if (!cached.length) box.innerHTML = '<p class="muted">no messages yet.</p>';
    }
  } else {
    const c = chats()[chat.id];
    (c && c.messages || []).forEach((m) => addBubble(m.text, m.mine ? "me" : "them"));
    if (!c || !(c.messages || []).length) box.innerHTML = '<p class="muted">no messages yet. say hi.</p>';
  }
  box.scrollTop = box.scrollHeight;
}
function addBubble(text, who) {
  const b = document.createElement("div"); b.className = "bubble " + who; b.textContent = text; $("#chat-messages").appendChild(b);
}
$("#chat-form").addEventListener("submit", async (e) => {
  e.preventDefault(); const input = $("#chat-input"); const text = input.value.trim(); if (!text || !chat) return;
  input.value = "";
  if (chat.kind === "group") {
    addBubble(text, "me");
    const r = await api("/api/chat/send", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ conversationId: chat.id, text }) });
    if (!r.ok) toast("send failed" + (r.msg ? ": " + r.msg : ""));
  } else {
    addBubble(text, "me");
    addLocalMessage(chat.id, { text, mine: true, at: Date.now() });
    upsertChat({ id: chat.id, at: Date.now() });
    const r = await api("/api/chat/send", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ conversationId: chat.id, text }) });
    if (!r.ok) toast("saved on device (server DM endpoint pending)");
  }
  $("#chat-messages").scrollTop = $("#chat-messages").scrollHeight;
});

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
$$(".sst").forEach((b) => b.addEventListener("click", () => { $$(".sst").forEach((x) => x.classList.toggle("active", x === b)); loadDiscUsers(b.dataset.rel); }));
$("#disc-q").addEventListener("input", () => filterDisc());

let discUsers = [], discGroups = [];
async function loadDiscUsers(rel) {
  const box = $("#disc-users-list"); box.innerHTML = '<p class="muted">loading...</p>';
  const r = await api("/api/" + rel);
  discUsers = (r.users || []).map((u) => ({ ...u, rel }));
  renderDiscUsers();
}
function renderDiscUsers() {
  const box = $("#disc-users-list"); const q = $("#disc-q").value.trim().toLowerCase();
  const list = discUsers.filter((u) => !q || (u.name || "").toLowerCase().includes(q));
  if (!list.length) { box.innerHTML = '<p class="muted">nobody here yet.</p>'; return; }
  box.innerHTML = "";
  list.forEach((u) => {
    const el = document.createElement("div"); el.className = "user-row";
    el.innerHTML = `${avatar(u.name, u.image)}<div class="ri-main"><div class="ri-title">${esc(u.name)}</div><div class="ri-sub">${u.following ? "following" : "not following"}</div></div>
      <div class="u-actions">
        <button class="btn small" data-act="follow">${u.following ? "Unfollow" : "Follow"}</button>
        <button class="btn small primary" data-act="chat">Chat</button>
      </div>`;
    el.querySelector('[data-act="follow"]').addEventListener("click", async () => {
      const r = await api("/api/follow", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ userId: u.id, unfollow: u.following }) });
      if (r.ok) { u.following = !u.following; toast(u.following ? "following" : "unfollowed"); renderDiscUsers(); } else toast("failed");
    });
    el.querySelector('[data-act="chat"]').addEventListener("click", () => {
      const conv = upsertChat({ id: "u_" + u.id, name: u.name, image: u.image, kind: "user", userId: u.id, at: Date.now() });
      openChat(conv, "chats");
    });
    box.appendChild(el);
  });
}
async function loadDiscGroups() {
  const box = $("#disc-groups"); box.innerHTML = '<p class="muted">loading ranking...</p>';
  const r = await api("/api/groups");
  discGroups = r.groups || [];
  renderDiscGroups();
}
function renderDiscGroups() {
  const box = $("#disc-groups"); const q = $("#disc-q").value.trim().toLowerCase();
  const list = discGroups.filter((g) => !q || (g.name || "").toLowerCase().includes(q));
  if (!list.length) { box.innerHTML = '<p class="muted">no groups.</p>'; return; }
  box.className = "rowlist"; box.innerHTML = "";
  list.forEach((g) => {
    const el = document.createElement("div"); el.className = "rowitem";
    const badge = g.joined ? '<span class="badge joined">joined</span>' : g.full ? '<span class="badge">full</span>' : "";
    el.innerHTML = `${avatar(g.name, g.image)}<div class="ri-main"><div class="ri-title">${esc(g.name || g.id)}</div><div class="ri-sub">#${g.rank} · ${g.members} members</div></div>
      ${g.joined || g.full ? badge : '<button class="btn small primary" data-join>Join</button>'}`;
    const jb = el.querySelector("[data-join]");
    if (jb) jb.addEventListener("click", async () => {
      jb.disabled = true; jb.textContent = "...";
      const r = await api("/api/groups/join", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ id: g.id }) });
      if (r.ok) { g.joined = true; toast("joined"); renderDiscGroups(); } else { jb.disabled = false; jb.textContent = "Join"; toast("failed" + (r.msg ? ": " + r.msg : "")); }
    });
    box.appendChild(el);
  });
}
function filterDisc() { $("#disc-users").classList.contains("hidden") ? renderDiscGroups() : renderDiscUsers(); }

/* settings */
function loadSettings() {
  $$(".mode").forEach((m) => m.classList.toggle("active", m.dataset.mode === mode()));
  $("#set-title").value = store.get("mobi-title", "mobi");
  api("/api/session").then((s) => $("#tok").textContent = s.token || "(none)");
  api("/api/me").then((m) => {
    ME = m.user || ME;
    if (!ME) return;
    $("#pf-name").value = ME.name || "";
    $("#pf-bio").value = ME.bio || "";
    if (ME.gender != null) $("#pf-gender").value = String(ME.gender);
    const a = $("#pf-avatar"); if (ME.image) { a.style.backgroundImage = `url('${ME.image}')`; a.textContent = ""; } else a.textContent = initial(ME.name);
  });
}
$$(".mode").forEach((m) => m.addEventListener("click", () => { store.set("mobi-mode", m.dataset.mode); $$(".mode").forEach((x) => x.classList.toggle("active", x === m)); toast(m.dataset.mode + " mode on"); }));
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
  const a = $("#pf-avatar"); readFileAsDataURL(f, (d) => { a.style.backgroundImage = `url('${d}')`; a.textContent = ""; toast("preview set; upload to server coming with avatar endpoint"); });
});

injectIcons();
boot();
