import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  computeNormalizedCanvasTap,
  decodeBinaryVideoFrame,
  DEFAULT_PORT,
} from './protocol/protocol';
import { H264WebCodecsPlayer, PlayerStats } from './video/H264WebCodecsPlayer';

interface DiscoveredDevice {
  id: string;
  name: string;
  ip: string;
  port: number;
  platform: string;
  role: string;
  fpHint: string;
  busy: boolean;
  ipConnectEnabled: boolean;
  source: 'mdns' | 'udp';
}

interface TransferRecord {
  transferId: string;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  bytesTransferred: number;
  sha256: string;
  direction: 'incoming' | 'outgoing';
  status: 'offered' | 'transferring' | 'verifying' | 'completed' | 'failed' | 'cancelled' | 'rejected';
  savedPath?: string;
  errorMessage?: string;
}

interface SessionSnapshot {
  status: 'idle' | 'connecting' | 'awaiting_auth' | 'connected' | 'reconnecting' | 'error';
  targetIp: string;
  targetPort: number;
  hostUuid: string;
  hostId: string;
  hostName: string;
  certFingerprint: string;
  sasCode: string;
  requireSas: boolean;
  tofuMismatch: boolean;
  supportedAuthModes: string[];
  passwordSalt: string | null;
  pbkdf2Iterations: number;
  viewOnly: boolean;
  accessibilityActive: boolean | null;
  captureActive: boolean;
  captureMode: string;
  screenLocked: boolean;
  videoWidth: number;
  videoHeight: number;
  videoFps: number;
  videoPreset: string;
  pingMs: number | null;
  statusText: string;
  errorText: string | null;
  transfers: TransferRecord[];
  pendingIncomingOffer: {
    transferId: string;
    fileName: string;
    sizeBytes: number;
    sha256: string;
  } | null;
}

interface AppSettings {
  deviceName: string;
  language: 'id' | 'en';
  theme: 'light' | 'dark' | 'system';
  minimizeToTray: boolean;
  requireSasFirstPair: boolean;
  viewOnlyDefault: boolean;
  videoPreset: 'default' | 'balanced' | 'data_saver';
  showPerformanceMetrics: boolean;
  enableKeyboardShortcuts: boolean;
  scrollSensitivity: number;
  defaultPort: number;
  udpDiscoveryPort: number;
  enableMdns: boolean;
  enableUdpFallback: boolean;
  autoReconnect: boolean;
  downloadDir: string;
  autoAcceptFilesFromTrusted: boolean;
}

interface PersistedState {
  clientId: string;
  deviceId9: string;
  settings: AppSettings;
  trustedHosts: Array<{
    hostUuid: string;
    hostId: string;
    hostName: string;
    certFingerprint: string;
    lastIp: string;
    port: number;
    pairedAtMs: number;
  }>;
  history: Array<{
    id: string;
    hostName: string;
    hostId: string;
    hostIp: string;
    port: number;
    connectedAtMs: number;
    durationSeconds: number;
    status: string;
  }>;
}

interface MoremtaDesktopApi {
  deviceName: string;
  platform: string;
  appVersion: string;
  getPathForFile: (file: File) => string;
  getState: () => Promise<{
    persisted: PersistedState;
    session: SessionSnapshot;
    localIp: string;
    hostname: string;
    appVersion: string;
  }>;
  updateSettings: (partial: Partial<AppSettings>) => Promise<PersistedState>;
  regenerateId: () => Promise<PersistedState>;
  revokeHost: (hostUuid: string) => Promise<PersistedState>;
  clearHistory: () => Promise<PersistedState>;
  scanLan: () => Promise<boolean>;
  connect: (req: {
    ip: string;
    port: number;
    connectMethod: 'id' | 'ip' | 'qr';
    targetId?: string | null;
    expectedQrFp?: string | null;
  }) => Promise<boolean>;
  connectById: (rawId: string) => Promise<{ ok: boolean; ip?: string; port?: number; name?: string; error?: string }>;
  connectQr: (qrUri: string) => Promise<{ ok: boolean; error?: string }>;
  submitAuth: (payload: {
    mode: 'accept_reject' | 'password';
    password: string | null;
    rememberDevice: boolean;
  }) => Promise<boolean>;
  disconnect: () => Promise<boolean>;
  sendGesture: (payload: Record<string, unknown>) => void;
  sendTouch: (payload: Record<string, unknown>) => void;
  sendKey: (payload: Record<string, unknown>) => void;
  sendVideoControl: (payload: { action: string; preset?: string; targetFps?: number }) => void;
  sendClipboard: () => Promise<{ ok: boolean; length?: number; error?: string }>;
  pickAndSendFile: () => Promise<{ ok: boolean; count: number }>;
  sendFilePath: (filePath: string) => Promise<{ ok: boolean }>;
  respondFileOffer: (transferId: string, accept: boolean) => Promise<boolean>;
  cancelTransfer: (transferId: string) => Promise<boolean>;
  openDownloadDir: () => Promise<boolean>;
  saveScreenshot: (dataUrl: string) => Promise<{ ok: boolean; filePath: string }>;
  saveRecording: (bytes: Uint8Array) => Promise<{ ok: boolean; filePath: string }>;
  diagnoseNetwork: (targetIp?: string, targetPort?: number) => Promise<{
    localIp: string;
    interfaces: Array<{ name: string; address: string; netmask: string }>;
    tcpReachable: boolean | null;
    safeLogs: string;
  }>;
  configureFirewall: () => Promise<{ ok: boolean; error?: string }>;
  exportLogs: () => Promise<{ ok: boolean; text: string }>;
  onSessionUpdate: (cb: (snap: SessionSnapshot) => void) => () => void;
  onDiscoveryUpdate: (cb: (devices: DiscoveredDevice[]) => void) => () => void;
  onVideoPacket: (cb: (bytes: Uint8Array) => void) => () => void;
  onClipboardReceived: (cb: (text: string) => void) => () => void;
}

declare global {
  interface Window {
    moremtaDesktop?: MoremtaDesktopApi;
  }
}

type NavTab = 'remote' | 'files' | 'history' | 'settings';

function formatId9(raw: string): string {
  const d = raw.replace(/\D/g, '');
  if (d.length !== 9) return raw;
  return `${d.slice(0, 3)} ${d.slice(3, 6)} ${d.slice(6, 9)}`;
}

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  const kb = bytes / 1024;
  if (kb < 1024) return `${kb.toFixed(1)} KB`;
  return `${(kb / 1024).toFixed(2)} MB`;
}

