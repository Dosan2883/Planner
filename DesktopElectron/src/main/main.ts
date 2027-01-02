import { app, BrowserWindow, dialog, ipcMain, screen, session, type IpcMainInvokeEvent } from "electron";
import { randomUUID } from "node:crypto";
import fs from "node:fs/promises";
import path from "node:path";
import type { ApiResult, CalendarTodoDto, DataKind, NoteDto, SyncOutcome } from "../shared/contracts";
import { ApiClient, failure, hasText, isDate, isHealth, isId, isNote, isNotes, isSaveSubtask, isSaveTodo, isTodo, isTodos, noContent, normalizeBaseUrl, success } from "./api";
import { DeviceTokenStore } from "./auth";
import { DeviceManager } from "./devices";
import { SettingsStore, applySettingsPatch, loadDefaultBaseUrl } from "./settings";
import { WindowManager } from "./windows";

let settings: SettingsStore;
let auth: DeviceTokenStore;
let devices: DeviceManager;
const windows = new WindowManager(
  () => { saveWidget(false); },
  position => {
    pendingWidgetPosition = position;
    clearTimeout(positionTimer);
    positionTimer = setTimeout(() => { if (settings.value.widget.visible) saveWidget(true); }, 300);
  },
);
let positionTimer: ReturnType<typeof setTimeout> | undefined;
let pendingWidgetPosition: { x: number; y: number } | undefined;
let syncTimer: ReturnType<typeof setInterval> | undefined;
let activeSync: { address: string; promise: Promise<SyncOutcome> } | undefined;
let addressVersion = 0;
const dataRevision = { notes: 0, todos: 0 };

function saveInternal(value: SettingsStore["value"]): boolean {
  try {
    settings.save(value);
    windows.broadcast("planner:settings:change", value);
    return true;
  } catch (error) {
    console.error("Planner settings write failed", error);
    return false;
  }
}

function saveWidget(visible: boolean): void {
  clearTimeout(positionTimer);
  const value = settings.value;
  const position = pendingWidgetPosition ?? value.widget.position;
  if (saveInternal({ ...value, widget: { ...value.widget, visible, position } })) pendingWidgetPosition = undefined;
}

function client(): ApiClient {
  const origin = settings.value.sync.baseUrl;
  const token = auth.forOrigin(origin)?.deviceToken;
  const version = addressVersion;
  return new ApiClient(origin, token, token ? () => {
    if (version !== addressVersion) return;
    try { auth.clear(); } finally { resetConnection("기기 연결이 해제되었습니다. 설정에서 다시 연결해 주세요."); }
  } : undefined, () => version === addressVersion);
}

function resetConnection(message?: string): void {
  addressVersion++;
  devices?.reset();
  activeSync = undefined;
  notesSnapshot = undefined;
  todosSnapshot = undefined;
  const value = settings.value;
  if (value.sync.lastSuccessfulSyncAt) saveInternal({ ...value, sync: { ...value.sync, lastSuccessfulSyncAt: null } });
  setSyncTimer();
  windows.broadcast("planner:devices:change", message);
}
const invalid = () => failure("validation", "입력값을 확인해 주세요.");
const addressChanged = () => failure("network", "서버 주소가 변경되었습니다. 다시 시도해 주세요.");
const notesPath = "/api/notes";
const todosPath = "/api/calendar-todos";
type Snapshot<T> = { cursor: string; items: T[] };
let notesSnapshot: Snapshot<NoteDto> | undefined;
let todosSnapshot: Snapshot<CalendarTodoDto> | undefined;

