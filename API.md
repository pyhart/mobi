# MangaToon API notes

Notes on how MangaToon's API works, from reading the decompiled app and my own captured traffic. Where a field is marked confirmed, I saw it in my own capture or read it straight out of the code. Where I couldn't read something cleanly, I say so instead of guessing.

A few of these are now runnable scripts (`profile.js`, `groups.js`, `read.js`, `track.js`), because once the signing worked the endpoints were easy to drive. The rest are still just notes.

## The basics

Host is `https://sg.mangatoon.mobi`. Every call is signed the way the main README explains (`toon_data` + `sign`). For anything tied to your account, the app adds your access token as `_token` inside the signed data.

One thing worth knowing: for a POST, the action fields are usually in a plain form body, not hidden inside `toon_data`. The URL carries the device params and the signature, the body carries what you're actually doing. So joining a group or sending a message is readable in the capture. The only exception I hit is the tracking calls, which encrypt the body too (see the Tracking section).

## Profile (runnable, own account)

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Read your own profile | GET | `/api/users/profile` | `_token` (confirmed, returns `id`, `nickname`, `image_url`, `gender`, `email`) |
| Read another user | GET | `/api/users/info` | `_token`, `user_id` (without `user_id` it answers `params error`) |
| Update profile | POST | `/api/users/update` | any of `nickname`, `gender` (0/1/2), `image_url`, `biography` |
| Upload an image | POST | `/api/common/uploadImage` | multipart, part name `image`, returns an `image_url` |
| Change password | POST | `/api/users/updatePassword` | `_token`, old and new password |
| Settings | POST | `/api/users/updateSettings` | setting values |

`/api/users/profile` is your own profile; `/api/users/info` is for looking up someone else and needs their `user_id`. I mixed those two up at first and got a `params error` until I switched the self call to `profile`.

Changing your avatar is two steps. Upload the file to `uploadImage`, it gives back an `image_url`, then send that url to `users/update`. Name, bio and gender are single fields sent to `users/update`. That endpoint just takes whatever fields you pass it.

## Comments, likes and follows (runnable)

These are plain signed POSTs, same shape as a group message. All four are confirmed live on my own account (HTTP 200).

| What | Method | Endpoint | Fields |
|---|---|---|---|
| List comments | GET | `/api/comments/index` | `content_id`, `episode_id`, `limit`, `page` |
| Post a comment | POST | `/api/comments/create` | `content_id`, `episode_id`, `content` |
| Reply to a comment | POST | `/api/comments/reply` | `content_id`, `episode_id`, `comment_id`, `content` |
| Like a novel | POST | `/api/content/like` | `content_id`, `episode_id` (optional `emoji_id`) |
| Unlike | POST | `/api/content/unlike` | `content_id`, `episode_id` |
| Follow a user | POST | `/api/relationship/follow` | `user_id`, `source` |
| Unfollow | POST | `/api/relationship/unFollow` | `user_id`, `source` |
| Who I follow | GET | `/api/relationship/follows` | `_token` (returns users with `id`, `nickname`, `image_url`, `is_following`) |
| Who follows me | GET | `/api/relationship/followers` | `_token` |

The comment params come straight from the comment input class (`vp/a.java`): it builds a form body of the base ids plus `content`, and posts it through a POST helper. I read that out of the code, then posted a real comment and a real reply and both came back `success`. `src/comments.js` and `src/social.js` are the two small modules.

## Messaging and groups (runnable)

Chat lives under `/api/feeds/`. It's a sync model, but the REST sync is **stale** (see the warning below): real-time delivery rides a websocket (see Real time). Everything in this table was re-verified live on 2026-12-01 unless noted.

> **Two things the old notes got wrong, now corrected:**
> 1. `getGroupChatList` returns **groups only** — private DMs are NOT in it (live payload was `type 6` groups only, zero DMs).
> 2. `syncMessage` **ignores `min_id`/`limit`**: it returns a fixed ~**22h-stale** 500-message window (identical response for `min_id=0` and `min_id=<maxId>`). So REST chat history is a stale cache. Live/recent messages and DMs are only reachable over the websocket.
> 3. `getConversationInfo` takes **`id`**, not `conversation_id` (passing `conversation_id` returns `params error`).

