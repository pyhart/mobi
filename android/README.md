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

## What is placeholder

- The lists shown on Home and Chats use sample rows in `data/Sample.kt` so the layout is complete. Replace with live calls once a session token is stored by the login flow.
- Sign in UI is not built yet. The grabber reads the token from `data/Session.kt`, which is empty until a login screen or token import writes it.

## Build

Builds run only on demand. Open the repo Actions tab, run the `Android APK` workflow, pick `debug`, and download the artifact. The debug APK installs directly on the device.

There is no committed Gradle wrapper. The workflow provisions Gradle 8.10.2 and the Android SDK. For a local build install the Android SDK and Gradle 8.7 or newer, then run `gradle assembleDebug` inside `android`.

## Background on device

MIUI freezes background apps. Add mobi to the MIUI autostart list and battery exceptions, and lock it in recents. The service holds a partial wake lock and runs as a data sync foreground service.
