const { call } = require("./mt");

(async () => {
  const r = await call("/api/v2/passport/users/latestLoginInfo");
  console.log("HTTP", r.status);
  console.log(r.body.slice(0, 300));
  if (r.status === 200) console.log("\nsigning accepted by the server");
  else console.log("\nrejected, check the algorithm");
})();
