import type { PlannerSettings, SettingsPatch, SyncOutcome } from "../shared/contracts";
import { DevicesView } from "./devicesView";
import { dateAndTime, type ImageMarkup } from "./dom";

const categories = { screen: "일반", dday: "캘린더·메모", sync: "동기화·기기", data: "데이터 관리" } as const;
type Category = keyof typeof categories;
const api = window.plannerWindow;

function option(label: string, key: string, enabled: boolean, help = "", disabled = false): string {
  return `<div class="setting-row"><span class="setting-label">${label}${help ? `<small>${help}</small>` : ""}</span>
    <button class="toggle ${enabled ? "on" : ""}" data-option="${key}" role="switch" aria-label="${label}" aria-checked="${enabled}" ${disabled ? "disabled" : ""}><i></i></button></div>`;
}

export class SettingsView {
  private category: Category = "screen";
  private root?: HTMLElement;
  private settings?: PlannerSettings;
  private startupAvailable = false;
  private version = "";
  private warning = "";
  private message = "";
  private syncMessage = "";
  private busy = false;
  private devices = new DevicesView();

  constructor(private readonly image: ImageMarkup) {}

  mount(root: HTMLElement): void {
    this.root = root;
    root.innerHTML = `<button class="back-button" data-page="home" aria-label="뒤로">${this.image("figma-back")}</button><h1>설정</h1>
      <nav class="settings-sidebar"></nav><section class="settings-panel"></section>`;
    root.addEventListener("click", this.click);
    root.addEventListener("submit", this.submit);
    this.render();
  }

  unmount(): void {
    this.root?.removeEventListener("click", this.click);
    this.root?.removeEventListener("submit", this.submit);
    this.root = undefined;
  }

  connectionChanged(message?: string): void {
    if (message) {
      this.syncMessage = message;
      this.devices.close();
    }
    this.renderStatus();
    void this.devices.refresh();
  }

  initialize(info: Awaited<ReturnType<typeof api.settings.get>>): void {
    this.startupAvailable = info.startupAvailable;
    this.version = info.version;
    this.warning = info.warning ?? "";
    this.update(info.value);
  }

  update(value: PlannerSettings): void {
    const previous = this.settings;
    this.settings = value;
    const withoutTimestamp = ({ sync, ...rest }: PlannerSettings) => ({ ...rest, baseUrl: sync.baseUrl, automatic: sync.automatic });
    if (!previous || JSON.stringify(withoutTimestamp(previous)) !== JSON.stringify(withoutTimestamp(value))) this.render();
    else this.renderStatus();
  }

  syncUpdated(result: SyncOutcome): void {
    let message = "동기화 완료";
    if (!result.notes.ok && !result.todos.ok) message = "동기화 실패 · " + result.notes.message;
    else if (!result.notes.ok) message = "메모 동기화 실패 · " + result.notes.message;
    else if (!result.todos.ok) message = "일정 동기화 실패 · " + result.todos.message;
    this.syncMessage = result.persistenceError ? message + " · " + result.persistenceError : message;
    this.renderStatus();
  }