export default function App() {
  const api = window.moremtaDesktop;

  const [tab, setTab] = useState<NavTab>('remote');
  const [persisted, setPersisted] = useState<PersistedState | null>(null);
  const [localIp, setLocalIp] = useState('127.0.0.1');
  const [devices, setDevices] = useState<DiscoveredDevice[]>([]);
  const [session, setSession] = useState<SessionSnapshot>({
    status: 'idle',
    targetIp: '',
    targetPort: DEFAULT_PORT,
    hostUuid: '',
    hostId: '',
    hostName: '',
    certFingerprint: '',
    sasCode: '',
    requireSas: false,
    tofuMismatch: false,
    supportedAuthModes: [],
    passwordSalt: null,
    pbkdf2Iterations: 210000,
    viewOnly: false,
    accessibilityActive: null,
    captureActive: false,
    captureMode: 'stopped',
    screenLocked: false,
    videoWidth: 0,
    videoHeight: 0,
    videoFps: 30,
    videoPreset: 'balanced',
    pingMs: null,
    statusText: 'Siap menghubungkan ke HP Android.',
    errorText: null,
    transfers: [],
    pendingIncomingOffer: null,
  });

  const [targetIdInput, setTargetIdInput] = useState('');
  const [isResolvingId, setIsResolvingId] = useState(false);
  const [manualPort, setManualPort] = useState(String(DEFAULT_PORT));
  const [authPassword, setAuthPassword] = useState('');
  const [rememberDevice, setRememberDevice] = useState(true);
  const [textDraft, setTextDraft] = useState('');
  const [toast, setToast] = useState<string | null>(null);
  const [isRecording, setIsRecording] = useState(false);
  const [isDraggingFile, setIsDraggingFile] = useState(false);
  const [livePointer, setLivePointer] = useState<{ xPct: number; yPct: number; active: boolean } | null>(null);
  const [diagResult, setDiagResult] = useState<{
    localIp: string;
    interfaces: Array<{ name: string; address: string; netmask: string }>;
    tcpReachable: boolean | null;
    safeLogs: string;
  } | null>(null);

  const [stats, setStats] = useState<PlayerStats>({
    fps: 0,
    width: 0,
    height: 0,
    codec: '-',
    bitrateKbps: 0,
    decodedFrames: 0,
    droppedFrames: 0,
  });

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const playerRef = useRef<H264WebCodecsPlayer | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const recordChunksRef = useRef<Blob[]>([]);
  const dragStartRef = useRef<{ x: number; y: number; ts: number } | null>(null);

  const isEn = persisted?.settings.language === 'en';
  const showToast = (msg: string) => {
    setToast(msg);
    window.setTimeout(() => setToast((cur) => (cur === msg ? null : cur)), 3500);
  };

  // Sinkronisasi tema Terang/Gelap/Sistem
  useEffect(() => {
    const theme = persisted?.settings.theme ?? 'light';
    const root = document.documentElement;
    const prefersDark = window.matchMedia('(prefers-color-scheme: dark)').matches;
    const dark = theme === 'dark' || (theme === 'system' && prefersDark);
    root.classList.toggle('dark', dark);
  }, [persisted?.settings.theme]);

  // Inisialisasi state & listener IPC Electron
  useEffect(() => {
    if (!api) return;
    api.getState().then((res) => {
      setPersisted(res.persisted);
      setSession(res.session);
      setLocalIp(res.localIp);
      setManualPort(String(res.persisted.settings.defaultPort));
    });

    const offSession = api.onSessionUpdate((snap) => {
      setSession(snap);
      if (snap.status === 'idle') {
        playerRef.current?.reset();
      }
    });
    const offDiscovery = api.onDiscoveryUpdate((list) => setDevices(list));
    const offVideo = api.onVideoPacket((bytes) => {
      let decoded;
      try {
        decoded = decodeBinaryVideoFrame(bytes);
      } catch {
        return;
      }
      if (!playerRef.current && canvasRef.current) {
        playerRef.current = new H264WebCodecsPlayer(
          canvasRef.current,
          (s) => setStats(s),
          (err) => showToast(err),
        );
      }
      playerRef.current?.feedPacket(decoded);
    });
    const offClip = api.onClipboardReceived((text) => {
      showToast(isEn ? `Clipboard received (${text.length} chars)` : `Clipboard diterima (${text.length} karakter)`);
    });

    return () => {
      offSession();
      offDiscovery();
      offVideo();
      offClip();
      playerRef.current?.destroy();
      playerRef.current = null;
    };
  }, [api]);

  // Pintasan keyboard (Fase 7) + Escape tutup modal
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && session.status === 'awaiting_auth') {
        api?.disconnect();
        return;
      }
      if (!persisted?.settings.enableKeyboardShortcuts) return;
      if (session.status !== 'connected' || session.viewOnly) return;
      if (document.activeElement?.tagName === 'INPUT' || document.activeElement?.tagName === 'TEXTAREA') return;

      if (e.altKey && e.key === 'ArrowLeft') {
        e.preventDefault();
        api?.sendKey({ kind: 'system', action: 'back' });
      } else if (e.altKey && e.key.toLowerCase() === 'h') {
        e.preventDefault();
        api?.sendKey({ kind: 'system', action: 'home' });
      } else if (e.altKey && e.key.toLowerCase() === 'r') {
        e.preventDefault();
        api?.sendKey({ kind: 'system', action: 'recents' });
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [api, persisted?.settings.enableKeyboardShortcuts, session.status, session.viewOnly]);

  const handleConnectById = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!api) return;
    const digits = targetIdInput.replace(/\D/g, '');
    if (digits.length !== 9) {
      showToast(isEn ? 'Enter a 9-digit device ID.' : 'Masukkan ID 9 digit HP Android (contoh: 482 917 305).');
      return;
    }
    setIsResolvingId(true);
    try {
      const res = await api.connectById(digits);
      if (!res.ok) {
        showToast(res.error || 'Perangkat tidak ditemukan.');
      }
    } finally {
      setIsResolvingId(false);
    }
  };

  const handleCanvasPointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (session.status !== 'connected' || session.viewOnly || !canvasRef.current) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    const pt = computeNormalizedCanvasTap(e.clientX, e.clientY, canvasRef.current.getBoundingClientRect());
    if (!pt) return;
    dragStartRef.current = { x: pt.x, y: pt.y, ts: Date.now() };
    setLivePointer({ xPct: pt.x * 100, yPct: pt.y * 100, active: true });
  };

  const handleCanvasPointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!dragStartRef.current || !canvasRef.current) return;
    const rect = canvasRef.current.getBoundingClientRect();
    const x = Math.min(1, Math.max(0, (e.clientX - rect.left) / rect.width));
    const y = Math.min(1, Math.max(0, (e.clientY - rect.top) / rect.height));
    setLivePointer({ xPct: x * 100, yPct: y * 100, active: true });
  };

  const handleCanvasPointerUp = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (e.currentTarget.hasPointerCapture(e.pointerId)) {
      e.currentTarget.releasePointerCapture(e.pointerId);
    }
    setLivePointer(null);
    if (session.status !== 'connected' || session.viewOnly || !canvasRef.current || !dragStartRef.current) return;
    const start = dragStartRef.current;
    dragStartRef.current = null;
    const rect = canvasRef.current.getBoundingClientRect();
    const end = {
      x: Math.min(1, Math.max(0, (e.clientX - rect.left) / rect.width)),
      y: Math.min(1, Math.max(0, (e.clientY - rect.top) / rect.height)),
    };
    const elapsed = Math.max(30, Date.now() - start.ts);
    const dist = Math.hypot(end.x - start.x, end.y - start.y);

    if (dist > 0.02) {
      api?.sendGesture({
        gesture: 'swipe',
        x1: start.x,
        y1: start.y,
        x2: end.x,
        y2: end.y,
        durationMs: Math.min(800, Math.max(100, elapsed)),
      });
    } else if (elapsed >= 450) {
      api?.sendGesture({ gesture: 'long_press', x1: end.x, y1: end.y, durationMs: Math.min(2000, elapsed) });
    } else {
      api?.sendGesture({ gesture: 'tap', x1: end.x, y1: end.y, durationMs: 50 });
    }
  };

  const handleCanvasPointerCancel = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (e.currentTarget.hasPointerCapture(e.pointerId)) {
      e.currentTarget.releasePointerCapture(e.pointerId);
    }
    dragStartRef.current = null;
    setLivePointer(null);
  };

  const handleCanvasWheel = (e: React.WheelEvent<HTMLCanvasElement>) => {
    if (session.status !== 'connected' || session.viewOnly || !canvasRef.current) return;
    e.preventDefault();
    const pt = computeNormalizedCanvasTap(e.clientX, e.clientY, canvasRef.current.getBoundingClientRect());
    if (!pt) return;
    if (e.ctrlKey) {
      const zoomIn = e.deltaY < 0;
      api?.sendGesture({
        gesture: 'pinch',
        centerX: pt.x,
        centerY: pt.y,
        startDistance: zoomIn ? 0.12 : 0.3,
        endDistance: zoomIn ? 0.32 : 0.1,
        durationMs: 220,
      });
    } else {
      const delta = Math.sign(e.deltaY) * 0.18 * (persisted?.settings.scrollSensitivity ?? 1);
      api?.sendGesture({
        gesture: 'scroll',
        x1: pt.x,
        y1: Math.min(0.9, Math.max(0.1, pt.y + delta)),
        x2: pt.x,
        y2: Math.min(0.9, Math.max(0.1, pt.y - delta)),
        durationMs: 180,
      });
    }
  };

  const handleScreenshot = async () => {
    if (!canvasRef.current || !api) return;
    const dataUrl = canvasRef.current.toDataURL('image/png');
    const res = await api.saveScreenshot(dataUrl);
    if (res.ok) showToast(`Screenshot tersimpan: ${res.filePath}`);
  };

  const handleToggleRecord = () => {
    if (!canvasRef.current || !api) return;
    if (isRecording && recorderRef.current) {
      recorderRef.current.stop();
      setIsRecording(false);
      return;
    }
    const stream = canvasRef.current.captureStream(30);
    const rec = new MediaRecorder(stream, { mimeType: 'video/webm' });
    recordChunksRef.current = [];
    rec.ondataavailable = (ev) => {
      if (ev.data.size > 0) recordChunksRef.current.push(ev.data);
    };
    rec.onstop = async () => {
      const blob = new Blob(recordChunksRef.current, { type: 'video/webm' });
      const buf = new Uint8Array(await blob.arrayBuffer());
      const res = await api.saveRecording(buf);
      if (res.ok) showToast(`Rekaman tersimpan: ${res.filePath}`);
    };
    recorderRef.current = rec;
    rec.start();
    setIsRecording(true);
    showToast(isEn ? 'Recording started' : 'Perekaman layar dimulai');
  };

  const handleDropFiles = async (e: React.DragEvent) => {
    e.preventDefault();
    setIsDraggingFile(false);
    if (!api || session.status !== 'connected') {
      showToast(isEn ? 'Connect to a device before dropping files.' : 'Hubungkan perangkat dulu sebelum mengirim file.');
      return;
    }
    const files = Array.from(e.dataTransfer.files);
    for (const f of files) {
      const fp = api.getPathForFile(f);
      if (fp) {
        await api.sendFilePath(fp);
        showToast(`Mengirim ${f.name}...`);
      }
    }
  };

  const updateSetting = async (partial: Partial<AppSettings>) => {
    if (!api) return;
    const next = await api.updateSettings(partial);
    setPersisted(next);
  };

  const navItems: Array<{ id: NavTab; label: string }> = useMemo(
    () => [
      { id: 'remote', label: isEn ? 'Remote' : 'Remote' },
      { id: 'files', label: isEn ? 'File Transfer' : 'Transfer File' },
      { id: 'history', label: isEn ? 'History & Trust' : 'Riwayat' },
      { id: 'settings', label: isEn ? 'Settings' : 'Pengaturan' },
    ],
    [isEn],
  );

  return (
    <div
      className="flex h-screen w-screen overflow-hidden"
      onDragOver={(e) => {
        e.preventDefault();
        setIsDraggingFile(true);
      }}
      onDragLeave={() => setIsDraggingFile(false)}
      onDrop={handleDropFiles}
    >
      {/* Left Navigation Rail */}
      <aside className="flex w-56 shrink-0 flex-col border-r border-[var(--border-subtle)] bg-[var(--bg-surface)]">
        <div className="border-b border-[var(--border-subtle)] px-5 py-4">
          <h1 className="text-lg font-bold tracking-tight">Moremta</h1>
          <p className="mt-0.5 text-xs text-[var(--text-secondary)]">
            {isEn ? 'LAN Remote Controller' : 'Kontrol Remote LAN'}
          </p>
        </div>

        <nav className="flex flex-1 flex-col gap-1 p-3" aria-label="Navigasi Utama">
          {navItems.map((item) => {
            const active = tab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setTab(item.id)}
                className={`tactile-press flex items-center justify-between rounded-lg px-3.5 py-2.5 text-left text-sm font-medium ${
                  active
                    ? 'bg-[var(--accent-soft)] text-[var(--accent)] font-semibold'
                    : 'text-[var(--text-secondary)] hover:bg-[var(--bg-subtle)] hover:text-[var(--text-primary)]'
                }`}
              >
                <span>{item.label}</span>
                {item.id === 'files' && session.transfers.length > 0 && (
                  <span className="rounded bg-[var(--accent)] px-1.5 py-0.5 text-[11px] font-semibold text-white">
                    {session.transfers.length}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        <div className="border-t border-[var(--border-subtle)] p-4 text-xs text-[var(--text-secondary)]">
          <div className="font-semibold text-[var(--text-primary)]">
            {persisted?.settings.deviceName || 'Windows PC'}
          </div>
          <div className="mt-1 font-mono">IP: {localIp}</div>
          <div className="font-mono">
            ID: {persisted ? formatId9(persisted.deviceId9) : '---'}
          </div>
          <div className="mt-2 flex items-center gap-1.5">
            <span
              className="inline-block h-2 w-2 rounded-full"
              style={{
                backgroundColor:
                  session.status === 'connected'
                    ? 'var(--success)'
                    : session.status === 'error'
                      ? 'var(--danger)'
                      : '#94a3b8',
              }}
            />
            <span>{session.status === 'connected' ? session.hostName : isEn ? 'Standby' : 'Siaga'}</span>
          </div>
        </div>
      </aside>

      {/* Main Content */}
      <main className="relative flex flex-1 flex-col overflow-hidden">
        {toast && (
          <div
            role="status"
            className="toast-enter surface-card fixed right-5 top-5 z-50 rounded-xl px-4 py-2.5 text-sm shadow-lg"
          >
            {toast}
          </div>
        )}

        {isDraggingFile && (
          <div className="pointer-events-none absolute inset-0 z-40 flex items-center justify-center bg-black/40">
            <div className="surface-card rounded-xl px-8 py-6 text-center">
              <p className="text-base font-semibold">
                {isEn ? 'Drop files to send to Android Host' : 'Lepaskan file untuk dikirim ke HP Android'}
              </p>
            </div>
          </div>
        )}

        {/* TAB 1: REMOTE */}
        {tab === 'remote' && (
          <div className="flex flex-1 overflow-hidden">
            {/* Connection Sidebar */}
            <section className="flex w-80 shrink-0 flex-col gap-4 overflow-y-auto border-r border-[var(--border-subtle)] p-4">
              {/* Connect via 9-Digit ID (Single Clean Method) */}
              <form onSubmit={handleConnectById} className="surface-card flex flex-col gap-3 rounded-xl p-4">
                <h2 className="text-sm font-semibold">
                  {isEn ? 'Connect with 9-Digit ID' : 'Sambung dengan ID 9 Digit'}
                </h2>
                <div>
                  <label htmlFor="target-id9" className="mb-1 block text-xs text-[var(--text-secondary)]">
                    {isEn ? 'Android Device ID' : 'ID Perangkat HP Android'}
                  </label>
                  <input
                    id="target-id9"
                    type="text"
                    value={targetIdInput}
                    onChange={(e) => setTargetIdInput(e.target.value)}
                    placeholder="482 917 305"
                    className="w-full rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-canvas)] px-3 py-2 text-base font-mono tracking-wider"
                  />
                </div>
                {session.status === 'connected' || session.status === 'connecting' || session.status === 'reconnecting' ? (
                  <button
                    type="button"
                    onClick={() => api?.disconnect()}
                    className="rounded-lg bg-[var(--danger)] px-4 py-2 text-sm font-semibold text-white"
                  >
                    {isEn ? 'Disconnect' : 'Putuskan Koneksi'}
                  </button>
                ) : (
                  <button
                    type="submit"
                    disabled={isResolvingId}
                    className="btn-primary rounded-lg px-4 py-2 text-sm font-semibold"
                  >
                    {isResolvingId
                      ? isEn
                        ? 'Searching LAN...'
                        : 'Mencari di LAN...'
                      : isEn
                        ? 'Connect by ID'
                        : 'Hubungkan via ID'}
                  </button>
                )}
              </form>

              {/* LAN Discovery */}
              <div className="surface-card rounded-xl p-4">
                <div className="mb-3 flex items-center justify-between">
                  <h2 className="text-sm font-semibold">
                    {isEn ? 'Devices on LAN' : 'Perangkat di LAN'}
                  </h2>
                  <button
                    type="button"
                    onClick={() => api?.scanLan()}
                    className="btn-secondary rounded-md px-2.5 py-1 text-xs font-medium"
                  >
                    {isEn ? 'Scan' : 'Pindai'}
                  </button>
                </div>

                {devices.length === 0 ? (
                  <p className="text-xs text-[var(--text-secondary)]">
                    {isEn
                      ? 'No devices found yet. Ensure Android Host is running on the same Wi-Fi.'
                      : 'Belum ada perangkat ditemukan. Pastikan Host Android aktif di Wi-Fi yang sama.'}
                  </p>
                ) : (
                  <div className="flex flex-col gap-2">
                    {devices.map((dev) => (
                      <div
                        key={`${dev.id}-${dev.ip}`}
                        className="flex items-center justify-between rounded-lg border border-[var(--border-subtle)] p-2.5"
                      >
                        <div className="min-w-0 pr-2">
                          <div className="truncate text-sm font-semibold">{dev.name}</div>
                          <div className="font-mono text-[11px] text-[var(--text-secondary)]">
                            {formatId9(dev.id)} • {dev.ip}
                          </div>
                        </div>
                        <button
                          type="button"
                          disabled={dev.busy || session.status === 'connecting'}
                          onClick={() =>
                            api?.connect({
                              ip: dev.ip,
                              port: dev.port,
                              connectMethod: 'id',
                              targetId: dev.id,
                            })
                          }
                          className="btn-primary shrink-0 rounded-md px-2.5 py-1.5 text-xs font-medium"
                        >
                          {dev.busy ? (isEn ? 'Busy' : 'Sibuk') : isEn ? 'Connect' : 'Sambung'}
                        </button>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </section>

            {/* Remote Screen Stage */}
            <section className="flex flex-1 flex-col overflow-hidden bg-[var(--bg-canvas)]">
              {/* Top Action & Metrics Bar */}
              <header className="translucent-chrome flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-subtle)] px-4 py-2.5">
                <div className="flex items-center gap-3 text-xs">
                  <span className="font-semibold text-[var(--text-primary)]">{session.statusText}</span>
                  {session.viewOnly && (
                    <span className="rounded bg-amber-100 px-2 py-0.5 font-semibold text-amber-900">
                      {isEn ? 'View Only' : 'Lihat Saja'}
                    </span>
                  )}
                  {persisted?.settings.showPerformanceMetrics && session.status === 'connected' && (
                    <span className="tabular-nums font-mono text-[var(--text-secondary)]">
                      {stats.width}x{stats.height} • {stats.fps} FPS • {stats.bitrateKbps} kbps •{' '}
                      {session.pingMs ?? '-'} ms
                    </span>
                  )}
                </div>

                {session.status === 'connected' && (
                  <div className="flex items-center gap-2">
                    <select
                      aria-label="Preset kualitas video"
                      value={session.videoPreset}
                      onChange={(e) => api?.sendVideoControl({ action: 'set_preset', preset: e.target.value })}
                      className="rounded-md border border-[var(--border-subtle)] bg-[var(--bg-canvas)] px-2 py-1 text-xs"
                    >
                      <option value="default">1080p (Bawaan)</option>
                      <option value="balanced">720p (Seimbang)</option>
                      <option value="data_saver">540p (Hemat Data)</option>
                    </select>
                    <button
                      type="button"
                      onClick={async () => {
                        const r = await api?.sendClipboard();
                        showToast(r?.ok ? `Clipboard dikirim (${r.length} karakter)` : r?.error || 'Gagal');
                      }}
                      className="btn-secondary rounded-md px-2.5 py-1 text-xs font-medium"
                    >
                      {isEn ? 'Send Clipboard' : 'Kirim Clipboard'}
                    </button>
                    <button
                      type="button"
                      onClick={handleScreenshot}
                      className="btn-secondary rounded-md px-2.5 py-1 text-xs font-medium"
                    >
                      Screenshot
                    </button>
                    <button
                      type="button"
                      onClick={handleToggleRecord}
                      className={`rounded-md px-2.5 py-1 text-xs font-semibold ${
                        isRecording ? 'bg-[var(--danger)] text-white' : 'btn-secondary'
                      }`}
                    >
                      {isRecording ? (isEn ? 'Stop Rec' : 'Stop Rekam') : isEn ? 'Record' : 'Rekam'}
                    </button>
                    <button
                      type="button"
                      onClick={() => api?.pickAndSendFile()}
                      className="btn-primary rounded-md px-2.5 py-1 text-xs font-medium"
                    >
                      {isEn ? 'Send File' : 'Kirim File'}
                    </button>
                  </div>
                )}
              </header>

              {session.errorText && (
                <div className="border-b border-red-300 bg-red-50 px-4 py-2 text-xs text-red-800 dark:bg-red-950/50 dark:text-red-200">
                  {session.errorText}
                </div>
              )}

              {/* Canvas Viewport — exact phone aspect ratio, never stretched */}
              <div className="relative flex flex-1 items-center justify-center overflow-hidden p-4">
                <div
                  className={`relative flex items-center justify-center ${
                    session.status === 'connected' ? 'h-full w-full' : 'hidden'
                  }`}
                >
                  <div
                    className="relative max-h-full max-w-full"
                    style={{
                      aspectRatio:
                        stats.width > 0 && stats.height > 0
                          ? `${stats.width} / ${stats.height}`
                          : session.videoWidth > 0 && session.videoHeight > 0
                            ? `${session.videoWidth} / ${session.videoHeight}`
                            : '9 / 20',
                      height:
                        (stats.height || session.videoHeight || 20) >= (stats.width || session.videoWidth || 9)
                          ? '100%'
                          : 'auto',
                      width:
                        (stats.height || session.videoHeight || 20) >= (stats.width || session.videoWidth || 9)
                          ? 'auto'
                          : '100%',
                    }}
                  >
                    <canvas
                      ref={canvasRef}
                      onPointerDown={handleCanvasPointerDown}
                      onPointerMove={handleCanvasPointerMove}
                      onPointerUp={handleCanvasPointerUp}
                      onPointerCancel={handleCanvasPointerCancel}
                      onWheel={handleCanvasWheel}
                      className="h-full w-full rounded-[24px] border border-[var(--border-subtle)] bg-slate-950 shadow-2xl"
                    />
                    {livePointer?.active && (
                      <span
                        aria-hidden="true"
                        className="pointer-events-none absolute h-6 w-6 -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-[var(--accent)] bg-[var(--accent-soft)]"
                        style={{ left: `${livePointer.xPct}%`, top: `${livePointer.yPct}%` }}
                      />
                    )}
                  </div>
                </div>

                {session.status !== 'connected' && (
                  <div className="surface-card max-w-md rounded-2xl p-6 text-center">
                    <h2 className="text-base font-semibold">
                      {isEn ? 'No Active Screen Session' : 'Belum Ada Sesi Layar Aktif'}
                    </h2>
                    <p className="mt-2 text-sm text-[var(--text-secondary)]">
                      {isEn
                        ? 'Select a discovered Android phone on the left, or enter its local IP address to begin an encrypted WSS session.'
                        : 'Pilih HP Android di daftar kiri atau masukkan alamat IP lokal untuk memulai sesi remote terenkripsi (WSS).'}
                    </p>
                  </div>
                )}
              </div>

              {/* Bottom Keyboard + Android Navigation Bar */}
              {session.status === 'connected' && (
                <footer className="translucent-chrome flex flex-wrap items-center justify-between gap-2 border-t border-[var(--border-subtle)] px-4 py-2.5">
                  <form
                    className="flex flex-1 items-center gap-2"
                    onSubmit={(e) => {
                      e.preventDefault();
                      if (textDraft.length > 0) {
                        api?.sendKey({ kind: 'text', text: textDraft });
                        setTextDraft('');
                      }
                    }}
                  >
                    <input
                      type="text"
                      disabled={session.viewOnly}
                      value={textDraft}
                      onChange={(e) => setTextDraft(e.target.value)}
                      placeholder={isEn ? 'Type text to send to Android...' : 'Ketik teks lalu Enter untuk dikirim ke HP...'}
                      className="w-full max-w-md rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-canvas)] px-3 py-1.5 text-sm"
                    />
                    <button
                      type="submit"
                      disabled={session.viewOnly || !textDraft}
                      className="btn-primary rounded-lg px-3 py-1.5 text-xs font-semibold"
                    >
                      {isEn ? 'Send Text' : 'Kirim'}
                    </button>
                  </form>

                  <div className="flex items-center gap-1.5">
                    {[
                      { action: 'back', label: 'Back' },
                      { action: 'home', label: 'Home' },
                      { action: 'recents', label: 'Recents' },
                      { action: 'volume_down', label: 'Vol-' },
                      { action: 'volume_up', label: 'Vol+' },
                      { action: 'lock_screen', label: isEn ? 'Lock' : 'Kunci' },
                    ].map((btn) => (
                      <button
                        key={btn.action}
                        type="button"
                        disabled={session.viewOnly}
                        onClick={() => api?.sendKey({ kind: 'system', action: btn.action })}
                        className="btn-secondary rounded-md px-2.5 py-1 text-xs font-medium"
                      >
                        {btn.label}
                      </button>
                    ))}
                  </div>
                </footer>
              )}
            </section>
          </div>
        )}

        {/* TAB 2: FILE TRANSFER */}
        {tab === 'files' && (
          <div className="flex-1 overflow-y-auto p-6">
            <div className="mx-auto max-w-4xl space-y-4">
              <div className="flex items-center justify-between">
                <div>
                  <h2 className="text-xl font-bold tracking-tight">
                    {isEn ? 'Bidirectional File Transfer' : 'Transfer File Dua Arah'}
                  </h2>
                  <p className="text-sm text-[var(--text-secondary)]">
                    {isEn
                      ? 'Runs over a dedicated /ws/file channel with SHA-256 verification and resume support.'
                      : 'Berjalan di jalur /ws/file terpisah dengan verifikasi SHA-256 dan dukungan lanjutkan (resume).'}
                  </p>
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => api?.openDownloadDir()}
                    className="btn-secondary rounded-lg px-3.5 py-2 text-sm font-medium"
                  >
                    {isEn ? 'Open Downloads' : 'Buka Folder Unduhan'}
                  </button>
                  <button
                    type="button"
                    disabled={session.status !== 'connected'}
                    onClick={() => api?.pickAndSendFile()}
                    className="btn-primary rounded-lg px-3.5 py-2 text-sm font-semibold"
                  >
                    {isEn ? 'Select Files to Send' : 'Pilih File untuk Dikirim'}
                  </button>
                </div>
              </div>

              {session.transfers.length === 0 ? (
                <div className="surface-card rounded-xl p-8 text-center">
                  <p className="text-sm text-[var(--text-secondary)]">
                    {isEn
                      ? 'No file transfers yet. Drag and drop any file into this window while connected.'
                      : 'Belum ada transfer file. Tarik dan lepaskan (drag & drop) file ke jendela ini saat terhubung.'}
                  </p>
                </div>
              ) : (
                <div className="space-y-3">
                  {session.transfers.map((item) => {
                    const pct = item.sizeBytes > 0 ? Math.min(100, Math.round((item.bytesTransferred / item.sizeBytes) * 100)) : 0;
                    return (
                      <div key={item.transferId} className="surface-card rounded-xl p-4">
                        <div className="flex items-center justify-between">
                          <div className="font-semibold text-sm">
                            {item.direction === 'incoming' ? '↓ ' : '↑ '}
                            {item.fileName}
                          </div>
                          <span className="font-mono text-xs uppercase text-[var(--text-secondary)]">
                            {item.status} ({pct}%)
                          </span>
                        </div>
                        <div className="mt-2 h-2 w-full overflow-hidden rounded-full bg-[var(--bg-subtle)]">
                          <div className="h-full bg-[var(--accent)] transition-all" style={{ width: `${pct}%` }} />
                        </div>
                        <div className="mt-2 flex items-center justify-between text-xs text-[var(--text-secondary)]">
                          <span className="font-mono">
                            {formatBytes(item.bytesTransferred)} / {formatBytes(item.sizeBytes)}
                          </span>
                          {(item.status === 'transferring' || item.status === 'offered') && (
                            <button
                              type="button"
                              onClick={() => api?.cancelTransfer(item.transferId)}
                              className="font-semibold text-[var(--danger)]"
                            >
                              {isEn ? 'Cancel' : 'Batalkan'}
                            </button>
                          )}
                        </div>
                        {item.errorMessage && <p className="mt-1 text-xs text-[var(--danger)]">{item.errorMessage}</p>}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          </div>
        )}

        {/* TAB 3: HISTORY & TRUSTED HOSTS */}
        {tab === 'history' && (
          <div className="flex-1 overflow-y-auto p-6">
            <div className="mx-auto max-w-4xl space-y-6">
              <div className="surface-card rounded-xl p-5">
                <h2 className="mb-3 text-base font-bold">
                  {isEn ? 'Trusted Android Hosts (TOFU)' : 'Perangkat Host Tepercaya (TOFU)'}
                </h2>
                {!persisted || persisted.trustedHosts.length === 0 ? (
                  <p className="text-sm text-[var(--text-secondary)]">
                    {isEn ? 'No trusted hosts saved yet.' : 'Belum ada perangkat tepercaya.'}
                  </p>
                ) : (
                  <div className="space-y-2">
                    {persisted.trustedHosts.map((h) => (
                      <div
                        key={h.hostUuid}
                        className="flex items-center justify-between rounded-lg border border-[var(--border-subtle)] p-3"
                      >
                        <div>
                          <div className="font-semibold text-sm">{h.hostName}</div>
                          <div className="font-mono text-xs text-[var(--text-secondary)]">
                            {h.lastIp}:{h.port} • SHA-256 {h.certFingerprint.slice(0, 20)}...
                          </div>
                        </div>
                        <div className="flex gap-2">
                          <button
                            type="button"
                            onClick={() => {
                              setTab('remote');
                              api?.connect({ ip: h.lastIp, port: h.port, connectMethod: 'ip' });
                            }}
                            className="btn-primary rounded-md px-3 py-1 text-xs font-semibold"
                          >
                            {isEn ? 'Connect' : 'Sambung'}
                          </button>
                          <button
                            type="button"
                            onClick={async () => {
                              const next = await api?.revokeHost(h.hostUuid);
                              if (next) setPersisted(next);
                            }}
                            className="btn-secondary rounded-md px-3 py-1 text-xs font-semibold text-[var(--danger)]"
                          >
                            {isEn ? 'Revoke' : 'Cabut'}
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <div className="surface-card rounded-xl p-5">
                <div className="mb-3 flex items-center justify-between">
                  <h2 className="text-base font-bold">{isEn ? 'Connection History' : 'Riwayat Koneksi'}</h2>
                  {persisted && persisted.history.length > 0 && (
                    <button
                      type="button"
                      onClick={async () => {
                        const next = await api?.clearHistory();
                        if (next) setPersisted(next);
                      }}
                      className="btn-secondary rounded-md px-3 py-1 text-xs"
                    >
                      {isEn ? 'Clear History' : 'Hapus Riwayat'}
                    </button>
                  )}
                </div>
                {!persisted || persisted.history.length === 0 ? (
                  <p className="text-sm text-[var(--text-secondary)]">
                    {isEn ? 'No session history yet.' : 'Belum ada riwayat sesi.'}
                  </p>
                ) : (
                  <div className="space-y-2">
                    {persisted.history.map((item) => (
                      <div
                        key={item.id}
                        className="flex items-center justify-between rounded-lg border border-[var(--border-subtle)] p-3 text-sm"
                      >
                        <div>
                          <div className="font-semibold">{item.hostName}</div>
                          <div className="font-mono text-xs text-[var(--text-secondary)]">
                            {item.hostIp}:{item.port} • {item.durationSeconds}s • {item.status}
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => {
                            setTab('remote');
                            api?.connect({ ip: item.hostIp, port: item.port, connectMethod: 'ip' });
                          }}
                          className="btn-secondary rounded-md px-3 py-1 text-xs font-medium"
                        >
                          {isEn ? 'Reconnect' : 'Sambung Ulang'}
                        </button>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {/* TAB 4: 7 MENU PENGATURAN + DIAGNOSA + WIZARD FIREWALL */}
        {tab === 'settings' && persisted && (
          <div className="flex-1 overflow-y-auto p-6">
            <div className="mx-auto max-w-4xl space-y-5">
              <h2 className="text-xl font-bold tracking-tight">
                {isEn ? 'Settings & Diagnostics' : 'Pengaturan & Diagnosa'}
              </h2>

              {/* 1. Umum */}
              <div className="surface-card space-y-3 rounded-xl p-5">
                <h3 className="text-sm font-bold text-[var(--accent)]">1. {isEn ? 'General' : 'Umum'}</h3>
                <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
                  <div>
                    <label htmlFor="pc-name" className="mb-1 block text-xs text-[var(--text-secondary)]">
                      {isEn ? 'PC Name' : 'Nama Perangkat'}
                    </label>
                    <input
                      id="pc-name"
                      type="text"
                      value={persisted.settings.deviceName}
                      onChange={(e) => updateSetting({ deviceName: e.target.value })}
                      className="w-full rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-canvas)] px-3 py-2 text-sm"
                    />
                  </div>
                  <div>
                    <label htmlFor="lang-select" className="mb-1 block text-xs text-[var(--text-secondary)]">
                      {isEn ? 'Language' : 'Bahasa'}
                    </label>
                    <select
                      id="lang-select"
                      value={persisted.settings.language}
                      onChange={(e) => updateSetting({ language: e.target.value as 'id' | 'en' })}
                      className="w-full rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-canvas)] px-3 py-2 text-sm"
                    >
                      <option value="id">Bahasa Indonesia</option>
                      <option value="en">English</option>
                    </select>
                  </div>
                  <div>
                    <label htmlFor="theme-select" className="mb-1 block text-xs text-[var(--text-secondary)]">
                      {isEn ? 'Theme' : 'Tema'}
                    </label>
                    <select
                      id="theme-select"
                      value={persisted.settings.theme}
                      onChange={(e) => updateSetting({ theme: e.target.value as 'light' | 'dark' | 'system' })}
                      className="w-full rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-canvas)] px-3 py-2 text-sm"
                    >
                      <option value="light">{isEn ? 'Light' : 'Terang'}</option>
                      <option value="dark">{isEn ? 'Dark' : 'Gelap'}</option>
                      <option value="system">{isEn ? 'Follow System' : 'Ikuti Sistem'}</option>
                    </select>
                  </div>
                  <label className="flex items-center gap-2 self-end pb-2 text-sm">
                    <input
                      type="checkbox"
                      checked={persisted.settings.minimizeToTray}
                      onChange={(e) => updateSetting({ minimizeToTray: e.target.checked })}
                    />
                    <span>{isEn ? 'Minimize to System Tray on close' : 'Perkecil ke System Tray saat ditutup'}</span>
                  </label>
                </div>
              </div>

              {/* 2. Keamanan */}
              <div className="surface-card space-y-2.5 rounded-xl p-5">
                <h3 className="text-sm font-bold text-[var(--accent)]">2. {isEn ? 'Security' : 'Keamanan'}</h3>
                <label className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    checked={persisted.settings.requireSasFirstPair}
                    onChange={(e) => updateSetting({ requireSasFirstPair: e.target.checked })}
                  />
                  <span>{isEn ? 'Verify 6-digit SAS code on first pairing (Anti-MITM)' : 'Verifikasi kode SAS 6 digit saat pairing pertama (Anti-MITM)'}</span>
                </label>
                <label className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    checked={persisted.settings.viewOnlyDefault}
                    onChange={(e) => updateSetting({ viewOnlyDefault: e.target.checked })}
                  />
                  <span>{isEn ? 'Start sessions in View-Only mode by default' : 'Mulai sesi dalam Mode Lihat Saja secara default'}</span>
                </label>
              </div>

              {/* 3. Tampilan & Video + 4. Kontrol & Input */}
              <div className="grid grid-cols-1 gap-5 md:grid-cols-2">
                <div className="surface-card space-y-3 rounded-xl p-5">
                  <h3 className="text-sm font-bold text-[var(--accent)]">3. {isEn ? 'Display & Video' : 'Tampilan & Video'}</h3>
                  <select
                    aria-label="Preset video default"
                    value={persisted.settings.videoPreset}
                    onChange={(e) => updateSetting({ videoPreset: e.target.value as 'default' | 'balanced' | 'data_saver' })}
                    className="w-full rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-canvas)] px-3 py-2 text-sm"
                  >
                    <option value="default">1080p (Bawaan)</option>
                    <option value="balanced">720p (Seimbang)</option>
                    <option value="data_saver">540p (Hemat Data)</option>
                  </select>
                  <label className="flex items-center gap-2 text-sm">
                    <input
                      type="checkbox"
                      checked={persisted.settings.showPerformanceMetrics}
                      onChange={(e) => updateSetting({ showPerformanceMetrics: e.target.checked })}
                    />
                    <span>{isEn ? 'Show FPS, Bitrate, and Ping metrics' : 'Tampilkan metrik FPS, Bitrate & Ping'}</span>
                  </label>
                </div>

                <div className="surface-card space-y-3 rounded-xl p-5">
                  <h3 className="text-sm font-bold text-[var(--accent)]">4. {isEn ? 'Control & Input' : 'Kontrol & Input'}</h3>
                  <label className="flex items-center gap-2 text-sm">
                    <input
                      type="checkbox"
                      checked={persisted.settings.enableKeyboardShortcuts}
                      onChange={(e) => updateSetting({ enableKeyboardShortcuts: e.target.checked })}
                    />
                    <span>{isEn ? 'Keyboard shortcuts (Alt+Left Back, Alt+H Home, Alt+R Recents)' : 'Pintasan keyboard (Alt+Kiri Back, Alt+H Home, Alt+R Recents)'}</span>
                  </label>
                </div>
              </div>

              {/* 5. Jaringan + 6. Transfer File */}
              <div className="grid grid-cols-1 gap-5 md:grid-cols-2">
                <div className="surface-card space-y-2.5 rounded-xl p-5">
                  <h3 className="text-sm font-bold text-[var(--accent)]">5. {isEn ? 'Network' : 'Jaringan'}</h3>
                  <label className="flex items-center gap-2 text-sm">
                    <input
                      type="checkbox"
                      checked={persisted.settings.autoReconnect}
                      onChange={(e) => updateSetting({ autoReconnect: e.target.checked })}
                    />
                    <span>{isEn ? 'Auto-reconnect on unexpected drop' : 'Sambung ulang otomatis saat terputus'}</span>
                  </label>
                  <label className="flex items-center gap-2 text-sm">
                    <input
                      type="checkbox"
                      checked={persisted.settings.enableUdpFallback}
                      onChange={(e) => updateSetting({ enableUdpFallback: e.target.checked })}
                    />
                    <span>UDP Broadcast Fallback (Port 47801)</span>
                  </label>
                </div>

                <div className="surface-card space-y-2.5 rounded-xl p-5">
                  <h3 className="text-sm font-bold text-[var(--accent)]">6. {isEn ? 'File Transfer' : 'Transfer File'}</h3>
                  <div className="truncate font-mono text-xs text-[var(--text-secondary)]">
                    {persisted.settings.downloadDir}
                  </div>
                  <label className="flex items-center gap-2 text-sm">
                    <input
                      type="checkbox"
                      checked={persisted.settings.autoAcceptFilesFromTrusted}
                      onChange={(e) => updateSetting({ autoAcceptFilesFromTrusted: e.target.checked })}
                    />
                    <span>{isEn ? 'Auto-accept incoming files' : 'Terima otomatis file masuk'}</span>
                  </label>
                </div>
              </div>

              {/* 7. Diagnosa & Wizard Windows Firewall */}
              <div className="surface-card space-y-3 rounded-xl p-5">
                <h3 className="text-sm font-bold text-[var(--accent)]">
                  7. {isEn ? 'Diagnostics, Firewall Wizard & About' : 'Diagnosa, Wizard Firewall & Tentang'}
                </h3>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={async () => {
                      const res = await api?.diagnoseNetwork(undefined, Number(manualPort) || DEFAULT_PORT);
                      if (res) setDiagResult(res);
                    }}
                    className="btn-primary rounded-lg px-3.5 py-2 text-xs font-semibold"
                  >
                    {isEn ? 'Run Network Diagnostics' : 'Jalankan Diagnosa Jaringan'}
                  </button>
                  <button
                    type="button"
                    onClick={async () => {
                      const r = await api?.configureFirewall();
                      showToast(r?.ok ? 'Aturan Windows Firewall berhasil ditambahkan.' : `Gagal: ${r?.error || 'dibatalkan'}`);
                    }}
                    className="btn-secondary rounded-lg px-3.5 py-2 text-xs font-semibold"
                  >
                    {isEn ? 'Windows Firewall Wizard (TCP 47800 / UDP 47801)' : 'Wizard Windows Firewall (TCP 47800 / UDP 47801)'}
                  </button>
                  <button
                    type="button"
                    onClick={async () => {
                      await api?.exportLogs();
                      showToast(isEn ? 'Safe logs copied to clipboard' : 'Log aman disalin ke clipboard');
                    }}
                    className="btn-secondary rounded-lg px-3.5 py-2 text-xs font-semibold"
                  >
                    {isEn ? 'Copy Safe Logs' : 'Salin Log Aman'}
                  </button>
                </div>
                {diagResult && (
                  <div className="rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-canvas)] p-3 font-mono text-xs">
                    <div>IP LAN Utama: {diagResult.localIp}</div>
                    <div>Adapter Aktif: {diagResult.interfaces.map((i) => `${i.name} (${i.address})`).join(', ') || '-'}</div>
                    {diagResult.tcpReachable !== null && (
                      <div>Tes TCP Target: {diagResult.tcpReachable ? 'TERJANGKAU' : 'TIDAK TERJANGKAU (cek Wi-Fi/Firewall)'}</div>
                    )}
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {/* MODAL: SAS 6 DIGIT & AUTH (Fase 2) */}
        {session.status === 'awaiting_auth' && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4" role="dialog" aria-modal="true">
            <div className="modal-enter surface-card w-full max-w-md space-y-4 rounded-2xl p-6">
              <h2 className="text-lg font-bold">
                {isEn ? `Authenticate with ${session.hostName}` : `Verifikasi ${session.hostName}`}
              </h2>
              {session.requireSas && (
                <div className="rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-canvas)] p-4 text-center">
                  <p className="text-xs text-[var(--text-secondary)]">
                    {isEn ? 'Confirm this 6-digit SAS code matches the phone screen:' : 'Pastikan kode SAS 6 digit ini sama dengan layar HP:'}
                  </p>
                  <div className="mt-1 font-mono text-3xl font-bold tracking-widest text-[var(--accent)]">
                    {session.sasCode}
                  </div>
                </div>
              )}

              {session.supportedAuthModes.includes('password') && (
                <div>
                  <label htmlFor="auth-pwd" className="mb-1 block text-xs text-[var(--text-secondary)]">
                    Password Host
                  </label>
                  <input
                    id="auth-pwd"
                    type="password"
                    value={authPassword}
                    onChange={(e) => setAuthPassword(e.target.value)}
                    placeholder="Minimal 8 karakter"
                    className="w-full rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-canvas)] px-3 py-2 text-sm"
                  />
                </div>
              )}

              <label className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={rememberDevice}
                  onChange={(e) => setRememberDevice(e.target.checked)}
                />
                <span>{isEn ? 'Remember this device' : 'Ingat perangkat ini'}</span>
              </label>

              {session.errorText && <p className="text-xs text-[var(--danger)]">{session.errorText}</p>}

              <div className="flex flex-wrap justify-end gap-2">
                <button type="button" onClick={() => api?.disconnect()} className="btn-secondary rounded-lg px-3 py-2 text-sm">
                  {isEn ? 'Cancel' : 'Batal'}
                </button>
                {session.supportedAuthModes.includes('accept_reject') && (
                  <button
                    type="button"
                    onClick={() => api?.submitAuth({ mode: 'accept_reject', password: null, rememberDevice })}
                    className="btn-secondary rounded-lg px-3 py-2 text-sm font-semibold"
                  >
                    {isEn ? 'Request Accept on Phone' : 'Minta Terima di HP'}
                  </button>
                )}
                {session.supportedAuthModes.includes('password') && (
                  <button
                    type="button"
                    onClick={() => api?.submitAuth({ mode: 'password', password: authPassword, rememberDevice })}
                    className="btn-primary rounded-lg px-4 py-2 text-sm font-semibold"
                  >
                    {isEn ? 'Sign In' : 'Masuk Password'}
                  </button>
                )}
              </div>
            </div>
          </div>
        )}

        {/* MODAL: TOFU MISMATCH WARNING */}
        {session.tofuMismatch && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4" role="dialog" aria-modal="true">
            <div className="modal-enter surface-card w-full max-w-md space-y-4 rounded-2xl border-2 border-[var(--danger)] p-6">
              <h2 className="text-lg font-bold text-[var(--danger)]">
                {isEn ? 'Security Warning: TLS Certificate Changed' : 'Peringatan Keamanan: Sertifikat TLS Berubah'}
              </h2>
              <p className="text-sm">{session.errorText}</p>
              <div className="flex justify-end gap-2">
                <button type="button" onClick={() => api?.disconnect()} className="btn-secondary rounded-lg px-3 py-2 text-sm">
                  {isEn ? 'Close' : 'Tutup'}
                </button>
                <button
                  type="button"
                  onClick={async () => {
                    if (session.hostUuid) {
                      const next = await api?.revokeHost(session.hostUuid);
                      if (next) setPersisted(next);
                    }
                    api?.disconnect();
                  }}
                  className="rounded-lg bg-[var(--danger)] px-4 py-2 text-sm font-semibold text-white"
                >
                  {isEn ? 'Revoke Old Trust' : 'Cabut Kepercayaan Lama'}
                </button>
              </div>
            </div>
          </div>
        )}

        {/* MODAL: INCOMING FILE OFFER */}
        {session.pendingIncomingOffer && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4" role="dialog" aria-modal="true">
            <div className="modal-enter surface-card w-full max-w-md space-y-4 rounded-2xl p-6">
              <h2 className="text-lg font-bold">{isEn ? 'Incoming File Offer' : 'Terima File dari HP?'}</h2>
              <div className="text-sm">
                <div className="font-semibold">{session.pendingIncomingOffer.fileName}</div>
                <div className="font-mono text-xs text-[var(--text-secondary)]">
                  {formatBytes(session.pendingIncomingOffer.sizeBytes)} • SHA-256:{' '}
                  {session.pendingIncomingOffer.sha256.slice(0, 16)}...
                </div>
              </div>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => api?.respondFileOffer(session.pendingIncomingOffer!.transferId, false)}
                  className="btn-secondary rounded-lg px-3 py-2 text-sm"
                >
                  {isEn ? 'Decline' : 'Tolak'}
                </button>
                <button
                  type="button"
                  onClick={() => api?.respondFileOffer(session.pendingIncomingOffer!.transferId, true)}
                  className="btn-primary rounded-lg px-4 py-2 text-sm font-semibold"
                >
                  {isEn ? 'Accept & Verify SHA-256' : 'Terima & Verifikasi'}
                </button>
              </div>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}
