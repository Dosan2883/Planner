import "./style.css";
import "./pixels.css";
import "./connection.css";
import "./dday.css";
import { DdayView } from "./ddayView";
import type { WindowKind } from "../shared/bridge";
import type { ApiResult, CalendarTodoDto, NoteDto, PlannerSettings } from "../shared/contracts";
import { defaultThemeSettings } from "../shared/theme";
import type { Page } from "../shared/page";
import { CalendarView, ddayLine, ddayList } from "./calendarView";
import { button, dateKey, element } from "./dom";
import { NotesView } from "./notesView";
import { SettingsView } from "./settingsView";

const api = window.plannerWindow;
const parameter = new URLSearchParams(window.location.search).get("window");
const kind: WindowKind = parameter === "calendar" || parameter === "dday" ? parameter : "main";
const sizes = { main: { width: 529, height: 737 }, calendar: { width: 1124, height: 737 }, dday: { width: 320, height: 470 } };
const { width, height } = sizes[kind];
const viewport = document.querySelector<HTMLElement>("#viewport")!;
const scene = document.querySelector<HTMLElement>("#scene")!;
const controlsOverlay = document.querySelector<HTMLElement>("#window-controls-overlay")!;
let currentPage: Page = "home";
let settings: PlannerSettings | undefined;
let theme = defaultThemeSettings;
let previewTodos: ApiResult<CalendarTodoDto[]> | undefined;
let previewNotes: ApiResult<NoteDto[]> | undefined;
let previewTodoRequest = 0;
let previewNoteRequest = 0;
let navigating = false;

const systemTheme = window.matchMedia("(prefers-color-scheme: dark)");
const darkAssets: Record<string, string> = {
  "dday-dot-blue": "dday-dark-dot-blue", "dday-dot-green": "dday-dark-dot-green",
  "current-modal-close": "current-dark-modal-close",
  ...Object.fromEntries(["blue", "orange", "green", "purple", "pink"].map(color => [`current-swatch-${color}`, `current-dark-swatch-${color}`])),
  "current-home-calendar": "current-dark-home-calendar", "current-home-memo": "current-dark-home-memo",
  "current-home-settings": "current-dark-home-settings", "current-home-empty": "current-dark-home-empty", "current-home-controls": "current-dark-home-controls",
  "figma-home-gear": "dark-home-gear", "figma-back": "dark-back", "figma-chevron-right": "dark-chevron-right",
};

function applyTheme(): void {
  const dark = theme.systemTheme ? systemTheme.matches : theme.darkMode;
  document.documentElement.dataset.theme = dark ? "dark" : "light";
  document.querySelector('meta[name="theme-color"]')?.setAttribute("content", dark ? "#191919" : "#ffffff");
  document.querySelectorAll<HTMLImageElement>("img[data-theme-asset]").forEach(img => {
    const original = img.dataset.themeAsset!;
    img.src = `./assets/${dark ? darkAssets[original] : original}.svg`;
  });
}

function image(name: string, className = ""): string {
  const dark = theme.systemTheme ? systemTheme.matches : theme.darkMode;
  const themed = darkAssets[name];
  return `<img class="${className}" ${themed ? `data-theme-asset="${name}"` : ""} src="./assets/${dark && themed ? themed : name}.svg" alt="" draggable="false" />`;
}

function controls(): string {
  return `<div class="window-controls" aria-label="창 제어">${image("current-home-controls", "controls-art")}
    <button class="minimize-control" data-window="minimize" aria-label="최소화"><span></span></button>
    <button class="maximize-control" data-window="maximize" aria-label="최대화"></button>
    <button class="close-control" data-window="close" aria-label="닫기">${image("home-close2", "close-diagonal")}${image("home-close2", "close-diagonal reverse")}</button>
  </div>`;
}

controlsOverlay.innerHTML = controls();
if (kind === "dday") controlsOverlay.hidden = true;

function header(): string { return `<header class="app-header"><strong>D-DAY Planner</strong></header><div class="app-divider"></div>`; }


const settingsView = new SettingsView(image);
const notesView = new NotesView(() => settings);
const calendarView = new CalendarView(() => settings, image);
const ddayView = new DdayView(image);

function homeMarkup(): string {
  return `<div class="home-page">${header()}<button class="home-settings" data-page="settings" aria-label="설정">${image("current-home-settings")}</button><main class="home-content">
    <section class="home-summary"><h1>다가오는 D-DAY</h1><div class="home-summary-content" data-preview-todos></div></section>
    <div class="home-tiles">
      <button class="home-tile calendar-tile" data-page="calendar">${image("current-home-calendar")}<span>캘린더</span></button>
      <button class="home-tile memo-tile" data-page="memo">${image("current-home-memo")}<span>메모</span></button>
    </div>
  </main></div>`;
}

