import { colors, type ApiResult, type CalendarSubtaskDto, type CalendarTodoDto, type ColorKey, type PlannerSettings, type SaveTodo } from "../shared/contracts";
import { button, confirmAction, dateKey, element, localDate, type ImageMarkup } from "./dom";

const api = window.plannerWindow;
const days = ["일", "월", "화", "수", "목", "금", "토"];
const colorsKo: Record<ColorKey, string> = { blue: "파랑", orange: "주황", green: "초록", purple: "보라", pink: "분홍" };
const timeLabel = (time: string) => time.slice(0, 5);
const asSeconds = (time: string) => time.length === 5 ? time + ":00" : time;

export function daysUntil(key: string): number {
  const utcDay = (value: string) => Date.parse(value + "T00:00:00Z");
  return Math.round((utcDay(key) - utcDay(dateKey(new Date()))) / 86_400_000);
}

function ddayLabel(key: string): string {
  const delta = daysUntil(key);
  if (!delta) return "D-DAY";
  return delta > 0 ? "D-" + delta : "D+" + Math.abs(delta);
}

export function ddayList(todos: CalendarTodoDto[], showPast: boolean): CalendarTodoDto[] {
  return todos.filter(todo => !todo.isCompleted && (showPast || daysUntil(todo.date) >= 0))
    .sort((a, b) => a.date.localeCompare(b.date) || a.dueTime.localeCompare(b.dueTime));
}

export function ddayLine(todo: CalendarTodoDto | CalendarSubtaskDto): HTMLElement {
  const row = element("div", "", "dday-line");
  const date = "date" in todo ? todo.date : todo.dueDate;
  row.append(element("strong", ddayLabel(date)), element("span", todo.text));
  if (todo.isCompleted) row.classList.add("completed");
  return row;
}

export class CalendarView {
  private root?: HTMLElement;
  private month = new Date();
  private selected = dateKey(this.month);
  private all?: ApiResult<CalendarTodoDto[]>;
  private day?: ApiResult<CalendarTodoDto[]>;
  private allRequest = 0;
  private dayRequest = 0;
  private modal?: HTMLElement;
  private modalBusy = false;
  private modalDirty = false;
  private working = false;
  private actionError = "";

  constructor(private readonly settings: () => PlannerSettings | undefined, private readonly image: ImageMarkup) {}

  mount(root: HTMLElement): void {
    this.root = root;
    root.innerHTML = `<div class="calendar-top"><button class="back-button" data-page="home" aria-label="뒤로">${this.image("figma-back")}</button>
      <button class="month-arrow" data-month="-1" aria-label="이전 달">${this.image("current-chevron-left")}</button><div class="month-title"></div>
      <button class="month-arrow" data-month="1" aria-label="다음 달">${this.image("figma-chevron-right")}</button></div>
      <div class="weekday-row"></div><div class="calendar-grid"></div>
      <div class="calendar-bottom"><section class="dday-list"><h2>D-DAY</h2><div data-dday-list class="agenda-items"></div></section>
      <section class="day-schedule"><div class="schedule-heading"><h2></h2></div><div data-agenda class="agenda-items"></div>
      <p data-calendar-error role="status" class="calendar-error"></p><button class="floating-add" data-schedule-add aria-label="일정 추가">＋</button></section></div>`;
    root.querySelectorAll<HTMLButtonElement>("[data-month]").forEach(node => node.addEventListener("click", () => {
      this.month = localDate(dateKey(this.month));
      this.month.setDate(1);
      this.month.setMonth(this.month.getMonth() + Number(node.dataset.month));
      this.select(dateKey(this.month));
      void this.refreshAll();
    }));
    root.querySelector("[data-schedule-add]")?.addEventListener("click", () => this.edit());
    this.renderGrid();
    this.renderAgenda();
    this.renderDday();
    this.refresh();
  }

  settingsChanged(addressChanged: boolean): void {
    if (addressChanged) {
      this.all = this.day = undefined;
      this.allRequest++;
      this.dayRequest++;
      this.actionError = "";
      if (this.modal) {
        const form = this.modal.querySelector("form");
        form?.querySelector<HTMLFieldSetElement>("fieldset")?.setAttribute("disabled", "");
        const error = this.modal.querySelector(".editor-error");
        if (error) error.textContent = "서버 주소가 변경되어 이 편집 내용을 저장할 수 없습니다.";
      }
      this.refresh();
    }
    this.renderGrid();
    this.renderAgenda();
    this.renderDday();
  }

