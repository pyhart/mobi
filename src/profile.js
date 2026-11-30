const fs = require("node:fs");
const path = require("node:path");
const { call } = require("./mt");

const TOKEN = process.env.MT_TOKEN;
if (!TOKEN) {
  console.error("Set MT_TOKEN to your own account's access_token first.");
  process.exit(1);
}
const auth = () => ({ _token: TOKEN });

async function getProfile() {
  return call("/api/users/info", auth());
}

async function updateFields(fields) {
  const body = Object.entries(fields)
    .map(([k, v]) => `${k}=${encodeURIComponent(v)}`)
    .join("&");
  return call("/api/users/update", auth(), body);
}

const setNickname = (name) => updateFields({ nickname: name });
const setGender = (g) => updateFields({ gender: String(g) });

async function uploadImage(filePath) {
  const bytes = fs.readFileSync(filePath);
  const name = path.basename(filePath);
  const boundary = "----mobi" + Math.random().toString(16).slice(2);
  const head = Buffer.from(
    `--${boundary}\r\n` +
      `Content-Disposition: form-data; name="image"; filename="${name}"; filesize=${bytes.length}\r\n` +
      `Content-Type: application/octet-stream\r\n\r\n`
  );
  const tail = Buffer.from(`\r\n--${boundary}--\r\n`);
  const body = Buffer.concat([head, bytes, tail]);
  const res = await call(
    "/api/common/uploadImage",
    auth(),
    body,
    undefined,
    `multipart/form-data; boundary=${boundary}`
  );
  let url = null;
  try {
    const j = JSON.parse(res.body);
    url = j.image_url || j.data?.image_url || j.url || j.data?.url;
  } catch {}
  return { status: res.status, url, raw: res.body };
}

async function setAvatar(filePath) {
  const up = await uploadImage(filePath);
  if (!up.url) return { status: up.status, body: "upload failed: " + up.raw.slice(0, 200) };
  return updateFields({ image_url: up.url });
}

module.exports = { getProfile, updateFields, setNickname, setGender, setAvatar, uploadImage };

if (require.main === module) {
  (async () => {
    const [, , cmd, arg] = process.argv;
    let r;
    if (cmd === "get") r = await getProfile();
    else if (cmd === "name") r = await setNickname(arg);
    else if (cmd === "gender") r = await setGender(arg);
    else if (cmd === "avatar") r = await setAvatar(arg);
    else {
      console.log("usage: get | name <text> | gender <0|1|2> | avatar <file>");
      return;
    }
    console.log("HTTP", r.status);
    console.log(r.body);
  })();
}
