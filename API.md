# MangaToon API notes

Notes on how MangaToon's API works, from reading the decompiled app and my own captured traffic. I didn't hit their servers to write this. Where I couldn't read a field cleanly out of the obfuscated code, I say so instead of guessing.

Only the profile part is actual runnable code (`src/profile.js`), because it only touches my own account. The rest is notes on how the endpoints work, not a tool.

## The basics

Host is `https://sg.mangatoon.mobi`. Every call is signed the way the main README explains (`toon_data` + `sign`). For anything tied to your account, the app adds your access token as `_token` inside the signed data.

## Profile (runnable, own account)

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Read your profile | GET | `/api/users/info` | `_token` |
| Update profile | POST | `/api/users/update` | any of `nickname`, `gender` (0/1/2), `image_url` |
| Upload an image | POST | `/api/common/uploadImage` | multipart, part name `image`, returns an `image_url` |
| Change password | POST | `/api/users/updatePassword` | `_token`, old and new password |
| Settings | POST | `/api/users/updateSettings` | setting values |

Changing your avatar is two steps. Upload the file to `uploadImage`, it gives back an `image_url`, then send that url to `users/update`. Name and gender are single fields sent to `users/update`. That endpoint just takes whatever fields you pass it.

## Messaging (notes only)

Everything is under `/api/feeds/`. It works as a sync model: you pull new messages with a cursor (`min_id` plus `limit`).

| What | Method | Endpoint | Fields |
|---|---|---|---|
| List conversations | POST | `/api/feeds/syncConversation` | cursor |
| Pull messages | GET | `/api/feeds/syncMessage` | `conversation_id`, `min_id`, `limit` (partial) |
| Send a message | POST | `/api/feeds/syncMessage` | content and type, built through an internal map I couldn't read cleanly |
| Conversation info | GET | `/api/feeds/getConversationInfo` | `conversation_id` |
| Mark as read | POST | `/api/feeds/markRead` | `conversation_id` |
| Retract a message | POST | `/api/feeds/retractMessage` | message id |
| Ask to join | POST | `/api/feeds/conversationApply` | `conversation_id` |

Sent messages ride inside the signed `toon_data`, which is why they show up in the capture as a plain `POST /api/feeds/syncMessage` with no readable body.

## Groups (notes only)

Group chats use the same `/api/feeds/` calls with group versions. Community topics are under `/api/v2/community/`.

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Group info | GET | `/api/feeds/getGroupChatInfo` | `conversation_id` |
| Member list | GET | `/api/feeds/getParticipants` | `conversation_id` |
| Invite someone | POST | `/api/feeds/invite` | `conversation_id`, user id |
| Remove someone | POST | `/api/feeds/remove` | `conversation_id`, user id |
| Make admin | POST | `/api/feeds/setAdmin` | `conversation_id`, user id |
| Leave | POST | `/api/feeds/quit` | `conversation_id` |
| Topic list | GET | `/api/v2/community/category/categoryTopicList` | category id |

## Gifting (notes only)

| What | Method | Endpoint | Fields |
|---|---|---|---|
| Gift list | GET | `/api/v2/mangatoon-api/reward/giftList` | none |
| Send a gift | POST | `/api/v2/mangatoon-api/reward/send` | `content_id`, `count` |
| Treasure box (group red packet) | POST | `/api/treasureBox/send` | `conversation_id`, amount (partial) |
| Open a box | POST | `/api/treasureBox/open` | box id |

What I found here: `reward/send` only sends `content_id` and `count`. It never sends a coin amount. So the server takes the coins off your account by itself, the app can't make gifts appear out of nothing. This is the same as the points system. Whether `count` is capped by how many coins you actually have is decided on their server, so there's no way to tell from the code alone.

## Real time (notes only)

Live chat and gift events come over a websocket at `wss://ws-edge00X.itoon.org`. The socket url is signed the same way the normal calls are. If the socket isn't up, the app falls back to polling `/api/feeds/syncMessage`.

## Using this

The profile code is yours to run on your own account. Set `MT_TOKEN` to your token and run `node src/profile.js get` to start.

Everything else is just notes on how the endpoints are shaped. If you ever need the exact fields for sending a message, capture one real send from your own chat in HTTP Toolkit. That's faster than digging through the obfuscated code.