function render(page: Page): void {
  settingsView.unmount();
  notesView.unmount();
  currentPage = page;
  if (kind === "main") {
    scene.className = "scene " + page + "-scene";
    if (page === "home") {
      scene.innerHTML = homeMarkup();
      renderPreviewTodos();
      void refreshPreviewTodos();
    } else if (page === "memo") {
      scene.innerHTML = `<div class="memo-page">${header()}<main class="memo-content">
        <button class="back-button" data-page="home" aria-label="뒤로">${image("figma-back")}</button><section class="memo-body"></section></main></div>`;
      notesView.mount(scene.querySelector(".memo-body")!);
    } else if (page === "settings") {
      scene.innerHTML = `<div class="settings-page">${header()}<main class="settings-layout"></main></div>`;
      settingsView.mount(scene.querySelector(".settings-layout")!);
    }
  } else if (kind === "calendar") {
    scene.className = "scene calendar-scene";
    viewport.classList.add("calendar-viewport");
    scene.innerHTML = `<div class="calendar-page">${header()}<main class="calendar-content"></main></div>`;
    calendarView.mount(scene.querySelector(".calendar-content")!);
  } else {
    scene.className = "scene dday-scene";
    ddayView.mount(scene);
    renderPreviewTodos();
    renderPreviewNotes();
    void refreshPreviewTodos();
    void refreshPreviewNotes();
  }
  applyTheme();
  fitScene();
}

function fitScene(): void {
  const scale = Math.min(1, viewport.clientWidth / width, viewport.clientHeight / height);
  const layout = `position:absolute;left:50%;top:50%;width:${width}px;height:${height}px;transform:translate(-50%,-50%) scale(${scale})`;
  scene.style.cssText = layout;
  controlsOverlay.style.cssText = layout + ";pointer-events:none";
}

function showCollectionError<T>(panel: Element, result: ApiResult<T[]> | undefined, reload: () => void): boolean {
  if (result?.ok) return false;
  panel.append(element("p", result?.message ?? "불러오는 중입니다."));
  if (result) panel.append(button("다시 시도", reload));
  return true;
}

function renderPreviewTodos(): void {
  if (kind === "dday") {
    ddayView.todos(previewTodos, settings?.calendar.showPast ?? true, () => { void refreshPreviewTodos(); });
    return;
  }
  const panel = scene.querySelector("[data-preview-todos]");
  if (!panel) return;
  panel.replaceChildren();
  if (showCollectionError(panel, previewTodos, () => { void refreshPreviewTodos(); }) || !previewTodos?.ok) return;
  const todos = ddayList(previewTodos.value, false);
  if (!todos.length) {
    {
      const empty = element("div", "", "home-empty-illustration");
      empty.innerHTML = image("current-home-empty");
      panel.append(empty);
    }
    panel.append(element("p", "다가오는 일정이 없습니다."));
    return;
  }
  for (const todo of todos.slice(0, 3)) {
    const group = element("div", "", "dday-group");
    group.append(ddayLine(todo));
    panel.append(group);
  }
}

function renderPreviewNotes(): void {
  if (kind === "dday") {
    ddayView.notes(previewNotes, () => { void refreshPreviewNotes(); });
    return;
  }

}

async function refreshPreviewTodos(snapshot?: ApiResult<CalendarTodoDto[]>): Promise<void> {
  if (kind === "calendar" || (kind === "main" && currentPage !== "home")) return;
  const request = ++previewTodoRequest;
  let result: ApiResult<CalendarTodoDto[]>;
  try { result = snapshot ?? await api.todos.list(); }
  catch { result = { ok: false, kind: "network", message: "일정을 불러오지 못했습니다." }; }
  if (request !== previewTodoRequest) return;
  previewTodos = result;
  renderPreviewTodos();
}

async function refreshPreviewNotes(snapshot?: ApiResult<NoteDto[]>): Promise<void> {
  if (kind !== "dday") return;
  const request = ++previewNoteRequest;
  let result: ApiResult<NoteDto[]>;
  try { result = snapshot ?? await api.notes.list(); }
  catch { result = { ok: false, kind: "network", message: "메모를 불러오지 못했습니다." }; }
  if (request !== previewNoteRequest) return;
  previewNotes = result;
  renderPreviewNotes();
}

function applySettings(value: PlannerSettings): void {
  const previous = settings;
  const addressChanged = !!previous && previous.sync.baseUrl !== value.sync.baseUrl;
  settings = value;
  ddayView.settingsChanged(value.widget.alwaysOnTop);
  theme = value.theme;
  applyTheme();
  settingsView.update(value);
  notesView.settingsChanged(previous);
  if (kind === "calendar" && (addressChanged || previous?.calendar.weekStartsOn !== value.calendar.weekStartsOn ||
    previous.calendar.showPast !== value.calendar.showPast)) calendarView.settingsChanged(addressChanged);
  if (addressChanged) {
    previewTodos = previewNotes = undefined;
    previewTodoRequest++;
    previewNoteRequest++;
    renderPreviewTodos();
    renderPreviewNotes();
    void refreshPreviewTodos();
    void refreshPreviewNotes();
  } else if (previous?.calendar.showPast !== value.calendar.showPast) renderPreviewTodos();
}