  resetConnection(error?: ApiResult<never>): void {
    this.allRequest++;
    this.dayRequest++;
    this.all = this.day = error;
    this.actionError = "";
    this.modalBusy = false;
    this.closeEditor();
    this.renderGrid();
    this.renderAgenda();
    this.renderDday();
  }

  refresh(snapshot?: ApiResult<CalendarTodoDto[]>): void {
    void this.refreshAll(snapshot);
    if (snapshot) {
      this.dayRequest++;
      this.day = snapshot.ok ? { ok: true, value: snapshot.value.filter(todo => todo.date === this.selected) } : snapshot;
      this.renderAgenda();
    } else void this.refreshDay();
  }

  private async refreshAll(snapshot?: ApiResult<CalendarTodoDto[]>): Promise<void> {
    const request = ++this.allRequest;
    let result: ApiResult<CalendarTodoDto[]>;
    try { result = snapshot ?? await api.todos.list(); }
    catch { result = { ok: false, kind: "network", message: "일정을 불러오지 못했습니다." }; }
    if (request !== this.allRequest) return;
    this.all = result;
    this.renderGrid();
    this.renderDday();
  }

  private async refreshDay(): Promise<void> {
    const request = ++this.dayRequest;
    const selected = this.selected;
    let result: ApiResult<CalendarTodoDto[]>;
    try { result = await api.todos.list(selected); }
    catch { result = { ok: false, kind: "network", message: "일정을 불러오지 못했습니다." }; }
    if (request !== this.dayRequest) return;
    this.day = result;
    this.renderAgenda();
  }

  private select(key: string): void {
    this.selected = key;
    this.month = localDate(key);
    this.day = undefined;
    this.actionError = "";
    this.renderGrid();
    this.renderAgenda();
    void this.refreshDay();
  }

  private renderGrid(): void {
    const grid = this.root?.querySelector<HTMLElement>(".calendar-grid");
    const title = this.root?.querySelector(".month-title");
    const week = this.root?.querySelector(".weekday-row");
    if (!grid || !title || !week) return;
    const monthStart = new Date(this.month);
    monthStart.setDate(1);
    const month = monthStart.getMonth();
    const weekStartsOn = this.settings()?.calendar.weekStartsOn ?? 0;
    const offset = (monthStart.getDay() + 7 - weekStartsOn) % 7;
    const end = new Date(monthStart);
    end.setMonth(month + 1, 0);
    const weeks = Math.ceil((offset + end.getDate()) / 7);
    const today = dateKey(new Date());
    const byDate = new Map<string, CalendarTodoDto[]>();
    if (this.all?.ok) for (const todo of this.all.value) {
      const list = byDate.get(todo.date) ?? [];
      list.push(todo);
      byDate.set(todo.date, list);
    }

    title.replaceChildren(element("strong", (month + 1) + "월"), element("span", monthStart.getFullYear() + "년"));
    week.replaceChildren(...days.map((_, index) => {
      const day = (weekStartsOn + index) % 7;
      return element("span", days[day], day === 0 ? "sunday" : day === 6 ? "saturday" : "");
    }));
    grid.replaceChildren();
    grid.style.gridTemplateRows = "repeat(" + weeks + ", 1fr)";
    for (let index = 0; index < weeks * 7; index++) {
      const date = new Date(monthStart);
      date.setDate(index - offset + 1);
      const key = dateKey(date), outside = date.getMonth() !== month;
      const cell = button("", () => this.select(key), "date-cell");
      cell.classList.toggle("sunday", date.getDay() === 0);
      cell.classList.toggle("saturday", date.getDay() === 6);
      cell.classList.toggle("outside-month", outside);
      cell.classList.toggle("today-outline", key === today);
      cell.classList.toggle("selected-date", key === this.selected);
      cell.dataset.date = key;
      cell.setAttribute("aria-pressed", String(key === this.selected));
      const list = byDate.get(key) ?? [];
      cell.setAttribute("aria-label", date.toLocaleDateString("ko-KR") + (list.length ? " 일정 " + list.length + "개" : ""));
      cell.append(element("span", outside ? (date.getMonth() + 1) + "/" + date.getDate() : String(date.getDate())));
      if (list.length) {
        const marks = element("span", "", "calendar-marks");
        for (const color of new Set(list.map(todo => todo.colorKey))) marks.append(element("i", "", "todo-dot todo-" + color));
        marks.append(element("small", String(list.length)));
        cell.append(marks);
      }
      grid.append(cell);
    }
  }

