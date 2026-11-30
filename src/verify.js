// Proof it works. Hits a harmless public endpoint (the login-screen info) that
// still requires a valid toon_data + sign. If our signing is right, the server
// answers 200 with JSON. No account, no side effects — just a handshake check.
//
//   node src/verify.js

const { call } = require("./mt");

(async () => {
  const r = await call("/api/v2/passport/users/latestLoginInfo");
  console.log("HTTP", r.status);
  console.log(r.body.slice(0, 300));
  if (r.status === 200) console.log("\n✓ signing accepted by the server");
  else console.log("\n✗ rejected — check the algorithm");
})();
