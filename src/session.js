const fs = require("node:fs");
const path = require("node:path");

const FILE = path.join(__dirname, "..", ".mt-session.json");

function getToken() {
  if (process.env.MT_TOKEN) return process.env.MT_TOKEN;
  try { return JSON.parse(fs.readFileSync(FILE, "utf8")).access_token || null; } catch { return null; }
}

function sessionInfo() {
  try { return JSON.parse(fs.readFileSync(FILE, "utf8")); } catch { return null; }
}

function saveToken(token, email) {
  fs.writeFileSync(FILE, JSON.stringify({ access_token: token, email: email || null, saved_at: new Date().toISOString() }, null, 2));
}

function clearToken() {
  try { fs.unlinkSync(FILE); } catch {}
}

module.exports = { getToken, sessionInfo, saveToken, clearToken, FILE };