  private renderDday(): void {
    const panel = this.root?.querySelector<HTMLElement>("[data-dday-list]");
    if (!panel) return;
    panel.replaceChildren();
    if (!this.all) { panel.append(element("p", "일정을 불러오는 중입니다.")); return; }
    if (!this.all.ok) {
      panel.append(element("p", this.all.message), button("다시 시도", () => { void this.refreshAll(); }));
      return;
    }
    const list = ddayList(this.all.value, this.settings()?.calendar.showPast ?? true);
    if (!list.length) panel.append(element("p", "표시할 D-DAY 일정이 없습니다."));
    for (const todo of list) {
      const group = element("div", "", "dday-group");
      group.append(ddayLine(todo));
      const children = todo.subtasks.filter(child => this.settings()?.calendar.showPast !== false || daysUntil(child.dueDate) >= 0);
      for (const child of children) group.append(ddayLine(child));
      panel.append(group);
    }
  }

  private renderAgenda(): void {
    const panel = this.root?.querySelector<HTMLElement>("[data-agenda]");
    const title = this.root?.querySelector(".schedule-heading h2");
    const error = this.root?.querySelector<HTMLElement>("[data-calendar-error]");
    if (!panel || !title || !error) return;
    const date = localDate(this.selected);
    title.textContent = (date.getMonth() + 1) + "월 " + date.getDate() + "일 일정";
    error.textContent = this.actionError;
    error.hidden = !this.actionError;
    const scrollTop = panel.scrollTop;
    panel.replaceChildren();
    if (!this.day) panel.append(element("p", "일정을 불러오는 중입니다."));
    else if (!this.day.ok) panel.append(element("p", this.day.message), button("다시 시도", () => { void this.refreshDay(); }));
    else if (!this.day.value.length) panel.append(element("p", "등록된 일정이 없습니다."));
    else for (const todo of this.day.value) panel.append(this.todoCard(todo));
    panel.scrollTop = scrollTop;
  }

  private todoCard(todo: CalendarTodoDto): HTMLElement {
    const card = element("article", "", "agenda-card");
    const header = element("div", "", "agenda-line");
    const label = this.completion(todo.text, todo.isCompleted, value => this.change(() => api.todos.complete(todo.id, value, todo.version)));
    header.append(element("i", "", "todo-dot todo-" + todo.colorKey), label);
    if (todo.hasTime) header.append(element("small", (todo.startTime ? timeLabel(todo.startTime) + " – " : "") + timeLabel(todo.dueTime)));
    header.append(this.action("편집", () => this.edit(todo)), this.action("삭제", () => {
      void this.deleteTodo(todo);
    }));
    card.append(header);
    if (todo.description) card.append(element("p", todo.description, "agenda-description"));
    for (const child of todo.subtasks) {
      const row = element("div", "", "agenda-line subtask");
      row.append(this.completion(child.text, child.isCompleted, value => this.change(() => api.todos.completeSubtask(todo.id, child.id, value, todo.version))),
        element("small", (child.dueDate === todo.date ? "" : child.dueDate + " ") + timeLabel(child.dueTime)),
        this.action("삭제", () => { void this.change(() => api.todos.removeSubtask(todo.id, child.id, todo.version)); }));
      card.append(row);
    }
    card.append(this.action("세부 일정 추가", () => this.editSubtask(todo)));
    return card;
  }

  private completion(text: string, checked: boolean, action: (value: boolean) => Promise<void>): HTMLLabelElement {
    const label = element("label", "", checked ? "completed" : "");
    const box = element("input");
    box.type = "checkbox";
    box.checked = checked;
    box.disabled = this.working;
    box.addEventListener("change", () => {
      const next = box.checked;
      box.checked = checked;
      void action(next);
    });
    label.append(box, element("span", text));
    return label;
  }

  private action(label: string, action: () => void): HTMLButtonElement {
    const node = button(label, action, "agenda-action");
    node.disabled = this.working;
    return node;
  }

  private async deleteTodo(todo: CalendarTodoDto): Promise<void> {
    if (this.root && await confirmAction(this.root, "이 일정과 연결된 세부 일정이 함께 삭제됩니다.", "삭제")) {
      await this.change(() => api.todos.remove(todo.id, todo.version));
    }
  }

