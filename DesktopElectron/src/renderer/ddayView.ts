import type { ApiResult, CalendarSubtaskDto, CalendarTodoDto, ColorKey, NoteDto } from "../shared/contracts";
import { daysUntil, ddayList } from "./calendarView";
import { button, element, localDate, type ImageMarkup } from "./dom";

export class DdayView {
  private root?: HTMLElement;
  constructor(private readonly image: ImageMarkup) {}

  mount(root: HTMLElement): void {
    this.root = root;
    root.innerHTML = `<div class="dday-paper-widget">
      ${this.image("dday-paper", "dday-paper-art")}${this.image("dday-fold", "dday-fold-art")}
      <header class="dday-paper-heading">할 일 메모</header>
      <button class="dday-paper-close" aria-label="할 일 메모 닫기">${this.image("dday-close")}</button>
      <section class="dday-paper-tasks" aria-label="D-DAY 일정"></section>
      <div class="dday-paper-divider"></div><h2 class="dday-paper-memo-label">메모</h2>
      <section class="dday-paper-note" aria-label="최근 메모"></section>
      <button class="dday-open-app">앱 열기 ›</button>
    </div>`;
    root.querySelector(".dday-paper-close")!.addEventListener("click", () => window.plannerWindow.close());
    root.querySelector(".dday-open-app")!.addEventListener("click", () => window.plannerWindow.navigate("home"));
  }

  todos(result: ApiResult<CalendarTodoDto[]> | undefined, showPast: boolean, retry: () => void): void {
    const panel = this.root?.querySelector<HTMLElement>(".dday-paper-tasks");
    if (!panel) return;
    panel.replaceChildren();
    if (!result?.ok) {
      panel.append(element("p", result?.message ?? "일정을 불러오는 중입니다.", "dday-paper-message"));
      if (result) panel.append(button("다시 시도", retry, "dday-paper-retry"));
      return;
    }
    const todos = ddayList(result.value, showPast);
    if (!todos.length) panel.append(element("p", "표시할 일정이 없습니다.", "dday-paper-message"));
    for (const todo of todos) {
      panel.append(this.row(todo, todo.colorKey));
      for (const child of todo.subtasks) {
        if (showPast || daysUntil(child.dueDate) >= 0) panel.append(this.row(child, todo.colorKey));
      }
    }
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

  private row(todo: CalendarTodoDto | CalendarSubtaskDto, color: ColorKey): HTMLElement {
    const child = !("date" in todo);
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
    return row;
  }
}