| What | Method | Endpoint | Fields |
|---|---|---|---|
| My joined groups (GROUPS ONLY) | GET | `/api/feeds/getGroupChatList` | `_token`; `data` = sections `{type,type_name,list[]}`, each row `{conversation_id,name,image_url,type}` |
| Pull messages (STALE ~22h cache) | POST | `/api/feeds/syncMessage` | `conversation_id`, `min_id`, `limit` — but `min_id`/`limit` are ignored; always ~500 msgs, ~22h old |
| Conversation deltas | POST | `/api/feeds/syncConversation` | POST only (GET = `Permission denied`); returned empty for this account |
| User deltas | POST | `/api/feeds/syncUser` | `min_id`; rows `{id,nickname,is_following,image_url}` |
| Send a message | POST | `/api/feeds/sendMessage` | `conversation_id`, `type`, plus the per-type field below (confirmed for text) |
| Delete / retract a message | POST | `/api/feeds/retractMessage` | `conversation_id`, `message_id` |
| Conversation info | GET | `/api/feeds/getConversationInfo` | **`id`** (the conversation id); rich `{id,type,owner_user_id,name,notice,user_count,max_user_count,join_type,user_roles,...}` |
| Member list | GET | `/api/feeds/getParticipants` | `conversation_id`, `page`; rows `{id,nickname,level,gender,vip_level,role,...}` |
| Search members | GET | `/api/feeds/searchParticipants` | `conversation_id`, `word`, `page`, `limit` |
| Group notices | GET | `/api/feeds/groupChatNotices` | `conversation_id`; rows `{id,title,description,user,actions,...}` |
| Sticky message | GET | `/api/feeds/getStickyMessage` | `conversation_id` |
| Group admins | GET | `/api/feeds/admins` | `conversation_id`; rows `{id,nickname,role}` |
| Auto-message config | GET | `/api/feeds/autoMessageInfo` | `conversation_id`; `{is_open,message}` |
| Mark as read | POST | `/api/feeds/markRead` | `conversation_id`, `message_id` (0 = all) |
| Join a group | POST | `/api/feeds/join` | `conversation_id`, `remarks` (confirmed) |
| Chat tab config (public) | GET | `/api/feeds/commonConfig` | none; `{tabs,need_update_types,special_conversations}` |
| Group ranking (all groups) | GET | `/api/groupChat/groupChatRank` | none; rows `{index,group_id,name,image_url,chat_user_count,user_id,is_full,is_joined}` |

Message `type` and the field the body carries alongside `conversation_id`:

| type | kind | body field(s) |
|---|---|---|
| 1 | system line (join notice etc.) | read-only |
| 2 | text | `title` = the text |
| 3 | image | `image_url` (+ optional `image_width`, `image_height`) |
| 4 | sticker | `sticker_url` |
| 5 | voice | `media_url`, `media_duration` (seconds) |
| 7 | treasure box | `extra_data` JSON holds `treasure_box_id` (int or quoted string) |

A reply quotes the target with `replied_id`, `replied_text`, `replied_type` added to a type 2 send. Images and voice are uploaded first (see Profile/uploadImage: the same `common/uploadImage` endpoint accepts the audio clip and returns a hosted url used as `media_url`), then referenced by url in the send.

`getGroupChatList` is the authoritative "groups I'm in" list and `groupChatRank` is "all groups ranked", so the two together give you joined vs available. Pulling one chat's history is `syncMessage` with `conversation_id`; it returns each message with `from_user_id`, `title` (the text) and `type` (type 1 is a system line like the join notice) — but remember it is a ~22h-stale snapshot and the cursor is ignored, so it is only good for backfill, never for live.

**Private DMs and live messages are not available over REST.** `getGroupChatList` is groups only, `syncConversation` came back empty, and `syncMessage` is stale. The real MangaToon app gets live threads (and DMs) from the websocket IM (`mobi.mangatoon.websocket`, protobuf frames) with the host from `/api/v2/websocket/nodes/list`. That websocket client is the remaining piece to replicate for a root-free live chat; the old "read `toon_im_db` over root" path was only a workaround for not having the socket client.

