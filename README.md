# mobi

A small command-line tool that creates a MangaToon account without ever opening the app.

MangaToon signs every API call, so you can't just point `curl` at their server and expect anything back. I spent a night taking that signing apart and rebuilding it in plain Node. This repo is what came out of it: run one command, type an email, and you get a working account from the terminal.

Everything here is the app side — the key and the math that ship inside the APK. There's nothing personal in this repo.

## What you need

Just [Node.js](https://nodejs.org) 18+. No `npm install`, no dependencies, nothing to configure.

## Run it

```bash
git clone https://github.com/pyhart/mobi.git
cd mobi
node src/account.js
```

It asks you three things and does the rest:

```
Email: you@example.com
> sending verification code ...
  done — check your inbox for a code.

Code from email: 1234
Password to set: yourpass123

> creating account ...
  ✓ account created
  access_token: 0a1b2c3d4e5f67890a1b2c3d4e5f6789ab
```

That token is a real logged-in session. If you'd rather not make an account and just confirm the signing is correct, run `node src/verify.js` — it hits a harmless endpoint and prints `200` if everything lines up.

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

That last shift is why it looks different every second. And the reason you can rebuild it at all: the RSA key inside the app is a **public** key. It has to be — the app encrypts on your phone, so the encrypting key ships with it. The server keeps the private key to read it, but you never need that. You encrypt with the same public key and the server is perfectly happy. Here's the actual key, lifted straight from the app:

```
MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDOAp3D6f1i548Y5LXUXqpVhODehqkTQ4G6nqfcp08
Rw4iqO85DcIPTfEXUYL1832q3Zw87yh4hpgiot+CGKX6q6hHueiUqAKLHxL0r9h0DEoV0m0JdDh4+Dx
QmS4xDvQ8mFpGUI1RIoSTfPcG8cxwCYtHtg1IDL2YyBDgvffMlVwIDAQAB
```

I rebuilt that in Node, fired off a request... and still got `sign error`. So I went back into the code, and it turned out there's a second signature tucked *inside* the params before they ever get encrypted — a field called `sign`. It's built like this:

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

You don't need to change any of it. I filled it with a generic "Google Pixel 6" and left it. The thing I actually learned here is that the server never checks whether the device is real — it only checks the signature. So fake device info works exactly as well as real info, which is why this script needs nothing from any actual phone. If you ever want to spoof a specific device, every field reads from an environment variable, but for just making an account you can ignore all of it.

## Files

| File | What it does |
|---|---|
| `src/sign.js` | builds `toon_data` (RSA, base64, shift) and holds the public key |
| `src/mt.js` | assembles the params, computes the `md5` sign, sends the request |
| `src/account.js` | the one-command account creator with prompts |
| `src/register.js` | the same two steps as plain CLI arguments, if you want to script it |
| `src/verify.js` | quick check that the signing is working |

## Note

I built this to understand how a real app locks down its API, which is the kind of request signing you bump into all the time once you start doing mobile reverse engineering. It's for learning on your own stuff. Don't go making a thousand accounts with it — that's not the point.

MIT.
