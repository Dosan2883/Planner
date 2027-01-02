import { defaultBaseUrl, type ApiResult, type NoteDto, type PlannerSettings } from "../shared/contracts";
import { button, confirmAction, dateAndTime, element, labelForNote } from "./dom";

const api = window.plannerWindow;
type Draft = {
  key: string;
  address: string;
  id?: string;
  version?: number;
  conflict?: NoteDto;
  text: string;
  saved: string;
  error?: string;
  pending?: Promise<boolean>;
  deleting?: boolean;
};

export class NotesView {
  private root?: HTMLElement;
  private result?: ApiResult<NoteDto[]>;
  private request = 0;
  private draft?: Draft;
  private readonly drafts = new Map<string, Draft>();
  private timer?: ReturnType<typeof setTimeout>;

  constructor(private settings: () => PlannerSettings | undefined) {}

  private address(): string { return this.settings()?.sync.baseUrl ?? defaultBaseUrl; }

  mount(root: HTMLElement): void {
    this.root = root;
    this.render();
    void this.refresh();
  }

  unmount(): void {
    clearTimeout(this.timer);
    this.root = undefined;
  }

  settingsChanged(previous?: PlannerSettings): void {
    if (previous && previous.sync.baseUrl !== this.settings()?.sync.baseUrl) {
      clearTimeout(this.timer);
      this.draft = undefined;
      this.request++;
      this.result = undefined;
      this.render();
      void this.refresh();
    }
    if (previous?.memo.autoSave !== this.settings()?.memo.autoSave) {
      clearTimeout(this.timer);
      if (this.settings()?.memo.autoSave) this.scheduleSave();
      this.renderState();
    }
  }

  resetConnection(error?: ApiResult<never>): void {
    clearTimeout(this.timer);
    this.request++;
    this.draft = undefined;
    this.drafts.clear();
    this.result = error;
    this.render();
  }

  async refresh(snapshot?: ApiResult<NoteDto[]>): Promise<void> {
    if (!this.root) return;
    const request = ++this.request;
    let result: ApiResult<NoteDto[]>;
    try { result = snapshot ?? await api.notes.list(); }
    catch { result = { ok: false, kind: "network", message: "메모를 불러오지 못했습니다." }; }
    if (request !== this.request) return;
    if (result.ok) result = { ok: true, value: [...result.value].sort((a, b) => Date.parse(b.updatedAt) - Date.parse(a.updatedAt)) };
    this.result = result;
    if (!this.draft) this.render();
  }

  hasUnsaved(): boolean {
    return [...this.drafts.values()].some(draft => draft.text !== draft.saved || draft.pending || draft.deleting);
  }

  isEditing(): boolean { return this.draft !== undefined; }

  async leaveEditor(): Promise<boolean> {
    const draft = this.draft;
    if (!draft) return true;
    if (draft.deleting) return false;
    clearTimeout(this.timer);
    if (draft.pending && !await draft.pending) return false;
    if (this.settings()?.memo.autoSave && draft.text !== draft.saved) {
      if (!draft.id && !draft.text.trim()) {
        this.drafts.delete(draft.address + "/" + draft.key);
      } else if (!await this.save(draft)) return false;
      if (draft.text !== draft.saved && draft.text.trim()) return false;
    }
    if (draft.text === draft.saved) this.drafts.delete(draft.address + "/" + draft.key);
    this.draft = undefined;
    this.render();
    return true;
  }

  private edit(note?: NoteDto, existing?: Draft): void {
    const address = this.address();
    const key = existing?.key ?? note?.id ?? crypto.randomUUID();
    const original = note?.text ?? "";
    this.draft = existing ?? this.drafts.get(address + "/" + key) ?? { key, address, id: note?.id, version: note?.version, text: original, saved: original };
    this.drafts.set(address + "/" + key, this.draft);
    this.render();
    this.root?.querySelector("textarea")?.focus();
  }

  private scheduleSave(): void {
    clearTimeout(this.timer);
    const draft = this.draft;
    if (draft && this.settings()?.memo.autoSave && !draft.pending && !draft.deleting && !draft.conflict && draft.text.trim() && draft.text !== draft.saved) {
      this.timer = setTimeout(() => { void this.save(draft); }, 700);
    }
  }

  private save(draft: Draft): Promise<boolean> {
    clearTimeout(this.timer);
    if (draft.pending) return draft.pending;
    if (draft.address !== this.address()) return Promise.resolve(false);
    if (draft.text === draft.saved) return Promise.resolve(true);
    if (!draft.text.trim()) {
      draft.error = "메모 내용을 입력해 주세요.";
      this.renderState();
      return Promise.resolve(false);
    }
    const text = draft.text;
    draft.error = undefined;
    draft.pending = (async () => {
      try {
        const result = draft.id ? await api.notes.update(draft.id, text, draft.version) : await api.notes.create(text, draft.key);
        if (!result.ok) {
          draft.error = result.message;
          if (result.kind === "conflict") {
            draft.conflict = result.current;
            if (this.draft === draft) this.render();
          }
          return false;
        }
        draft.id = result.value.id;
        draft.version = result.value.version;
        draft.saved = result.value.text;
        if (draft.saved !== text && draft.address === this.address()) {
          const update = await api.notes.update(draft.id, text, draft.version);
          if (!update.ok) { draft.error = update.message; return false; }
          draft.saved = update.value.text;
          draft.version = update.value.version;
        }
        return true;
      } catch {
        draft.error = "메모를 저장하지 못했습니다.";
        return false;
      }
    })().then(ok => {
      draft.pending = undefined;
      this.renderState();
      if (ok && this.draft === draft) this.scheduleSave();
      return ok;
    });
    this.renderState();
    return draft.pending;
  }