async function navigate(page: Page): Promise<void> {
  if (navigating) return;
  if (kind === "calendar") { api.navigate("home"); return; }
  if (kind !== "main" || page === currentPage) return;
  navigating = true;
  try {
    if (currentPage === "memo" && !await notesView.leaveEditor()) return;
    if (page === "calendar") api.navigate(page);
    else render(page);
  } finally { navigating = false; }
}

document.body.addEventListener("click", event => {
  if (!(event.target instanceof Element)) return;
  const page = event.target.closest<HTMLElement>("[data-page]")?.dataset.page;
  if (page === "home" || page === "memo" || page === "settings" || page === "calendar") void navigate(page);
  const control = event.target.closest<HTMLElement>("[data-window]")?.dataset.window;
  if (control === "minimize") api.minimize();
  if (control === "maximize") api.toggleMaximize();
  if (control === "close") api.close();
});

let draggingPointer: number | null = null;
viewport.addEventListener("pointerdown", (event) => {
  if (event.button !== 0 || event.clientY > (kind === "dday" ? 60 : 44) || (event.target instanceof Element && event.target.closest("button"))) return;
  draggingPointer = event.pointerId; viewport.setPointerCapture(event.pointerId);
  api.startWindowDrag(event.screenX, event.screenY);
});
viewport.addEventListener("pointermove", (event) => { if (draggingPointer === event.pointerId) api.moveWindowDrag(event.screenX, event.screenY); });
function stopWindowDrag(event: PointerEvent): void { if (draggingPointer !== event.pointerId) return; draggingPointer = null; api.endWindowDrag(); if (viewport.hasPointerCapture(event.pointerId)) viewport.releasePointerCapture(event.pointerId); }
viewport.addEventListener("pointerup", stopWindowDrag); viewport.addEventListener("pointercancel", stopWindowDrag);
window.addEventListener("resize", fitScene);
window.addEventListener("keydown", event => {
  if (event.key !== "Escape" || document.querySelector("dialog[open]")) return;
  if (calendarView.isEditing()) calendarView.closeEditor();
  else if (notesView.isEditing()) void notesView.leaveEditor();
  else if (kind === "dday") api.close();
  else void navigate("home");
});
window.addEventListener("beforeunload", event => {
  if (!notesView.hasUnsaved() && !calendarView.hasUnsaved()) return;
  event.preventDefault();
  event.returnValue = "";
});
systemTheme.addEventListener("change", () => { if (theme.systemTheme) applyTheme(); });
const unsubscribeSettings = api.settings.onChange(applySettings);
const unsubscribeDevices = api.devices.onChange(message => {
  settingsView.connectionChanged(message);
  const error = message ? { ok: false as const, kind: "unauthorized" as const, message } : undefined;
  notesView.resetConnection(error);
  if (kind === "calendar") calendarView.resetConnection(error);
  previewTodoRequest++;
  previewNoteRequest++;
  previewTodos = previewNotes = error;
  renderPreviewTodos();
  renderPreviewNotes();
  if (!error) {
    void notesView.refresh();
    if (kind === "calendar") calendarView.refresh();
    void refreshPreviewTodos();
    void refreshPreviewNotes();
  }
});
const unsubscribeData = api.onDataChange(change => {
  if (change === "notes") {
    void notesView.refresh();
    void refreshPreviewNotes();
  } else {
    if (kind === "calendar") calendarView.refresh();
    void refreshPreviewTodos();
  }
});
const unsubscribeSync = api.sync.onUpdate(result => {
  settingsView.syncUpdated(result);
  const notes = result.changedDuringSync?.includes("notes") ? undefined : result.notes;
  const todos = result.changedDuringSync?.includes("todos") ? undefined : result.todos;
  void notesView.refresh(notes);
  void refreshPreviewNotes(notes);
  if (kind === "calendar") calendarView.refresh(todos);
  void refreshPreviewTodos(todos);
});
void api.settings.get().then(info => {
  settingsView.initialize(info);
  applySettings(info.value);
}).catch(() => { settingsView.showError("설정을 불러오지 못했습니다."); });

let today = dateKey(new Date());
const dateTimer = setInterval(() => {
  const next = dateKey(new Date());
  if (today === next) return;
  today = next;
  if (kind === "calendar") calendarView.settingsChanged(false);
  renderPreviewTodos();
}, 60_000);
window.addEventListener("pagehide", () => {
  clearInterval(dateTimer);
  unsubscribeSettings(); unsubscribeDevices(); unsubscribeData(); unsubscribeSync();
  settingsView.unmount(); notesView.unmount();
}, { once: true });
render(kind === "calendar" ? "calendar" : "home");
