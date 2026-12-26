import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import crypto from 'node:crypto';
import {
  computeAuthProofHex,
  derivePasswordVerifier,
  generateDeviceId9,
  generateRandomHex,
} from './crypto';

export type NetworkSmoothProfile = 'lan_smooth' | 'balanced' | 'cross_network';

export interface TrustedHostRecord {
  hostUuid: string;
  hostId: string;
  hostName: string;
  certFingerprint: string;
  lastIp: string;
  port: number;
  pairedAtMs: number;
}

export interface HistoryRecord {
  id: string;
  hostName: string;
  hostId: string;
  hostIp: string;
  port: number;
  connectedAtMs: number;
  durationSeconds: number;
  status: string;
}

export interface WindowsAppSettings {
  // 1. Umum
  deviceName: string;
  language: 'id' | 'en';
  theme: 'light' | 'dark' | 'system';
  minimizeToTray: boolean;
  autoStartBackground: boolean;
  // 2. Keamanan (Controller & Host)
  requireSasFirstPair: boolean;
  viewOnlyDefault: boolean;
  hostEnabled: boolean;
  hostRequireAcceptReject: boolean;
  hostPasswordEnabled: boolean;
  hostPasswordAutoApprove: boolean;
  hostViewOnly: boolean;
  lockAfterSession: boolean;
  preventSleepWhileHosting: boolean;
  defaultCameraDeviceId: string;
  defaultMicDeviceId: string;
  // 3. Tampilan & Video / Kelancaran
  videoPreset: 'default' | 'balanced' | 'data_saver';
  networkProfile: NetworkSmoothProfile;
  showPerformanceMetrics: boolean;
  // 4. Kontrol & Input
  enableKeyboardShortcuts: boolean;
  scrollSensitivity: number;
  // 5. Jaringan
  defaultPort: number;
  udpDiscoveryPort: number;
  enableMdns: boolean;
  enableUdpFallback: boolean;
  autoReconnect: boolean;
  signalingServerUrl: string;
  // 6. Transfer File
  downloadDir: string;
  autoAcceptFilesFromTrusted: boolean;
  // 7. Keamanan PIN ID 8 Angka (v3.7.0)
  idPinHash: string;
}

export interface HostPasswordRecord {
  saltHex: string;
  iterations: number;
  verifierHex: string;
}

export interface SavedDeviceRecord {
  deviceId9: string;
  name: string;
  lastIp: string;
  port: number;
  platform: string;
  avatar?: string;
  lastConnectedAtMs: number;
}

export interface PersistedWindowsState {
  clientId: string;
  deviceId9: string;
  settings: WindowsAppSettings;
  hostPassword?: HostPasswordRecord | null;
  savedDevices: SavedDeviceRecord[];
  trustedHosts: TrustedHostRecord[];
  trustedClients: Array<{ clientId: string; clientName: string; platform: string; trustedAtMs: number }>;
  history: HistoryRecord[];
}

export class WindowsStore {
  private readonly filePath: string;
  private state: PersistedWindowsState;
  private readonly logs: string[] = [];

  constructor(userDataDir: string) {
    this.filePath = path.join(userDataDir, 'moremta-windows.json');
    this.state = this.load(userDataDir);
  }

  private defaultState(userDataDir: string): PersistedWindowsState {
    const downloads = path.join(os.homedir(), 'Downloads', 'Moremta');
    return {
      clientId: crypto.randomUUID(),
      deviceId9: generateDeviceId9(),
      settings: {
        deviceName: os.hostname() || 'Windows PC',
        language: 'id',
        theme: 'dark',
        minimizeToTray: true,
        autoStartBackground: true,
        requireSasFirstPair: true,
        viewOnlyDefault: false,
        hostEnabled: true,
        hostRequireAcceptReject: true,
        hostPasswordEnabled: false,
        hostPasswordAutoApprove: true,
        hostViewOnly: false,
        lockAfterSession: false,
        preventSleepWhileHosting: true,
        defaultCameraDeviceId: '',
        defaultMicDeviceId: '',
        videoPreset: 'default',
        networkProfile: 'lan_smooth',
        showPerformanceMetrics: true,
        enableKeyboardShortcuts: true,
        scrollSensitivity: 1.0,
        defaultPort: 47800,
        udpDiscoveryPort: 47801,
        enableMdns: true,
        enableUdpFallback: true,
        autoReconnect: true,
        signalingServerUrl: '',
        downloadDir: downloads || path.join(userDataDir, 'downloads'),
        autoAcceptFilesFromTrusted: false,
        idPinHash: '',
      },
      hostPassword: null,
      savedDevices: [],
      trustedHosts: [],
      trustedClients: [],
      history: [],
    };
  }

