const readline = require("node:readline");
const { call } = require("./mt");
const { saveToken } = require("./session");

async function login(mail, password) {
  const body = `mail=${encodeURIComponent(mail)}&password=${encodeURIComponent(password)}&type=2`;
  const r = await call("/api/users/loginEmail", {}, body);
  let j = {};
  try { j = JSON.parse(r.body); } catch {}
  return {
    ok: j.status === "success" && !!j.access_token,
    token: j.access_token || null,
    status: r.status,
    msg: j.message || j.error_code || r.body.slice(0, 160),
  };
}

module.exports = { login };

if (require.main === module) {
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
  const ask = (q) => new Promise((res) => rl.question(q, (a) => res(a.trim())));
  (async () => {
    const mail = await ask("Email: ");
    const password = await ask("Password: ");
    rl.close();
    console.log("\nsigning in...");
    const r = await login(mail, password);
    if (r.ok) {
      saveToken(r.token, mail);
      console.log("signed in. token saved for next time.");
      console.log("access_token:", r.token);
    } else {
      console.log("login failed:", r.status, r.msg);
    }
  })();
}
