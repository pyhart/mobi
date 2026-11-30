const crypto = require("node:crypto");

const PUB_B64 =
  "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDOAp3D6f1i548Y5LXUXqpVhODehqkTQ4G6nqfcp08Rw4iqO85DcIPTfEXUYL1832q3Zw87yh4hpgiot+CGKX6q6hHueiUqAKLHxL0r9h0DEoV0m0JdDh4+DxQmS4xDvQ8mFpGUI1RIoSTfPcG8cxwCYtHtg1IDL2YyBDgvffMlVwIDAQAB";

const PEM =
  "-----BEGIN PUBLIC KEY-----\n" +
  PUB_B64.match(/.{1,64}/g).join("\n") +
  "\n-----END PUBLIC KEY-----\n";

const ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
const IDX = {};
for (let i = 0; i < ALPHA.length; i++) IDX[ALPHA[i]] = i;

function toonData(jsonStr, toonS) {
  const data = Buffer.from(jsonStr, "utf8");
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
  const b64 = Buffer.concat(blocks).toString("base64");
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