  private load(userDataDir: string): PersistedWindowsState {
    const defaults = this.defaultState(userDataDir);
    try {
      if (fs.existsSync(this.filePath)) {
        const parsed = JSON.parse(fs.readFileSync(this.filePath, 'utf8'));
        return {
          ...defaults,
          ...parsed,
          settings: {
            ...defaults.settings,
            ...(parsed.settings || {}),
            // Pengaturan inti yang selalu aktif sesuai spesifikasi v4.0.0
            minimizeToTray: true,
            autoStartBackground: true,
            hostEnabled: true,
            hostViewOnly: false,
            networkProfile: 'lan_smooth',
            videoPreset: 'default',
          },
          hostPassword: parsed.hostPassword || null,
          savedDevices: Array.isArray(parsed.savedDevices) ? parsed.savedDevices : [],
          trustedHosts: Array.isArray(parsed.trustedHosts) ? parsed.trustedHosts : [],
          trustedClients: Array.isArray(parsed.trustedClients) ? parsed.trustedClients : [],
          history: Array.isArray(parsed.history) ? parsed.history : [],
        };
      }
    } catch {
      // fallback to defaults
    }
    this.saveState(defaults);
    return defaults;
  }

  private saveState(next: PersistedWindowsState) {
    this.state = next;
    try {
      fs.mkdirSync(path.dirname(this.filePath), { recursive: true });
      fs.writeFileSync(this.filePath, JSON.stringify(next, null, 2), 'utf8');
    } catch {
      // ignore disk errors
    }
  }

  getState(): PersistedWindowsState {
    return this.state;
  }

  upsertSavedDevice(rec: SavedDeviceRecord): PersistedWindowsState {
    const cleanId = rec.deviceId9.replace(/\D/g, '');
    if (!cleanId) return this.state;
    const existing = this.state.savedDevices.find((d) => d.deviceId9 === cleanId);
    const merged: SavedDeviceRecord = {
      deviceId9: cleanId,
      name: existing?.name?.trim() ? existing.name : rec.name || `Perangkat ${cleanId}`,
      lastIp: rec.lastIp || existing?.lastIp || '',
      port: rec.port || existing?.port || 47800,
      platform: rec.platform || existing?.platform || 'android',
      avatar: existing?.avatar || rec.avatar || '',
      lastConnectedAtMs: rec.lastConnectedAtMs || Date.now(),
    };
    const rest = this.state.savedDevices.filter((d) => d.deviceId9 !== cleanId);
    const next = { ...this.state, savedDevices: [merged, ...rest] };
    this.saveState(next);
    return next;
  }

  renameSavedDevice(deviceId9: string, newName: string): PersistedWindowsState {
    const cleanId = deviceId9.replace(/\D/g, '');
    const trimmed = newName.trim();
    if (!trimmed) return this.state;
    const next = {
      ...this.state,
      savedDevices: this.state.savedDevices.map((d) =>
        d.deviceId9 === cleanId ? { ...d, name: trimmed } : d,
      ),
    };
    this.saveState(next);
    return next;
  }

  updateSavedDeviceProfile(deviceId9: string, newName: string, avatar: string): PersistedWindowsState {
    const cleanId = deviceId9.replace(/\D/g, '');
    const trimmed = newName.trim();
    if (!trimmed) return this.state;
    const next = {
      ...this.state,
      savedDevices: this.state.savedDevices.map((d) =>
        d.deviceId9 === cleanId ? { ...d, name: trimmed, avatar } : d,
      ),
    };
    this.saveState(next);
    return next;
  }

  deleteSavedDevice(deviceId9: string): PersistedWindowsState {
    const cleanId = deviceId9.replace(/\D/g, '');
    const next = {
      ...this.state,
      savedDevices: this.state.savedDevices.filter((d) => d.deviceId9 !== cleanId),
    };
    this.saveState(next);
    return next;
  }

  updateSettings(partial: Partial<WindowsAppSettings>): PersistedWindowsState {
    const next: PersistedWindowsState = {
      ...this.state,
      settings: { ...this.state.settings, ...partial },
    };
    this.saveState(next);
    return next;
  }

