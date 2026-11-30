const crypto = require("node:crypto");
const { toonData } = require("./sign");

const HOST = "https://sg.mangatoon.mobi";
const SALT = "66c10a61bd916c23f3b33810d3785d17";

function common() {
  const ts = Math.floor(Date.now() / 1000);
  const e = process.env;
  return {
    _package: "mobi.mangatoon.comics.aphone",
    _v: e.MT_V || "3.39.05",
    _vc: e.MT_VC || "25755",
    _ov: e.MT_OV || "13",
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

async function call(path, extra, body, cookie, contentType) {
  const ts = Math.floor(Date.now() / 1000);
  const params = Object.assign(common(), extra || {});
  params.sign = makeSign(params, path);
  const td = toonData(JSON.stringify(params), BigInt(ts));

  const url = `${HOST}${path}?toon_data=${encodeURIComponent(td)}&toon_s=${ts}`;
  const headers = {
    "user-agent": "Dalvik/2.1.0 (Linux; U; Android 13; Pixel 6)",
    "toon-network-state": "true",
    "accept-encoding": "identity",
  };
  const ck = cookie || process.env.TOON_COOKIE;
  if (ck) headers.cookie = ck;
  if (body) headers["content-type"] = contentType || "application/x-www-form-urlencoded";

  const res = await fetch(url, { method: body ? "POST" : "GET", headers, body });
  return {
    status: res.status,
    body: await res.text(),
    setCookie: res.headers.get("set-cookie"),
  };
}

module.exports = { call, makeSign, common, HOST, SALT };
