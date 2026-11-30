// Account creation from the terminal, two steps, no app.
//
//   node src/register.js send <email>
//   node src/register.js register <email> <password> <code>
//
// Step 1 asks the server to email a verification code. Step 2 sends that code back
// with a password and gets an access_token — that token IS the logged-in session.

const { call } = require("./mt");

(async () => {
  const [, , cmd, a1, a2, a3] = process.argv;

  if (cmd === "send") {
    const r = await call(
      "/api/v2/passport/verify/sendVerifyCode",
      {},
      `type=2&email=${encodeURIComponent(a1)}`
    );
    console.log("HTTP", r.status, r.body);
  } else if (cmd === "register") {
    const body = `password=${encodeURIComponent(a2)}&code=${a3}&mail=${encodeURIComponent(a1)}&type=1`;
    const r = await call("/api/v2/passport/users/registerWithEmail", {}, body);
    console.log("HTTP", r.status, r.body);
  } else {
    console.log(
      "usage:\n" +
        "  node src/register.js send <email>\n" +
        "  node src/register.js register <email> <password> <code>"
    );
  }
})();
