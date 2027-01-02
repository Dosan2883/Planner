import type { ApiResult, CalendarSubtaskDto, CalendarTodoDto, ColorKey, NoteDto } from "../shared/contracts";
import { daysUntil, ddayList } from "./calendarView";
import { button, confirmAction, element, localDate, type ImageMarkup } from "./dom";

export class DdayView {
  private root?: HTMLElement;
  private busy = false;
  private alwaysOnTop = false;
  private retry = () => {};
  constructor(private readonly image: ImageMarkup) {}

  mount(root: HTMLElement): void {
    this.root = root;
    root.innerHTML = `<div class="dday-paper-widget">
      ${this.image("dday-paper", "dday-paper-art")}${this.image("dday-fold", "dday-fold-art")}
      <header class="dday-paper-heading">할 일 메모</header>
      <button class="dday-pin" aria-pressed="false">항상 위</button>
      <button class="dday-paper-close" aria-label="할 일 메모 닫기">${this.image("dday-close")}</button>
      <section class="dday-paper-tasks" aria-label="D-DAY 일정"></section>
      <p class="dday-action-error" role="status"></p>
      <div class="dday-paper-divider"></div><h2 class="dday-paper-memo-label">메모</h2>
      <section class="dday-paper-note" aria-label="최근 메모"></section>
      <button class="dday-open-app">앱 열기 ›</button>
    </div>`;
    root.querySelector(".dday-paper-close")!.addEventListener("click", () => window.plannerWindow.close());
    root.querySelector(".dday-open-app")!.addEventListener("click", () => window.plannerWindow.navigate("home"));
    root.querySelector(".dday-pin")!.addEventListener("click", async () => {
      const pin = root.querySelector<HTMLButtonElement>(".dday-pin")!;
      pin.disabled = true;
      try {
        const result = await window.plannerWindow.settings.update({ widget: { alwaysOnTop: !this.alwaysOnTop } });
        if (!result.ok) this.showError(result.message);
      } catch { this.showError("설정을 저장하지 못했습니다."); }
      finally { pin.disabled = false; }
    });
    this.settingsChanged(this.alwaysOnTop);
  }

  settingsChanged(alwaysOnTop: boolean): void {
    this.alwaysOnTop = alwaysOnTop;
    this.root?.querySelector(".dday-pin")?.setAttribute("aria-pressed", String(alwaysOnTop));
  }

  todos(result: ApiResult<CalendarTodoDto[]> | undefined, showPast: boolean, retry: () => void): void {
    const panel = this.root?.querySelector<HTMLElement>(".dday-paper-tasks");
    if (!panel) return;
    this.retry = retry;
    const scrollTop = panel.scrollTop;
    panel.replaceChildren();
    if (!result?.ok) {
      panel.append(element("p", result?.message ?? "일정을 불러오는 중입니다.", "dday-paper-message"));
      if (result) panel.append(button("다시 시도", retry, "dday-paper-retry"));
      return;
    }
    const todos = ddayList(result.value, showPast);
    if (!todos.length) panel.append(element("p", "표시할 일정이 없습니다.", "dday-paper-message"));
    for (const todo of todos) {
      panel.append(this.row(todo, todo));
      for (const child of todo.subtasks) {
        if (showPast || daysUntil(child.dueDate) >= 0) panel.append(this.row(child, todo));
      }
    }
    panel.scrollTop = scrollTop;
  }

  notes(result: ApiResult<NoteDto[]> | undefined, retry: () => void): void {
    const panel = this.root?.querySelector<HTMLElement>(".dday-paper-note");
    if (!panel) return;
    panel.replaceChildren();
    if (!result?.ok) {
      panel.append(element("p", result?.message ?? "메모를 불러오는 중입니다."));
      if (result) panel.append(button("다시 시도", retry, "dday-paper-retry"));
      return;
    }
    const latest = [...result.value].sort((a, b) => Date.parse(b.updatedAt) - Date.parse(a.updatedAt))[0];
    panel.append(element("p", latest?.text ?? "저장된 메모가 없습니다."));
  }

