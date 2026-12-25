import type { ApiResult, CalendarTodoDto, DataKind, NoteDto, PlannerSettings, SaveSubtask, SaveTodo, SettingsPatch, SyncOutcome } from "./contracts";
import type { Page } from "./page";

export interface PlannerBridge {
  notes: {
    list(): Promise<ApiResult<NoteDto[]>>;
    create(text: string, requestId: string): Promise<ApiResult<NoteDto>>;
    update(id: string, text: string): Promise<ApiResult<NoteDto>>;
    remove(id: string): Promise<ApiResult<void>>;
  };
  todos: {
    list(date?: string): Promise<ApiResult<CalendarTodoDto[]>>;
    create(input: SaveTodo): Promise<ApiResult<CalendarTodoDto>>;
    update(id: string, input: SaveTodo): Promise<ApiResult<CalendarTodoDto>>;
    complete(id: string, completed: boolean): Promise<ApiResult<CalendarTodoDto>>;
    remove(id: string): Promise<ApiResult<void>>;
    addSubtask(id: string, input: SaveSubtask): Promise<ApiResult<CalendarTodoDto>>;
    completeSubtask(id: string, subtaskId: string, completed: boolean): Promise<ApiResult<CalendarTodoDto>>;
    removeSubtask(id: string, subtaskId: string): Promise<ApiResult<void>>;
  };
  settings: {
    get(): Promise<{ value: PlannerSettings; startupAvailable: boolean; version: string; warning?: string }>;
    update(patch: SettingsPatch): Promise<ApiResult<PlannerSettings>>;
    onChange(listener: (settings: PlannerSettings) => void): () => void;
  };
  sync: {
    test(address: string): Promise<ApiResult<{ status: "ok" }>>;
    run(): Promise<SyncOutcome>;
    onUpdate(listener: (result: SyncOutcome) => void): () => void;
    downloadServer(): Promise<ApiResult<boolean>>;
  };
  onDataChange(listener: (kind: DataKind) => void): () => void;
  navigate(page: Page): void;
  minimize(): void;
  toggleMaximize(): void;
  close(): void;
  startWindowDrag(screenX: number, screenY: number): void;
  moveWindowDrag(screenX: number, screenY: number): void;
  endWindowDrag(): void;
}

export type WindowKind = "main" | "calendar" | "dday";
