import { toDataURL } from "qrcode";
import type { ApiResult, ConnectedDevice, DeviceAction, DeviceActionValue, DeviceConnection, PairingInfo } from "../shared/contracts";
import { button, confirmAction, element } from "./dom";

const api = window.plannerWindow;
async function deviceRun(action: DeviceAction): Promise<ApiResult<DeviceActionValue>> {
  try { return await api.devices.run(action); }
  catch { return { ok: false, kind: "network", message: "기기 요청을 완료하지 못했습니다." }; }
}
type Enrollment = "create" | "claim" | "recover";

export class DevicesView {
  private root?: HTMLElement;
  private dialog?: HTMLDialogElement;
  private revision = 0;

  mount(root?: HTMLElement): void {
    this.revision++;
    this.root = root;
    void this.refresh();
  }

  close(): void { this.dialog?.close(); }

  async refresh(): Promise<void> {
    const root = this.root;
    if (!root) return;
    const revision = ++this.revision;
    const status = await deviceRun({ kind: "status" });
    if (revision !== this.revision || !root.isConnected) return;
    root.replaceChildren();
    if (!status.ok) { root.textContent = status.message; return; }
    const connection = status.value as DeviceConnection | null;
    if (!connection) {
      root.append(element("p", "공용 서버에 연결하려면 위에 HTTPS 서버 주소를 저장하세요.", "setting-help"));
      const actions = element("div", "", "sync-buttons");
      const enroll: [Enrollment, string][] = [
        ["create", "새 동기화 공간 만들기"],
        ["claim", "주 기기에 연결하기"],
        ["recover", "복구 키로 주 기기 복구"],
      ];
      for (const [kind, label] of enroll) actions.append(button(label, () => this.enroll(kind, label), "setting-button"));
      root.append(actions);
      return;
    }

    const result = await deviceRun({ kind: "devices" });
    if (revision !== this.revision || !root.isConnected) return;
    if (!result.ok) {
      root.append(element("p", result.message, "setting-help"), button("다시 확인", () => { void this.refresh(); }, "setting-button"));
      return;
    }
    const devices = result.value as ConnectedDevice[];
    const isPrimary = devices.find(device => device.deviceId === connection.deviceId)?.role === "primary";
    if (isPrimary) {
      const issue = element("div", "", "sync-buttons");
      issue.append(button("QR로 기기 연결", () => { void this.startPairing("qr"); }, "setting-button"),
        button("일회용 코드로 연결", () => { void this.startPairing("manual"); }, "setting-button"));
      root.append(issue);
    }
    for (const device of devices) {
      const self = device.deviceId === connection.deviceId;
      const label = device.deviceName + (self ? " (이 기기)" : "") + (device.role === "primary" ? " · 주 기기" : " · 보조 기기");
      const row = element("div", "", "device-row");
      row.append(element("span", label));
      if (device.role === "secondary" && (isPrimary || self)) {
        const actions = element("div", "", "sync-buttons");
        actions.append(button(self ? "이 기기 연결 해제" : "연결 해제", () => {
          void this.manage(root, { kind: "revoke", id: device.deviceId }, label + " 연결을 해제할까요?");
        }, "setting-button"));
        if (isPrimary) actions.append(button("주 기기 권한 넘기기", () => {
          void this.manage(root, { kind: "promote", id: device.deviceId }, label + "에 주 기기 권한을 넘길까요?");
        }, "setting-button"));
        row.append(actions);
      }
      root.append(row);
    }
  }

  private async manage(root: HTMLElement, action: DeviceAction, question: string): Promise<void> {
    if (!await confirmAction(root, question, "확인")) return;
    const result = await deviceRun(action);
    if (!result.ok) this.notice("기기 관리", result.message);
    await this.refresh();
  }

  private open(title: string): HTMLDialogElement {
    this.dialog?.close();
    const dialog = element("dialog", "", "device-dialog");
    dialog.setAttribute("aria-label", title);
    dialog.append(element("h2", title));
    document.body.append(dialog);
    this.dialog = dialog;
    dialog.addEventListener("close", () => {
      dialog.remove();
      if (this.dialog === dialog) this.dialog = undefined;
    }, { once: true });
    dialog.showModal();
    return dialog;
  }

  private notice(title: string, message: string): void {
    const dialog = this.open(title);
    dialog.append(element("p", message), button("확인", () => dialog.close(), "setting-button"));
  }

  private enroll(kind: Enrollment, title: string): void {
    const dialog = this.open(title);
    const form = element("form");
    const nameLabel = element("label", "기기 이름");
    const name = element("input");
    name.maxLength = 100;
    name.required = true;
    name.value = "Windows PC";
    nameLabel.append(name);
    const codeLabel = element("label", kind === "create" ? "서버 초대 코드 (서버 정책에 따라 필요)" :
      kind === "recover" ? "복구 키" : "일회용 코드");
    const code = element("input");
    code.type = kind === "claim" ? "text" : "password";
    code.maxLength = 256;
    code.required = kind !== "create";
    code.autocomplete = "off";
    codeLabel.append(code);
    const status = element("p", "", "setting-help");
    status.setAttribute("role", "status");
    const submit = button("연결", () => {}, "setting-button");
    submit.type = "submit";
    form.append(nameLabel, codeLabel, status, submit, button("닫기", () => dialog.close(), "setting-button"));
    dialog.append(form);
    form.addEventListener("submit", async event => {
      event.preventDefault();
      if (submit.disabled) return;
      submit.disabled = true;
      try {
        let result = await deviceRun({ kind, deviceName: name.value, code: code.value });
        if (kind === "claim" && result.ok && result.value && "status" in result.value) {
          status.textContent = "주 기기의 승인을 기다리는 중입니다.";
          do {
            await new Promise(resolve => setTimeout(resolve, 2500));
            if (!dialog.open) return;
            result = await deviceRun({ kind: "wait" });
          } while (result.ok && result.value && "status" in result.value);
        }
        if (!result.ok) { status.textContent = result.message; return; }
        if (result.value && "recoveryKey" in result.value && result.value.recoveryKey) {
          this.recovery(result.value.recoveryKey);
        } else if (dialog.open) dialog.close();
        void this.refresh();
      } catch {
        status.textContent = "연결 요청을 완료하지 못했습니다.";
      } finally {
        submit.disabled = false;
      }
    });
  }