  private row(todo: CalendarTodoDto | CalendarSubtaskDto, parent: CalendarTodoDto): HTMLElement {
    const child = !("date" in todo);
    const color: ColorKey = parent.colorKey;
    const date = child ? todo.dueDate : todo.date;
    const delta = daysUntil(date);
    const row = element("article", "", "dday-paper-task" + (child ? " is-subtask" : "") + (todo.isCompleted ? " is-completed" : ""));
    const dot = element("span", "", "dday-paper-dot todo-dot todo-" + color);
    if (color === "blue" || color === "green") dot.innerHTML = this.image("dday-dot-" + color);
    if (child) {
      const connector = element("span", "", "dday-paper-connector");
      connector.innerHTML = this.image("dday-connector");
      row.append(connector);
    }
    const label = delta === 0 ? "D-DAY" : delta > 0 ? "D-" + delta : "D+" + Math.abs(delta);
    row.append(dot, element("span", label, "dday-paper-count" + (delta >= 0 && delta <= 3 ? " is-near" : "")), element("strong", todo.text, "dday-paper-task-title"));
    const day = localDate(date);
    const dateLabel = `${day.getMonth() + 1}월 ${day.getDate()}일 (${"일월화수목금토"[day.getDay()]})`;
    const timed = child || todo.hasTime;
    row.append(element("small", dateLabel + (timed ? " " + todo.dueTime.slice(0, 5) : ""), "dday-paper-task-time"));
    const check = element("input", "", "dday-check");
    check.type = "checkbox";
    check.checked = todo.isCompleted;
    check.disabled = this.busy;
    check.setAttribute("aria-label", todo.text + " 완료");
    check.addEventListener("change", () => {
      const next = check.checked;
      check.checked = todo.isCompleted;
      void this.change(() => child
        ? window.plannerWindow.todos.completeSubtask(parent.id, todo.id, next, parent.version)
        : window.plannerWindow.todos.complete(parent.id, next, parent.version));
    });
    row.append(check);
    const action = child
      ? button("삭제", () => { void this.deleteSubtask(parent, todo); }, "dday-row-action")
      : button("+ 세부", () => this.addSubtask(parent), "dday-row-action");
    action.disabled = this.busy;
    row.append(action);
    return row;
  }

  private showError(message: string): void {
    const error = this.root?.querySelector<HTMLElement>(".dday-action-error");
    if (error) error.textContent = message;
  }

  private async change(action: () => Promise<ApiResult<CalendarTodoDto | void>>): Promise<boolean> {
    if (this.busy) return false;
    this.busy = true;
    this.root?.querySelectorAll<HTMLButtonElement | HTMLInputElement>(".dday-paper-tasks button, .dday-paper-tasks input").forEach(node => { node.disabled = true; });
    this.showError("");
    try {
      const result = await action();
      if (!result.ok) { this.showError(result.message); return false; }
      return true;
    } catch { this.showError("요청을 완료하지 못했습니다."); return false; }
    finally { this.busy = false; this.retry(); }
  }

  private async deleteSubtask(parent: CalendarTodoDto, child: CalendarSubtaskDto): Promise<void> {
    if (this.root && await confirmAction(this.root, `세부 일정 “${child.text}”을 삭제하시겠습니까?`, "삭제")) {
      await this.change(() => window.plannerWindow.todos.removeSubtask(parent.id, child.id, parent.version));
    }
  }

  private addSubtask(todo: CalendarTodoDto): void {
    if (!this.root || this.root.querySelector(".dday-editor")) return;
    const dialog = element("dialog", "", "dday-editor");
    dialog.setAttribute("aria-label", "세부 일정 추가");
    dialog.innerHTML = `<form><h2>세부 일정 추가</h2><label>제목<input name="text" required></label>
      <label>마감 날짜<input name="date" type="date" required></label><label>마감 시간<input name="time" type="time" step="1" required></label>
      <p role="status"></p><div><button type="button">취소</button><button type="submit">추가</button></div></form>`;
    this.root.append(dialog);
    const form = dialog.querySelector("form")!;
    const date = form.elements.namedItem("date") as HTMLInputElement;
    const time = form.elements.namedItem("time") as HTMLInputElement;
    date.value = date.max = todo.date;
    time.value = todo.dueTime;
    const requestId = crypto.randomUUID();
    form.querySelector<HTMLButtonElement>('[type="button"]')!.onclick = () => dialog.close();
    dialog.addEventListener("close", () => dialog.remove(), { once: true });
    form.addEventListener("submit", async event => {
      event.preventDefault();
      const text = (form.elements.namedItem("text") as HTMLInputElement).value.trim();
      const dueTime = time.value.length === 5 ? time.value + ":00" : time.value;
      const error = form.querySelector("p")!;
      if (!text || date.value > todo.date || (date.value === todo.date && dueTime > todo.dueTime)) {
        error.textContent = "제목을 입력하고 상위 일정의 마감 이전으로 설정해 주세요."; return;
      }
      const submit = form.querySelector<HTMLButtonElement>('[type="submit"]')!;
      submit.disabled = true;
      const ok = await this.change(() => window.plannerWindow.todos.addSubtask(todo.id, { text, dueDate: date.value, dueTime }, requestId));
      if (ok) dialog.close();
      else { error.textContent = this.root?.querySelector(".dday-action-error")?.textContent ?? "저장하지 못했습니다."; submit.disabled = false; }
    });
    dialog.showModal();
  }
}
