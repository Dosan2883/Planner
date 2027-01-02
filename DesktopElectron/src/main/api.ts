import { colors, type ApiError, type ApiResult, type CalendarSubtaskDto, type CalendarTodoDto, type NoteDto, type SaveSubtask, type SaveTodo } from "../shared/contracts";

export const failure = (kind: ApiError["kind"], message: string): ApiError => ({ ok: false, kind, message });
export const success = <T>(value: T): ApiResult<T> => ({ ok: true, value });
export const record = (value: unknown): value is Record<string, unknown> =>
  typeof value === "object" && value !== null && !Array.isArray(value);
export const isId = (value: unknown): value is string =>
  typeof value === "string" && /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(value);
export function isDate(value: unknown): value is string {
  if (typeof value !== "string" || !/^(?!0000)\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const time = Date.parse(value);
  return Number.isFinite(time) && new Date(time).toISOString().slice(0, 10) === value;
}
function isTime(value: unknown): value is string {
  return typeof value === "string" && /^(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d(?:\.\d{1,7})?$/.test(value);
}
export function isTimestamp(value: unknown): value is string {
  return typeof value === "string" && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})$/.test(value)
    && isDate(value.slice(0, 10)) && Number.isFinite(Date.parse(value));
}
export const hasText = (value: unknown): value is string => typeof value === "string" && value.trim().length > 0;
const isColor = (value: unknown): value is SaveTodo["colorKey"] => colors.some(color => color === value);
const onlyKeys = (value: Record<string, unknown>, keys: readonly string[]) =>
  Object.keys(value).every(key => keys.includes(key));