  private recovery(key: string): void {
    const dialog = this.open("복구 키 보관");
    dialog.addEventListener("cancel", event => event.preventDefault());
    const output = element("input");
    output.value = key;
    output.readOnly = true;
    const label = element("label", "주 기기를 잃어버렸을 때 필요한 복구 키입니다. 지금 한 번만 표시됩니다.");
    label.append(output);
    const confirm = element("input");
    confirm.type = "checkbox";
    const check = element("label", "안전하게 보관했습니다.");
    check.prepend(confirm);
    const done = button("완료", () => dialog.close(), "setting-button");
    done.disabled = true;
    confirm.addEventListener("change", () => { done.disabled = !confirm.checked; });
    const copy = button("복사", () => {
      void navigator.clipboard.writeText(key).catch(() => { output.select(); });
    }, "setting-button");
    dialog.append(label, copy, check, done);
  }

  private async startPairing(mode: "qr" | "manual"): Promise<void> {
    if (this.dialog?.open) return;
    const dialog = this.open("새 기기 연결");
    const status = element("p", "페어링 코드를 만드는 중입니다.", "setting-help");
    status.setAttribute("role", "status");
    dialog.append(status, button("닫기", () => dialog.close(), "setting-button"));
    const result = await deviceRun({ kind: "issue", mode });
    if (!result.ok) { status.textContent = result.message; return; }
    const pairing = result.value as PairingInfo;
    if (!dialog.open) {
      await deviceRun({ kind: "cancel", id: pairing.pairingId });
      return;
    }
    let ended = false;
    const times = element("p", "", "setting-help");
    dialog.insertBefore(times, status);
    if (pairing.qrPayload) {
      try {
        const qr = element("img");
        qr.alt = "기기 연결 QR 코드";
        qr.width = 200;
        qr.height = 200;
        qr.src = await toDataURL(pairing.qrPayload, { width: 240, margin: 2 });
        dialog.insertBefore(qr, times);
      } catch { status.textContent = "QR을 표시하지 못했습니다."; }
    } else {
      dialog.insertBefore(element("strong", pairing.manualCode ?? ""), times);
    }
    if (!dialog.open) {
      await deviceRun({ kind: "cancel", id: pairing.pairingId });
      return;
    }
    const approve = button("연결 승인", async () => {
      if (approve.disabled) return;
      approve.disabled = true;
      const approved = await deviceRun({ kind: "approve", id: pairing.pairingId });
      status.textContent = approved.ok ? "승인했습니다. 연결이 완료될 때까지 기다려 주세요." : approved.message;
      if (approved.ok) approve.hidden = true;
      approve.disabled = false;
    }, "setting-button");
    approve.hidden = true;
    dialog.insertBefore(approve, dialog.lastElementChild);
    const deadline = Date.parse(pairing.expiresAt);
    const stopTimers = () => { clearInterval(counter); clearInterval(poll); };
    const counter = setInterval(() => {
      const remaining = Math.max(0, Math.ceil((deadline - Date.now()) / 1000));
      times.textContent = remaining ? "남은 시간 " + remaining + "초" : "코드가 만료되었습니다.";
      if (!remaining) { ended = true; approve.hidden = true; stopTimers(); }
    }, 250);
    let polling = false;
    const poll = setInterval(async () => {
      if (!dialog.open || ended || polling) return;
      polling = true;
      try {
        const state = await deviceRun({ kind: "pairing", id: pairing.pairingId });
        if (!state.ok) { status.textContent = state.message; return; }
        if (!state.value || !("status" in state.value)) return;
        if (state.value.status === "awaiting_approval") {
          const platform = state.value.pendingPlatform === "android" ? "Android" :
            state.value.pendingPlatform === "electron" ? "PC" : state.value.pendingPlatform;
          const device = (state.value.pendingDeviceName ?? "새 기기") + (platform ? " (" + platform + ")" : "");
          status.textContent = device + "에서 연결을 요청했습니다.";
          approve.hidden = false;
        } else if (["completed", "expired", "cancelled"].includes(state.value.status)) {
          ended = true;
          stopTimers();
          approve.hidden = true;
          status.textContent = state.value.status === "completed" ? "기기 연결이 완료되었습니다." : "페어링이 종료되었습니다.";
          void this.refresh();
        }
      } finally { polling = false; }
    }, 2500);
    dialog.addEventListener("close", () => {
      clearInterval(counter);
      clearInterval(poll);
      if (!ended) void deviceRun({ kind: "cancel", id: pairing.pairingId });
    }, { once: true });
  }
}
