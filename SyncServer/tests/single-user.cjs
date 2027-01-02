const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const { createServer } = require("node:net");
const http = require("node:http");
const { mkdtemp, rm } = require("node:fs/promises");
const { tmpdir } = require("node:os");
const { join, resolve } = require("node:path");
const { setTimeout: pause } = require("node:timers/promises");

async function main() {
  const directory = await mkdtemp(join(tmpdir(), "planner-single-user-"));
  const listener = createServer();
  await new Promise(resolve => listener.listen(0, "127.0.0.1", resolve));
  const port = listener.address().port;
  await new Promise(resolve => listener.close(resolve));
  const origin = `http://127.0.0.1:${port}`;
  const server = spawn("dotnet", [resolve(__dirname, "../bin/Debug/net8.0/Planner.SyncServer.dll")], {
    env: { ...process.env, ASPNETCORE_URLS: origin, PLANNER_MODE: "single_user", PLANNER_STORAGE: "Local", PLANNER_DATA_DIR: directory },
    stdio: "ignore",
  });
  try {
    let healthy = false;
    for (let i = 0; i < 80 && !healthy; i++) {
      healthy = await fetch(`${origin}/health`).then(response => response.ok, () => false);
      if (!healthy) await pause(125);
    }
    assert.ok(healthy, "server did not start");
    const hostileStatus = await new Promise((resolve, reject) => {
      http.get(`${origin}/api/notes`, { headers: { Host: "attacker.example" }, agent: false }, response => {
        response.resume(); resolve(response.statusCode);
      }).on("error", reject);
    });
    assert.equal(hostileStatus, 400);
    const oversized = await fetch(`${origin}/api/notes`, {
      method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ text: "x".repeat(102401) }),
    });
    assert.equal(oversized.status, 400);
    console.log("Single-user host and request limits passed");
  } finally {
    if (server.exitCode === null) { server.kill(); await new Promise(resolve => server.once("close", resolve)); }
    await rm(directory, { recursive: true, force: true });
  }
}
main().catch(error => { console.error(error); process.exitCode = 1; });
