import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import crypto from 'node:crypto';
import { generateDeviceId9 } from './crypto';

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
  // 2. Keamanan
  requireSasFirstPair: boolean;
  viewOnlyDefault: boolean;
  // 3. Tampilan & Video
  videoPreset: 'default' | 'balanced' | 'data_saver';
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
  // 6. Transfer File
  downloadDir: string;
  autoAcceptFilesFromTrusted: boolean;
}

export interface PersistedWindowsState {
  clientId: string;
  deviceId9: string;
  settings: WindowsAppSettings;
  trustedHosts: TrustedHostRecord[];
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
        theme: 'light',
        minimizeToTray: true,
        requireSasFirstPair: true,
        viewOnlyDefault: false,
        videoPreset: 'balanced',
        showPerformanceMetrics: true,
        enableKeyboardShortcuts: true,
        scrollSensitivity: 1.0,
        defaultPort: 47800,
        udpDiscoveryPort: 47801,
        enableMdns: true,
        enableUdpFallback: true,
        autoReconnect: true,
        downloadDir: downloads || path.join(userDataDir, 'downloads'),
        autoAcceptFilesFromTrusted: false,
      },
      trustedHosts: [],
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
          settings: { ...defaults.settings, ...(parsed.settings || {}) },
          trustedHosts: Array.isArray(parsed.trustedHosts) ? parsed.trustedHosts : [],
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