async function readChanges<T extends NoteDto>(api: ApiClient, path: string,
  validate: (value: unknown) => value is T[], snapshot: Snapshot<T> | undefined,
  store: (value: Snapshot<T> | undefined) => void,
  order: (a: T, b: T) => number): Promise<ApiResult<T[]>> {
  const version = addressVersion;
  // The server retains tombstones for 30 days. Refresh the full snapshot before that window lapses.
  const prior = snapshot && Date.now() - Date.parse(snapshot.cursor) < 29 * 86_400_000 ? snapshot : undefined;
  let cursor: string | undefined;
  const result = await api.request("GET", path + (prior ? "?updatedAfter=" + encodeURIComponent(prior.cursor) : ""),
    validate, undefined, undefined, undefined, next => { cursor = next; });
  if (version !== addressVersion || !result.ok) return result;
  const merged = new Map(prior?.items.map(item => [item.id, item]));
  for (const item of result.value) {
    if (item.deletedAt) merged.delete(item.id);
    else merged.set(item.id, item);
  }
  const items = [...merged.values()].sort(order);
  store(cursor ? { cursor, items } : undefined);
  return success(items);
}

async function mutate<T>(kind: DataKind, run: (api: ApiClient) => Promise<ApiResult<T>>): Promise<ApiResult<T>> {
  const version = addressVersion;
  const result = await run(client());
  if (version !== addressVersion) return result.ok ? addressChanged() : result;
  if (result.ok) {
    dataRevision[kind]++;
    windows.broadcast("planner:data:change", kind);
  }
  return result;
}

const newestFirst = (a: NoteDto, b: NoteDto) => Date.parse(b.updatedAt) - Date.parse(a.updatedAt);

function runSync(): Promise<SyncOutcome> {
  const address = settings.value.sync.baseUrl;
  if (activeSync?.address === address) return activeSync.promise;
  const api = client();
  const version = addressVersion;
  const revisions = { ...dataRevision };
  const promise = (async () => {
    const [notes, todos] = await Promise.all([
      readChanges(api, notesPath, isNotes, notesSnapshot, snapshot => { notesSnapshot = snapshot; }, newestFirst),
      readChanges(api, todosPath, isTodos, todosSnapshot, snapshot => { todosSnapshot = snapshot; },
        (a, b) => a.date.localeCompare(b.date) || newestFirst(a, b)),
    ]);
    if (version !== addressVersion) {
      return { notes: addressChanged(), todos: addressChanged(), lastSuccessfulSyncAt: settings.value.sync.lastSuccessfulSyncAt };
    }
    let persistenceError: string | undefined;
    if (notes.ok && todos.ok) {
      const value = settings.value;
      const saved = saveInternal({ ...value, sync: { ...value.sync, lastSuccessfulSyncAt: new Date().toISOString() } });
      if (!saved) persistenceError = "동기화 시간을 설정 파일에 저장하지 못했습니다.";
    }
    const changedDuringSync = (["notes", "todos"] as const).filter(kind => revisions[kind] !== dataRevision[kind]);
    const outcome = { notes, todos, lastSuccessfulSyncAt: settings.value.sync.lastSuccessfulSyncAt, persistenceError, changedDuringSync };
    windows.broadcast("planner:sync:update", outcome);
    return outcome;
  })().finally(() => { if (activeSync?.promise === promise) activeSync = undefined; });
  activeSync = { address, promise };
  return promise;
}

function setSyncTimer(): void {
  clearInterval(syncTimer);
  if (settings.value.sync.automatic && (!settings.value.sync.baseUrl.startsWith("https://")
      || auth.forOrigin(settings.value.sync.baseUrl))) syncTimer = setInterval(() => { void runSync(); }, 15_000);
}

type IpcHandler = (window: BrowserWindow, ...args: unknown[]) => unknown;
function handle(channel: string, handler: IpcHandler): void {
  ipcMain.handle("planner:" + channel, (event: IpcMainInvokeEvent, ...args: unknown[]) => {
    const window = windows.caller(event);
    if (!window) throw new Error("Planner IPC caller is not an app window");
    return handler(window, ...args);
  });
}