  private async change(action: () => Promise<ApiResult<CalendarTodoDto | void>>): Promise<void> {
    if (this.working) return;
    this.working = true;
    this.actionError = "";
    this.renderAgenda();
    try {
      const result = await action();
      if (!result.ok) {
        this.actionError = result.message;
        if (result.kind === "conflict") this.refresh();
      }
      else {
        const updated = result.value;
        if (updated && this.day?.ok)
          this.day = { ok: true, value: this.day.value.map(todo => todo.id === updated.id ? updated : todo) };
        this.refresh();
      }
    } catch { this.actionError = "요청을 완료하지 못했습니다."; }
    finally { this.working = false; this.renderAgenda(); }
  }

  isEditing(): boolean { return this.modal !== undefined; }
  hasUnsaved(): boolean { return this.modalBusy || this.modalDirty; }

  closeEditor(): void {
    if (this.modalBusy) return;
    this.modal?.remove();
    this.modal = undefined;
    this.modalDirty = false;
    this.root?.querySelectorAll<HTMLElement>(":scope > :not(.schedule-overlay)").forEach(node => { node.inert = false; });
    document.body.classList.remove("modal-open");
  }

  private openEditor(title: string, markup: string, run: (form: HTMLFormElement, asCopy?: boolean) => Promise<ApiResult<unknown>>): HTMLFormElement | undefined {
    if (!this.root || this.modal) return;
    const address = this.settings()?.sync.baseUrl;
    const overlay = element("div", "", "schedule-overlay");
    overlay.innerHTML = `<div class="schedule-editor" role="dialog" aria-modal="true" aria-label="${title}">
      <div class="schedule-editor-head"><h2>${title}</h2><button data-schedule-close aria-label="닫기">${this.image("current-modal-close")}</button></div>
      <form class="schedule-editor-body"><fieldset>${markup}
      <p class="editor-error" role="status"></p>
      <div class="editor-actions"><button type="button" data-schedule-close>취소</button><button class="primary-action" type="submit">저장</button></div></fieldset></form></div>`;
    this.root.querySelectorAll<HTMLElement>(":scope > *").forEach(node => { node.inert = true; });
    this.root.append(overlay);
    this.modal = overlay;
    document.body.classList.add("modal-open");
    overlay.querySelectorAll("[data-schedule-close]").forEach(node => node.addEventListener("click", () => this.closeEditor()));
    overlay.addEventListener("keydown", event => {
      if (event.key !== "Tab") return;
      const focusable = [...overlay.querySelectorAll<HTMLElement>("button, input, textarea")].filter(node => !node.matches(":disabled"));
      const first = focusable[0], last = focusable.at(-1);
      if (event.shiftKey && document.activeElement === first && last) { event.preventDefault(); last.focus(); }
      if (!event.shiftKey && document.activeElement === last && first) { event.preventDefault(); first.focus(); }
    });
    const form = overlay.querySelector("form")!;
    const error = overlay.querySelector<HTMLElement>(".editor-error")!;
    const fields = form.querySelector("fieldset")!;
    form.addEventListener("input", () => { error.textContent = ""; this.modalDirty = true; });
    form.addEventListener("submit", async event => {
      event.preventDefault();
      if (this.modalBusy) return;
      if (this.settings()?.sync.baseUrl !== address) {
        error.textContent = "서버 주소가 변경되었습니다. 편집 창을 다시 열어 주세요.";
        return;
      }
      this.modalBusy = true;
      error.textContent = "저장 중";
      try {
        const request = run(form);
        fields.disabled = true;
        const result = await request;
        if (!result.ok) {
          error.textContent = result.message;
          if (result.kind === "conflict" && result.current && "subtasks" in result.current) {
            const latest = result.current;
            error.append(this.action("서버 최신본 열기", () => {
              this.closeEditor();
              this.edit(latest);
            }), this.action("내 초안을 새 일정으로 저장", async () => {
              if (this.modalBusy || this.settings()?.sync.baseUrl !== address) return;
              this.modalBusy = true;
              fields.disabled = true;
              try {
                const saved = await run(form, true);
                if (saved.ok && this.modal === overlay) { this.modalBusy = false; this.closeEditor(); this.refresh(); }
                else if (!saved.ok) error.textContent = saved.message;
              } catch { error.textContent = "일정을 저장하지 못했습니다."; }
              finally { fields.disabled = false; this.modalBusy = false; }
            }));
            this.refresh();
          }
          return;
        }
        this.modalBusy = false;
        this.closeEditor();
        this.refresh();
      } catch { error.textContent = "일정을 저장하지 못했습니다."; }
      finally { fields.disabled = false; this.modalBusy = false; }
    });
    form.querySelector("input")?.focus();
    return form;
  }

