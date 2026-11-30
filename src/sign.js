// toon_data encoder.
//
// Every request to the API carries two extra query params: `toon_data` and `toon_s`.
// `toon_s` is just the current unix time in seconds. `toon_data` is the payload
// (a JSON string) run through this pipeline:
//
//   toon_data = caesarShift( base64( RSA_PKCS1_encrypt(json, PUBLIC_KEY) ), toon_s % 64 )
//
// The nice part: the RSA key baked into the app is a *public* key (it's meant for
// encrypting on the client, the server holds the private half). So anything the app
// can produce, we can produce too. No private key needed.
//
// Key + algorithm were lifted straight out of the app's own code
// (class `mobi.mangatoon.util.m`, method `b`).

const crypto = require("node:crypto");

// 1024-bit RSA public key, hardcoded in the app.
const PUB_B64 =
  "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDOAp3D6f1i548Y5LXUXqpVhODehqkTQ4G6nqfcp08Rw4iqO85DcIPTfEXUYL1832q3Zw87yh4hpgiot+CGKX6q6hHueiUqAKLHxL0r9h0DEoV0m0JdDh4+DxQmS4xDvQ8mFpGUI1RIoSTfPcG8cxwCYtHtg1IDL2YyBDgvffMlVwIDAQAB";

const PEM =
  "-----BEGIN PUBLIC KEY-----\n" +
  PUB_B64.match(/.{1,64}/g).join("\n") +
  "\n-----END PUBLIC KEY-----\n";

// Standard base64 alphabet — the shift step walks characters around this ring.
const ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
const IDX = {};
for (let i = 0; i < ALPHA.length; i++) IDX[ALPHA[i]] = i;

/**
 * Build the toon_data blob for a JSON string at a given timestamp.
 * @param {string} jsonStr  the params serialized as JSON
 * @param {bigint} toonS    the unix-seconds timestamp (same one you put in toon_s)
 * @returns {string} toon_data (url-encode it before putting it in the query string)
 */
function toonData(jsonStr, toonS) {
  const data = Buffer.from(jsonStr, "utf8");

  // RSA/PKCS1 can only take 117 bytes per block on a 1024-bit key, so chunk it.
  const blocks = [];
  for (let i = 0; i < data.length; i += 117) {
    const slice = data.subarray(i, Math.min(i + 117, data.length));
    blocks.push(
      crypto.publicEncrypt(
        { key: PEM, padding: crypto.constants.RSA_PKCS1_PADDING },
        slice
      )
    );
  }

  const b64 = Buffer.concat(blocks).toString("base64"); // no line wrapping

  // Caesar shift: push every base64 char forward by (timestamp % 64) around the ring.
  // Non-alphabet chars (the '=' padding) pass through untouched.
  const shift = Number(toonS % 64n);
  let out = "";
  for (const ch of b64) out += ch in IDX ? ALPHA[(IDX[ch] + shift) % 64] : ch;
  return out;
}

module.exports = { toonData, PEM, PUB_B64 };

if (require.main === module) {
  const ts = BigInt(Math.floor(Date.now() / 1000));
  console.log(toonData("{}", ts));
}
