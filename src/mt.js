// The actual request layer: build the common params, sign them, wrap them, send.
//
// Two signatures guard every request and the server checks BOTH:
//
//   1. sign      = md5( path + sorted("key=urlencode(value)&...") + SALT )
//                  ...then this `sign` gets added into the params map.
//   2. toon_data = the whole params map (sign included) encrypted via sign.js
//
// Miss either one and you get {"code":403,"message":"sign error"}.
// The salt is hardcoded in the app (class u, method y does the md5).

const crypto = require("node:crypto");
const { toonData } = require("./sign");

const HOST = "https://sg.mangatoon.mobi";
const SALT = "66c10a61bd916c23f3b33810d3785d17";

// Device/app fields the app attaches to every call. These are generic placeholders -
// the server validates the *signature*, not whether the device is real, so any
// plausible values work. Override any of them with env vars if you like.
function common() {
  const ts = Math.floor(Date.now() / 1000);
  const e = process.env;
  return {
    _package: "mobi.mangatoon.comics.aphone",
    _v: e.MT_V || "3.39.05",            // app version name
    _vc: e.MT_VC || "25755",            // app version code
    _ov: e.MT_OV || "13",               // android version
    _brand: e.MT_BRAND || "Google",
    _model: e.MT_MODEL || "Pixel 6",
    _locale: e.MT_LOCALE || "en_US",
    _language: e.MT_LANG || "en",
    _cpu: "aarch64",
    _lat: "0",
    _udid: e.MT_UDID || "0000000000000000",
    _resolution: "1080x2340",
    _ram: "8000000",
    _: String(ts),
    _tz: e.MT_TZ || "0",
    _network: "WIFI",
    _it: String(ts - 100),
  };
}

// Android's Uri.encode keeps letters, digits and _ - ! . ~ ' ( ) * ; encodes the rest.
// The md5 sign is computed over values encoded this exact way, so we match it.
function uriEncode(s) {
  return String(s).replace(/[^A-Za-z0-9_\-!.~'()*]/g, (c) =>
    encodeURIComponent(c).replace(/[a-f0-9]{2}/gi, (h) => h.toUpperCase())
  );
}

function makeSign(params, path) {
  const keys = Object.keys(params)
    .filter((k) => params[k] !== "" && params[k] != null)
    .sort();
  const base =
    path + keys.map((k) => `${k}=${uriEncode(params[k])}`).join("&") + SALT;
  return crypto.createHash("md5").update(base, "utf8").digest("hex");
}

/**
 * Sign and send a request to the API.
 * @param {string} path     e.g. "/api/v2/passport/users/latestLoginInfo"
 * @param {object} [extra]  extra params to merge into the signed payload
 * @param {string} [body]   form body (makes it a POST)
 * @param {string} [cookie] a cookie string to send (see cookie note below)
 * @returns {Promise<{status:number, body:string, setCookie:string|null}>}
 */
async function call(path, extra, body, cookie, contentType) {
  const ts = Math.floor(Date.now() / 1000);
  const params = Object.assign(common(), extra || {});
  params.sign = makeSign(params, path); // compute sign, then fold it in
  const td = toonData(JSON.stringify(params), BigInt(ts));

  const url = `${HOST}${path}?toon_data=${encodeURIComponent(td)}&toon_s=${ts}`;
  const headers = {
    "user-agent": "Dalvik/2.1.0 (Linux; U; Android 13; Pixel 6)",
    "toon-network-state": "true",
    "accept-encoding": "identity",
  };
  // The server hands out its own device cookie on first contact; we just carry it
  // back. You can also force one with the TOON_COOKIE env var, but you don't need to.
  const ck = cookie || process.env.TOON_COOKIE;
  if (ck) headers.cookie = ck;
  if (body) {
    // default to form-encoded, but let callers override (e.g. multipart uploads)
    headers["content-type"] = contentType || "application/x-www-form-urlencoded";
  }

  const res = await fetch(url, { method: body ? "POST" : "GET", headers, body });
  return {
    status: res.status,
    body: await res.text(),
    setCookie: res.headers.get("set-cookie"),
  };
}

module.exports = { call, makeSign, common, HOST, SALT };
