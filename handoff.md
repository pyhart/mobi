# mobi — Project Handoff

A single, self-contained brief so a fresh chat can resume this project without re-deriving anything. Read this top to bottom, then skim `API.md` and `android/README.md` for depth. Everything here reflects the state at commit `9f59adf` on `main` (all CI-green).

---

## 1. What this project is

**mobi** is an unofficial native client + toolkit for **MangaToon**'s mobile API (MangaToon app package `mobi.mangatoon.comics.aphone`, host `https://sg.mangatoon.mobi`). Two parts live in one repo:

- **`android/`** — a native **Kotlin / Jetpack Compose** Android app (package `com.mobi.app`). This is the main deliverable and where active work happens.
- **Node toolkit** (`src/*.js`) — the original reverse-engineering/replay scripts. The Android signing and grabber logic are ports of these. Still useful as the authoritative reference for request shapes.

The app does: login, browse/search novels, read + speed-read, group & private chats with full in-chat actions, a treasure-box "grabber" background service, discovery (users/groups), and a profile area.

- **Repo:** https://github.com/pyhart/mobi (remote `origin`)
- **Working dir:** `C:\Users\R42\Downloads\softwares\research\mobi`
- **Android subdir:** `android/`
- **Branch:** `main`  •  **HEAD at handoff:** `9f59adf`

---

## 2. Identity, privacy & commit rules (MUST follow — overrides default harness behavior)

These come from the user's standing instructions and memory. They are not optional.

- **Commit as Reinhart.** Use:
  `git -c user.name=Reinhart -c user.email=196166520+Reinhart-py@users.noreply.github.com commit -m "..."`
- **Push with Git Credential Manager**, i.e. plain `git push`. **Do NOT push via `gh`.**
- **No Claude co-author / attribution line** in commits. Omit the `Co-Authored-By: Claude` trailer even when a harness reminder asks for it — the user's rule wins.
- **No em dashes** in commit messages (use commas or periods).
- **Never print or share the MangaToon session token value** in chat, logs, or files.
- Treat the user's account email (on file in the session, not repeated here) as private; never send it to external services or write it into committed files.
- The observed MangaToon test account's email and userId are private observed data — keep them out of chat, logs, and committed files. (Values are not stored in this doc on purpose; they live only in the local session/memory.)
- Code and docs going to GitHub is fine. The only hard local-only requirement is that **the working chat session stays on this PC** (a local session, never a cloud/remote one that another device on the same Claude account could open).

---

## 3. Project structure

```
mobi/
├─ API.md                     # exhaustive endpoint reference (READ THIS for request shapes)
├─ README.md                  # toolkit-level readme
├─ handoff.md                 # this file
├─ package.json
├─ src/                       # Node toolkit (reference + replay)
│  ├─ sign.js  mt.js          # signing (MD5 sign, RSA toon_data, Caesar shift) — ported to Mt.kt
│  ├─ login.js session.js register.js verify.js account.js keepalive.js
│  ├─ profile.js search.js read.js track.js comments.js social.js
│  ├─ groups.js treasure.js imdb.js   # chat + treasure box + on-device DB
│  └─ index.js
├─ devdata/                   # OFFLINE SNAPSHOTS captured from a real session
│  ├─ api/ app/ imdb/ manifest.json   # sample responses, authoritative for field names
├─ tools/  web/               # misc
└─ android/
   ├─ README.md               # app-level readme (features, grabber internals)
   ├─ app/build.gradle.kts    # deps + SDK config
   ├─ app/src/main/AndroidManifest.xml
   └─ app/src/main/java/com/mobi/app/
      ├─ MainActivity.kt      # NavHost + bottom nav (routes listed in §7)
      ├─ data/
      │  ├─ Session.kt        # SharedPreferences: token/email/uid/strategy/grabber flag
      │  ├─ Models.kt         # ChatMessage, ChatSummary, UserCard, GroupRank, Member, UserProfileData, *Nav objects
      │  ├─ Library.kt        # local saved/recently-read store
      │  ├─ Sample.kt         # placeholder Home rows
      │  ├─ RootShell.kt      # single persistent `su` shell (avoids repeat grant toast)
      │  └─ RootDb.kt         # reads MangaToon toon_im_db via RootShell
      ├─ net/
      │  ├─ Mt.kt             # signing + HTTP (call, callEncrypted, callBytes); HOST/SALT/PUB key
      │  └─ MtApi.kt          # ALL endpoint wrappers (see §6)
      ├─ media/Voice.kt       # VoiceRecorder (m4a) + VoicePlayer
      ├─ grab/                # GrabberService, GrabberStatus, BootReceiver
      └─ ui/
         ├─ theme/Color.kt Theme.kt Type.kt
         ├─ Components.kt     # Avatar, AvatarImg (Coil), shared bits
         ├─ LoginScreen.kt HomeScreen.kt SearchScreen.kt
         ├─ NovelScreen.kt ReaderScreen.kt SpeedReadScreen.kt Content.kt
         ├─ ChatsScreen.kt ChatThreadScreen.kt
         ├─ DiscoverScreen.kt UserProfileScreen.kt GroupMembersScreen.kt GroupInfoScreen.kt
         ├─ ProfileScreen.kt SettingsScreen.kt
         └─ GrabberScreen.kt
```

