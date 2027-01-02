const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { randomUUID } = require("node:crypto");
const { once } = require("node:events");
const { createServer } = require("node:net");
const { spawn } = require("node:child_process");

const desktop = path.join(__dirname, "..");

async function until(read, label, timeout = 12_000) {
  const deadline = Date.now() + timeout;
  while (Date.now() < deadline) {
    if (await read()) return;
    await new Promise(resolve => setTimeout(resolve, 75));
  }
  throw new Error("Timed out: " + label);
}

if (process.versions.electron) {
  const { app, BrowserWindow, dialog, screen } = require("electron");
  app.setPath("userData", process.env.PLANNER_TEST_PROFILE);
  app.setAppPath(desktop);
  app.disableHardwareAcceleration();
  dialog.showSaveDialog = async () => ({ canceled: false, filePath: process.env.PLANNER_TEST_DOWNLOAD });
  require("../dist-electron/main/main.js");

  function windowFor(kind) {
    return BrowserWindow.getAllWindows().find(win => {
      const url = win.webContents.getURL();
      return kind === "main" ? url.endsWith("/index.html") : url.endsWith("?window=" + kind);
    });
  }
  async function js(win, code) {
    try { return await win.webContents.executeJavaScript(code); }
    catch (error) { throw new Error("Renderer event failed: " + code, { cause: error }); }
  }
  const query = (selector) => "document.querySelector(" + JSON.stringify(selector) + ")";
  const click = (win, selector) => js(win, query(selector) + ".click()");
  const body = win => js(win, "document.body.textContent");
  const text = (win, value) => until(async () => (await body(win)).includes(value), value);
  const visible = (win, selector) => until(() => js(win, "!!" + query(selector)), selector);
  const fill = (win, selector, value) => js(win, "(() => { const el = " + query(selector) +
    "; el.value = " + JSON.stringify(value) + "; el.dispatchEvent(new Event('input', { bubbles: true })); })()");
  const action = (win, label, scope = "button") => js(win, "[...document.querySelectorAll(" + JSON.stringify(scope) +
    ")].find(node => node.textContent === " + JSON.stringify(label) + ").click()");

  async function initial(main) {
    await click(main, '[data-page="settings"]');
    await visible(main, '[data-option="darkMode"][aria-checked="true"]');
    await click(main, '[data-category="sync"]');
    await visible(main, "[name=baseUrl]");
    await fill(main, "[name=baseUrl]", process.env.PLANNER_TEST_URL);
    await click(main, '[data-sync-form] button[type="submit"]');
    await text(main, "서버 주소를 저장했습니다.");
    await click(main, '[data-sync="test"]');
    await text(main, "서버에 연결되었습니다.");
    assert.match(await body(main), /동기화 기록 없음/);
    await click(main, '[data-sync="run"]');
    await text(main, "동기화 완료");
    assert.doesNotMatch(await body(main), /동기화 기록 없음/);
    await click(main, '[data-sync="download"]');
    await text(main, "다운로드한 서버 앱을 실행한 뒤 연결을 테스트하세요.");
    assert.equal(fs.statSync(process.env.PLANNER_TEST_DOWNLOAD).size,
      fs.statSync(path.join(desktop, "release", "sync-server", "Planner.SyncServer.exe")).size);

    await click(main, '[data-category="dday"]');
    await click(main, '[data-option="widget"]');
    await until(() => windowFor("dday")?.isVisible(), "separate D-DAY window");
    const widget = windowFor("dday");
    await click(widget, ".dday-pin");
    await until(() => widget.isAlwaysOnTop(), "widget always on top");
    const bounds = widget.getBounds();
    const area = screen.getDisplayMatching(main.getBounds()).workArea;
    assert.deepEqual(bounds, { x: area.x + area.width - 320 - 16, y: area.y + 16, width: 320, height: 470 });
    await click(main, '[data-page="home"]');
    await click(main, '[data-page="memo"]');
    await text(main, "저장된 메모가 없습니다.");
    await click(main, "[data-memo-add]");
    await fill(main, "textarea", "  <b>Planner</b>\n  첫 메모  ");
    await text(main, "저장 완료");
    await text(widget, "<b>Planner</b>");
    assert.equal(await js(widget, "document.querySelectorAll('.dday-paper-note b').length"), 0);
    await fill(main, "textarea", "  보관 메모\n  원문 공백  ");
    await text(main, "저장 완료");
    await action(main, "목록");
    await visible(main, ".memo-card");
    assert.equal(await js(main, "document.querySelectorAll('.memo-card').length"), 1);

    await click(main, '[data-page="home"]');
    await click(main, '[data-page="settings"]');
    await click(main, '[data-category="dday"]');
    await click(main, '[data-option="autoSave"]');
    await visible(main, '[data-option="autoSave"][aria-checked="false"]');
    await click(main, '[data-page="home"]');
    await click(main, '[data-page="memo"]');
    await click(main, "[data-memo-add]");
    await fill(main, "textarea", "삭제할 메모");
    await text(main, "저장 안 됨");
    await click(main, "[data-memo-save]");
    await text(main, "저장 완료");
    await click(main, "[data-memo-delete]");
    await visible(main, "dialog[open]");
    await action(main, "삭제", "dialog button");
    await text(main, "1개 메모");

    await click(main, '[data-page="home"]');
    await click(main, '[data-page="calendar"]');
    await until(() => windowFor("calendar")?.isVisible(), "calendar window");
    const cal = windowFor("calendar");
    assert.equal(main.isVisible(), false);
    await visible(cal, "[data-schedule-add]");
    await click(cal, "[data-schedule-add]");
    await fill(cal, "[name=text]", "보관 일정");
    await fill(cal, "[name=description]", "상세 내용");
    await click(cal, "[name=hasTime]");
    await fill(cal, "[name=startTime]", "18:00");
    await fill(cal, "[name=dueTime]", "10:00");
    await click(cal, '[data-color="green"]');
    await click(cal, ".editor-actions [type=submit]");
    await text(cal, "시작 시간은 종료 시간보다 늦을 수 없습니다.");
    assert.equal(await js(cal, query("[name=text]") + ".value"), "보관 일정");
    await fill(cal, "[name=startTime]", "09:00");
    await click(cal, ".editor-actions [type=submit]");
    await text(cal, "보관 일정");
    await visible(cal, ".calendar-marks .todo-green");
    await text(widget, "보관 일정");
    await action(cal, "편집", ".agenda-card button");
    await fill(cal, "[name=description]", "수정된 상세");
    await click(cal, ".editor-actions [type=submit]");
    await text(cal, "수정된 상세");
    await action(cal, "세부 일정 추가", ".agenda-card button");
    await fill(cal, "[name=text]", "연결된 세부 일정");
    await fill(cal, "[name=dueTime]", "09:30");
    await click(cal, ".editor-actions [type=submit]");
    await text(cal, "연결된 세부 일정");
    await text(widget, "연결된 세부 일정");
    await click(cal, ".subtask input[type=checkbox]");
    await visible(cal, ".subtask .completed");
    await click(cal, ".subtask button");
    await until(() => js(cal, "!document.querySelector('.subtask')"), "subtask deleted");
    await click(widget, ".dday-paper-task:not(.is-subtask) .dday-row-action");
    await fill(widget, '.dday-editor [name=text]', "위젯 세부 일정");
    await click(widget, '.dday-editor [type=submit]');
    await text(widget, "위젯 세부 일정");
    await click(widget, ".dday-paper-task.is-subtask input");
    await visible(widget, ".dday-paper-task.is-subtask.is-completed");
    await click(widget, ".dday-paper-task.is-subtask .dday-row-action");
    await action(widget, "삭제", "dialog button");
    await until(async () => !(await body(widget)).includes("위젯 세부 일정"), "widget subtask deleted");
    await click(widget, ".dday-paper-task:not(.is-subtask) input");
    await visible(cal, ".agenda-card .completed");
    await click(cal, ".agenda-card input[type=checkbox]");
    await until(() => js(cal, "!document.querySelector('.agenda-card .completed')"), "schedule reopened");

    await click(cal, "[data-schedule-add]");
    await fill(cal, "[name=text]", "삭제할 일정");
    await click(cal, ".editor-actions [type=submit]");
    await text(cal, "삭제할 일정");
    await js(cal, "[...document.querySelectorAll('.agenda-card')].find(card => card.textContent.includes('삭제할 일정')).querySelectorAll('button')[1].click()");
    await visible(cal, "dialog[open]");
    await action(cal, "삭제", "dialog button");
    await until(async () => !(await body(cal)).includes("삭제할 일정"), "schedule deleted");
    await click(cal, '[data-page="home"]');
    await until(() => !windowFor("calendar") && main.isVisible(), "calendar returns to main");

    await click(main, '[data-page="settings"]');
    await click(main, '[data-category="sync"]');
    await fill(main, "[name=baseUrl]", "http://127.0.0.1:1");
    await click(main, '[data-sync-form] button[type="submit"]');
    await text(main, "동기화 기록 없음");
    await click(main, '[data-sync="test"]');
    await text(main, "서버에 연결할 수 없습니다.");
    await click(main, '[data-sync="run"]');
    await text(main, "동기화 실패");
    await click(main, '[data-page="home"]');
    await click(main, '[data-page="memo"]');
    await click(main, "[data-memo-add]");
    await fill(main, "textarea", "서버 오류 중에도 남는 초안");
    await click(main, "[data-memo-save]");
    await text(main, "서버에 연결할 수 없습니다.");
    assert.equal(await js(main, query("textarea") + ".value"), "서버 오류 중에도 남는 초안");
    await click(main, "[data-memo-delete]");
    await visible(main, "dialog[open]");
    await action(main, "삭제", "dialog button");
    await visible(main, "[data-memo-add]");
    await click(main, '[data-page="home"]');
    await click(main, '[data-page="settings"]');
    await click(main, '[data-category="sync"]');
    await fill(main, "[name=baseUrl]", process.env.PLANNER_TEST_URL);
    await click(main, '[data-sync-form] button[type="submit"]');
    await text(main, "서버 주소를 저장했습니다.");
    await click(main, '[data-sync="run"]');
    await text(main, "동기화 완료");
  }

  async function restart(main) {
    await until(() => windowFor("dday")?.isVisible(), "persisted widget setting");
    const widget = windowFor("dday");
    assert.equal(widget.isAlwaysOnTop(), true);
    await visible(widget, '.dday-pin[aria-pressed="true"]');
    await text(widget, "보관 일정");
    await text(widget, "보관 메모");
    assert.equal(await js(main, "document.documentElement.dataset.theme"), "dark");
    await click(main, '[data-page="settings"]');
    await click(main, '[data-category="sync"]');
    await visible(main, "[name=baseUrl]");
    assert.equal(await js(main, query("[name=baseUrl]") + ".value"), process.env.PLANNER_TEST_URL);
    assert.doesNotMatch(await body(main), /동기화 기록 없음/);
    await click(main, '[data-category="dday"]');
    await visible(main, '[data-option="autoSave"][aria-checked="false"]');
    const savedSettings = () => JSON.parse(fs.readFileSync(path.join(app.getPath("userData"), "planner-settings.json"), "utf8"));
    const previousSync = savedSettings().sync.lastSuccessfulSyncAt;
    await until(() => savedSettings().sync.lastSuccessfulSyncAt !== previousSync, "15-second automatic sync", 20_000);
    await click(widget, '[data-window="close"]');
    await visible(main, '[data-option="widget"][aria-checked="false"]');
  }

  async function offline(main) {
    await click(main, '[data-page="memo"]');
    await text(main, "서버에 연결할 수 없습니다.");
  }

  app.on("web-contents-created", (_event, contents) => {
    contents.on("console-message", event => {
      if (event.level === "error") console.error("Renderer:", event.message);
    });
  });
  app.whenReady().then(async () => {
    await until(() => windowFor("main")?.isVisible(), "main window");
    const main = windowFor("main");
    if (process.env.PLANNER_TEST_PHASE === "initial") await initial(main);
    else if (process.env.PLANNER_TEST_PHASE === "restart") await restart(main);
    else await offline(main);
    app.quit();
  }).catch(error => { console.error(error); app.exit(1); });
} else {
  const os = require("node:os");
  const fixture = fs.mkdtempSync(path.join(os.tmpdir(), "planner-integration-"));
  const profile = path.join(fixture, "profile"), data = path.join(fixture, "data");
  fs.mkdirSync(profile);
  fs.mkdirSync(data);
  fs.writeFileSync(path.join(profile, "theme-settings.json"), '{"darkMode":true,"systemTheme":false}');
  const electron = path.join(desktop, "node_modules", "electron", "dist", "electron.exe");
  const server = path.join(desktop, "release", "sync-server", "Planner.SyncServer.exe");

  async function startServer(url) {
    const env = { ...process.env, PLANNER_DATA_DIR: data, PLANNER_STORAGE: "Local", DOTNET_BUNDLE_EXTRACT_BASE_DIR: path.join(fixture, "bundle") };
    const child = spawn(server, ["--urls", url], { env, stdio: ["ignore", "pipe", "pipe"], windowsHide: true });
    let diagnostics = "", connectionError = "", startupError;
    for (const stream of [child.stdout, child.stderr]) stream.on("data", chunk => { diagnostics = (diagnostics + chunk).slice(-5000); });
    child.on("error", error => { startupError = error; });
    try {
      await until(async () => {
        if (startupError || child.exitCode !== null) throw startupError ?? new Error("Server exited with code " + child.exitCode);
        try { return (await fetch(url + "/health")).ok; }
        catch (error) { connectionError = String(error.cause ?? error); return false; }
      }, "server /health", 20_000);
      return child;
    } catch (error) {
      await stop(child);
      throw new Error([error.message, connectionError, diagnostics].filter(Boolean).join("\n"));
    }
  }

  async function stop(child) {
    if (child?.pid && child.exitCode === null && child.signalCode === null) {
      const closed = once(child, "exit");
      child.kill();
      await closed;
    }
  }

  async function desktopTest(url, phase) {
    const env = { ...process.env, PLANNER_TEST_PROFILE: profile, PLANNER_TEST_URL: url, PLANNER_TEST_PHASE: phase,
      PLANNER_TEST_DOWNLOAD: path.join(fixture, "downloaded-server.exe") };
    const child = spawn(electron, [__filename], { env, stdio: "inherit", windowsHide: true });
    const guard = setTimeout(() => child.kill(), 85_000);
    try {
      const [code] = await once(child, "exit");
      assert.equal(code, 0, "Electron integration phase: " + phase);
    } finally { clearTimeout(guard); }
  }

  async function contracts(url) {
    const request = async (route, method, body, headers = {}) => fetch(url + route, {
      method, ...(body && { body: JSON.stringify(body) }), headers: { "Content-Type": "application/json", ...headers },
    });
    const old = await (await request("/api/calendar-todos?date=2090-01-01", "GET")).json();
    const [legacy] = old;
    assert.equal(legacy.hasTime, true);
    assert.equal(legacy.colorKey, "blue");
    assert.equal(legacy.startTime, null);
    const route = "/api/calendar-todos/" + legacy.id;
    const timed = { date: legacy.date, text: "계약 검사", description: "확장 필드", colorKey: "pink", hasTime: true, startTime: "08:00:00", dueTime: "12:00:00" };
    assert.equal((await request(route, "PUT", timed)).status, 200);
    const response = await request(route, "PUT", { date: legacy.date, text: "구형 앱 수정", dueTime: "11:00:00" });
    const updated = await response.json();
    assert.equal(updated.startTime, "08:00:00");
    assert.equal(updated.colorKey, "pink");
    assert.equal(updated.description, "확장 필드");
    const cleared = await (await request(route, "PUT", { date: legacy.date, text: legacy.text, startTime: null })).json();
    assert.equal(cleared.startTime, null);
    const childRoute = route + "/subtasks";
    assert.equal((await request(childRoute, "POST", { text: "늦은 하위 일정", dueTime: "18:00:00" })).status, 400);
    const [parentChange, childAdd] = await Promise.all([
      request(route, "PUT", { date: legacy.date, text: "앞당긴 일정", dueTime: "09:00:00" }),
      request(childRoute, "POST", { text: "10시 하위 일정", dueTime: "10:00:00" }),
    ]);
    assert.deepEqual([parentChange.status, childAdd.status].sort(), [200, 400]);
    assert.equal((await request(route, "DELETE")).status, 204);

    const key = randomUUID();
    const headers = { "Idempotency-Key": key };
    const noteRoute = "/api/notes";
    const writes = await Promise.all([" 첫 요청\n  ", " 첫 요청\n  "].map(text => request(noteRoute, "POST", { text }, headers)));
    const notes = await Promise.all(writes.map(response => response.json()));
    assert(notes.every(note => note.id === key && note.text === " 첫 요청\n  "));
    assert.equal((await (await request(noteRoute, "GET")).json()).length, 1);
    assert.equal((await request(noteRoute + "/" + key, "DELETE")).status, 204);
  }

  (async () => {
    const probe = createServer().listen(0, "127.0.0.1");
    await once(probe, "listening");
    const url = "http://127.0.0.1:" + probe.address().port;
    await new Promise(resolve => probe.close(resolve));
    fs.writeFileSync(path.join(data, "calendar-todos.json"), JSON.stringify([{
      Id: randomUUID(), Date: "2090-01-01", Text: "Legacy", DueTime: "13:00:00", UpdatedAt: "2026-01-01T00:00:00Z",
    }]));
    let live;
    try {
      live = await startServer(url);
      await contracts(url);
      await desktopTest(url, "initial");
      await stop(live);
      live = await startServer(url);
      await desktopTest(url, "restart");
      await stop(live);
      await desktopTest(url, "offline");
      const notes = JSON.parse(fs.readFileSync(path.join(data, "notes.json"), "utf8"));
      assert.equal(notes.length, 1);
      assert.equal(notes[0].text ?? notes[0].Text, "  보관 메모\n  원문 공백  ");
      console.log("Passed API compatibility, Electron CRUD, validation, widget, and server/app restart checks.");
    } finally { await stop(live); }
  })().then(() => {
    const resolved = fs.realpathSync(fixture);
    assert.equal(path.dirname(resolved), fs.realpathSync(os.tmpdir()));
    assert.match(path.basename(resolved), /^planner-integration-[a-z0-9]+$/i);
    fs.rmSync(resolved, { recursive: true, force: true });
  }).catch(error => {
    console.error(error);
    console.error("Integration fixture retained at " + fixture);
    process.exitCode = 1;
  });
}