  regenerateDeviceId9(): PersistedWindowsState {
    const next = { ...this.state, deviceId9: generateDeviceId9() };
    this.saveState(next);
    this.appendLog(`ID perangkat diperbarui: ${next.deviceId9}`);
    return next;
  }

  setHostPassword(password: string): PersistedWindowsState {
    if (password.length < 8) {
      throw new Error('Password minimal 8 karakter.');
    }
    const saltHex = generateRandomHex(16);
    const iterations = 210_000;
    const verifier = derivePasswordVerifier(password, saltHex, iterations);
    const next: PersistedWindowsState = {
      ...this.state,
      hostPassword: {
        saltHex,
        iterations,
        verifierHex: verifier.toString('hex'),
      },
      settings: {
        ...this.state.settings,
        hostPasswordEnabled: true,
      },
    };
    this.saveState(next);
    this.appendLog('Password Host Windows disimpan (PBKDF2-HMAC-SHA256).');
    return next;
  }

  clearHostPassword(): PersistedWindowsState {
    const next: PersistedWindowsState = {
      ...this.state,
      hostPassword: null,
      settings: {
        ...this.state.settings,
        hostPasswordEnabled: false,
      },
    };
    this.saveState(next);
    return next;
  }

  verifyHostPasswordProof(
    proofHex: string,
    serverNonceHex: string,
    clientNonceHex: string,
    certFingerprintHex: string,
  ): boolean {
    const rec = this.state.hostPassword;
    if (!rec) return false;
    const expected = computeAuthProofHex(
      Buffer.from(rec.verifierHex, 'hex'),
      serverNonceHex,
      clientNonceHex,
      certFingerprintHex,
    );
    const a = Buffer.from(expected.toLowerCase(), 'utf8');
    const b = Buffer.from(proofHex.toLowerCase(), 'utf8');
    if (a.length !== b.length) return false;
    return crypto.timingSafeEqual(a, b);
  }

  isClientTrusted(clientId: string): boolean {
    return this.state.trustedClients.some((c) => c.clientId === clientId);
  }

  trustClient(clientId: string, clientName: string, platform: string): PersistedWindowsState {
    const filtered = this.state.trustedClients.filter((c) => c.clientId !== clientId);
    const next: PersistedWindowsState = {
      ...this.state,
      trustedClients: [{ clientId, clientName, platform, trustedAtMs: Date.now() }, ...filtered],
    };
    this.saveState(next);
    return next;
  }

  verifyHostTofu(hostUuid: string, certFingerprint: string): 'unknown' | 'match' | 'mismatch' {
    const found = this.state.trustedHosts.find((h) => h.hostUuid === hostUuid);
    if (!found) return 'unknown';
    return found.certFingerprint.toLowerCase() === certFingerprint.toLowerCase() ? 'match' : 'mismatch';
  }

  saveTrustedHost(record: TrustedHostRecord): PersistedWindowsState {
    const filtered = this.state.trustedHosts.filter((h) => h.hostUuid !== record.hostUuid);
    const next = { ...this.state, trustedHosts: [record, ...filtered] };
    this.saveState(next);
    return next;
  }

  revokeTrustedHost(hostUuid: string): PersistedWindowsState {
    const next = {
      ...this.state,
      trustedHosts: this.state.trustedHosts.filter((h) => h.hostUuid !== hostUuid),
    };
    this.saveState(next);
    this.appendLog(`Kepercayaan host dicabut: ${hostUuid}`);
    return next;
  }

  addHistory(entry: Omit<HistoryRecord, 'id'>): PersistedWindowsState {
    const next = {
      ...this.state,
      history: [{ id: crypto.randomUUID(), ...entry }, ...this.state.history].slice(0, 50),
    };
    this.saveState(next);
    return next;
  }

  clearHistory(): PersistedWindowsState {
    const next = { ...this.state, history: [] };
    this.saveState(next);
    return next;
  }

  appendLog(message: string) {
    const safe = message
      .replace(/password\s*[=:]\s*\S+/gi, 'password=[REDACTED]')
      .replace(/proof\s*[=:]\s*\S+/gi, 'proof=[REDACTED]');
    const ts = new Date().toISOString().slice(11, 19);
    this.logs.push(`[${ts}] ${safe}`);
    if (this.logs.length > 300) this.logs.shift();
  }

  exportSafeLogs(): string {
    return this.logs.join('\n');
  }
}