Two more confirmed from my own capture:

- Sending a text message is `POST /api/feeds/sendMessage` with `conversation_id=gc_258378&type=2&title=hi`. A plain text message is `type=2` and the text goes in `title`. Other types are for images and stickers, which I didn't capture.
- Joining is `POST /api/feeds/join` with `conversation_id=gc_149375&remarks=`. A group id has the shape `gc_149375`.

The ranking response is a clean list. Each entry looks like:

```json
{ "index": 1, "group_id": "gc_258378", "name": "...", "chat_user_count": "300",
  "is_full": false, "is_joined": false }
```

so you get the id, the name, how many members, and whether you're already in it. `groups.js` reads this, lets you pick, and joins.

## Reading a novel (runnable)

Opening one page is `GET /api/fictions/content` with `id=<episode_id>` and `prefetch=1` (confirmed from the code, `module/basereader/repository/q0.java`). The `id` is the episode id, the same value the response calls `episode_id`. There is no `content_id` in the request.

The response gives you everything to keep going:

```json
{ "status": "success", "data": "http://en-f-pic.mangatoon.mobi/949053/14412519/T.bin",
  "content_id": 949053, "episode_id": 884700, "content_title": "Sword Art Online",
  "is_end": 1, "next": { "id": 884815, "title": "Episode 2", "weight": 2, "is_fee": false } }
```

`data` is a url to the page text, which is itself an encrypted `.bin`. `next.id` is the following episode, so you walk a book by feeding `next.id` back in as the next `id`. Note `is_end` means the series is finished publishing, not "last page", so don't stop on it, stop when there's no `next`. `read.js` does the walk and times it.

## Making a page count as read (runnable)

Fetching the page doesn't credit it to your reading tasks. Two more calls do, and these encrypt the body. The request carries the header `X-Encryption: on` and the body is just:

```
s=<unix seconds>&data=<blob>
```

The `data` blob is built with the same `toon_data` function, keyed on `s`. In other words `data = toon_data(json_of_the_params, s)`, confirmed in `common/utils/t.java` where it calls the same `m.b(time, json)` the signing uses. The inner params are small:

| What | Method | Endpoint | Inner fields |
|---|---|---|---|
| Count a read | POST | `/api/track/read` | `content_id`, `episode_id`, `read_token` (optional) |
| Report reading time | POST | `/api/v2/mangatoon-api/event/readingDuration` | `duration` |

`track.js` builds the encrypted body and `read.js --count` fires `track/read` after each page. The takeaway for a writeup: the server trusts the client here. You name an episode and it counts, no proof you read anything.

## Search and discovery

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Search novels | GET | `/api/v2/mangatoon-api/search/list` | `word`, `type` (0 = all), `page`; `data` is an array of novel rows |
| Search users / creators | GET | `/api/v2/mangatoon-api/search/authors` | `word`, `page`; `data` rows carry `user_id`/`id`, `nickname`, `image_url`, `description` |
| Novel detail | GET | `/api/content/detail` | `content_id` (alias `id`) |
| User's followed topics | GET | `/api/topic/getUserFollows` | `user_id` |

A novel search row carries `id`, `title`, `image_url`/`big_image_url`, `open_episodes_count`, `watch_count`, `is_end`, `author{ id, name }`, and `first_episode` (object or id) used as the reader's starting `episode_id`.

## Home / library data

For a home screen with Recent / Liked / Subscribed rows, these are the sources (verified live 2026-12-01):

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Recently read (history) | GET | `/api/v2/mangatoon-api/contentReadHistory/getHistories` | `page`; rows `{content_id,content_type,last_read_episode_id,last_read_episode_title,last_read_time,read_episode_count,total_episode_count,read_percentage,updated_at,status}` |
| Upload read history | POST | `/api/v2/mangatoon-api/contentReadHistory/upload` | sync local history up |
| Bookcase recommendations | GET | `/api/content/bookcaseRecommend` | `data` rows `{id,title,type,image_url,click_url,track_id}` |
| Mine menu (profile grid) | GET | `/api/v2/mangatoon-api/mine/menu` | `data` = 24 sections `{type,items}` |
| Mine UI flags | GET | `/api/users/mine` | `{open_my_audio,my_audio_url,check_in_url,sticker_url,live_room_url}` (UI toggles, not favorites) |

