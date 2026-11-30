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
  return { ok: j.status === "success", status: r.status, msg: j.message || "", raw: j };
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

function blockUser(userId) {
  return post("/api/relationship/block", { user_id: userId });
}

function reportContent(contentId, reason = "") {
  return post("/api/content/reportContentTitle", { content_id: contentId, reason });
}

async function getJson(path, extra = {}) {
  const token = getToken();
  const r = await call(path, token ? { _token: token, ...extra } : extra);
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  return { status: r.status, j };
}

async function userProfile(userId) {
  const { status, j } = await getJson("/api/users/info", { user_id: String(userId) });
  const d = j.data || j;
  return { status, id: d.id || userId, name: d.nickname || d.name, image: d.image_url || null, bio: d.biography || d.intro || "", following: !!d.is_following, worksCount: d.works_count };
}

async function userList(path, userId) {
  const { j } = await getJson(path, { user_id: String(userId) });
  return (Array.isArray(j.data) ? j.data : []).map((u) => ({ id: u.id || u.user_id, name: u.nickname || u.name || u.title, image: u.image_url || null, following: u.is_following !== false }));
}
const followersOf = (userId) => userList("/api/relationship/followers", userId);
const followsOf = (userId) => userList("/api/relationship/follows", userId);
const topicsOf = (userId) => userList("/api/topic/getUserFollows", userId);

async function dailyCoupon() {
  const { j } = await getJson("/api/activityDailyCoupon/index");
  const d = j.data || j;
  return { received: !!d.received || !!d.is_received, count: d.count || d.coupon_count || 0, raw: d };
}
function takeDailyCoupon() {
  return post("/api/activityDailyCoupon/takeCoupons", {});
}

module.exports = { likeContent, unlikeContent, followUser, unfollowUser, blockUser, reportContent, userProfile, followersOf, followsOf, topicsOf, dailyCoupon, takeDailyCoupon };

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
