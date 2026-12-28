import { safeStorage } from "electron";
import { mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from "node:fs";
import path from "node:path";
import type { DeviceConnection } from "../shared/contracts";
import { isId, normalizeBaseUrl, record } from "./api";

export type DeviceCredentials = Omit<DeviceConnection, "connected"> & {
  deviceToken: string;
  recoveryKey?: string | null;
};

export function isCredentials(value: unknown): value is DeviceCredentials {
  return record(value) && isId(value.spaceId) && isId(value.deviceId)
    && typeof value.deviceName === "string" && (value.role === "primary" || value.role === "secondary")
    && typeof value.deviceToken === "string" && /^pln_dev_[\w-]{43}$/.test(value.deviceToken)
    && (value.recoveryKey == null || (typeof value.recoveryKey === "string" && /^pln_rec_[\w-]{43}$/.test(value.recoveryKey)));
}

type Session = Omit<DeviceCredentials, "recoveryKey"> & { origin: string };

export class DeviceTokenStore {
  private readonly file: string;
  private session?: Session;

  constructor(directory: string) {
    this.file = path.join(directory, "planner-device.bin");
    try {
      const data: unknown = JSON.parse(safeStorage.decryptString(readFileSync(this.file)));
      const origin = record(data) ? data.origin : undefined;
      if (isCredentials(data) && typeof origin === "string"
          && normalizeBaseUrl(origin) === origin && origin.startsWith("https://")) {
        this.session = { ...data, origin };
      }
    } catch { /* A missing or unreadable token requires connecting the device again. */ }
  }

  forOrigin(origin: string): Session | undefined {
    return this.session?.origin === origin ? this.session : undefined;
  }

  status(origin: string): DeviceConnection | null {
    const session = this.forOrigin(origin);
    if (!session) return null;
    const { deviceId, deviceName, spaceId, role } = session;
    return { connected: true, deviceId, deviceName, spaceId, role };
  }

  available(): boolean {
    return safeStorage.isEncryptionAvailable()
      && (process.platform !== "linux" || safeStorage.getSelectedStorageBackend() !== "basic_text");
  }

  save(origin: string, credentials: DeviceCredentials): void {
    if (!this.available()) {
      throw new Error("Secure storage unavailable");
    }
    const { deviceId, deviceName, spaceId, role, deviceToken } = credentials;
    const session = { origin, deviceId, deviceName, spaceId, role, deviceToken };
    const temp = this.file + ".tmp";
    try {
      mkdirSync(path.dirname(this.file), { recursive: true });
      writeFileSync(temp, safeStorage.encryptString(JSON.stringify(session)), { mode: 0o600 });
      renameSync(temp, this.file);
      this.session = session;
    } finally {
      rmSync(temp, { force: true });
    }
  }

  clear(): void {
    this.session = undefined;
    rmSync(this.file, { force: true });
  }
}