**Favorites / subscriptions / likes have no server "my list" endpoint.** `/api/favorites/syncOfDevice` is one-way (POST uploads device favorites, returns only `{status}`; GET = `Permission denied`) and liking is write-only (`/api/content/like`). MangaToon keeps the favorites/subscribe set client-side in `mangatoon.db.en` and merges to the server. So a standalone client should keep its own Liked/Subscribed store (as the app does) rather than expecting a server list. **Recent** is the one of the three that is server-backed, via `contentReadHistory/getHistories`.

## Treasure boxes (runnable)

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Box list | GET | `/api/treasureBox/list` | `_token` |
| Box detail | GET | `/api/treasureBox/detail` | `id`, `page`; `data` has `total_count`, `opened_count` |
| Send a box (group) | POST | `/api/treasureBox/exchangeAndSend` | `type` (1 points, 2 coins), `total_amount`, `total_count`, `conversation_id`, `desc` |
| Open / claim a box | POST | `/api/treasureBox/open` | `id`, `conversation_id` |
| Trigger a drop | POST | `/api/treasureBox/trigger` | `conversation_id` (optional) |
| Receive rewards | POST | `/api/treasureBox/receiveRewards` | `_token` |

Send constraints are server-enforced: at least 3 members (`total_count` >= 3) and `total_amount` >= `total_count`; rejected sends deduct nothing. Claiming works with just the account token, no root. The live-box discovery problem (why claiming needs the on-device DB) is covered in `android/README.md`.

## Daily coupon, report and block (runnable)

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Daily coupon status | GET | `/api/activityDailyCoupon/index` | `_token` (`received`, `count`) |
| Take daily coupon | POST | `/api/activityDailyCoupon/takeCoupons` | `_token` |
| Report a title | POST | `/api/content/reportContentTitle` | `content_id`, `reason` |
| Block a user | POST | `/api/relationship/block` | `user_id` |

## Gifting (notes only)

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Gift list | GET | `/api/v2/mangatoon-api/reward/giftList` | none |
| Send a gift | POST | `/api/v2/mangatoon-api/reward/send` | `content_id`, `count` |

What I found here: `reward/send` only sends `content_id` and `count`. It never sends a coin amount. So the server takes the coins off your account by itself, the app can't make gifts appear out of nothing. This is the same as the points system. Whether `count` is capped by how many coins you actually have is decided on their server, so there's no way to tell from the code alone.

Treasure box send (`exchangeAndSend`): `type` is 1 for a points box or 2 for a coins box, `total_amount` is the total points or coins put in, `total_count` is how many people can claim, `desc` is the caption. Confirmed live: the minimum is 3 members and the amount must be at least the member count, both enforced on the server (`total_count` below 3 returns "You'll have to send to 3 members at least", amount below count returns "params error"). Rejected sends do not deduct anything. A valid 3 points / 3 members box sent successfully and deducted 3 points.

## Real time (websocket IM)

Live chat and gift events come over a websocket. The edge hosts are discovered, not hardcoded:

| What | Method | Endpoint | Notes |
|---|---|---|---|
| WS node list (public) | GET | `/api/v2/websocket/nodes/list` | no auth needed; `data` = regions, each with `servers[]` |

Verified live response shape:

```json
{ "status": "success", "data": [
  { "region": "sg", "servers": [
      { "ip": "47.241.250.131", "port": 80, "wss_url": "ws-edge001.itoon.org", "region": "sg", "connect_count": 6265, "status": 0 },
      { "ip": "8.219.146.77",   "port": 80, "wss_url": "ws-edge002.itoon.org", "region": "sg", "connect_count": 6713, "status": 0 } ] },
  { "region": "gb", "servers": [ { "wss_url": "gb-ws-edge001.itoon.org", ... } ] },
  { "region": "id", "servers": [ ... ] } ] }
```

