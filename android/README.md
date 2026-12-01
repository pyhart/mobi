# mobi android

Native Android client. Kotlin and Jetpack Compose. Package `com.mobi.app`.

## Screens

- Home: MangaToon style front page with featured banner, continue reading row, and a grid. Cover slots are solid color placeholders, no artwork is bundled.
- Chats: iOS WhatsApp style conversation list with Messages and Notifications sections, search, and bubble threads.
- Grabber: foreground service control with Instant and Last slot strategies, stats, and activity log.
- Profile and Settings: account, library, treasure records, grabber and notification toggles.

## What is wired to the live API

- Request signing is ported from the toolkit in `net/Mt.kt` (MD5 sign, RSA PKCS1 toon_data, Caesar shift). Same salt and public key as `src/sign.js` and `src/mt.js`.
- `net/MtApi.kt` calls the confirmed endpoints: `loginEmail`, `getGroupChatList`, `syncMessage`, `treasureBox/list`, `treasureBox/detail`, `treasureBox/open`, `treasureBox/trigger`, `treasureBox/receiveRewards`.
- `grab/GrabberService.kt` is a foreground service that scans groups, triggers boxes, and claims them with the Instant or Last slot logic, mirroring `src/treasure.js`.
- The Grabber screen reads live runtime from `grab/GrabberStatus.kt`: real running state, grabbed count, group count, and activity log. The sign-in screen stores the token the service and the Chats list both use.

## What is placeholder

- Home cards and chat message threads use sample rows in `data/Sample.kt`. The message text and home feed field schemas are not captured from the app yet, so these stay sample rather than guess field names. The Chats Messages tab is live once signed in.

## Build

Builds run only on demand. Open the repo Actions tab, run the `Android APK` workflow, pick `debug`, and download the artifact. The debug APK installs directly on the device.

There is no committed Gradle wrapper. The workflow provisions Gradle 8.10.2 and the Android SDK. For a local build install the Android SDK and Gradle 8.7 or newer, then run `gradle assembleDebug` inside `android`.

## Background on device

MIUI freezes background apps. Add mobi to the MIUI autostart list and battery exceptions, and lock it in recents. The service holds a partial wake lock and runs as a data sync foreground service.
