const { call } = require("./mt");
const { getToken } = require("./session");

const form = (obj) =>
  Object.entries(obj)
    .filter(([, v]) => v !== undefined && v !== null && v !== "")
    .map(([k, v]) => `${k}=${encodeURIComponent(v)}`)
    .join("&");

const auth = () => {
  const token = getToken();
  return token ? { _token: token } : {};
};

async function post(path, fields) {
  const r = await call(path, auth(), form(fields));
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  return { ok: j.status === "success", status: r.status, msg: j.message || "" };
}

function likeContent(contentId, episodeId) {
  return post("/api/content/like", { content_id: contentId, episode_id: episodeId });
}

function unlikeContent(contentId, episodeId) {
  return post("/api/content/unlike", { content_id: contentId, episode_id: episodeId });
}

function followUser(userId, source = "mobi") {
  return post("/api/relationship/follow", { user_id: userId, source });
}

function unfollowUser(userId, source = "mobi") {
  return post("/api/relationship/unFollow", { user_id: userId, source });
}

module.exports = { likeContent, unlikeContent, followUser, unfollowUser };

if (require.main === module) {
  const [, , cmd, ...rest] = process.argv;
  (async () => {
    let r;
    if (cmd === "like" && rest[0]) r = await likeContent(rest[0], rest[1] || "");
    else if (cmd === "unlike" && rest[0]) r = await unlikeContent(rest[0], rest[1] || "");
    else if (cmd === "follow" && rest[0]) r = await followUser(rest[0]);
    else if (cmd === "unfollow" && rest[0]) r = await unfollowUser(rest[0]);
    else {
      console.log("usage:\n  node src/social.js like <content_id> [episode_id]\n  node src/social.js unlike <content_id> [episode_id]\n  node src/social.js follow <user_id>\n  node src/social.js unfollow <user_id>");
      process.exit(0);
    }
    console.log(`${r.ok ? "ok" : "failed"} (HTTP ${r.status}${r.msg ? " - " + r.msg : ""})`);
    process.exit(0);
  })();
}