Pick a server (lowest `connect_count`, `status == 0`), connect to its `wss_url`. The socket url is signed the same way the normal calls are, and `_token` identifies the account. The app falls back to polling `/api/feeds/syncMessage` only when the socket is down — but that fallback is the stale cache, so it is backfill, not live.

**Status:** host discovery is confirmed working. The frame format is protobuf (`mobi.mangatoon.websocket.messages.*`) and the handshake/subscribe sequence (`.subscriber.*`, `.strategy.*`) still has to be reconstructed from the APK before our own client can receive live bodies. This is the open item for root-free live chat.

## Android client mapping

The Android app (`android/`) ports the signing and the calls above. Two network layers in `net/`:

- `Mt.kt` does the transport. `call(path, extra, body?, contentType?)` signs the common device params into `toon_data` in the URL and sends the action fields as a plain form body. `callBytes(path, extra, body, contentType)` is the same but sends a raw byte body, used for the multipart `common/uploadImage`. `callEncrypted(path, inner, token)` is the `X-Encryption: on` path for `track/read`, building `s=<ts>&data=toon_data(json, ts)`.
- `MtApi.kt` is the typed surface. Each function maps to one endpoint:

| MtApi function | Endpoint |
|---|---|
| `login` | `/api/users/loginEmail` |
| `profile` | `/api/users/profile` |
| `searchNovels` | `/api/v2/mangatoon-api/search/list` |
| `fictionsContent` | `/api/fictions/content` |
| `trackRead` | `/api/track/read` (encrypted) |
| `like` / `follow` / `report` | `/api/content/like`, `/api/relationship/follow`, `/api/content/reportContentTitle` |
| `comments` / `postComment` | `/api/comments/index`, `/api/comments/create` |
| `groupChatList` | `/api/feeds/getGroupChatList` |
| `syncMessages` | `/api/feeds/syncMessage` |
| `sendText` / `sendImage` / `sendVoice` / `sendSticker` | `/api/feeds/sendMessage` (type 2 / 3 / 5 / 4) |
| `uploadImage` | `/api/common/uploadImage` (also used for voice clips, stickers and avatars) |
| `likeAll` | walks `/api/fictions/content` chapter links, calling `/api/content/like` on each |
| `dailyCoupon` / `takeDailyCoupon` | `/api/activityDailyCoupon/index`, `/api/activityDailyCoupon/takeCoupons` |
| `markRead` / `deleteMessage` | `/api/feeds/markRead`, `/api/feeds/retractMessage` |
| `searchUsers` | `/api/v2/mangatoon-api/search/authors` |
| `groupRank` / `joinGroup` | `/api/groupChat/groupChatRank`, `/api/feeds/join` |
| `participants` | `/api/feeds/getParticipants` or `/api/feeds/searchParticipants` |
| `userInfo` / `followersOf` / `followsOf` | `/api/users/info`, `/api/relationship/followers`, `/api/relationship/follows` |
| `unfollow` / `block` / `updateProfile` | `/api/relationship/unFollow`, `/api/relationship/block`, `/api/users/update` |
| `sendBox` / `boxOpen` / `boxDetail` / `boxList` / `boxTrigger` / `receiveRewards` | the `treasureBox/*` set above |

Root is only used by the grabber and, when it is enabled, to read live chat threads from `toon_im_db`. All reads go through one persistent `su` shell (`data/RootShell.kt`) so the superuser prompt shows once per session, not per read. Details in `android/README.md`.

## Using this

Set `MT_TOKEN` to your own token and the runnable scripts work on your own account: `profile.js`, `groups.js`, `read.js`, `track.js`. Start with `node src/profile.js get` to check the token.

Everything marked notes only is just the shape of the endpoint. If you need the exact fields for one of those, capture it once from your own session in HTTP Toolkit, that's faster than digging through the obfuscated code.
