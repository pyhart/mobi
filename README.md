# mobi

**Talking to MangaToon's API straight from the terminal — no app, no phone.**

MangaToon signs every API request so you can't just copy a URL into `curl` and expect it to work. This repo is me figuring out exactly how that signing works, rebuilding it in ~100 lines of Node, and ending up with a tiny script that creates a real account from the command line.

It's a learning project about mobile API reverse engineering. Everything here is the *app side* — the keys and the algorithm that ship inside the APK. Nothing in this repo is tied to any real person or device.

---

## What you need

- [Node.js](https://nodejs.org) 18 or newer. That's it — no `npm install`, no dependencies.

## Run it

```bash
git clone https://github.com/pyhart/mobi.git
cd mobi
node src/account.js
```

It'll ask you three things:

```
Email: you@example.com          <- type an email you can open
> sending verification code ...
  done — check your inbox for a code.

Code from email: 1234           <- the 4-digit code MangaToon just emailed you
Password to set: yourpass123    <- whatever password you want

> creating account ...
  ✓ account created
  access_token: 0a1b2c3d4e5f67890a1b2c3d4e5f6789ab
```

That `access_token` is a real logged-in session for a brand-new account. No app was opened anywhere in this process.

Want to just check the signing works without making an account?

```bash
node src/verify.js      # hits a harmless endpoint, prints HTTP 200 if the signing is good
```

---

## How it works (the whole story)

### The wall

Sniff MangaToon's traffic and every request looks like this:

```
GET /api/v2/passport/users/latestLoginInfo?toon_data=VIlSr17JIgjK...&toon_s=1796019904
```

`toon_s` is easy — it's just the current time in seconds. `toon_data` is the scary one: a long scrambled blob that's **different on every single request**. You can't replay an old one, you can't guess it. Send a request without a correct `toon_data` and the server slaps you with:

```json
{ "message": "sign error", "code": 403 }
```

So the whole game is: figure out how the app builds `toon_data`.

### The dig

Pull the APK off a device, decompile it, and search the code for `toon_data`. It leads to a class called `m` with a method `b` that does the magic. Reading it, `toon_data` turns out to be a pipeline:

```
toon_data = shift( base64( RSA_encrypt( json_of_params ) ) )
```

Three layers:

1. **RSA encrypt** the request params (as JSON) with a key baked into the app.
2. **base64** the result.
3. **Caesar shift** every base64 character forward by `toon_s % 64` (so the output changes every second — that's why it never repeats).

Here's the part that makes it crackable: the RSA key in the app is a **public key**. Public keys are for encrypting, and the app has to encrypt on your phone, so the key *has* to be there. We can use the exact same key to produce the exact same kind of blob. The server keeps the private half to unscramble it — we never need that.

The key (1024-bit, straight from the app):

```
MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDOAp3D6f1i548Y5LXUXqpVhODehqkTQ4G6nqfcp08
Rw4iqO85DcIPTfEXUYL1832q3Zw87yh4hpgiot+CGKX6q6hHueiUqAKLHxL0r9h0DEoV0m0JdDh4+Dx
QmS4xDvQ8mFpGUI1RIoSTfPcG8cxwCYtHtg1IDL2YyBDgvffMlVwIDAQAB
```

### The second lock

Rebuilding just `toon_data` still gave `403 sign error`. Turns out there's a **second** signature hidden *inside* the params before they get encrypted — a field called `sign`:

```
sign = md5( path + "key1=val1&key2=val2&..." + SECRET_SALT )
```

The params are sorted by key, URL-encoded, glued together, the request path is stuck on the front, and a **hardcoded salt** is stuck on the end — also sitting right there in the app:

```
66c10a61bd916c23f3b33810d3785d17
```

MD5 all of that, drop the result into the params as `sign`, *then* run the whole thing through the `toon_data` pipeline. Add that and the server finally says `200`.

The debugging was basically the server teaching me:

| What I sent | What the server said | What it meant |
|---|---|---|
| `{}` | `500` | garbage, couldn't even read it |
| real params, no `sign` | `403 sign error` | it decrypted fine, but the inner sign was missing/wrong |
| params + correct `sign` | `200` ✓ | nailed it |

### Making an account

Once you can sign anything, account creation is just two normal calls:

1. `POST /api/v2/passport/verify/sendVerifyCode` with `type=2&email=...` → server emails a code
2. `POST /api/v2/passport/users/registerWithEmail` with `password=...&code=...&mail=...&type=1` → server returns an `access_token`

`src/account.js` just wires those two together with prompts.

---

## About those "device values"

Look in `src/mt.js` and you'll see a bunch of fields like `_model`, `_v`, `_brand`, `_language`. These are the things the app normally reports about the phone it's running on.

**You don't have to touch any of them.** They're filled in with generic placeholders (a stock "Google Pixel 6"). The interesting lesson here: **the server never checks whether the device is real** — it only checks that the signature is valid. So made-up device info passes just fine. That's a design weakness, and it's why this script needs nothing from your actual phone.

If you ever *want* to override them (say, to look like a specific device), every field reads from an environment variable — but for creating an account, skip it entirely.

---

## Files

| File | What it does |
|---|---|
| `src/sign.js` | the `toon_data` encoder (RSA → base64 → shift) + the public key |
| `src/mt.js` | builds the params, computes the `md5` sign, sends the request |
| `src/account.js` | the one-command interactive account creator |
| `src/register.js` | same two steps but as plain CLI args, if you prefer scripting it |
| `src/verify.js` | quick "is the signing working" check against a harmless endpoint |

---

## Notes

This was built to understand how a real app protects its API — the kind of request signing you run into constantly in mobile reverse engineering. Use it on your own stuff, for learning. Don't go spinning up a thousand accounts; that's not the point and it's not cool.

MIT.