function listen(channel: string, handler: IpcHandler): void {
  ipcMain.on("planner:" + channel, (event, ...args: unknown[]) => {
    const window = windows.caller(event);
    if (window) handler(window, ...args);
  });
}

handle("settings:get", () => ({ value: settings.value, warning: settings.warning, startupAvailable: app.isPackaged && process.platform === "win32", version: app.getVersion() }));
handle("settings:update", (_window, patch) => {
  const previous = settings.value;
  const next = applySettingsPatch(previous, patch);
  if (!next) return failure("validation", "서버 주소 또는 설정값을 확인해 주세요.");
  if (!next.widget.visible && pendingWidgetPosition) next.widget.position = pendingWidgetPosition;
  const startupChanged = next.startup.enabled !== previous.startup.enabled;
  if (startupChanged && (!app.isPackaged || process.platform !== "win32")) {
    return failure("validation", "자동 시작은 설치된 Windows 앱에서 설정할 수 있습니다.");
  }
  try {
    if (startupChanged) app.setLoginItemSettings({ openAtLogin: next.startup.enabled });
    if (!saveInternal(next)) throw new Error("Settings write failed");
  } catch {
    if (startupChanged) {
      try { app.setLoginItemSettings({ openAtLogin: previous.startup.enabled }); }
      catch (error) { console.error("Planner startup setting rollback failed", error); }
    }
    return failure("storage", "설정을 저장하지 못했습니다.");
  }
  if (next.sync.automatic !== previous.sync.automatic) setSyncTimer();
  if (next.sync.baseUrl !== previous.sync.baseUrl) resetConnection();
  if (next.widget.visible !== previous.widget.visible || next.widget.alwaysOnTop !== previous.widget.alwaysOnTop) {
    if (!next.widget.visible) {
      clearTimeout(positionTimer);
      pendingWidgetPosition = undefined;
    }
    windows.setWidget(next.widget);
  }
  return success(next);
});

handle("sync:test", (_window, address) => {
  const origin = normalizeBaseUrl(address);
  return origin ? new ApiClient(origin).request("GET", "/health", isHealth) : invalid();
});
handle("sync:run", () => runSync());
handle("devices:run", (_window, input) => devices.run(input));
handle("sync:download", async window => {
  const file = "Planner.SyncServer.exe";
  const source = app.isPackaged
    ? path.join(process.resourcesPath, "sync-server", file)
    : path.join(app.getAppPath(), "release", "sync-server", file);
  try { await fs.access(source); }
  catch { return failure("missing", "이 앱에 동기화 서버 배포 파일이 없습니다."); }
  try {
    const result = await dialog.showSaveDialog(window, { title: "동기화 서버 앱 저장", defaultPath: path.join(app.getPath("downloads"), file), filters: [{ name: "서버 앱", extensions: ["exe"] }] });
    if (result.canceled || !result.filePath) return success(false);
    if (path.resolve(result.filePath).toLowerCase() !== path.resolve(source).toLowerCase()) await fs.copyFile(source, result.filePath);
    return success(true);
  } catch { return failure("storage", "서버 앱 파일을 저장하지 못했습니다."); }
});

handle("notes:list", () => client().request("GET", notesPath, isNotes));
handle("notes:create", (_window, text, requestId) => hasText(text) && isId(requestId)
  ? mutate("notes", api => api.request("POST", notesPath, isNote, { text }, requestId)) : invalid());
handle("notes:update", (_window, id, text, version) => isId(id) && hasText(text)
  ? mutate("notes", api => api.request("PUT", notesPath + "/" + id, isNote, { text }, undefined, version)) : invalid());
handle("notes:remove", (_window, id, version) => isId(id)
  ? mutate("notes", api => api.request("DELETE", notesPath + "/" + id, noContent, undefined, undefined, version)) : invalid());

handle("todos:list", (_window, date) => date === undefined || isDate(date)
  ? client().request("GET", todosPath + (date ? "?date=" + date : ""), isTodos) : invalid());