  private render(): void {
    const nav = this.root?.querySelector(".settings-sidebar");
    const panel = this.root?.querySelector(".settings-panel");
    if (!nav || !panel) return;
    const urlInput = panel.querySelector<HTMLInputElement>("[name=baseUrl]");
    const previousAddress = urlInput?.value;
    const addressFocused = urlInput === document.activeElement;
    const scrollTop = panel.scrollTop;
    nav.innerHTML = Object.entries(categories).map(([key, label]) => `<button class="category-item ${key === this.category ? "active" : ""}" data-category="${key}">${label}</button>`).join("");
    const s = this.settings;
    if (!s) { panel.textContent = this.warning || "설정을 불러오는 중입니다."; return; }
    const section = (label: string, markup: string, extra = "") => `<h2>${label}</h2><div class="settings-card ${extra}">${markup}</div>`;
    const panels: Record<Category, () => string> = {
      screen: () => section("일반",
        option("다크 모드", "darkMode", s.theme.darkMode, "어두운 화면으로 전환합니다.", s.theme.systemTheme) +
        option("시스템 테마 사용", "systemTheme", s.theme.systemTheme, "운영체제의 테마 설정을 따릅니다.") +
        option("시작 앱으로 설정", "startup", s.startup.enabled, this.startupAvailable ? "로그인하면 앱을 자동으로 실행합니다." : "설치된 Windows 앱에서 사용할 수 있습니다.", !this.startupAvailable) +
        '<div class="setting-row compact"><span>시작 화면</span><span class="setting-muted">홈</span></div><div class="setting-row compact"><span>앱 버전</span><span data-app-version class="setting-muted"></span></div>', "general-card"),
      dday: () => section("D-DAY / 캘린더", `<label class="setting-row"><span>주 시작 요일</span><select data-week-start aria-label="주 시작 요일"><option value="0">일요일</option><option value="1">월요일</option></select></label>` +
        option("지난 D-DAY 표시", "showPast", s.calendar.showPast) +
        option("D-DAY 메모 표시", "widget", s.widget.visible, "화면 오른쪽 위에 별도 창으로 표시합니다.") +
        option("D-DAY 알림", "notifications", false, "준비 중", true)) +
        section("메모", option("자동 저장", "autoSave", s.memo.autoSave) + option("삭제 전 확인", "confirmDelete", s.memo.confirmDelete)),
      sync: () => section("동기화", `<form data-sync-form><label class="sync-address">서버 주소<input name="baseUrl" type="url" required placeholder="http://127.0.0.1:5050"></label>
          <div class="sync-buttons"><button class="setting-button" type="submit">주소 저장</button><button class="setting-button" type="button" data-sync="test">연결 테스트</button></div></form>` +
        option("자동 동기화", "automatic", s.sync.automatic, "15초마다 메모와 일정을 확인합니다.") +
        option("Wi-Fi에서만 동기화", "wifi", false, "준비 중", true) +
        '<div class="setting-row"><span>마지막 동기화</span><span class="setting-muted" data-sync-time></span></div><button class="setting-button" data-sync="run">지금 동기화</button><p class="setting-help" data-sync-status role="status"></p>') +
        section("동기화 서버", '<p class="setting-help">Windows 서버 앱을 다운로드해 실행한 뒤 연결을 테스트하세요. 같은 PC에서는 기본 주소를 사용합니다.</p><button class="setting-button" data-sync="download">서버 앱 다운로드</button>') +
        section("기기 관리", '<div data-devices></div>'),
      data: () => section("데이터 관리", '<button class="setting-button" disabled>데이터 백업</button><button class="setting-button" disabled>데이터 복원</button><button class="setting-button danger" disabled>전체 데이터 초기화</button>'),
    };
    panel.innerHTML = '<p class="setting-help" data-settings-message role="status"></p>' + panels[this.category]();
    this.devices.mount(panel.querySelector<HTMLElement>("[data-devices]") ?? undefined);
    const url = panel.querySelector<HTMLInputElement>("[name=baseUrl]");
    if (url) { url.value = previousAddress ?? s.sync.baseUrl; if (addressFocused) url.focus(); }
    const version = panel.querySelector("[data-app-version]");
    if (version) version.textContent = this.version;
    const week = panel.querySelector<HTMLSelectElement>("[data-week-start]");
    if (week) {
      week.value = String(s.calendar.weekStartsOn);
      week.addEventListener("change", () => { void this.save({ calendar: { weekStartsOn: week.value === "1" ? 1 : 0 } }).then(ok => { if (!ok) this.render(); }); });
    }
    panel.scrollTop = scrollTop;
    this.renderStatus();
  }

  showError(message: string): void {
    this.warning = message;
    this.render();
  }