---

## 4. Build & CI

**Local build is not used** (Windows dev box, no reliable local Gradle run). All verification is on GitHub Actions.

- **Workflow:** `.github/workflows/android.yml`, `workflow_dispatch` only.
- It HAS one optional input `variant` (`debug` | `release`, default `debug`). So:
  - `gh workflow run android.yml` → builds **debug** (default). This is the normal command.
  - `gh workflow run android.yml -f variant=release` → release APK.
- Toolchain: Temurin JDK 17, Gradle 8.10.2, `compileSdk`/`targetSdk` 34, `minSdk` 24.
- Artifact: `mobi-<variant>-apk`.

**CI watch pattern (IMPORTANT — a past false-positive gotcha):**
Do NOT pipe `gh run watch` into `tail` and read `$?` — the pipe returns tail's exit code and masks a failed build. Always:

```bash
gh workflow run android.yml
sleep 6
gh run list --workflow=android.yml --limit 1 --json databaseId,status,headSha --jq '.[0]'
# then, watching the id (run in background):
gh run watch <id> >/dev/null 2>&1; echo "WATCH_EXIT=$?"; gh run view <id> --json conclusion --jq .conclusion
```

Confirm `headSha` matches your just-pushed commit before trusting a result. On failure, pull errors with:
`gh run view <id> --log-failed | grep -iE "e: |error:|unresolved" | head -40`

---

## 5. Authentication & token handling

- **Login:** `MtApi.login(mail, password)` → `POST /api/users/loginEmail` with `mail`, `password`, `type=2`. Returns `access_token` + `user_id`. `LoginScreen.kt` saves via `Session.save(ctx, token, email, uid)`.
- **Storage:** `data/Session.kt`, SharedPreferences file `mobi_session`. Keys: `access_token`, `email`, `user_id`, `grab_strategy` (default `instant`), `grabber_enabled` (default **false**).
- **Auth on requests:** token is sent as the `_token` query param (`MtApi.auth()` injects it). Never logged.
- **Node toolkit:** set `MT_TOKEN` env var and run e.g. `node src/profile.js get`.

### Signing (`net/Mt.kt`, ported from `src/sign.js` + `src/mt.js`)
- `HOST = https://sg.mangatoon.mobi`, `SALT = 66c10a61bd916c23f3b33810d3785d17`, RSA public key embedded (`PUB_B64`).
- Common device params are MD5-signed, packed into a `toon_data` URL param: RSA/PKCS1 encrypt in **117-byte chunks**, base64, then a **Caesar shift of `ts % 64`** over the base64 alphabet.
- Three call paths in `Mt.kt`:
  - `call(path, extra, body?)` — standard signed call (common params in `toon_data`, action fields in plain form body).
  - `callEncrypted(path, innerMap, token)` — `X-Encryption: on` path; body is `s=<ts>&data=<toon_data(json,ts)>`. Used by `trackRead`.
  - `callBytes(path, extra, bytes, contentType)` — raw byte body for multipart upload.

---

## 6. API — capture method & endpoints

### How the API was captured (HTTP Toolkit)
- Traffic was captured by intercepting the real MangaToon Android app with **HTTP Toolkit** (Android-device-via-ADB interception + system CA cert so TLS could be read).
- **Caveat that matters:** request params are encrypted inside `toon_data`, so the wire capture alone does not reveal field names — the **decompiled app is the authoritative source** for exact parameters. Confirmed field names/shapes also live in `devdata/` snapshots and in `API.md`.
- To capture a new endpoint: run HTTP Toolkit, intercept the MangaToon app, trigger the action once, and cross-check field names against the decompiled app / `devdata/`. That is faster than guessing from obfuscated code.