export function normalizeBaseUrl(value: unknown): string | null {
  if (typeof value !== "string" || !/^https?:\/\/[^/?#\\]+\/?$/i.test(value.trim())) return null;
  try {
    const url = new URL(value.trim());
    const local = ["127.0.0.1", "localhost", "[::1]"].includes(url.hostname);
    return !url.username && !url.password && url.pathname === "/" && (local || url.protocol === "https:") ? url.origin : null;
  } catch { return null; }
}

export function isSaveTodo(value: unknown): value is SaveTodo {
  return record(value) && onlyKeys(value, ["date", "text", "description", "colorKey", "hasTime", "startTime", "dueTime"])
    && isDate(value.date) && hasText(value.text) && typeof value.description === "string"
    && isColor(value.colorKey) && typeof value.hasTime === "boolean" && isTime(value.dueTime)
    && (value.startTime === null || isTime(value.startTime));
}
export function isSaveSubtask(value: unknown): value is SaveSubtask {
  return record(value) && onlyKeys(value, ["text", "dueDate", "dueTime"])
    && hasText(value.text) && (value.dueDate === undefined || isDate(value.dueDate)) && isTime(value.dueTime);
}
export function isNote(value: unknown): value is NoteDto {
  return record(value) && isId(value.id) && typeof value.text === "string" && isTimestamp(value.updatedAt);
}
function isSubtask(value: unknown): value is CalendarSubtaskDto {
  return record(value) && isDate(value.dueDate) && isTime(value.dueTime)
    && typeof value.isCompleted === "boolean" && isNote(value);
}
export function isTodo(value: unknown): value is CalendarTodoDto {
  return record(value) && isDate(value.date) && isTime(value.dueTime) && typeof value.description === "string"
    && isColor(value.colorKey) && typeof value.hasTime === "boolean"
    && (value.startTime === null || isTime(value.startTime)) && typeof value.isCompleted === "boolean"
    && Array.isArray(value.subtasks) && value.subtasks.every(isSubtask) && isNote(value);
}
export const isNotes = (value: unknown): value is NoteDto[] => Array.isArray(value) && value.every(isNote);
export const isTodos = (value: unknown): value is CalendarTodoDto[] => Array.isArray(value) && value.every(isTodo);
export const isHealth = (value: unknown): value is { status: "ok" } => record(value) && value.status === "ok";
export const noContent = (value: unknown): value is undefined => value === undefined;

export class ApiClient {
  constructor(
    private readonly origin: string,
    private readonly token?: string,
    private readonly onUnauthorized?: () => void,
    private readonly isCurrent: () => boolean = () => true,
  ) {}

  async request<T>(
    method: "GET" | "POST" | "PUT" | "DELETE",
    path: string,
    validate: (value: unknown) => value is T,
    body?: object,
    idempotencyKey?: string,
    expectedVersion?: unknown,
    onCursor?: (value: string) => void,
  ): Promise<ApiResult<T>> {
    const signal = AbortSignal.timeout(5000);
    try {
      if (normalizeBaseUrl(this.origin) !== this.origin || (this.token && !this.origin.startsWith("https://"))) {
        return failure("validation", "공용 서버의 HTTPS 주소를 확인해 주세요.");
      }
      const response = await fetch(this.origin + path, {
        method, redirect: "error", signal,
        headers: {
          ...(body && { "Content-Type": "application/json" }),
          ...(idempotencyKey && { "Idempotency-Key": idempotencyKey }),
          ...(this.token && { Authorization: "Bearer " + this.token }),
          ...(typeof expectedVersion === "number" && Number.isSafeInteger(expectedVersion) && expectedVersion > 0
            ? { "If-Match": '"' + expectedVersion + '"' } : {}),
        },
        body: body && JSON.stringify(body),
      });
      if (!this.isCurrent()) return failure("unauthorized", "동기화 공간이 변경되었습니다.");
      if (!response.ok) {
        if (response.status === 401) {
          this.onUnauthorized?.();
          return failure("unauthorized", "기기 연결이 해제되었습니다. 설정에서 다시 연결해 주세요.");
        }
        if (response.status === 403) return failure("forbidden", "이 작업을 할 권한이 없습니다. 초대 코드나 기기 권한을 확인해 주세요.");
        if (response.status === 429) return failure("rate_limited", "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.");
        if (response.status === 409) {
          const detail: unknown = await response.json().catch(() => null);
          if (!this.isCurrent()) return failure("unauthorized", "동기화 공간이 변경되었습니다.");
          const candidate = record(detail) ? detail.current : undefined;
          const current = path.startsWith("/api/calendar-todos")
            ? (isTodo(candidate) ? candidate : undefined)
            : (isNote(candidate) ? candidate : undefined);
          const message = record(detail) && typeof detail.message === "string" ? detail.message : "서버의 최신 항목을 확인해 주세요.";
          return { ...failure("conflict", message), current };
        }
        if (response.status === 404) return failure("missing", "항목 또는 API 주소를 찾을 수 없습니다.");
        if (response.status === 400 || response.status === 422) {
          const detail: unknown = await response.json().catch(() => null);
          if (signal.aborted) return failure("timeout", "서버 응답 시간이 초과되었습니다.");
          const message = record(detail) && typeof detail.message === "string" ? detail.message : "입력값을 확인해 주세요.";
          return failure("validation", message);
        }
        return failure("server", "서버가 요청을 처리하지 못했습니다 (" + response.status + ").");
      }
      if (method === "DELETE" && response.status !== 204) return failure("response", "삭제 응답을 확인할 수 없습니다.");
      const value: unknown = response.status === 204 ? undefined : await response.json().catch(() => null);
      if (signal.aborted) return failure("timeout", "서버 응답 시간이 초과되었습니다.");
      if (!this.isCurrent()) return failure("unauthorized", "동기화 공간이 변경되었습니다.");
      if (!validate(value)) return failure("response", "서버 응답 형식이 올바르지 않습니다.");
      const cursor = response.headers.get("X-Planner-Sync-At");
      if (isTimestamp(cursor)) onCursor?.(cursor);
      return success(value);
    } catch {
      return signal.aborted ? failure("timeout", "서버 응답 시간이 초과되었습니다.")
        : failure("network", "서버에 연결할 수 없습니다. 서버가 실행 중인지와 주소를 확인해 주세요.");
    }
  }
}
