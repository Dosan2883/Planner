import type { ThemeSettings } from "./theme";

export const colors = ["blue", "orange", "green", "purple", "pink"] as const;
export type ColorKey = typeof colors[number];
export const defaultBaseUrl = "http://127.0.0.1:5050";

export interface NoteDto {
  id: string;
  text: string;
  updatedAt: string;
}

export interface CalendarSubtaskDto extends NoteDto {
  dueDate: string;
  dueTime: string;
  isCompleted: boolean;
}

export interface CalendarTodoDto extends NoteDto {
  date: string;
  dueTime: string;
  description: string;
  colorKey: ColorKey;
  hasTime: boolean;
  startTime: string | null;
  isCompleted: boolean;
  subtasks: CalendarSubtaskDto[];
}

export interface SaveTodo {
  date: string;
  text: string;
  description: string;
  colorKey: ColorKey;
  hasTime: boolean;
  startTime: string | null;
  dueTime: string;
}

export interface SaveSubtask {
  text: string;
  dueDate?: string;
  dueTime: string;
}

export interface PlannerSettings {
  theme: ThemeSettings;
  calendar: { weekStartsOn: 0 | 1; showPast: boolean };
  memo: { autoSave: boolean; confirmDelete: boolean };
  sync: { baseUrl: string; automatic: boolean; lastSuccessfulSyncAt: string | null };
  widget: { visible: boolean; position: { x: number; y: number } | null };
  startup: { enabled: boolean };
}

export type SettingsPatch = {
  theme?: Partial<ThemeSettings>;
  calendar?: Partial<PlannerSettings["calendar"]>;
  memo?: Partial<PlannerSettings["memo"]>;
  sync?: Partial<Pick<PlannerSettings["sync"], "baseUrl" | "automatic">>;
  widget?: Pick<PlannerSettings["widget"], "visible">;
  startup?: PlannerSettings["startup"];
};

export type ApiError = {
  ok: false;
  kind: "validation" | "missing" | "network" | "timeout" | "server" | "response" | "storage";
  message: string;
};
export type ApiResult<T> = { ok: true; value: T } | ApiError;
export type DataKind = "notes" | "todos";
export interface SyncOutcome {
  notes: ApiResult<NoteDto[]>;
  todos: ApiResult<CalendarTodoDto[]>;
  lastSuccessfulSyncAt: string | null;
  changedDuringSync?: DataKind[];
  persistenceError?: string;
}

