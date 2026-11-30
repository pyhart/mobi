const { call } = require("./mt");
const { getToken } = require("./session");

function firstEpisodeId(r) {
  const fe = r.first_episode;
  if (fe == null) return null;
  if (typeof fe === "object") return fe.id || fe.episode_id || null;
  return fe;
}

async function searchNovels(word, page = 0) {
  const token = getToken();
  const extra = { word, type: "0", page: String(page) };
  if (token) extra._token = token;
  const r = await call("/api/v2/mangatoon-api/search/list", extra);
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  const list = Array.isArray(j.data) ? j.data : [];
  return list.map((x) => ({
    id: x.id,
    title: x.title,
    episodes: x.open_episodes_count || 0,
    firstEpisodeId: firstEpisodeId(x),
    author: x.author && (x.author.name || x.author),
    authorId: x.author && (x.author.id || x.author.user_id) || null,
    watch: x.watch_count || 0,
    isEnd: !!x.is_end,
    cover: x.image_url || x.big_image_url || null,
    description: x.description || "",
  }));
}

async function searchUsers(word, page = 0) {
  const token = getToken();
  const extra = { word, page: String(page) };
  if (token) extra._token = token;
  const r = await call("/api/v2/mangatoon-api/search/authors", extra);
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  const list = Array.isArray(j.data) ? j.data : [];
  return list.map((u) => ({
    id: u.user_id || u.id,
    name: u.nickname || u.name,
    image: u.image_url || null,
    description: u.description || "",
  }));
}

async function getDetail(contentId) {
  const token = getToken();
  const extra = { id: String(contentId) };
  if (token) extra._token = token;
  const r = await call("/api/content/detail", extra);
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  const d = j.data || j;
  return {
    id: d.id,
    title: d.title,
    episodes: d.open_episodes_count || 0,
    firstEpisodeId: firstEpisodeId(d),
    author: d.author && (d.author.name || d.author),
    isEnd: !!d.is_end,
  };
}

function printResults(rows) {
  if (!rows.length) { console.log("no results."); return; }
  rows.forEach((r, i) => {
    console.log(`  ${i + 1}) ${r.title}  (${r.episodes} pages, ${r.watch} reads${r.isEnd ? ", completed" : ""})  id=${r.id}`);
  });
}

module.exports = { searchNovels, searchUsers, getDetail, printResults };

if (require.main === module) {
  const word = process.argv.slice(2).join(" ");
  if (!word) { console.log("usage: node src/search.js <keyword>"); process.exit(0); }
  searchNovels(word).then((rows) => { console.log(`\nResults for "${word}":`); printResults(rows); process.exit(0); });
}
