const readline = require("node:readline");
const { call } = require("./mt");

const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
const ask = (q) => new Promise((res) => rl.question(q, (a) => res(a.trim())));

(async () => {
  console.log("\n=== MangaToon account creator (terminal only) ===\n");

  const email = await ask("Email: ");

  console.log("\n> sending verification code ...");
  const s = await call(
    "/api/v2/passport/verify/sendVerifyCode",
    {},
    `type=2&email=${encodeURIComponent(email)}`
  );
  const sent = safe(s.body);
  if (s.status !== 200 || sent.status !== "success") {
    console.log("  failed:", s.status, s.body);
    return rl.close();
  }
  console.log("  done, check your inbox for a code.\n");

  const cookie = firstCookie(s.setCookie);

  const code = await ask("Code from email: ");
  const password = await ask("Password to set: ");

  console.log("\n> creating account ...");
  const r = await call(
    "/api/v2/passport/users/registerWithEmail",
    {},
    `password=${encodeURIComponent(password)}&code=${code}&mail=${encodeURIComponent(email)}&type=1`,
    cookie
  );
  const out = safe(r.body);
  if (r.status === 200 && out.access_token) {
    console.log("\n  account created");
    console.log("  access_token:", out.access_token);
  } else {
    console.log("  failed:", r.status, r.body);
  }
  rl.close();
})();

function safe(t) {
  try {
    return JSON.parse(t);
  } catch {
    return {};
  }
}

function firstCookie(setCookie) {
  if (!setCookie) return null;
  return setCookie.split(",").map((c) => c.split(";")[0].trim()).join("; ");
}