  private async remove(draft: Draft): Promise<void> {
    if (draft.deleting || draft.pending || !this.root) return;
    clearTimeout(this.timer);
    draft.deleting = true;
    this.renderState();
    try {
      if (this.settings()?.memo.confirmDelete && !await confirmAction(this.root, "이 메모를 삭제할까요?", "삭제")) return;
      if (draft.address !== this.address()) return;
      if (draft.id) {
        const result = await api.notes.remove(draft.id, draft.version);
        if (!result.ok) { draft.error = result.message; return; }
      }
      this.drafts.delete(draft.address + "/" + draft.key);
      if (this.draft === draft) this.draft = undefined;
      this.render();
    } catch { draft.error = "메모를 삭제하지 못했습니다."; }
    finally {
      draft.deleting = false;
      this.renderState();
      if (this.draft === draft && !draft.error) this.scheduleSave();
    }
  }

  private render(): void {
    if (!this.root) return;
    this.root.replaceChildren();
    const draft = this.draft;
    if (!draft) {
      const heading = element("div", "", "memo-heading-row");
      const title = element("div", "", "memo-heading");
      title.append(element("strong", "메모"));
      const result = this.result;
      if (result?.ok) title.append(element("small", result.value.length + "개 메모"));
      const add = button("＋", () => this.edit(), "floating-add");
      add.dataset.memoAdd = "";
      add.setAttribute("aria-label", "메모 추가");
      heading.append(title, add);
      const list = element("div", "", "memo-list");
      if (!result) list.append(element("p", "메모를 불러오는 중입니다."));
      else if (!result.ok) list.append(element("p", result.message), button("다시 시도", () => { void this.refresh(); }, "setting-button"));
      else if (!result.value.length) list.append(element("p", "저장된 메모가 없습니다."));
      const notes = result?.ok ? result.value : [];
      const drafts = [...this.drafts.values()].filter(item => item.address === this.address());
      const represented = new Set<string>();
      for (const note of notes) {
        const pending = drafts.find(item => item.id === note.id);
        if (pending) represented.add(pending.key);
        list.append(this.card(pending?.text ?? note.text, pending ? "미저장 초안" : dateAndTime(note.updatedAt), () => this.edit(note, pending)));
      }
      for (const pending of drafts) {
        if (!represented.has(pending.key)) list.prepend(this.card(pending.text, "미저장 초안", () => this.edit(undefined, pending)));
      }
      this.root.append(heading, list);
      return;
    }

    const editor = element("div", "", "memo-editor");
    const toolbar = element("div", "", "memo-editor-toolbar");
    const status = element("small");
    status.dataset.memoStatus = "";
    status.setAttribute("role", "status");
    const remove = button("삭제", () => { void this.remove(draft); });
    remove.dataset.memoDelete = "";
    toolbar.append(element("strong", "메모"), status, remove);
    const paper = element("div", "", "memo-editor-paper");
    const title = element("strong", labelForNote(draft.text), "memo-derived-title");
    const textarea = element("textarea", "", "memo-textarea");
    textarea.setAttribute("aria-label", "메모 내용");
    textarea.placeholder = "내용을 입력하세요";
    textarea.value = draft.text;
    const fit = () => {
      textarea.style.height = "22.4px";
      textarea.style.height = Math.max(22.4, textarea.scrollHeight) + "px";
    };
    textarea.addEventListener("input", () => {
      draft.text = textarea.value;
      draft.error = undefined;
      title.textContent = labelForNote(draft.text);
      fit();
      this.scheduleSave();
      this.renderState();
    });
    paper.append(title, textarea, element("div", "", "memo-content-divider"));
    const actions = element("div", "", "memo-actions");
    const back = button("목록", () => { void this.leaveEditor(); });
    const save = button("저장", () => { void this.save(draft); }, "primary-action");
    save.dataset.memoSave = "";
    actions.append(back, save);
    if (draft.conflict) {
      actions.append(button("서버 최신본 반영", () => {
        const current = draft.conflict;
        if (!current) return;
        this.drafts.delete(draft.address + "/" + draft.key);
        this.edit(current);
      }), button("내 초안을 새 메모로 저장", () => {
        this.drafts.delete(draft.address + "/" + draft.key);
        const copy = { key: crypto.randomUUID(), address: draft.address, saved: "", text: draft.text };
        this.edit(undefined, copy);
        void this.save(copy);
      }));
    }
    editor.append(toolbar, paper, actions);
    this.root.append(editor);
    fit();
    this.renderState();
  }

  private card(text: string, timestamp: string, edit: () => void): HTMLButtonElement {
    const card = button("", edit, "memo-card");
    card.dataset.memoEdit = "";
    const top = element("span", "", "memo-card-top");
    top.append(element("strong", labelForNote(text)));
    card.append(top, element("span", text.trim(), "memo-card-preview"), element("small", timestamp, "memo-card-meta"));
    return card;
  }

  private renderState(): void {
    const draft = this.draft;
    if (!draft || !this.root) return;
    const status = this.root.querySelector<HTMLElement>("[data-memo-status]");
    if (status) {
      status.textContent = draft.error ?? (draft.deleting ? "삭제 중" : draft.pending ? "저장 중"
        : draft.text !== draft.saved ? "저장 안 됨" : draft.id ? "저장 완료" : "새 메모");
    }
    const save = this.root.querySelector<HTMLButtonElement>("[data-memo-save]");
    if (save) {
      save.hidden = this.settings()?.memo.autoSave === true && !draft.error;
      save.disabled = !!draft.pending || !!draft.deleting || draft.text === draft.saved;
    }
    const remove = this.root.querySelector<HTMLButtonElement>("[data-memo-delete]");
    if (remove) remove.disabled = !!draft.pending || !!draft.deleting;
  }
}
