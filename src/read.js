const { call, common, makeSign, HOST, SALT } = require("./mt");
const { toonData } = require("./sign");
const { trackRead, readingDuration } = require("./track");

const stats = { reads: 0, ms: 0 };
const TOKEN = process.env.MT_TOKEN || null;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function parseArgs(argv) {
  const a = { pages: 3, delay: 20, loop: 1, same: false, dry: false, force: false, count: false, duration: false, _: [] };
  for (let i = 0; i < argv.length; i++) {
    const t = argv[i];
    if (t === "--pages") a.pages = Number(argv[++i]);
    else if (t === "--delay") a.delay = Number(argv[++i]);
    else if (t === "--loop") { const v = argv[++i]; a.loop = v === "inf" ? 0 : Number(v); }
    else if (t === "--same") a.same = true;
    else if (t === "--dry") a.dry = true;
    else if (t === "--force") a.force = true;
    else if (t === "--count") a.count = true;
    else if (t === "--duration") a.duration = true;
    else a._.push(t);
  }
  return a;
}

function buildUrl(episodeId) {
  const ts = Math.floor(Date.now() / 1000);
  const params = Object.assign(common(), { id: episodeId, prefetch: "1" });
  if (TOKEN) params._token = TOKEN;
  params.sign = makeSign(params, "/api/fictions/content");
  const td = toonData(JSON.stringify(params), BigInt(ts));
  return `${HOST}/api/fictions/content?toon_data=${encodeURIComponent(td)}&toon_s=${ts}`;
}

async function fetchPage(episodeId, tries = 3) {
  const extra = { id: episodeId, prefetch: "1" };
  if (TOKEN) extra._token = TOKEN;
  let r;
  for (let attempt = 1; attempt <= tries; attempt++) {
    try { r = await call("/api/fictions/content", extra); }
    catch (e) { r = { status: 0, body: String(e.message) }; }
    if (r.status && r.status < 500) break;
    if (attempt < tries) await sleep(800 * attempt);
  }
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  return {
    status: r.status,
    ok: j.status === "success",
    title: j.content_title,
    contentId: j.content_id,
    episodeId: j.episode_id ?? episodeId,
    nextId: j.next && j.next.id,
    nextLabel: j.next && (j.next.title || `#${j.next.weight}`),
    isEnd: j.is_end === 1 || j.is_end === true,
    pageUrl: typeof j.data === "string" ? j.data : null,
    readToken: j.read_token || null,
    raw: r.body.slice(0, 160),
  };
}

async function onePass(startEpisode, opts, passNo) {
  let episodeId = startEpisode;

  for (let p = 1; p <= opts.pages; p++) {
    if (opts.dry) {
      console.log(`  [pass ${passNo}] page ${p}: would GET  ${buildUrl(episodeId).slice(0, 110)}…`);
    } else {
      const t0 = Date.now();
      const r = await fetchPage(episodeId);
      const dt = Date.now() - t0;
      stats.reads++; stats.ms += dt;
      if (!r.ok) {
        console.log(`  [pass ${passNo}] page ${p}: FAILED (HTTP ${r.status}) ${r.raw}`);
        return;
      }
      let mark = "";
      if (opts.count) {
        const tr = await trackRead(r.contentId, r.episodeId, r.readToken);
        if (opts.duration) await readingDuration(opts.delay);
        mark = `  [mark-read: ${tr.ok ? "counted" : tr.status + " " + tr.msg}]`;
      }
      console.log(
        `  [pass ${passNo}] page ${p}: read "${r.title}" episode ${r.episodeId} (${dt}ms)` +
          (r.nextId ? `  next=${r.nextId}` : "  (no next)") + mark
      );
      if (!opts.same) {
        if (!r.nextId) {
          console.log(`  no next episode - stopping this pass.`);
          break;
        }
        episodeId = r.nextId;
      }
    }
    if (p < opts.pages) {
      const ms = !opts.same && opts.delay === 0 ? 400 : opts.delay * 1000;
      if (ms) await sleep(ms);
    }
  }
}

(async () => {
  const a = parseArgs(process.argv.slice(2));
  const [episodeId] = a._;
  if (!episodeId) {
    console.log("usage: node src/read.js <episode_id> [--pages N] [--delay S] [--loop L] [--same] [--count] [--duration] [--dry]");
    console.log("example: node src/read.js 884700 --pages 5 --delay 15 --loop 2 --count");
    process.exit(0);
  }

  const MIN_DELAY = 5;
  const MAX_REQUESTS = 60;
  if ([a.pages, a.delay, a.loop].some((n) => Number.isNaN(n))) {
    console.error("bad number in --pages/--delay/--loop. Example: --pages 5 --delay 15 --loop 2");
    process.exit(1);
  }
  if (!a.dry) {
    if (a.loop === 0 && !a.force) {
      console.error("Refusing an infinite loop. Add --force if you really mean it (Ctrl+C stops it).");
      process.exit(1);
    }
    if (a.delay < MIN_DELAY && !a.force) {
      console.error(`Refusing delay under ${MIN_DELAY}s against the real server. Raise --delay, or add --force.`);
      process.exit(1);
    }
    const total = a.loop === 0 ? Infinity : a.pages * a.loop;
    if (total > MAX_REQUESTS && !a.force) {
      console.error(`That is ${total} real requests (pages x loop). Cap is ${MAX_REQUESTS}. Lower them, or add --force.`);
      process.exit(1);
    }
  }
  if (!TOKEN && !a.dry) console.log("(no MT_TOKEN set - will still fetch free episodes; set it to read as your account)");

  console.log(
    `Reading from episode ${episodeId} - ${a.pages} page(s), ${a.delay}s each, ` +
      `${a.loop === 0 ? "looping forever" : "loop x" + a.loop}${a.same ? ", same page" : ""}${a.count ? ", mark-as-read" : ""}${a.dry ? "  [DRY RUN]" : ""}`
  );

  let pass = 1;
  for (;;) {
    console.log(`\n=== pass ${pass} ===`);
    await onePass(episodeId, a, pass);
    if (a.loop !== 0 && pass >= a.loop) break;
    pass++;
    if (a.loop === 0) await sleep(1000);
  }

  if (!a.dry && stats.reads > 0) {
    const avg = stats.ms / stats.reads;
    const per100 = (avg * 100) / 1000;
    console.log(
      `\nTiming: ${stats.reads} page request(s) in ${(stats.ms / 1000).toFixed(2)}s ` +
        `(avg ${avg.toFixed(0)}ms/page). Est. 100 pages around ${per100.toFixed(1)}s of network ` +
        `(plus your --delay ${a.delay}s between each if set).`
    );
  }
  console.log("\nDone.");
  process.exit(0);
})();