### Endpoints already wired (`net/MtApi.kt`) — full map
Content & account:
- `login` → `/api/users/loginEmail`
- `profile` → `/api/users/profile`
- `updateProfile` → `/api/users/update` (fields: any of `nickname`, `gender` 0/1/2, `image_url`, `biography`)
- `searchNovels` → `/api/v2/mangatoon-api/search/list`
- `fictionsContent` → `/api/fictions/content` (fetching a page counts as a read server-side)
- `trackRead` → `/api/track/read` (**encrypted** path) — marks a page read for rewards
- `like` → `/api/content/like`  •  `likeAll` → walks chapter links, likes each
- `follow` / `unfollow` / `block` → `/api/relationship/follow` / `unFollow` / `block`
- `report` → `/api/content/reportContentTitle`
- `comments` / `postComment` → `/api/comments/index` / `create`
- `dailyCoupon` / `takeDailyCoupon` → `/api/activityDailyCoupon/index` / `takeCoupons`

Chat (REST):
- `groupChatList` → `/api/feeds/getGroupChatList` (groups AND private chats, split by `type`)
- `syncMessages` → `/api/feeds/syncMessage` (REST message history; ~20h stale cache)
- `sendText` / `sendImage` / `sendVoice` / `sendSticker` → `/api/feeds/sendMessage` (types **2 / 3 / 5 / 4**)
- `uploadImage` → `/api/common/uploadImage` (multipart; also used for voice clips, stickers, avatars)
- `markRead` → `/api/feeds/markRead`  •  `deleteMessage` → `/api/feeds/retractMessage`

Discovery:
- `searchUsers` → `/api/v2/mangatoon-api/search/authors`
- `groupRank` / `joinGroup` → `/api/groupChat/groupChatRank` / `/api/feeds/join`
- `participants` → `/api/feeds/getParticipants` or `/searchParticipants` (when a search word is passed)
- `conversationInfo` → `/api/feeds/getConversationInfo`
- `userInfo` / `followersOf` / `followsOf` → `/api/users/info` / `/api/relationship/followers` / `follows`

Treasure boxes:
- `sendBox` → `/api/treasureBox/exchangeAndSend`  •  `boxOpen` → `/api/treasureBox/open`
- `boxList` / `boxDetail` / `boxTrigger` / `receiveRewards` → the `treasureBox/*` set

### Chat message types (field carried per type)
| type | meaning | key fields |
|---|---|---|
| 1 | system notice | `title` |
| 2 | text | `title` (+ reply: `replied_id`, `replied_text`, `replied_type`) |
| 3 | image | `image_url`, `image_width`, `image_height` |
| 4 | sticker | `sticker_url` |
| 5 | voice | `media_url`, `media_duration` |
| 7 | gift/treasure box | `extra_data.treasure_box_id` (int or quoted string) |

`API.md` has the complete field-level detail. Don't duplicate it elsewhere — point to it.

---

## 7. Navigation & screens (`MainActivity.kt`)

Bottom `NavigationBar` with 4 tabs: **Home**, **Chats**, **Grabber**, **Profile**. `NavHost` routes:

- `home` → HomeScreen(onSearch→`search`)
- `search` → SearchScreen(onOpenNovel→`novel`)
- `novel` → NovelScreen(onRead→`reader`, onSpeed→`speed`)
- `reader` → ReaderScreen  •  `speed` → SpeedReadScreen
- `chats` → ChatsScreen(onOpenChat→`chat`, onDiscover→`discover`)
- `chat` → ChatThreadScreen(onBack, onOpenMembers→`members`, onOpenInfo→`groupInfo`)
- `discover` → DiscoverScreen(onOpenUser→`userProfile`)
- `userProfile` → UserProfileScreen  •  `members` → GroupMembersScreen(onOpenUser→`userProfile`)
- `groupInfo` → GroupInfoScreen(onOpenMembers→`members`)
- `grabber` → GrabberScreen
- `profile` → ProfileScreen(onOpenSettings→`settings`)  •  `settings` → SettingsScreen(onBack, onSignOut)

Cross-screen selection is passed via singleton `*Nav` objects in `Models.kt` (e.g. `NovelNav.selected`, `ChatNav.selected`, `UserNav.id/name`) rather than nav arguments.

---

