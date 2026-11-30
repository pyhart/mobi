const { call } = require("./mt");
const { getToken } = require("./session");

const form = (obj) =>
  Object.entries(obj)
    .filter(([, v]) => v !== undefined && v !== null && v !== "")
    .map(([k, v]) => `${k}=${encodeURIComponent(v)}`)
    .join("&");

function auth(extra = {}) {
  const token = getToken();
  return token ? { _token: token, ...extra } : extra;
}

async function listComments(contentId, episodeId, page = 0) {
  const extra = auth({ content_id: String(contentId), limit: "20", page: String(page) });
  if (episodeId) extra.episode_id = String(episodeId);
  const r = await call("/api/comments/index", extra);
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  const list = Array.isArray(j.data) ? j.data : [];
  return list.map((c) => ({
    id: c.id,
    content: c.content || "",
    user: (c.user && (c.user.nickname || c.user.name)) || "someone",
    userId: c.user && c.user.id,
    likes: c.like_count || c.support_count || 0,
    replies: c.reply_count || 0,
    createdAt: c.create_at || c.created_at || 0,
  }));
}

async function postComment(contentId, episodeId, content) {
  const body = form({ content_id: contentId, episode_id: episodeId, content });
  const r = await call("/api/comments/create", auth(), body);
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  return { ok: j.status === "success", status: r.status, msg: j.message || "", id: j.data && j.data.id };
}

async function replyComment(contentId, episodeId, commentId, content) {
  const body = form({ content_id: contentId, episode_id: episodeId, comment_id: commentId, content });
  const r = await call("/api/comments/reply", auth(), body);
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  return { ok: j.status === "success", status: r.status, msg: j.message || "", id: j.data && j.data.id };
}

module.exports = { listComments, postComment, replyComment };

if (require.main === module) {
  const [, , cmd, ...rest] = process.argv;
  (async () => {
    if (cmd === "list" && rest[0]) {
      const rows = await listComments(rest[0], rest[1]);
      if (!rows.length) console.log("no comments.");
      rows.forEach((c) => console.log(`  [${c.id}] ${c.user}: ${c.content}  (${c.likes} likes)`));
    } else if (cmd === "post" && rest.length >= 3) {
      const r = await postComment(rest[0], rest[1], rest.slice(2).join(" "));
      console.log(`${r.ok ? "posted" : "failed"} (HTTP ${r.status}${r.msg ? " - " + r.msg : ""})`);
    } else if (cmd === "reply" && rest.length >= 4) {
      const r = await replyComment(rest[0], rest[1], rest[2], rest.slice(3).join(" "));
      console.log(`${r.ok ? "replied" : "failed"} (HTTP ${r.status}${r.msg ? " - " + r.msg : ""})`);
    } else {
      console.log("usage:\n  node src/comments.js list <content_id> [episode_id]\n  node src/comments.js post <content_id> <episode_id> <text>\n  node src/comments.js reply <content_id> <episode_id> <comment_id> <text>");
    }
    process.exit(0);
  })();
}
