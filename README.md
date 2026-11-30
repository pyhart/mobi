# mobi

A small command-line toolkit for MangaToon's API, straight from the terminal. It started as an account creator and grew into a few more pieces once the signing was solved.

MangaToon signs every API call, so you can't just point `curl` at their server and expect anything back. I spent a night taking that signing apart and rebuilding it in plain Node. Once that worked, the same two files could talk to any endpoint, so I kept going: read your own profile, list the group ranking, join a group, send a message, and replay the novel-reading request.

Everything here is the app side, the key and the math that ship inside the APK. There's nothing personal in this repo. It's for learning on your own account, not for spamming anyone.

## What you need

Just [Node.js](https://nodejs.org) 18+. No `npm install`, no dependencies, nothing to configure.

## Run it

```bash
git clone https://github.com/pyhart/mobi.git
cd mobi
npm start
```

`npm start` opens a menu. If you're not signed in yet it asks the obvious thing first:

```
=== mobi: MangaToon from the terminal ===

Not signed in. What do you want to do?
  1) Sign in
  2) Register a new account
  3) Paste an access_token I already have
  4) Quit
```

Pick **Sign in** and type your email and password. That hits `POST /api/users/loginEmail` with `mail`, `password`, `type=2`, and the server hands back an `access_token`. The token is saved to a local `.mt-session.json` (gitignored) so next time it skips straight past the login. **Register** runs the old account creator, and **Paste a token** is there if you already grabbed one from a capture.

Once you're signed in the menu changes to the actions:

```
Signed in as you@example.com. What next?
  1) My profile
  2) Groups (list, join, chat)
  3) Read pages
  4) Show my access_token
  5) Log out
  6) Quit
```

Everything from here runs against your own account. Option 4 prints the token (that's the "where do I find my token" answer), and Log out just deletes the saved session.

If you only want to confirm the signing math works without signing in, `npm run verify` hits a harmless endpoint and prints `200`.

## How it works

It was around 3am and I was just poking at MangaToon's traffic, expecting the usual boring REST calls. Instead every request had this on the end of it:

```
?toon_data=VIlSr17JIgjK...&toon_s=1796019904
```

`toon_s` was obvious, it's just the unix time. But `toon_data` was a long scrambled string that was different on every request, even for the same endpoint. No way to replay it, no way to fake it. Drop it and the server just says `{"code":403,"message":"sign error"}`. So nothing works until you understand that one field.

So I pulled the APK off the phone and decompiled it. Searching for `toon_data` in the code lands you on a tiny class that does the work, and once you read it the thing isn't that scary. `toon_data` is just the request params (as JSON) put through three steps:

```
encrypt the JSON with RSA  ->  base64 it  ->  shift every character by (time % 64)
```

That last shift is why it looks different every second. And the reason you can rebuild it at all: the RSA key inside the app is a **public** key. It has to be, the app encrypts on your phone, so the encrypting key ships with it. The server keeps the private key to read it, but you never need that. You encrypt with the same public key and the server is perfectly happy. Here's the actual key, lifted straight from the app:

```
MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDOAp3D6f1i548Y5LXUXqpVhODehqkTQ4G6nqfcp08
Rw4iqO85DcIPTfEXUYL1832q3Zw87yh4hpgiot+CGKX6q6hHueiUqAKLHxL0r9h0DEoV0m0JdDh4+Dx
QmS4xDvQ8mFpGUI1RIoSTfPcG8cxwCYtHtg1IDL2YyBDgvffMlVwIDAQAB
```

I rebuilt that in Node, fired off a request... and still got `sign error`. So I went back into the code, and it turned out there's a second signature tucked *inside* the params before they ever get encrypted, a field called `sign`. It's built like this:

```
sign = md5( request_path + "key1=val1&key2=val2&..." + secret_salt )
```

You sort the params by key, url-encode the values, glue them together, stick the request path on the front and a salt on the back, and MD5 the lot. That salt is also hardcoded right there in the app:

```
66c10a61bd916c23f3b33810d3785d17
```

Once I added that `sign` into the params and *then* ran everything through the `toon_data` steps, the server finally answered `200`.

Honestly the server itself walked me through the whole thing. The errors were a trail:

- send it junk → `500`, it couldn't even read the request
- send real params but no `sign` → `403 sign error`, so the decrypt worked but the inner signature was wrong
- send params with the correct `sign` → `200`

After that, making an account is nothing. It's two normal calls:

1. `POST /api/v2/passport/verify/sendVerifyCode` with `type=2&email=...` and the server emails you a code
2. `POST /api/v2/passport/users/registerWithEmail` with `password=...&code=...&mail=...&type=1` and it hands you an `access_token`

`src/account.js` just chains those two with a couple of prompts.

## About the "device values"

If you open `src/mt.js` you'll see fields like `_model`, `_brand`, `_v`, `_language`. That's the stuff the app normally tells the server about the phone it's running on.

You don't need to change any of it. I filled it with a generic "Google Pixel 6" and left it. The thing I actually learned here is that the server never checks whether the device is real, it only checks the signature. So fake device info works exactly as well as real info, which is why this script needs nothing from any actual phone. If you ever want to spoof a specific device, every field reads from an environment variable, but for just making an account you can ignore all of it.

## Once signing worked, the rest fell out

The account creator was the hard part. After that every other screen in the app is just another signed call, so I watched my own traffic for an afternoon and copied the interesting ones into small scripts. Each one needs your own `access_token` in `MT_TOKEN` (the same token `account.js` prints):

```bash
export MT_TOKEN=your_token_here      # on PowerShell: $env:MT_TOKEN = "..."
node src/profile.js get
```

`src/profile.js` reads and edits your own profile: `get`, `name "New Name"`, `gender 1`, `avatar pic.png`. Nothing fancy, it just shows the signed call works for account stuff too.

## Groups

`src/groups.js` is the group side. It reads the ranking, lets you pick some, joins them, and opens a chat.

```bash
node src/groups.js list                       # print the ranked groups
node src/groups.js join gc_149375 gc_258378   # join one or more by id
node src/groups.js send gc_258378 hi          # send one message
node src/groups.js                            # interactive: search, tick, join, then chat
```

The two write calls are plain form bodies, nothing hidden:

- join a group is `POST /api/feeds/join` with `conversation_id=gc_149375&remarks=`
- send a message is `POST /api/feeds/sendMessage` with `conversation_id=gc_258378&type=2&title=hi`. A text message is `type=2` and the text goes in `title`, which surprised me, but that's what the app sends.

A group id looks like `gc_149375`. The interactive mode has a search box and checkboxes, and it won't let you bulk-join more than ten at a time, because that's where "useful" turns into "spammer".

## Search and read

Nobody knows episode ids by heart, so you search. `src/search.js` hits `POST /api/v2/mangatoon-api/search/list` with `word`, `type=0`, `page`, and the results carry everything you need: the title, `open_episodes_count` (how many pages), and `first_episode` (where to start).

```bash
node src/search.js sword art online
```

```
Results for "sword art online":
  1) Sword Art Online  (11 pages, 6044 reads, completed)  id=517679
  4) Sword Art Online  (7 pages, 2194 reads, completed)  id=949053
  6) Sword Art Online  (31 pages, 40231 reads, completed)  id=426250
```

In `npm start` this is option 3: you type a name, pick a number, it tells you the page count, and then reads it. Under the hood the reader is `src/read.js`. One page is `GET /api/fictions/content` with `id=<episode_id>&prefetch=1`, and the response hands you the next episode under `next.id`, so it walks the book page by page.

```bash
node src/read.js 333589 --dry                    # print the signed requests, send nothing
node src/read.js 333589 --pages 5 --delay 15      # read 5 pages, 15s each
node src/read.js 333589 --pages 100 --same --force # hammer one page 100 times, for timing
```

How fast is it? That was the whole question. A single page fetch is around 120ms on my line, and 100 requests back to back came in at 11.75 seconds. So "reading" a hundred pages, if all you do is make the calls, is about twelve seconds of network plus whatever `--delay` you add to look human. Walking real consecutive episodes is a touch slower because the server throws the odd 500 if you go too fast, so the reader spaces walked pages out a little and retries.

It has guards baked in after I once fat-fingered a flag and fired it in a tight loop: real runs refuse a delay under 5 seconds, refuse an endless loop, and refuse more than 60 requests at once unless you pass `--force`. `--dry` sends nothing, so that's the safe one.

## Making it count as read

Fetching the page is one thing. Making MangaToon count it toward your reading tasks is two more calls, and these ones are different: the body is encrypted, not plain form. You see `X-Encryption: on` on the request and a body that's just `s=<time>&data=<blob>`.

The nice part is the blob is built with the exact same `toon_data` function. So `data` is just `toon_data(json_of_your_params, time)`, and the params are small:

- `POST /api/track/read` with `content_id` and `episode_id`
- `POST /api/v2/mangatoon-api/event/readingDuration` with `duration`

`src/track.js` does both, and `read.js --count` fires `track/read` after each page. Fair warning, on my own account `track/read` still comes back `permission denied`, so the body format is right (the server decrypts it and answers) but it wants something more about the session than I've pinned down yet. The reading itself works regardless. The point worth writing down is the shape of it: the client just names an episode and asks the server to count it, which is exactly the kind of trust boundary worth poking at.

## The web UI

The terminal is fine, but a page is nicer, so there's a small web version with zero extra dependencies, just Node again. It's built like a stripped-down reader, not a dashboard: search, a grid of covers, a novel page, and a read button.

```bash
npm run web
```

It prints an address like `http://localhost:8787`. Open that in any browser and you sign in once, then search a novel by name. Results come back as a grid of cover tiles with their page counts, and tapping one opens the novel page: cover, author, how many pages, how many reads, and the description. From there you read.

Reading has two modes, and the one that matters is the default. In **Turbo** mode the page loads no images and no text at all. It just fires the read requests as fast as the server allows and counts them, with a progress bar and three numbers: reads done, reads per second, and seconds elapsed. That's the whole point of it, the reading counts without dragging a single picture over the wire, which is both faster and sidesteps pulling down anything licensed. By default it keeps hitting the **same page** until it reaches the number you set, so if you type 100 it makes 100 real reads of that one page and the novel's own read count climbs with each one. Untick "same page" and it walks real episodes instead. **Normal** mode is the toggle in Settings for when you'd rather it walk the pages one at a time with Prev and Next.

### More than a reader

Once the signed calls were all working in the browser, the rest of the app is just screens on top of them, so the page does most of what the real app does:

- **Your library.** The home screen is your library. Any novel you open is remembered under "Recently read", and the Save button on a novel pins it under "Saved". It's kept on the device, the same way MangaToon keeps favourites on the phone and syncs them up later, so the shelf is there before you search anything. Start typing and it turns into search.
- **Comments.** Open a novel and the comments load under it. You can post one and reply to any of them. These are `/api/comments/index`, `/api/comments/create` and `/api/comments/reply`, and they work live.
- **Like.** The Like button on a novel hits `/api/content/like`.
- **Chats and Groups, kept apart.** Groups shows the groups you are actually in (`/api/feeds/getGroupChatList`), and opening one pulls the real message history (`/api/feeds/syncMessage`) and lets you send. Chats is for one-to-one conversations. Both default to showing only what you're already in, and each has a grid or list view.
- **The chat screen itself** borrows from the apps everyone already uses. Senders show as a clean name above the bubble instead of the raw tagged handle, so the decorated usernames read normally. Swipe a message sideways (or double-click on a desktop) to reply to it, the reply carries a quote of what you answered, and tapping that quote jumps back to the original message and flashes it. There's also a search inside a chat, which MangaToon itself doesn't have, that walks through matches the way Telegram does.
- **The + button** opens a discovery screen with two separated tabs. Users lists the people you follow and the people who follow you, with a Follow or Unfollow and a Chat button on each. Groups lists the whole ranking so you can join the ones you haven't. There's a search box on both.
- **Profile.** Settings has your name, bio, gender and avatar, saved back to your account through `/api/users/update`.
- **Your own logo and title.** The workspace name and an app logo are both editable in Settings and kept on the device.

Chats are saved on the device as you go, groups and one-to-one alike, so a conversation isn't lost between visits and can be exported to a file from Settings. Pulling older history straight from the server and syncing to the cloud are the next step, not this one.

The icons are my own signature set, inlined so they take the page's colour, and the layout reflows down to a phone screen. The server is just `web/server.js` wrapping the same functions the CLI uses, and `web/public` is plain HTML, CSS and one JS file. No build step, nothing to compile, which is the point: it has to start anywhere Node runs.

## Running it on different devices

Same two steps everywhere: have Node 18+, then `npm run web` and open the address.

**Windows / macOS / Linux**

```bash
git clone https://github.com/pyhart/mobi.git
cd mobi
npm run web
```
Open `http://localhost:8787`.

**Android, with Termux**

```bash
pkg update && pkg install nodejs git
git clone https://github.com/pyhart/mobi.git
cd mobi
npm run web
```
Then open `http://localhost:8787` in your phone browser. To reach it from another device on the same wifi, set a port and use the phone's IP, for example `PORT=8787 npm run web` and then `http://<phone-ip>:8787`.

The token is saved per device in `.mt-session.json`, so you sign in once on each.

## Files

| File | What it does |
|---|---|
| `src/index.js` | the menu you get from `npm start`, ties everything together |
| `src/sign.js` | builds `toon_data` (RSA, base64, shift) and holds the public key |
| `src/mt.js` | assembles the params, computes the `md5` sign, sends the request |
| `src/login.js` | sign in with email and password, `POST /api/users/loginEmail` |
| `src/session.js` | saves and loads your token in `.mt-session.json` |
| `src/account.js` | the account creator with prompts (register) |
| `src/register.js` | the same two steps as plain CLI arguments, if you want to script it |
| `src/verify.js` | quick check that the signing is working |
| `src/profile.js` | read and edit your own profile |
| `src/search.js` | search novels by name, returns titles, page counts and a start episode |
| `src/comments.js` | list, post and reply to comments on a novel |
| `src/social.js` | like a novel, follow and unfollow a user |
| `web/server.js` | tiny zero-dependency web server wrapping the same functions |
| `web/public/` | the browser UI: one html, one css, one js file |
| `src/groups.js` | list the ranking, join groups, send messages |
| `src/read.js` | replay the read-a-page request, with count, delay and loop |
| `src/track.js` | the encrypted calls that make a page count as read |

## Note

I built this to understand how a real app locks down its API, which is the kind of request signing you bump into all the time once you start doing mobile reverse engineering. It's for learning on your own stuff. Don't go making a thousand accounts with it, that's not the point.

MIT.
