import { app, BrowserWindow, dialog, screen, type IpcMainEvent, type IpcMainInvokeEvent, type Rectangle } from "electron";
import path from "node:path";
import { pathToFileURL } from "node:url";
import type { WindowKind } from "../shared/bridge";
import type { PlannerSettings } from "../shared/contracts";

const indexFile = path.join(__dirname, "../../dist/index.html");
const indexUrl = pathToFileURL(indexFile).href;
const sizes = {
  main: { width: 529, height: 737 },
  calendar: { width: 1124, height: 737 },
  dday: { width: 320, height: 470 },
};
type Position = { x: number; y: number };

function boundsFor(kind: WindowKind, area: Rectangle, center: Position): Rectangle {
  const size = sizes[kind];
  const scale = Math.min(1, area.width / size.width, area.height / size.height);
  const width = Math.round(size.width * scale), height = Math.round(size.height * scale);
  const x = Math.min(Math.max(center.x - width / 2, area.x), area.x + area.width - width);
  const y = Math.min(Math.max(center.y - height / 2, area.y), area.y + area.height - height);
  return { x: Math.round(x), y: Math.round(y), width, height };
}

export class WindowManager {
  private readonly windows = new Map<WindowKind, BrowserWindow>();
  private readonly drags = new Map<number, { pointer: Position; window: Position }>();
  quitting = false;

  constructor(private readonly widgetClosed: () => void, private readonly widgetMoved: (position: Position) => void) {}

  caller(event: IpcMainEvent | IpcMainInvokeEvent): BrowserWindow | undefined {
    const frame = event.senderFrame;
    if (!frame || frame !== event.sender.mainFrame) return undefined;
    for (const [kind, window] of this.windows) {
      if (window.webContents === event.sender && frame.url === this.url(kind)) return window;
    }
    return undefined;
  }

  private url(kind: WindowKind): string {
    return indexUrl + (kind === "main" ? "" : "?window=" + kind);
  }

  createMain(): void {
    if (this.windows.has("main")) return;
    this.create("main");
  }

  showApp(): void {
    this.createMain();
    const window = this.windows.get("calendar") ?? this.windows.get("main");
    if (!window) return;
    if (window.isMinimized()) window.restore();
    window.show();
    window.focus();
  }

  openCalendar(): void {
    const existing = this.windows.get("calendar");
    if (existing) {
      if (existing.isVisible()) existing.focus();
      return;
    }
    this.create("calendar");
  }

  setWidget(settings: PlannerSettings["widget"]): void {
    if (settings.visible) {
      if (!this.windows.has("dday")) this.create("dday", settings.position);
      this.windows.get("dday")?.setAlwaysOnTop(settings.alwaysOnTop);
    } else {
      this.windows.get("dday")?.destroy();
    }
  }

  broadcast(channel: string, value: unknown): void {
    for (const window of this.windows.values()) {
      if (!window.isDestroyed() && window.webContents.getURL()) window.webContents.send(channel, value);
    }
  }

  dragStart(window: BrowserWindow, x: unknown, y: unknown): void {
    if (!validPoint(x, y)) return;
    const [windowX, windowY] = window.getPosition();
    this.drags.set(window.id, { pointer: { x: x as number, y: y as number }, window: { x: windowX, y: windowY } });
  }

  dragMove(window: BrowserWindow, x: unknown, y: unknown): void {
    const drag = this.drags.get(window.id);
    if (!drag || !validPoint(x, y) || window.isMaximized()) return;
    const targetX = drag.window.x + Number(x) - drag.pointer.x;
    const targetY = drag.window.y + Number(y) - drag.pointer.y;
    const { width, height } = window.getBounds();
    const area = screen.getDisplayNearestPoint({ x: Number(x), y: Number(y) }).workArea;
    const clampedX = Math.max(area.x - width + 60, Math.min(targetX, area.x + area.width - 60));
    const clampedY = Math.max(area.y, Math.min(targetY, area.y + area.height - 40));
    window.setPosition(Math.round(clampedX), Math.round(clampedY));
  }

  dragEnd(window: BrowserWindow): void { this.drags.delete(window.id); }

  repositionWidget(): void {
    const widget = this.windows.get("dday");
    if (!widget) return;
    const { x, y, width, height } = widget.getBounds();
    const area = screen.getDisplayMatching(widget.getBounds()).workArea;
    widget.setBounds(boundsFor("dday", area, { x: x + width / 2, y: y + height / 2 }));
  }

  private create(kind: WindowKind, position?: Position | null): void {
    const foreground = BrowserWindow.getFocusedWindow() ?? this.windows.get("main");
    const display = foreground ? screen.getDisplayMatching(foreground.getBounds()) : screen.getDisplayNearestPoint(screen.getCursorScreenPoint());
    const area = kind === "dday" && position ? screen.getDisplayNearestPoint(position).workArea : display.workArea;
    const size = sizes[kind];
    const center = kind === "dday"
      ? position ? { x: position.x + size.width / 2, y: position.y + size.height / 2 }
        : { x: area.x + area.width - size.width / 2 - 16, y: area.y + size.height / 2 + 16 }
      : { x: area.x + area.width / 2, y: area.y + area.height / 2 };
    const window = new BrowserWindow({
      ...boundsFor(kind, area, center),
      useContentSize: true, show: false, frame: false, transparent: true, backgroundColor: "#00000000",
      resizable: kind !== "dday", maximizable: kind !== "dday", title: kind === "dday" ? "D-DAY 메모" : "D - DAY Planner",
      webPreferences: { preload: path.join(__dirname, "preload.js"), contextIsolation: true, nodeIntegration: false, sandbox: true },
    });
    this.windows.set(kind, window);
    window.webContents.on("will-navigate", event => event.preventDefault());
    window.webContents.on("will-redirect", event => event.preventDefault());
    window.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
    window.webContents.on("will-prevent-unload", event => {
      const choice = dialog.showMessageBoxSync(window, {
        type: "question", buttons: ["편집 계속", "저장하지 않고 닫기"], defaultId: 0, cancelId: 0,
        message: "저장되지 않은 변경이 있습니다.",
      });
      if (choice === 1) event.preventDefault();
      else this.quitting = false;
    });
    window.once("ready-to-show", () => {
      if (kind === "calendar") this.windows.get("main")?.hide();
      if (kind === "dday") window.showInactive();
      else window.show();
    });
    const id = window.id;
    if (kind === "dday") {
      window.on("move", () => {
        const [x, y] = window.getPosition();
        this.widgetMoved({ x, y });
      });
      window.on("close", () => { if (!this.quitting) this.widgetClosed(); });
    }
    window.on("closed", () => {
      this.windows.delete(kind);
      this.drags.delete(id);
      if (kind === "calendar" && !this.quitting) this.windows.get("main")?.show();
      if (kind === "main" && !this.quitting && process.platform !== "darwin") app.quit();
    });
    void window.loadFile(indexFile, kind === "main" ? {} : { query: { window: kind } }).catch(error => {
      console.error("Planner window load failed", error);
      if (!window.isDestroyed()) window.destroy();
    });
  }
}

function validPoint(x: unknown, y: unknown): boolean {
  return typeof x === "number" && Number.isFinite(x) && Math.abs(x) < 100_000
    && typeof y === "number" && Number.isFinite(y) && Math.abs(y) < 100_000;
}
