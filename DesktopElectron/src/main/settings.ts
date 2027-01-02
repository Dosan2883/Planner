import fs from "node:fs";
import path from "node:path";
import { defaultBaseUrl, type PlannerSettings } from "../shared/contracts";
import { defaultThemeSettings } from "../shared/theme";
import { isTimestamp, normalizeBaseUrl, record } from "./api";

const bool = (value: unknown, fallback: boolean) => typeof value === "boolean" ? value : fallback;
const object = (value: unknown) => record(value) ? value : {};
const position = (value: unknown): PlannerSettings["widget"]["position"] =>
  record(value) && typeof value.x === "number" && typeof value.y === "number" &&
  Number.isSafeInteger(value.x) && Number.isSafeInteger(value.y) ? { x: value.x, y: value.y } : null;

function defaults(baseUrl: string = defaultBaseUrl): PlannerSettings {
  return {
    theme: { ...defaultThemeSettings },
    calendar: { weekStartsOn: 0, showPast: true },
    memo: { autoSave: true, confirmDelete: true },
    sync: { baseUrl, automatic: true, lastSuccessfulSyncAt: null },
    widget: { visible: false, alwaysOnTop: false, position: null },
    startup: { enabled: false },
  };
}

function parse(value: Record<string, unknown>, fallbackBaseUrl: string = defaultBaseUrl): PlannerSettings {
  const theme = object(value.theme), calendar = object(value.calendar), memo = object(value.memo);
  const sync = object(value.sync), widget = object(value.widget), startup = object(value.startup);
  const baseUrl = normalizeBaseUrl(sync.baseUrl);
  return {
    theme: { darkMode: bool(theme.darkMode, false), systemTheme: bool(theme.systemTheme, false) },
    calendar: { weekStartsOn: calendar.weekStartsOn === 1 ? 1 : 0, showPast: bool(calendar.showPast, true) },
    memo: { autoSave: bool(memo.autoSave, true), confirmDelete: bool(memo.confirmDelete, true) },
    sync: { baseUrl: baseUrl ?? fallbackBaseUrl, automatic: bool(sync.automatic, true),
      lastSuccessfulSyncAt: baseUrl && isTimestamp(sync.lastSuccessfulSyncAt) ? sync.lastSuccessfulSyncAt : null },
    widget: { visible: bool(widget.visible, false), alwaysOnTop: bool(widget.alwaysOnTop, false), position: position(widget.position) },
    startup: { enabled: bool(startup.enabled, false) },
  };
}

export function loadDefaultBaseUrl(appPath: string): string {
  const envUrl = normalizeBaseUrl(process.env.PLANNER_DEFAULT_SERVER_URL);
  if (envUrl) return envUrl;
  try {
    const config: unknown = JSON.parse(fs.readFileSync(path.join(appPath, "planner-config.json"), "utf8"));
    const configured = record(config) ? normalizeBaseUrl(config.defaultBaseUrl) : null;
    if (configured) return configured;
  } catch { /* Fall back to the local loopback server when no packaged config exists. */ }
  return defaultBaseUrl;
}

export class SettingsStore {
  private readonly file: string;
  value: PlannerSettings;
  warning?: string;
  private unreadable = false;

  constructor(directory: string, fallbackBaseUrl: string = defaultBaseUrl) {
    const initialBaseUrl = normalizeBaseUrl(fallbackBaseUrl) ?? defaultBaseUrl;
    this.value = defaults(initialBaseUrl);
    this.file = path.join(directory, "planner-settings.json");
    try {
      const saved: unknown = JSON.parse(fs.readFileSync(this.file, "utf8"));
      if (!record(saved) || saved.schemaVersion !== 1) throw new Error("Invalid settings version");
      this.value = parse(saved, initialBaseUrl);
    } catch (error) {
      if ((error as NodeJS.ErrnoException).code !== "ENOENT") {
        this.unreadable = true;
        this.warning = "기존 설정 파일을 읽을 수 없습니다. 기본값으로 표시하며 원본 파일을 보존합니다.";
        return;
      }
      const legacyFile = path.join(directory, "theme-settings.json");
      if (!fs.existsSync(legacyFile)) return;
      try {
        const theme: unknown = JSON.parse(fs.readFileSync(legacyFile, "utf8"));
        if (!record(theme) || typeof theme.darkMode !== "boolean" || typeof theme.systemTheme !== "boolean") {
          throw new Error("Invalid legacy theme");
        }
        this.value = parse({ theme }, initialBaseUrl);
        this.save(this.value);
      } catch {
        this.warning = "기존 테마 설정을 이전하지 못했습니다.";
      }
    }
  }

  save(next: PlannerSettings): void {
    if (this.unreadable) throw new Error("Existing settings could not be read");
    const temp = this.file + ".tmp";
    fs.mkdirSync(path.dirname(this.file), { recursive: true });
    try {
      fs.writeFileSync(temp, JSON.stringify({ schemaVersion: 1, ...next }, null, 2), "utf8");
      fs.renameSync(temp, this.file);
    } finally {
      fs.rmSync(temp, { force: true });
    }
    this.value = next;
    this.warning = undefined;
  }
}

export function applySettingsPatch(current: PlannerSettings, patch: unknown): PlannerSettings | null {
  if (!record(patch)) return null;
  const next = structuredClone(current);
  for (const [section, changes] of Object.entries(patch)) {
    if (!record(changes)) return null;
    for (const [key, value] of Object.entries(changes)) {
      switch (section + "." + key) {
        case "theme.darkMode": if (typeof value !== "boolean") return null; next.theme.darkMode = value; break;
        case "theme.systemTheme": if (typeof value !== "boolean") return null; next.theme.systemTheme = value; break;
        case "calendar.weekStartsOn": if (value !== 0 && value !== 1) return null; next.calendar.weekStartsOn = value; break;
        case "calendar.showPast": if (typeof value !== "boolean") return null; next.calendar.showPast = value; break;
        case "memo.autoSave": if (typeof value !== "boolean") return null; next.memo.autoSave = value; break;
        case "memo.confirmDelete": if (typeof value !== "boolean") return null; next.memo.confirmDelete = value; break;
        case "sync.automatic": if (typeof value !== "boolean") return null; next.sync.automatic = value; break;
        case "sync.baseUrl": {
          const url = normalizeBaseUrl(value);
          if (!url) return null;
          if (url !== current.sync.baseUrl) next.sync.lastSuccessfulSyncAt = null;
          next.sync.baseUrl = url;
          break;
        }
        case "widget.alwaysOnTop": if (typeof value !== "boolean") return null; next.widget.alwaysOnTop = value; break;
        case "widget.visible": if (typeof value !== "boolean") return null; next.widget.visible = value; break;
        case "startup.enabled": if (typeof value !== "boolean") return null; next.startup.enabled = value; break;
        default: return null;
      }
    }
  }
  return next;
}