handle("todos:create", (_window, input, requestId) => isSaveTodo(input)
  ? mutate("todos", api => api.request("POST", todosPath, isTodo, input, isId(requestId) ? requestId : randomUUID())) : invalid());
handle("todos:update", (_window, id, input, version) => isId(id) && isSaveTodo(input)
  ? mutate("todos", api => api.request("PUT", todosPath + "/" + id, isTodo, input, undefined, version)) : invalid());
handle("todos:complete", (_window, id, isCompleted, version) => isId(id) && typeof isCompleted === "boolean"
  ? mutate("todos", api => api.request("PUT", todosPath + "/" + id + "/completion", isTodo, { isCompleted }, undefined, version)) : invalid());
handle("todos:remove", (_window, id, version) => isId(id)
  ? mutate("todos", api => api.request("DELETE", todosPath + "/" + id, noContent, undefined, undefined, version)) : invalid());
handle("todos:add-subtask", (_window, id, input, requestId) => isId(id) && isSaveSubtask(input)
  ? mutate("todos", api => api.request("POST", todosPath + "/" + id + "/subtasks", isTodo, input, isId(requestId) ? requestId : randomUUID())) : invalid());
handle("todos:complete-subtask", (_window, id, subtaskId, isCompleted, version) => isId(id) && isId(subtaskId) && typeof isCompleted === "boolean"
  ? mutate("todos", api => api.request("PUT", todosPath + "/" + id + "/subtasks/" + subtaskId + "/completion", isTodo, { isCompleted }, undefined, version)) : invalid());
handle("todos:remove-subtask", (_window, id, subtaskId, version) => isId(id) && isId(subtaskId)
  ? mutate("todos", api => api.request("DELETE", todosPath + "/" + id + "/subtasks/" + subtaskId, noContent, undefined, undefined, version)) : invalid());

listen("navigate", (window, page) => {
  if (page === "home" && window.webContents.getURL().endsWith("?window=dday")) windows.showApp();
  if (page === "calendar" && !window.webContents.getURL().endsWith("?window=calendar")) windows.openCalendar();
  if (page === "home" && window.webContents.getURL().endsWith("?window=calendar")) window.close();
});
listen("minimize", window => window.minimize());
listen("toggle-maximize", window => {
  if (!window.isMaximizable()) return;
  if (window.isMaximized()) window.unmaximize();
  else window.maximize();
});
listen("close", window => window.close());
listen("drag-start", (window, x, y) => windows.dragStart(window, x, y));
listen("drag-move", (window, x, y) => windows.dragMove(window, x, y));
listen("drag-end", window => windows.dragEnd(window));

if (!app.requestSingleInstanceLock()) app.quit();
else {
  app.whenReady().then(() => {
    session.defaultSession.setPermissionRequestHandler((_contents, _permission, callback) => callback(false));
    session.defaultSession.setPermissionCheckHandler(() => false);
    settings = new SettingsStore(app.getPath("userData"), loadDefaultBaseUrl(app.getAppPath()));
    auth = new DeviceTokenStore(app.getPath("userData"));
    devices = new DeviceManager(auth, () => settings.value.sync.baseUrl, client, resetConnection);
    windows.createMain();
    windows.setWidget(settings.value.widget);
    setSyncTimer();
    screen.on("display-removed", () => windows.repositionWidget());
    screen.on("display-metrics-changed", () => windows.repositionWidget());
  });
  app.on("before-quit", () => {
    windows.quitting = true;
    if (settings?.value.widget.visible && pendingWidgetPosition) saveWidget(true);
    clearInterval(syncTimer);
    clearTimeout(positionTimer);
  });
  app.on("activate", () => { if (!BrowserWindow.getAllWindows().length) windows.createMain(); });
  app.on("second-instance", () => {
    windows.showApp();
  });
  app.on("window-all-closed", () => { if (process.platform !== "darwin") app.quit(); });
}
