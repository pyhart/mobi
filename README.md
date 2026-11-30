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

## Reading pages

`src/read.js` replays the novel-reading request. Opening one page is `GET /api/fictions/content` with `id=<episode_id>&prefetch=1`. The response hands you the next episode's id under `next.id`, so you just feed that back in and walk forward page by page.

```bash
node src/read.js 884700 --dry                   # print the signed requests, send nothing
node src/read.js 884700 --pages 5 --delay 15     # read 5 pages, 15s each
node src/read.js 884700 --pages 5 --delay 15 --loop 2   # the same run twice
node src/read.js 884700 --pages 10 --delay 20 --count   # also tell the server you read them
```

The first number is the episode id. It prints how long each request took and estimates 100 pages for you, because that was the whole question: how fast can you "read" a book if you're just making the requests. On my connection one page fetch is about 300ms, so 100 of them is roughly half a minute of network, plus whatever `--delay` you add to look human.

It has guards baked in after I once fat-fingered a flag and fired it in a tight loop: real runs refuse a delay under 5 seconds, refuse an endless loop, and refuse more than 60 requests at once unless you pass `--force`. `--dry` has no guards because it sends nothing, so that's the one to demo with.

## Making it count as read

Fetching the page is one thing. Making MangaToon count it toward your reading tasks is two more calls, and these ones are different: the body is encrypted, not plain form. You see `X-Encryption: on` on the request and a body that's just `s=<time>&data=<blob>`.

The nice part is the blob is built with the exact same `toon_data` function. So `data` is just `toon_data(json_of_your_params, time)`, and the params are small:

- `POST /api/track/read` with `content_id` and `episode_id`
- `POST /api/v2/mangatoon-api/event/readingDuration` with `duration`

`src/track.js` does both, and `read.js --count` fires `track/read` after each page. The honest finding here: the server takes your word for it. Nothing proves you read anything, you just name the episode and it counts, which is the kind of client-trusts-itself gap worth writing down.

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
| `src/groups.js` | list the ranking, join groups, send messages |
| `src/read.js` | replay the read-a-page request, with count, delay and loop |
| `src/track.js` | the encrypted calls that make a page count as read |

## Note

I built this to understand how a real app locks down its API, which is the kind of request signing you bump into all the time once you start doing mobile reverse engineering. It's for learning on your own stuff. Don't go making a thousand accounts with it, that's not the point.

MIT.