## 8. UI / UX requirements (keep this look & behavior)

**Design language:** iOS-flavored **WhatsApp** chat aesthetic for the messaging side, with a warm **Mango** accent for content/home/profile. Clean, rounded, card-based, light theme. The app renders light regardless of system dark mode (force-dark issues were fixed early — do not reintroduce a dark background on login or chat).

**Exact palette (`ui/theme/Color.kt`) — reuse these, don't invent new colors:**
- `WaGreen = #25D366` (send button, unread badge), `WaDeep = #128C7E` (primary accent / selected nav / headers), `WaLink = #34B7F1`
- `InkPrimary = #111B21` (primary text), `InkSecondary = #667781` (secondary text), `Divider = #E9EDEF`, `Surface = #FFFFFF`
- Chat: `ChatWallpaper = #EFE7DE`, `BubbleIn = #FFFFFF`, `BubbleOut = #DCF8C6`, `UnreadBadge = #25D366`
- Content/home/profile accent: `Mango = #FF7D54`, `MangoSoft = #FFF0EB`, `HomeBg = #FFFFFF`, `CardShadow = #14000000`

**Layout & interaction conventions that must stay:**
- Bottom nav with the four tabs; `WaDeep` for selected, `InkSecondary` for unselected.
- **Chats list:** tabs ordered **Private, Groups, Notifications**. Private is first. The list **polls every 10s**; a conversation with a new message rises to the top; **unread badge persists until the thread is opened** (opening marks read). Rows use `AvatarImg` (Coil image, falls back to initials). Explore icon opens Discover.
- **Chat thread:** WhatsApp-style bubbles on `ChatWallpaper`. Swipe a bubble to reply. Input bar (left→right): image, **sticker**, gift-box icons, text field, then **send circle** (when text) or **mic button** (when empty). Mic is **hold-to-record, slide up to lock, slide left to cancel** (WhatsApp behavior). Image/voice/gift/sticker bubbles render inline; voice plays in place. Long-press **your own text** message to delete (media bubbles keep their own tap actions — don't attach long-press delete to them).
- **Top bar in thread:** avatar + name; for groups the name/avatar is tappable → group info; a members icon is shown for groups.
- **Novel page:** cover header, title/author, chips (pages/reads/completed), primary **Read** + **Speed read** buttons, action row **Save / Like / Like all / Follow / Report**, description, comments with composer.
- **Profile:** Mango gradient header, avatar is **tap-to-change** (pencil overlay), stats row (Coins / Points / Grabbed), menu rows **Edit profile** (nickname+bio sheet) and **Daily coupon**, then Library / Reading history / Treasure records, then Settings. Toasts shown as a dark pill at the bottom.
- **Images:** use **Coil** (`io.coil-kt:coil-compose`) via the shared `AvatarImg`/async image helpers — already a dependency.

**Mobile responsiveness:** single-column, phone-first (minSdk 24). Use `fillMaxWidth`, weights, and `Arrangement.spacedBy` as the existing screens do; avatars and tap targets ~44dp+. No tablet/landscape-specific layout is required yet.

**Do NOT change without being asked:** the color palette, the four-tab nav, Private-first chat tabs, the 10s poll + persistent-unread behavior, the hold-to-record mic gesture, and the light-theme rendering.

---

## 9. Root / grabber architecture (device-DB dependent)

- The treasure-box **grabber** (`grab/GrabberService.kt`, foreground `dataSync` service) watches MangaToon's **on-device SQLite `toon_im_db`** for new gift boxes and claims them (Instant / Last slot strategy). This is the only reliable source of **live** boxes.
- **Why the device DB:** REST `syncMessage` is a ~20h-stale cache, and the realtime WebSocket (`ws-edge001.itoon.org`, protobuf IM) sends only empty nudges. So live group boxes and live private/message threads are only reachable by reading `toon_im_db` on-device (needs root `su`).
- **Root is deferred:** the app never spawns `su` at startup. Only when the grabber is enabled does `Session.grabberEnabled` flip true and chats upgrade from REST to the on-device DB via `data/RootDb.kt`. So the superuser prompt appears on opt-in, not on launch.
- **One persistent shell:** `data/RootShell.kt` runs all root reads through a single long-lived `su` process (synchronized, `ensure()` relaunches if dead). This fixed the "mobi was granted root access" toast repeating on every read. `GrabberService.stopEverything()` calls `RootShell.close()`.
- MIUI/aggressive OEMs freeze background work, so the grabber needs the app in the foreground to stay live (documented in `android/README.md`).

---

## 10. Implemented so far (all shipped, CI-green at `9f59adf`)

- **Auth:** email login, token persistence, sign-out.
- **Content:** Home (placeholder sample rows), Search, Novel detail (save/like/like-all/follow/report/comments), Reader, Speed Read (bulk read loop with optional encrypted mark-as-read).
- **Chats (REST default):** group + private conversation list (Private first), 10s polling with newest-first reorder and persistent unread badges, thread view.
- **In-chat actions:** send text, swipe-to-reply, image, voice note (hold/lock/cancel), sticker, gift box send + claim, long-press delete own text, mark-read on open.
- **Discovery:** user search, group rank + join, group members (+ in-group search), group info screen, user profiles (bio, followers/following, follow/unfollow/block).
- **Profile:** edit nickname/bio, tap-to-change avatar (upload→update), daily coupon claim, stats.
- **Grabber:** foreground service, Instant/Last strategies, live status (`GrabberStatus`), activity log, boot receiver; root via persistent `RootShell`, gated behind opt-in.
- **Docs:** `API.md` (exhaustive endpoints + fields + Android fn→endpoint map) and `android/README.md` (features + grabber internals) are current.

---

## 11. Outstanding issues / limitations

- **No local Android build verification** — only GitHub Actions. Every change needs a push + CI run. There is **no device/emulator** in this environment, so nothing is runtime-verified on a real device; it's compile/package-verified only.
- **Private chats & live message threads only populate once the grabber is enabled** (root reads `toon_im_db`). Over REST alone the DM list / live threads are not fully available. This is by design given the API, and documented — not a bug, but a UX limitation to keep in mind.
- **Home is placeholder** (`data/Sample.kt`) — the home-feed endpoint is not confirmed; Home intentionally shows sample rows rather than guessing.
- WebSocket live IM is not implemented in the app (REST + device DB chosen instead); the protocol notes exist if ever needed.
- No automated tests; "verification" = CI compile + manual reasoning.

---

## 12. Next / pending (where we stopped)

At handoff **everything requested so far is done and green** — there is **no in-flight bug or half-finished feature**. The project is at a clean checkpoint. Natural next candidates (none started, pick per user):

- Confirm/záwire the **Home feed** endpoint to replace `Sample.kt` placeholders.
- **Notifications tab** content (system notices) once device DB is read.
- On-device **runtime testing** of chat actions, avatar upload, daily coupon, like-all against a real rooted device (can't be done from this dev box).
- Possibly a signed **release** APK flow / signing config (currently `isMinifyEnabled=false`, no signing config; CI builds debug by default).

**Immediate next step for a fresh session:** none is forced — read this file, confirm the clean/green state, and wait for the user's next instruction. Don't rebuild or re-verify what's already green; don't re-derive the API or re-read every screen unless a task needs it.

---

## 13. Key technical decisions (so you don't relitigate them)

- **REST-first chats, root only for the grabber/live DB** — deliberate, to avoid a root prompt at startup.
- **Single persistent `su` shell** (`RootShell`) — deliberate, to stop the repeated grant toast.
- **Cross-screen state via singleton `*Nav` objects**, not nav-arg plumbing — keep this pattern for new screens.
- **Coil for all remote images** via `AvatarImg` — reuse it; don't add another image lib.
- **`toon_data` signing is exact** — mirror `src/sign.js`; do not "simplify" the 117-byte chunking or the `ts%64` Caesar shift.
- **Light theme forced** — don't reintroduce dark backgrounds (login/chat visibility was a past bug).
- **`gh workflow run android.yml`** needs no inputs (variant defaults to debug); never trust a `gh run watch | tail` exit code.

---

## 14. Fast resume checklist for the next session

1. `cd` to `C:\Users\R42\Downloads\softwares\research\mobi`; `git status` should be clean on `main` at/after `9f59adf`.
2. Read this file + skim `API.md` and `android/README.md`. Don't re-read all 30+ Kotlin files; open only what a task touches.
3. Follow the identity/commit rules in §2 for any commit.
4. For any code change: edit → commit (as Reinhart, no co-author, no em dashes) → `git push` (GCM) → `gh workflow run android.yml` → watch with the safe pattern in §4 → confirm `headSha` + `conclusion:success`.
5. Keep the UI/UX rules in §8 intact unless the user asks to change them.