  private edit(todo?: CalendarTodoDto): void {
    const requestId = crypto.randomUUID();
    let color = todo?.colorKey ?? "blue";
    const form = this.openEditor("일정 편집", `<label>일정 제목<input name="text" placeholder="일정 제목을 입력하세요" required></label>
      <label>날짜<input name="date" type="date" required></label>
      <div class="schedule-time"><label class="time-toggle">시간 지정<input name="hasTime" type="checkbox" role="switch"></label>
      <div class="time-fields"><label>시작 시간<input name="startTime" type="time" step="1"></label><label>종료 시간<input name="dueTime" type="time" step="1"></label></div></div>
      <label>메모<textarea name="description" placeholder="메모를 입력하세요"></textarea></label>
      <div class="schedule-colors"><span>색상</span><div class="color-options">${colors.map(key => `<button type="button" data-color="${key}" aria-label="${colorsKo[key]}">${this.image("current-swatch-" + key)}</button>`).join("")}</div></div>`, async (f, asCopy) => {
      const data = new FormData(f);
      const hasTime = data.has("hasTime");
      const start = String(data.get("startTime") ?? "");
      const input: SaveTodo = {
        date: String(data.get("date")), text: String(data.get("text")), description: String(data.get("description")),
        colorKey: color, hasTime, startTime: hasTime && start ? asSeconds(start) : null,
        dueTime: hasTime ? asSeconds(String(data.get("dueTime"))) : "23:59:00",
      };
      return todo && !asCopy ? api.todos.update(todo.id, input, todo.version) : api.todos.create(input, requestId);
    });
    if (!form) return;
    const field = (name: string) => form.querySelector<HTMLInputElement>("[name=" + name + "]")!;
    field("text").value = todo?.text ?? "";
    field("date").value = todo?.date ?? this.selected;
    field("description").value = todo?.description ?? "";
    const toggle = field("hasTime"), start = field("startTime"), due = field("dueTime");
    toggle.checked = todo?.hasTime ?? false;
    start.value = todo?.startTime ?? "";
    due.value = todo?.dueTime ?? "23:59";
    const applyTime = () => { start.disabled = due.disabled = !toggle.checked; due.required = toggle.checked; };
    toggle.addEventListener("change", applyTime);
    applyTime();
    const swatches = [...form.querySelectorAll<HTMLButtonElement>("[data-color]")];
    const applyColor = () => {
      for (const swatch of swatches) {
        const selected = swatch.dataset.color === color;
        swatch.classList.toggle("chosen", selected);
        swatch.setAttribute("aria-pressed", String(selected));
      }
    };
    for (const swatch of swatches) swatch.addEventListener("click", () => {
      color = swatch.dataset.color as ColorKey;
      this.modalDirty = true;
      applyColor();
    });
    applyColor();
  }

  private editSubtask(todo: CalendarTodoDto): void {
    const requestId = crypto.randomUUID();
    const form = this.openEditor("세부 일정 추가", `<label>세부 일정 제목<input name="text" required></label>
      <label>마감 날짜<input name="dueDate" type="date" required></label><label>마감 시간<input name="dueTime" type="time" step="1" required></label>`, async f => {
      const data = new FormData(f);
      const dueDate = String(data.get("dueDate"));
      const dueTime = asSeconds(String(data.get("dueTime")));
      if (dueDate > todo.date || (dueDate === todo.date && dueTime > todo.dueTime)) {
        return { ok: false, kind: "validation", message: "세부 일정의 마감은 상위 일정의 마감을 넘을 수 없습니다." };
      }
      return api.todos.addSubtask(todo.id, { text: String(data.get("text")), dueDate, dueTime }, requestId);
    });
    if (!form) return;
    const date = form.querySelector<HTMLInputElement>("[name=dueDate]")!;
    date.value = todo.date;
    date.max = todo.date;
    form.querySelector<HTMLInputElement>("[name=dueTime]")!.value = todo.dueTime;
  }
}
