# mobi android

Native Android client. Kotlin and Jetpack Compose. Package `com.mobi.app`.

## Screens

- Home: MangaToon style front page with featured banner, continue reading row, and a grid. Cover slots are solid color placeholders, no artwork is bundled.
- Chats: iOS WhatsApp style conversation list with Messages and Notifications sections, search, and bubble threads.
- Grabber: foreground service control with Instant and Last slot strategies, stats, and activity log.
- Profile and Settings: account, library, treasure records, grabber and notification toggles. Tap the avatar to pick a new one, Edit profile to change nickname and bio, and Daily coupon to claim the day's reward.

## What is wired to the live API

- Request signing is ported from the toolkit in `net/Mt.kt` (MD5 sign, RSA PKCS1 toon_data, Caesar shift). Same salt and public key as `src/sign.js` and `src/mt.js`.
- `net/MtApi.kt` calls the confirmed endpoints: `loginEmail`, `getGroupChatList`, `syncMessage`, `feeds/sendMessage` (text, reply, image, voice, sticker), `common/uploadImage`, `feeds/markRead`, `feeds/retractMessage`, `treasureBox/list`, `treasureBox/detail`, `treasureBox/open`, `treasureBox/exchangeAndSend`, `treasureBox/trigger`, `treasureBox/receiveRewards`, `users/update` (edit profile and avatar), `activityDailyCoupon/index` and `takeCoupons` (daily coupon), plus the content endpoints for search, reader, comments and bulk like. The full list and fields are in `../API.md`.
- `grab/GrabberService.kt` is a foreground service that watches MangaToon's on-device database for new gift boxes and claims them with the Instant or Last slot logic, mirroring `src/treasure.js`. See "How the grabber finds live boxes" below.
- The Grabber screen reads live runtime from `grab/GrabberStatus.kt`: real running state, grabbed count, group count, and activity log. The sign-in screen stores the token the service and the API both use.
- Chats fetch over REST by default and never touch root at startup. The conversation list comes from `getGroupChatList` (groups and private chats, split by `type`) and threads from the REST sync. Only once the grabber is turned on (the one feature that needs root) does `Session.grabberEnabled` flip on, and then chats upgrade to the on-device `toon_im_db` through `data/RootDb.kt`, reading the real `im_conversation`, `im_message`, and `im_user` tables for every conversation kind including system notices. So the superuser prompt appears when the user opts into the grabber, not when they open the app.

## What is placeholder

- Home cards use sample rows in `data/Sample.kt`. The home feed endpoint is not confirmed yet, so Home stays sample rather than guess it. Chats are live over REST (groups and private chats); notifications and live message threads fill in once the grabber is enabled and the device database is read.
- In a thread you can send text, reply by swiping a bubble, send a photo from the gallery, send a sticker, record a voice note (hold the mic, slide up to lock, slide left to cancel), send a gift box, claim an incoming box, and long-press your own text message to delete it. Image and voice bubbles render inline; voice notes play in place.
- A novel page has Like all, which likes every chapter by walking the reader's chapter links and liking each one.
- The chat list polls every ten seconds, so a conversation with a new message rises to the top and its unread badge stays until you open the thread (opening marks it read). The Explore button on the Chats screen opens Discover: search people, browse the ranked list of all groups and join them. Tapping a person, a group member, or opening a group's member list opens a user profile with their bio, followers and following, and follow, unfollow or block actions.
- Endpoint-to-function mapping for the whole client, and every call's fields, are documented in the repo-root `API.md`.

## How the grabber finds live boxes

Live group gift boxes are only reachable one way, and it is not the obvious one. This was confirmed by reverse engineering, not guessed:

- REST is blind to live boxes. `/api/feeds/syncMessage` must be POST (GET returns 403), and even as POST it is a fixed cache about 20 hours stale: it ignores `min_id` and `limit` and returns the same window every call. `/api/feeds/syncConversation` returns only conversation metadata, no messages.
- The realtime WebSocket (`ws-edge*.itoon.org`) only delivers empty "sync now" nudges to a secondary client. Signed in as the sole session for the account, over 180 seconds, every frame was `cmd=1` with an empty body. Full message bodies go only to the account's registered primary device, so our own client never receives box content.
- The only component that holds live boxes is the real MangaToon app. It receives them as the primary device and writes them into `toon_im_db` in real time (a box dropped seconds ago is already in the table).

So the grabber reads `toon_im_db` directly through root (`data/RootDb.kt`): each tick it pulls the DB and selects new `im_message` rows with `type = 7`, parsing `treasure_box_id` out of `extra_data` (which may be an int or a quoted string). The copy runs inside a single long-lived root shell (`data/RootShell.kt`) rather than a fresh `su` per tick, so the superuser manager shows its "granted root access" prompt once per session instead of once a second. On startup it seeds a cursor to the current max box id so it skips history, then claims only boxes that arrive afterward. The claim itself is the plain REST call `/api/treasureBox/open` with `id` and `conversation_id`, which works with just the account token (no root needed for the claim, only for discovery).

Requirements and limits:

- Needs root (device has Magisk) to read MangaToon's private database.
- Needs the MangaToon app to be running and receiving, since it is what populates `toon_im_db`. On MIUI a backgrounded app is frozen and stops writing, so in practice MangaToon has to be in the foreground (or kept thawed). The grabber here is a companion to MangaToon, not a replacement for it.
- The grabber status shows `Needs root + MangaToon open` when the database cannot be read.

### Later plan: root-free grabbing

The end goal is to drop the root and MangaToon-running requirements by having our own app act as the account's primary WebSocket device, so the server sends it full message bodies (with the box `treasure_box_id`) directly. That means replicating MangaToon's full IM client handshake well enough to be treated as primary rather than secondary. Our tests so far show a secondary client only gets empty nudges, so this needs more protocol work (the sign-in path in the decompiled `mobi.mangatoon.websocket` subscribers, and how the server decides which device receives bodies). Until that is cracked, the root `toon_im_db` watch above is the shipping path.

## Build

Builds run only on demand. Open the repo Actions tab, run the `Android APK` workflow, pick `debug`, and download the artifact. The debug APK installs directly on the device.

There is no committed Gradle wrapper. The workflow provisions Gradle 8.10.2 and the Android SDK. For a local build install the Android SDK and Gradle 8.7 or newer, then run `gradle assembleDebug` inside `android`.

## Background on device

MIUI freezes background apps. Add mobi to the MIUI autostart list and battery exceptions, and lock it in recents. The service holds a partial wake lock and runs as a data sync foreground service.
