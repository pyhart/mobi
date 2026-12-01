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

Chat lives under `/api/feeds/`. It's a sync model: you pull with a cursor, and the live delivery rides a websocket (see Real time).

| What | Method | Endpoint | Fields |
|---|---|---|---|
| My joined groups | GET | `/api/feeds/getGroupChatList` | `_token` (confirmed, returns sections with `conversation_id`, `name`, `image_url`) |
| Pull messages | POST | `/api/feeds/syncMessage` | `conversation_id`, `min_id` for one chat (confirmed) |
| List conversations | POST | `/api/feeds/syncConversation` | needs a cursor/param I have not pinned down; a bare call answers `Permission denied` |
| Send a message | POST | `/api/feeds/sendMessage` | `conversation_id`, `type`, `title` (confirmed) |
| Conversation info | GET | `/api/feeds/getConversationInfo` | `conversation_id` |
| Member list | GET | `/api/feeds/getParticipants` | `conversation_id` |
| Mark as read | POST | `/api/feeds/markRead` | `conversation_id` |
| Join a group | POST | `/api/feeds/join` | `conversation_id`, `remarks` (confirmed) |
| Group ranking (all groups) | GET | `/api/groupChat/groupChatRank` | none, returns the ranked list |

`getGroupChatList` is the authoritative "groups I'm in" list and `groupChatRank` is "all groups ranked", so the two together give you joined vs available. Pulling one chat's history is `syncMessage` with `conversation_id` and `min_id=0`, confirmed live: it returns each message with `from_user_id`, `title` (the text) and `type` (type 1 is a system line like the join notice). A one-to-one DM needs a conversation id I could not derive from read-only calls; that is the one chat piece still to capture.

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

## Gifting (notes only)

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Gift list | GET | `/api/v2/mangatoon-api/reward/giftList` | none |
| Send a gift | POST | `/api/v2/mangatoon-api/reward/send` | `content_id`, `count` |
| Send a treasure box (group) | POST | `/api/treasureBox/exchangeAndSend` | `type`, `total_amount`, `total_count`, `conversation_id`, `desc` |
| Open a box | POST | `/api/treasureBox/open` | `id`, `conversation_id` |

What I found here: `reward/send` only sends `content_id` and `count`. It never sends a coin amount. So the server takes the coins off your account by itself, the app can't make gifts appear out of nothing. This is the same as the points system. Whether `count` is capped by how many coins you actually have is decided on their server, so there's no way to tell from the code alone.

Treasure box send (`exchangeAndSend`): `type` is 1 for a points box or 2 for a coins box, `total_amount` is the total points or coins put in, `total_count` is how many people can claim, `desc` is the caption. Confirmed live: the minimum is 3 members and the amount must be at least the member count, both enforced on the server (`total_count` below 3 returns "You'll have to send to 3 members at least", amount below count returns "params error"). Rejected sends do not deduct anything. A valid 3 points / 3 members box sent successfully and deducted 3 points.

## Real time (notes only)

Live chat and gift events come over a websocket at `wss://ws-edge00X.itoon.org`. The socket url is signed the same way the normal calls are. If the socket isn't up, the app falls back to polling `/api/feeds/syncMessage`.

## Using this

Set `MT_TOKEN` to your own token and the runnable scripts work on your own account: `profile.js`, `groups.js`, `read.js`, `track.js`. Start with `node src/profile.js get` to check the token.

Everything marked notes only is just the shape of the endpoint. If you need the exact fields for one of those, capture it once from your own session in HTTP Toolkit, that's faster than digging through the obfuscated code.