  private renderStatus(): void {
    const write = (selector: string, value: string) => {
      const node = this.root?.querySelector<HTMLElement>(selector);
      if (node) { node.textContent = value; node.hidden = !value; }
    };
    write("[data-settings-message]", [this.warning, this.message].filter(Boolean).join(" · "));
    const last = this.settings?.sync.lastSuccessfulSyncAt;
    write("[data-sync-time]", last ? dateAndTime(last) : "동기화 기록 없음");
    write("[data-sync-status]", this.syncMessage);
    this.root?.querySelectorAll<HTMLButtonElement>("[data-sync], [data-sync-form] button").forEach(node => { node.disabled = this.busy; });
  }

  private async save(patch: SettingsPatch): Promise<boolean> {
    this.message = "";
    try {
      const result = await api.settings.update(patch);
      if (result.ok) { this.update(result.value); return true; }
      this.message = result.message;
    } catch { this.message = "설정을 저장하지 못했습니다."; }
    this.renderStatus();
    return false;
  }

  private readonly submit = (event: SubmitEvent) => {
    const form = event.target;
    if (!(form instanceof HTMLFormElement) || !form.matches("[data-sync-form]")) return;
    event.preventDefault();
    if (this.busy) return;
    const address = new FormData(form).get("baseUrl");
    if (typeof address !== "string") return;
    void this.run(async () => {
      if (await this.save({ sync: { baseUrl: address } })) {
        const input = this.root?.querySelector<HTMLInputElement>("[name=baseUrl]");
        if (input && this.settings) input.value = this.settings.sync.baseUrl;
        this.syncMessage = "서버 주소를 저장했습니다.";
      }
    });
  };

  private readonly click = (event: MouseEvent) => {
    const node = event.target instanceof Element ? event.target.closest("button") : null;
    if (!node || node.disabled) return;
    const { category, option: key, sync } = node.dataset;
    if (category && Object.hasOwn(categories, category)) {
      this.category = category as Category;
      this.message = "";
      this.render();
    }
    const s = this.settings;
    if (!s) return;
    const patches: Record<string, SettingsPatch> = {
      darkMode: { theme: { darkMode: !s.theme.darkMode } },
      systemTheme: { theme: { systemTheme: !s.theme.systemTheme } },
      startup: { startup: { enabled: !s.startup.enabled } },
      showPast: { calendar: { showPast: !s.calendar.showPast } },
      autoSave: { memo: { autoSave: !s.memo.autoSave } },
      confirmDelete: { memo: { confirmDelete: !s.memo.confirmDelete } },
      automatic: { sync: { automatic: !s.sync.automatic } },
      widget: { widget: { visible: !s.widget.visible } },
    };
    if (key && patches[key]) void this.save(patches[key]);
    if (sync === "test") {
      const address = this.root?.querySelector<HTMLInputElement>("[name=baseUrl]")?.value ?? s.sync.baseUrl;
      void this.run(async () => {
        this.syncMessage = "연결을 확인하는 중입니다.";
        this.renderStatus();
        const result = await api.sync.test(address);
        this.syncMessage = result.ok ? "서버에 연결되었습니다." : result.message;
      });
    }
    if (sync === "run") void this.run(async () => {
      this.syncMessage = "동기화 중입니다.";
      this.renderStatus();
      this.syncUpdated(await api.sync.run());
    });
    if (sync === "download") void this.run(async () => {
      const result = await api.sync.downloadServer();
      if (!result.ok) this.syncMessage = result.message;
      else if (result.value) this.syncMessage = "다운로드한 서버 앱을 실행한 뒤 연결을 테스트하세요.";
    });
  };

  private async run(action: () => Promise<void>): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    this.renderStatus();
    try { await action(); }
    catch { this.syncMessage = "요청을 완료하지 못했습니다. 다시 시도해 주세요."; }
    finally { this.busy = false; this.renderStatus(); }
  }
}
