import type { ApiResult, ConnectedDevice, DeviceActionValue, PairingInfo, PairingStatus } from "../shared/contracts";
import { ApiClient, failure, hasText, isId, isTimestamp, noContent, record, success } from "./api";
import { DeviceTokenStore, isCredentials, type DeviceCredentials } from "./auth";

type Waiting = { status: "awaiting_approval"; claimToken: string; expiresAt?: string };
const isWaiting = (value: unknown): value is Waiting =>
  record(value) && value.status === "awaiting_approval" && typeof value.claimToken === "string";
const isPairing = (value: unknown): value is PairingInfo =>
  record(value) && isId(value.pairingId) && isTimestamp(value.expiresAt)
  && (value.qrPayload === null || typeof value.qrPayload === "string")
  && (value.manualCode === null || typeof value.manualCode === "string");
const isStatus = (value: unknown): value is PairingStatus => record(value) && typeof value.status === "string";
const isDevices = (value: unknown): value is ConnectedDevice[] => Array.isArray(value) && value.every(item =>
  record(item) && isId(item.deviceId) && typeof item.deviceName === "string"
  && (item.role === "primary" || item.role === "secondary") && typeof item.platform === "string" && isTimestamp(item.lastSeenAt));

export class DeviceManager {
  private waiting?: { origin: string; token: string; expiresAt?: string };
  private connecting = false;
  private generation = 0;

  reset(): void { this.waiting = undefined; this.generation++; }

  constructor(
    private readonly store: DeviceTokenStore,
    private readonly origin: () => string,
    private readonly authorizedClient: () => ApiClient,
    private readonly onChange: (message?: string) => void,
  ) {}

  async run(input: unknown): Promise<ApiResult<DeviceActionValue>> {
    if (!record(input)) return failure("validation", "기기 설정을 확인해 주세요.");
    const origin = this.origin();
    const generation = this.generation;
    const status = this.store.status(origin);
    if (input.kind === "status") return success(status);
    if (!origin.startsWith("https://")) return failure("validation", "공용 동기화 서버의 HTTPS 주소를 먼저 저장해 주세요.");
    if (!status) {
      if (!this.store.available()) return failure("storage", "운영체제의 안전한 토큰 저장소를 사용할 수 없습니다.");
      if (this.connecting) return failure("validation", "다른 연결 요청을 처리 중입니다.");
      this.connecting = true;
      try { return await this.connect(origin, input, generation); }
      finally { this.connecting = false; }
    }

    const api = this.authorizedClient();
    if (input.kind === "devices") {
      const result = await api.request("GET", "/api/devices", isDevices);
      if (generation !== this.generation || origin !== this.origin()) return failure("validation", "서버 연결 정보가 변경되었습니다.");
      if (result.ok) {
        const ownDevice = result.value.find(device => device.deviceId === status.deviceId);
        const session = this.store.forOrigin(origin);
        if (session && ownDevice && ownDevice.role !== session.role) {
          try { this.store.save(origin, { ...session, role: ownDevice.role }); }
          catch { return failure("storage", "기기 연결 정보를 저장하지 못했습니다."); }
        }
      }
      return result;
    }
    if (input.kind === "issue" && (input.mode === "manual" || input.mode === "qr"))
      return await api.request("POST", "/api/pairing", isPairing, { mode: input.mode });
    if (!isId(input.id)) return failure("validation", "기기 또는 페어링을 선택해 주세요.");
    const pairing = "/api/pairing/" + input.id;
    const device = "/api/devices/" + input.id;
    switch (input.kind) {
      case "pairing": return await api.request("GET", pairing, isStatus);
      case "approve": return await api.request("POST", pairing + "/approve", isStatus);
      case "cancel": return await api.request("DELETE", pairing, noContent);
      case "revoke": {
        const result = await api.request("DELETE", device, noContent);
        if (generation !== this.generation || origin !== this.origin()) return failure("validation", "서버 연결 정보가 변경되었습니다.");
        if (result.ok && input.id === status.deviceId) {
          this.store.clear();
          this.onChange("이 기기의 연결을 해제했습니다.");
        }
        return result;
      }
      case "promote": {
        const result = await api.request("POST", device + "/promote", record);
        if (!result.ok) return result;
        if (generation !== this.generation || origin !== this.origin()) return failure("validation", "서버 연결 정보가 변경되었습니다.");
        const session = this.store.forOrigin(origin);
        try { if (session) this.store.save(origin, { ...session, role: "secondary" }); }
        catch { return failure("storage", "기기 연결 정보를 저장하지 못했습니다."); }
        return success(undefined);
      }
      default: return failure("validation", "지원하지 않는 기기 작업입니다.");
    }
  }

  private async connect(origin: string, input: Record<string, unknown>, generation: number): Promise<ApiResult<DeviceActionValue>> {
    const api = new ApiClient(origin);
    const validCode = input.kind === "create" && input.code === undefined
      || typeof input.code === "string" && input.code.trim().length <= 256;
    let result;
    if (input.kind === "wait") {
      if (this.waiting?.origin !== origin || (this.waiting.expiresAt && Date.parse(this.waiting.expiresAt) <= Date.now())) {
        this.waiting = undefined;
        return failure("missing", "페어링 시간이 만료되었습니다. 새 코드를 입력해 주세요.");
      }
      result = await api.request("POST", "/api/pairing/claim/status",
        (value): value is Waiting | DeviceCredentials => isCredentials(value) || isStatus(value) && value.status === "awaiting_approval",
        { claimToken: this.waiting.token });
    } else {
      if (!hasText(input.deviceName) || input.deviceName.trim().length > 100 || !validCode)
        return failure("validation", "기기 이름과 연결 정보를 확인해 주세요.");
      const device = { deviceName: input.deviceName.trim(), platform: "electron" };
      if (input.kind === "create") result = await api.request("POST", "/api/spaces", isCredentials,
        { ...device, serverInviteCode: input.code });
      if (input.kind === "recover") result = await api.request("POST", "/api/spaces/recover", isCredentials,
        { ...device, recoveryKey: String(input.code).trim() });
      if (input.kind === "claim") result = await api.request("POST", "/api/pairing/claim",
        (value): value is Waiting | DeviceCredentials => isCredentials(value) || isWaiting(value),
        { ...device, code: String(input.code).trim() });
    }
    if (!result) return failure("validation", "지원하지 않는 연결 작업입니다.");
    if (!result.ok) return result;
    if (generation !== this.generation || origin !== this.origin() || this.store.status(origin))
      return failure("validation", "서버 연결 정보가 변경되었습니다.");
    if (isWaiting(result.value)) this.waiting = { origin, token: result.value.claimToken, expiresAt: result.value.expiresAt };
    if (!isCredentials(result.value)) return success({ status: "awaiting_approval" });
    this.waiting = undefined;
    try { this.store.save(origin, result.value); }
    catch { return failure("storage", "기기 연결 정보를 안전하게 저장하지 못했습니다."); }
    this.onChange();
    return success({ recoveryKey: result.value.recoveryKey });
  }
}
