const assert = require("node:assert/strict");
const { randomUUID } = require("node:crypto");
const { spawn, spawnSync } = require("node:child_process");
const { mkdtemp, rm, writeFile } = require("node:fs/promises");
const { createServer } = require("node:net");
const { tmpdir } = require("node:os");
const { resolve, join } = require("node:path");
const { DatabaseSync } = require("node:sqlite");
const { setTimeout: pause } = require("node:timers/promises");

async function freePort() {
  const server = createServer();
  await new Promise((resolve, reject) => server.once("error", reject).listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  await new Promise(resolve => server.close(resolve));
  return port;
}

async function main() {
  const directory = await mkdtemp(join(tmpdir(), "planner-multi-user-"));
  const database = join(directory, "test.db");
  const port = await freePort();
  const origin = "http://127.0.0.1:" + port;
  const dll = resolve(__dirname, "../bin/Debug/net8.0/Planner.SyncServer.dll");
  const postgres = process.env.PLANNER_TEST_POSTGRES;
  const env = { ...process.env, ASPNETCORE_URLS: origin, PLANNER_MODE: "multi_user",
    PLANNER_DB_PROVIDER: postgres ? "postgres" : "sqlite",
    PLANNER_SPACE_CREATE_MODE: "invite_only", DB_CONNECTION_STRING: postgres ?? "Data Source=" + database,
    PLANNER_DATA_DIR: directory, PLANNER_STORAGE: "Local",
    PLANNER_TRUSTED_PROXY: "127.0.0.1,10.0.0.0/8",
    PLANNER_PUBLIC_URL: "https://planner.test", PLANNER_SERVER_PEPPER: "test-pepper-only-not-for-production" };
  const admin = (...args) => spawnSync("dotnet", [dll, ...args], { env, encoding: "utf8" });
  let server;
  let invite;
  let output = "";
  const request = async (status, method, path, { token, data, version, key, ip, secure = true } = {}) => {
    const headers = {
      ...(secure && { "X-Forwarded-Proto": "https" }),
      ...(ip && { "X-Forwarded-For": ip }),
      ...(token && { Authorization: "Bearer " + token }),
      ...(data && { "Content-Type": "application/json" }),
      ...(version && { "If-Match": '"' + version + '"' }),
      ...(key && { "Idempotency-Key": key }),
    };
    const response = await fetch(origin + path, { method, headers, body: data && JSON.stringify(data) });
    assert.equal(response.status, status, method + " " + path + " returned " + response.status);
    if (response.status === 204) return undefined;
    return { data: await response.json().catch(() => undefined), cursor: response.headers.get("X-Planner-Sync-At") };
  };
  const register = async name => (await request(201, "POST", "/api/spaces", {
    data: { deviceName: name, platform: "electron", serverInviteCode: invite },
  })).data;
  const get = (path, token, status = 200) => request(status, "GET", path, { token });
  const item = (path, id) => path + "/" + id;
  const notes = "/api/notes";
  const todos = "/api/calendar-todos";
  const issue = async (token, mode) => (await request(200, "POST", "/api/pairing", { token, data: { mode } })).data;
  const claim = (status, code, deviceName = "Android") =>
    request(status, "POST", "/api/pairing/claim", { data: { code, deviceName, platform: "android" } });
  const poll = (status, claimToken) =>
    request(status, "POST", "/api/pairing/claim/status", { data: { claimToken } });

  try {
    await writeFile(join(directory, "notes.json"), JSON.stringify([{ Id: randomUUID(), Text: "Imported note" }]));
    await writeFile(join(directory, "calendar-todos.json"), JSON.stringify([{
      Id: randomUUID(), Date: "2030-02-03", Text: "Imported schedule",
      Subtasks: [{ Id: randomUUID(), Text: "Imported child", DueTime: "15:00:00" }],
    }]));
    const migration = admin("import-json", "Imported device", "electron");
    assert.equal(migration.status, 0, migration.stderr);
    const imported = JSON.parse(migration.stdout.trim().split(/\r?\n/).at(-1));
    assert.equal(admin("import-json", "Imported device", "electron").status, 1);
    const invitation = admin("create-invite", "2", "1");
    assert.equal(invitation.status, 0, invitation.stderr);
    invite = invitation.stdout.trim().split(/\r?\n/).at(-1);
    server = spawn("dotnet", [dll], { env, stdio: ["ignore", "pipe", "pipe"] });
    for (const stream of [server.stdout, server.stderr]) stream.on("data", chunk => { output += chunk; });
    let alive = false;
    for (let attempt = 0; attempt < 80 && server.exitCode === null && !alive; attempt++) {
      alive = await fetch(origin + "/health").then(response => response.ok, () => false);
      if (!alive) await pause(125);
    }
    assert.ok(alive, "SyncServer did not start");
    const healthcheck = spawnSync("dotnet", [dll, "healthcheck"], {
      env: { ...env, PLANNER_HEALTHCHECK_URL: origin + "/health" }, encoding: "utf8",
    });
    assert.equal(healthcheck.status, 0, "healthcheck CLI failed");
    await request(400, "GET", notes, { secure: false });
    await get(notes, undefined, 401);

    assert.equal((await get(notes, imported.deviceToken)).data[0].text, "Imported note");
    assert.equal((await get(todos, imported.deviceToken)).data[0].subtasks[0].dueDate, "2030-02-03");
    await request(403, "POST", "/api/spaces", { data: { deviceName: "No invite", platform: "electron" } });
    const a = await register("PC A");
    const b = await register("PC B");
    assert.notEqual(a.spaceId, b.spaceId);
    await request(403, "POST", "/api/spaces", { ip: "192.0.2.2", data: {
      deviceName: "Exhausted invite", platform: "electron", serverInviteCode: invite,
    } });
    const key = randomUUID();
    const create = () => request(201, "POST", notes, { token: a.deviceToken, key, data: { text: "A only" } });
    const [first, replay] = await Promise.all([create(), create()]);
    assert.equal(first.data.id, replay.data.id);
    assert.equal((await get(item(notes, first.data.id), a.deviceToken)).data.text, "A only");
    await get(item(notes, first.data.id), b.deviceToken, 404);
    assert.deepEqual((await get(notes + "?spaceId=" + a.spaceId, b.deviceToken)).data, []);
    await request(404, "PUT", item(notes, first.data.id), { token: b.deviceToken, version: 1, data: { text: "B" } });
    await request(404, "DELETE", item(notes, first.data.id), { token: b.deviceToken, version: 1 });
    await request(400, "PUT", item(notes, first.data.id), { token: a.deviceToken, data: { text: "missing version" } });

    const qr = await issue(a.deviceToken, "qr");
    const qrCode = new URL(qr.qrPayload).searchParams.get("code");
    const secondary = (await claim(200, qrCode)).data;
    await claim(404, qrCode);
    const manual = await issue(a.deviceToken, "manual");
    const pending = (await claim(200, manual.manualCode)).data;
    assert.equal(pending.status, "awaiting_approval");
    for (let count = 0; count < 3; count++) {
      await request(404, "POST", "/api/pairing/claim", {
        ip: "192.0.2.77", data: { code: manual.manualCode, deviceName: "Android", platform: "android" },
      });
    }
    assert.equal((await poll(200, pending.claimToken)).data.status, "awaiting_approval");
    await request(403, "POST", item("/api/pairing", manual.pairingId) + "/approve", { token: secondary.deviceToken });
    await request(200, "POST", item("/api/pairing", manual.pairingId) + "/approve", { token: a.deviceToken });
    const paired = (await poll(200, pending.claimToken)).data;
    assert.equal(paired.role, "secondary");
    await poll(404, pending.claimToken);
    await request(403, "DELETE", item("/api/devices", paired.deviceId), { token: secondary.deviceToken });

    if (!postgres) {
      const expired = await issue(a.deviceToken, "qr");
      usingSql(database, db => db.prepare('UPDATE pairing_sessions SET "ExpiresAt" = 0 WHERE "Id" = ? COLLATE NOCASE')
        .run(expired.pairingId));
      await claim(404, new URL(expired.qrPayload).searchParams.get("code"));
    }

    const failedManual = await issue(a.deviceToken, "manual");
    const wrong = failedManual.manualCode.slice(0, -1) + (failedManual.manualCode.endsWith("A") ? "B" : "A");
    for (let count = 0; count < 3; count++) {
      await request(404, "POST", "/api/pairing/claim", {
        ip: "192.0.2.1", data: { code: wrong, deviceName: "Test", platform: "electron" },
      });
    }
    await claim(404, failedManual.manualCode);
    assert.equal((await get(item("/api/pairing", failedManual.pairingId), a.deviceToken)).data.status, "cancelled");

    const before = await get(notes, a.deviceToken);
    assert.ok(before.cursor);
    const saved = await request(200, "PUT", item(notes, first.data.id), {
      token: secondary.deviceToken, version: 1, data: { text: "newer" },
    });
    const conflict = await request(409, "PUT", item(notes, first.data.id), {
      token: a.deviceToken, version: 1, data: { text: "stale" },
    });
    assert.equal(conflict.data.current.text, "newer");
    await request(204, "DELETE", item(notes, first.data.id), { token: a.deviceToken, version: saved.data.version });
    assert.deepEqual((await get(notes, a.deviceToken)).data, []);
    const delta = await get(notes + "?updatedAfter=" + encodeURIComponent(before.cursor), a.deviceToken);
    assert.equal(delta.data[0].id, first.data.id);
    assert.ok(delta.data[0].deletedAt);

    const todoKey = randomUUID();
    await request(400, "POST", todos, { token: a.deviceToken,
      data: { date: "2030-02-01", text: "x".repeat(1025) } });
    const newTodo = () => request(201, "POST", todos, {
      token: a.deviceToken, key: todoKey, data: { date: "2030-02-01", text: "Schedule" },
    });
    const todo = (await newTodo()).data;
    await request(400, "POST", item(todos, todo.id) + "/subtasks", { token: a.deviceToken,
      data: { text: "x".repeat(1025), dueTime: "15:00:00" } });
    assert.equal((await newTodo()).data.id, todo.id);
    await get(item(todos, todo.id), b.deviceToken, 404);
    const subtaskKey = randomUUID();
    const newChild = () => request(200, "POST", item(todos, todo.id) + "/subtasks", {
      token: secondary.deviceToken, key: subtaskKey, data: { text: "Child", dueTime: "15:00:00" },
    });
    const child = (await newChild()).data;
    assert.equal((await newChild()).data.subtasks[0].id, child.subtasks[0].id);
    assert.equal((await get(todos + "?date=2030-02-01", a.deviceToken)).data.length, 1);
    await request(404, "DELETE", item(todos, todo.id) + "/subtasks/" + child.subtasks[0].id,
      { token: b.deviceToken, version: child.version });

    await request(204, "DELETE", item("/api/devices", paired.deviceId), { token: a.deviceToken });
    await get(notes, paired.deviceToken, 401);
    await request(200, "POST", item("/api/devices", secondary.deviceId) + "/promote", { token: a.deviceToken });
    await request(403, "POST", "/api/pairing", { token: a.deviceToken, data: { mode: "qr" } });
    const recovery = (await request(200, "POST", "/api/spaces/recover", { data: {
      recoveryKey: a.recoveryKey, deviceName: "Replacement", platform: "android",
    } })).data;
    assert.notEqual(recovery.recoveryKey, a.recoveryKey);
    await get(notes, secondary.deviceToken, 401);
    await get(todos, recovery.deviceToken);
    await request(403, "POST", "/api/spaces/recover", { data: {
      recoveryKey: a.recoveryKey, deviceName: "Old recovery", platform: "electron",
    } });
    assert.ok(!output.includes(recovery.deviceToken));
    for (let count = 0; count < 240; count++) {
      await request(401, "GET", notes, { ip: "192.0.2.99" });
    }
    await request(429, "GET", notes, { ip: "192.0.2.99" });
    console.log("Multi-user " + (postgres ? "PostgreSQL" : "SQLite") + " integration passed");
  } catch (error) {
    console.error(output);
    throw error;
  } finally {
    if (server?.exitCode === null && server.pid) {
      server.kill();
      await new Promise(resolve => server.once("close", resolve));
    }
    await rm(directory, { recursive: true, force: true });
  }
}

function usingSql(file, run) {
  const db = new DatabaseSync(file);
  try { return run(db); } finally { db.close(); }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
