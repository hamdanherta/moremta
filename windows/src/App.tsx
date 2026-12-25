import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Activity,
  Camera,
  Clipboard,
  EyeOff,
  FolderOpen,
  History,
  Keyboard,
  Lock,
  Maximize2,
  MessageSquare,
  Minimize2,
  Monitor,
  MonitorSmartphone,
  Moon,
  PanelLeft,
  PictureInPicture2,
  Pin,
  Radio,
  RefreshCw,
  Search,
  Send,
  Settings,
  ShieldCheck,
  Smartphone,
  Sun,
  Upload,
  Video,
  Wifi,
} from 'lucide-react';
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
  hostPlatform: string;
  monitors: Array<{ index: number; name: string; width: number; height: number }>;
  activeMonitorIndex: number;
  privacyScreen: boolean;
  inputLocked: boolean;
  chatMessages: Array<{ id: string; sender: string; text: string; ts: number; fromMe: boolean }>;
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
  hostEnabled: boolean;
  hostRequireAcceptReject: boolean;
  hostPasswordEnabled: boolean;
  hostPasswordAutoApprove: boolean;
  hostViewOnly: boolean;
  lockAfterSession?: boolean;
  preventSleepWhileHosting?: boolean;
  videoPreset: 'default' | 'balanced' | 'data_saver';
  networkProfile: 'lan_smooth' | 'balanced' | 'cross_network';
  showPerformanceMetrics: boolean;
  enableKeyboardShortcuts: boolean;
  scrollSensitivity: number;
  defaultPort: number;
  udpDiscoveryPort: number;
  enableMdns: boolean;
  enableUdpFallback: boolean;
  autoReconnect: boolean;
  signalingServerUrl?: string;
  downloadDir: string;
  autoAcceptFilesFromTrusted: boolean;
}

interface HostServerStatus {
  running: boolean;
  port: number;
  certFingerprint: string;
  connectedClientName: string | null;
  connectedClientIp: string | null;
  pendingAuth: {
    clientId: string;
    clientName: string;
    clientIp: string;
    platform: string;
    sasCode: string;
    requireSas: boolean;
  } | null;
  chatMessages?: Array<{ id: string; sender: string; text: string; ts: number; fromMe: boolean }>;
}

interface GitHubUpdateResult {
  ok: boolean;
  currentVersion: string;
  latestVersion: string;
  hasUpdate: boolean;
  releaseName: string;
  releaseNotes: string;
  htmlUrl: string;
  downloadUrl: string | null;
  assetName: string | null;
  assetSize: number;
  error?: string;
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
    hostStatus: HostServerStatus;
    localIp: string;
    hostname: string;
    appVersion: string;
  }>;
  updateSettings: (partial: Partial<AppSettings>) => Promise<PersistedState>;
  regenerateId: () => Promise<PersistedState>;
  setHostPassword: (password: string) => Promise<{ ok: boolean; persisted?: PersistedState; error?: string }>;
  clearHostPassword: () => Promise<{ ok: boolean; persisted?: PersistedState }>;
  hostRespondAuth: (payload: boolean | { accept: boolean; allowInput?: boolean; allowClipboard?: boolean }) => Promise<boolean>;
  hostSendChat: (text: string) => Promise<boolean>;
  sendChat: (text: string) => Promise<boolean>;
  setPhoneWindowMode: (enabled: boolean, alwaysOnTop?: boolean) => Promise<boolean>;
  hostDisconnectClient: () => Promise<boolean>;
  checkUpdate: () => Promise<GitHubUpdateResult>;
  downloadUpdate: (url: string, fileName: string) => Promise<{ ok: boolean; filePath?: string; error?: string }>;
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
  submitAuth: (payload: {
    mode: 'accept_reject' | 'password';
    password: string | null;
    rememberDevice: boolean;
  }) => Promise<boolean>;
  disconnect: () => Promise<boolean>;
  sendGesture: (payload: Record<string, unknown>) => void;
  sendTouch: (payload: Record<string, unknown>) => void;
  sendKey: (payload: Record<string, unknown>) => void;
  sendVideoControl: (payload: { action: string; preset?: string; targetFps?: number; monitorIndex?: number }) => void;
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
  onHostStatusUpdate: (cb: (status: HostServerStatus) => void) => () => void;
  onUpdateDownloadProgress: (cb: (progress: { percent: number; downloadedBytes: number; totalBytes: number }) => void) => () => void;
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
  const [hostStatus, setHostStatus] = useState<HostServerStatus>({
    running: false,
    port: DEFAULT_PORT,
    certFingerprint: '',
    connectedClientName: null,
    connectedClientIp: null,
    pendingAuth: null,
  });
  const [hostPasswordDraft, setHostPasswordDraft] = useState('');
  const [checkingUpdate, setCheckingUpdate] = useState(false);
  const [updateResult, setUpdateResult] = useState<GitHubUpdateResult | null>(null);
  const [updateDownloadPct, setUpdateDownloadPct] = useState<number | null>(null);
  const [localIp, setLocalIp] = useState('127.0.0.1');
  const [devices, setDevices] = useState<DiscoveredDevice[]>([]);
  const [session, setSession] = useState<SessionSnapshot>({
    status: 'idle',
    targetIp: '',
    targetPort: DEFAULT_PORT,
    hostUuid: '',
    hostId: '',
    hostName: '',
    hostPlatform: 'android',
    monitors: [],
    activeMonitorIndex: 0,
    privacyScreen: false,
    inputLocked: false,
    chatMessages: [],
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
    statusText: 'Masukkan ID 9 digit HP Android untuk memulai.',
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
  const [isFullStage, setIsFullStage] = useState(true);
  const [isPhoneWindowMode, setIsPhoneWindowMode] = useState(false);
  const [phoneWindowPinned, setPhoneWindowPinned] = useState(true);
  const [dismissedErrorText, setDismissedErrorText] = useState<string | null>(null);
  const [showSidebarInRemote, setShowSidebarInRemote] = useState(false);
  const [showStatsOverlay, setShowStatsOverlay] = useState(true);
  const [showShortcutsBar, setShowShortcutsBar] = useState(false);
  const [showChatPanel, setShowChatPanel] = useState(false);
  const [chatDraft, setChatDraft] = useState('');
  const [acceptAllowInput, setAcceptAllowInput] = useState(true);
  const [acceptAllowClipboard, setAcceptAllowClipboard] = useState(true);
  const [livePointer, setLivePointer] = useState<{ xPct: number; yPct: number; active: boolean } | null>(null);
  const lastMoveSentRef = useRef<number>(0);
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

  const idInputRef = useRef<HTMLInputElement | null>(null);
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

  useEffect(() => {
    const theme = persisted?.settings.theme ?? 'light';
    const root = document.documentElement;
    const prefersDark = window.matchMedia('(prefers-color-scheme: dark)').matches;
    const dark = theme === 'dark' || (theme === 'system' && prefersDark);
    root.classList.toggle('dark', dark);
  }, [persisted?.settings.theme]);

  useEffect(() => {
    if (!session.errorText) {
      setDismissedErrorText(null);
      return;
    }
    setDismissedErrorText(null);
    const timer = window.setTimeout(() => {
      setDismissedErrorText(session.errorText);
    }, 5000);
    return () => window.clearTimeout(timer);
  }, [session.errorText]);

  useEffect(() => {
    if (session.status !== 'connected' && isPhoneWindowMode) {
      setIsPhoneWindowMode(false);
      api?.setPhoneWindowMode(false, false);
    }
  }, [session.status, isPhoneWindowMode, api]);

  useEffect(() => {
    if (!api) return;
    api.getState().then((res) => {
      setPersisted(res.persisted);
      setSession(res.session);
      if (res.hostStatus) setHostStatus(res.hostStatus);
      setLocalIp(res.localIp);
      setManualPort(String(res.persisted.settings.defaultPort));
    });

    const offSession = api.onSessionUpdate((snap) => {
      setSession(snap);
      if (snap.status === 'idle') {
        playerRef.current?.reset();
      }
    });
    const offHost = api.onHostStatusUpdate((hs) => setHostStatus(hs));
    const offUpd = api.onUpdateDownloadProgress((p) => setUpdateDownloadPct(p.percent));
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
          () => api.sendVideoControl({ action: 'request_keyframe' }),
        );
      }
      playerRef.current?.feedPacket(decoded);
    });
    const offClip = api.onClipboardReceived((text) => {
      showToast(isEn ? `Clipboard received (${text.length} chars)` : `Clipboard diterima (${text.length} karakter)`);
    });

    return () => {
      offSession();
      offHost();
      offUpd();
      offDiscovery();
      offVideo();
      offClip();
      playerRef.current?.destroy();
      playerRef.current = null;
    };
  }, [api]);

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
      showToast(isEn ? 'Enter a 9-digit device ID.' : 'Masukkan ID 9 digit perangkat (contoh: 552 491 675).');
      return;
    }
    if (persisted?.deviceId9 && digits === persisted.deviceId9.replace(/\D/g, '')) {
      showToast(
        isEn
          ? 'That is this PC’s own ID. Enter another device’s 9-digit ID.'
          : 'ID ini milik PC Anda sendiri. Masukkan ID 9 digit perangkat lain.',
      );
      return;
    }
    setTab('remote');
    setIsResolvingId(true);
    try {
      const res = await api.connectById(digits);
      if (!res.ok) {
        showToast(res.error || 'Perangkat tidak ditemukan di jaringan lokal.');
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
    if (session.status !== 'connected' || session.viewOnly || !canvasRef.current) return;
    const rect = canvasRef.current.getBoundingClientRect();
    const x = Math.min(1, Math.max(0, (e.clientX - rect.left) / rect.width));
    const y = Math.min(1, Math.max(0, (e.clientY - rect.top) / rect.height));
    if (dragStartRef.current) {
      setLivePointer({ xPct: x * 100, yPct: y * 100, active: true });
    }
    const now = Date.now();
    if (now - lastMoveSentRef.current >= 24) {
      lastMoveSentRef.current = now;
      api?.sendTouch({ action: 'move', pointerIndex: 0, pointers: [{ id: 0, x, y }] });
    }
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

  const navItems: Array<{ id: NavTab; label: string; icon: React.ReactNode }> = useMemo(
    () => [
      { id: 'remote', label: 'Remote', icon: <MonitorSmartphone className="h-[18px] w-[18px]" /> },
      { id: 'files', label: isEn ? 'File Transfer' : 'Transfer File', icon: <FolderOpen className="h-[18px] w-[18px]" /> },
      { id: 'history', label: isEn ? 'History & Trust' : 'Riwayat', icon: <History className="h-[18px] w-[18px]" /> },
      { id: 'settings', label: isEn ? 'Settings' : 'Pengaturan', icon: <Settings className="h-[18px] w-[18px]" /> },
    ],
    [isEn],
  );

  // Real progress ratio for right-rail radial ring (FPS vs target FPS when connected, or 100% standby ready)
  const targetFps = session.videoFps || 30;
  const ringPercent =
    session.status === 'connected'
      ? Math.min(100, Math.round(((stats.fps || 0) / Math.max(1, targetFps)) * 100))
      : devices.length > 0
        ? 100
        : 25;
  const ringCircumference = 2 * Math.PI * 34;
  const ringOffset = ringCircumference * (1 - ringPercent / 100);

  const isBusyConnecting =
    session.status === 'connected' || session.status === 'connecting' || session.status === 'reconnecting';
  const isDarkTheme =
    persisted?.settings.theme === 'dark' ||
    (persisted?.settings.theme === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches);
  const toggleDayNight = () => updateSetting({ theme: isDarkTheme ? 'light' : 'dark' });
  const isLandscapeFullRemote = tab === 'remote' && session.status === 'connected' && isFullStage;

  return (
    <div
      className="flex h-screen w-screen overflow-hidden bg-[var(--bg-canvas)] text-[var(--ink-primary)]"
      onDragOver={(e) => {
        e.preventDefault();
        setIsDraggingFile(true);
      }}
      onDragLeave={() => setIsDraggingFile(false)}
      onDrop={handleDropFiles}
    >
      {/* PANE 1: Left Navigation Rail (auto-hidden during Full-Screen Remote unless toggled) */}
      {(!isLandscapeFullRemote || showSidebarInRemote) && (
      <aside className="flex w-[224px] shrink-0 flex-col border-r border-[var(--border-hairline)] bg-[var(--surface-sidebar)] px-5 py-6">
        {/* Brand Header */}
        <div className="mb-8 flex items-center gap-2.5 px-1">
          <div className="flex h-8 w-8 items-center justify-center rounded-xl bg-[var(--accent)] text-[var(--accent-fg)]">
            <MonitorSmartphone className="h-[18px] w-[18px]" aria-hidden="true" />
          </div>
          <span className="text-[18px] font-bold tracking-tight text-[var(--ink-primary)]">Moremta</span>
        </div>

        {/* Primary Navigation Stack (active = accent icon + bold accent text, no heavy box) */}
        <nav className="flex flex-col gap-1.5" aria-label="Navigasi Utama">
          {navItems.map((item) => {
            const active = tab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setTab(item.id)}
                className={`flex items-center justify-between rounded-xl px-2.5 py-2.5 text-left text-[14px] transition-colors ${
                  active
                    ? 'font-semibold text-[var(--accent)]'
                    : 'font-medium text-[var(--ink-muted)] hover:bg-[var(--surface-hover)] hover:text-[var(--ink-primary)]'
                }`}
              >
                <span className="flex items-center gap-3">
                  <span aria-hidden="true">{item.icon}</span>
                  <span>{item.label}</span>
                </span>
                {item.id === 'files' && session.transfers.length > 0 && (
                  <span className="tabular-nums rounded-full bg-[var(--accent-soft)] px-2 py-0.5 text-[11px] font-semibold text-[var(--accent)]">
                    {session.transfers.length}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        {/* Secondary Group: Perangkat di LAN */}
        <div className="mt-8 flex-1 overflow-y-auto airy-scroll">
          <div className="mb-3 flex items-center justify-between px-2.5">
            <span className="text-[12px] font-medium text-[var(--ink-muted)]">
              {isEn ? 'LAN Devices' : 'Perangkat di LAN'}
            </span>
            <button
              type="button"
              onClick={() => api?.scanLan()}
              aria-label="Pindai LAN"
              className="text-[var(--ink-muted)] transition-colors hover:text-[var(--accent)]"
            >
              <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
          </div>

          {devices.length === 0 ? (
            <p className="px-2.5 text-[12px] text-[var(--ink-muted)]">
              {isEn ? 'Waiting for Android Host...' : 'Mencari HP di Wi-Fi sama...'}
            </p>
          ) : (
            <div className="flex flex-col gap-1">
              {devices.map((dev) => (
                <button
                  key={`${dev.id}-${dev.ip}`}
                  type="button"
                  disabled={dev.busy}
                  onClick={() => {
                    setTab('remote');
                    setTargetIdInput(formatId9(dev.id));
                    api?.connect({ ip: dev.ip, port: dev.port, connectMethod: 'id', targetId: dev.id });
                  }}
                  className="flex items-center gap-2.5 rounded-xl px-2.5 py-2 text-left transition-colors hover:bg-[var(--surface-hover)]"
                >
                  <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-[var(--accent-soft)] text-[11px] font-bold text-[var(--accent)]">
                    {dev.name.slice(0, 1).toUpperCase()}
                  </span>
                  <span className="min-w-0 flex-1 truncate text-[13px] font-medium text-[var(--ink-secondary)]">
                    {dev.name}
                  </span>
                  <span
                    className="h-2 w-2 shrink-0 rounded-full"
                    style={{ backgroundColor: dev.busy ? '#f59e0b' : 'var(--success)' }}
                  />
                </button>
              ))}
            </div>
          )}
        </div>

        {/* Bottom Utility Anchor (Outlined Capsule Button) */}
        <div className="pt-4">
          {isBusyConnecting ? (
            <button
              type="button"
              onClick={() => api?.disconnect()}
              className="btn-capsule-outline flex w-full items-center justify-center gap-2 px-4 py-2.5 text-[13px] font-semibold text-[var(--danger)]"
            >
              <span>{isEn ? 'Disconnect' : 'Putuskan Sesi'}</span>
            </button>
          ) : (
            <button
              type="button"
              onClick={() => {
                api?.scanLan();
                showToast(isEn ? 'Scanning local Wi-Fi...' : 'Memindai perangkat di LAN...');
              }}
              className="btn-capsule-outline flex w-full items-center justify-center gap-2 px-4 py-2.5 text-[13px] font-semibold"
            >
              <Radio className="h-4 w-4 text-[var(--accent)]" aria-hidden="true" />
              <span>{isEn ? 'Scan LAN' : 'Pindai LAN'}</span>
            </button>
          )}
        </div>
      </aside>
      )}

      {/* PANE 2: Center Main Workspace */}
      <main
        className={`airy-scroll relative flex flex-1 flex-col ${
          isLandscapeFullRemote
            ? 'overflow-hidden p-3'
            : tab === 'remote' && session.status === 'connected'
              ? 'overflow-hidden px-7 py-6'
              : 'overflow-y-auto px-7 py-6'
        }`}
      >
        {toast && (
          <div
            role="status"
            className="modal-enter workspace-panel fixed right-6 top-6 z-50 border border-[var(--border-hairline)] px-4 py-2.5 text-[13px] font-medium text-[var(--ink-primary)]"
          >
            {toast}
          </div>
        )}

        {isDraggingFile && (
          <div className="pointer-events-none absolute inset-0 z-40 flex items-center justify-center bg-[#0F1D3A]/25 backdrop-blur-xs">
            <div className="workspace-panel px-8 py-6 text-center">
              <p className="text-[15px] font-semibold text-[var(--ink-primary)]">
                {isEn ? 'Drop files to send to Android Host' : 'Lepaskan file untuk dikirim ke HP Android'}
              </p>
            </div>
          </div>
        )}

        {/* Top Header Row: Title + Quick Day/Night Toggle + Pill 9-Digit ID Connect Bar (hidden in Full-Screen Remote) */}
        {!isLandscapeFullRemote && (
        <header className="mb-5 flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-[24px] font-bold text-[var(--ink-primary)]">
              {tab === 'remote'
                ? session.status === 'connected'
                  ? session.hostName
                  : isEn
                    ? 'Remote Workspace'
                    : 'Ruang Kontrol Remote'
                : tab === 'files'
                  ? isEn
                    ? 'File Transfer'
                    : 'Transfer File'
                  : tab === 'history'
                    ? isEn
                      ? 'History & Trusted'
                      : 'Riwayat & Kepercayaan'
                    : isEn
                      ? 'Settings'
                      : 'Pengaturan'}
            </h1>
            <p className="mt-0.5 text-[13px] text-[var(--ink-muted)]">
              {session.status === 'connected'
                ? session.statusText
                : isEn
                  ? 'Direct encrypted LAN connection using your 9-digit device ID.'
                  : 'Koneksi LAN terenkripsi langsung menggunakan ID 9 digit perangkat.'}
            </p>
          </div>

          {/* Day/Night Quick Toggle + Full-Pill 9-Digit ID Quick Connect Bar */}
          <div className="flex flex-wrap items-center gap-2.5">
            <button
              type="button"
              onClick={toggleDayNight}
              title={isDarkTheme ? (isEn ? 'Switch to Day Mode' : 'Ganti ke Mode Siang') : (isEn ? 'Switch to Night Mode' : 'Ganti ke Mode Malam')}
              className="btn-capsule-outline flex items-center gap-1.5 px-3.5 py-2 text-[12.5px] font-semibold"
            >
              {isDarkTheme ? (
                <>
                  <Sun className="h-4 w-4 text-amber-400" aria-hidden="true" />
                  <span>{isEn ? 'Day' : 'Siang'}</span>
                </>
              ) : (
                <>
                  <Moon className="h-4 w-4 text-[var(--accent)]" aria-hidden="true" />
                  <span>{isEn ? 'Night' : 'Malam'}</span>
                </>
              )}
            </button>
            <form onSubmit={handleConnectById} className="flex items-center gap-2.5">
              <div className="flex items-center gap-2 rounded-full border border-[var(--border-hairline)] bg-[var(--surface-panel)] px-4 py-2 shadow-xs">
                <Search className="h-4 w-4 shrink-0 text-[var(--ink-muted)]" aria-hidden="true" />
                <input
                  ref={idInputRef}
                  type="text"
                  aria-label="ID 9 Digit Perangkat"
                  value={targetIdInput}
                  onChange={(e) => setTargetIdInput(e.target.value)}
                  placeholder={isEn ? 'Enter 9-digit ID...' : 'Masukkan ID 9 digit...'}
                  className="tabular-nums w-44 bg-transparent text-[13.5px] font-medium text-[var(--ink-primary)] placeholder:text-[var(--ink-muted)] focus:outline-none"
                />
              </div>
              <button
                type="submit"
                disabled={isResolvingId}
                className="btn-capsule-primary px-5 py-2.5 text-[13px] font-semibold"
              >
                {isResolvingId ? (isEn ? 'Searching...' : 'Mencari...') : isEn ? 'Connect' : 'Hubungkan'}
              </button>
            </form>
          </div>
        </header>
        )}

        {session.errorText && session.errorText !== dismissedErrorText && (
          <div className="mb-3 flex items-center justify-between gap-3 rounded-2xl border border-red-200 bg-red-50 px-4 py-2.5 text-[12.5px] font-medium text-red-700 dark:border-red-900/50 dark:bg-red-950/40 dark:text-red-300">
            <span className="min-w-0 flex-1">{session.errorText}</span>
            <button
              type="button"
              onClick={() => setDismissedErrorText(session.errorText)}
              aria-label="Tutup peringatan"
              className="shrink-0 rounded-full px-2 py-0.5 text-[14px] font-bold hover:bg-red-200/60 dark:hover:bg-red-900/60"
            >
              ×
            </button>
          </div>
        )}

        {/* TAB 1: REMOTE */}
        {tab === 'remote' && (
          <div className="flex flex-1 flex-col gap-5">
            {session.status !== 'connected' ? (
              <>
                {/* Action Toolbar Row */}
                <div className="flex items-center justify-between">
                  <h2 className="text-[16px] font-semibold text-[var(--accent)]">
                    {isEn ? 'Quick Overview' : 'Ringkasan Koneksi'}
                  </h2>
                  <button
                    type="button"
                    onClick={() => api?.scanLan()}
                    className="btn-capsule-outline flex items-center gap-2 px-4 py-1.5 text-[12.5px] font-medium"
                  >
                    <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>{isEn ? 'Refresh LAN' : 'Segarkan LAN'}</span>
                  </button>
                </div>

                {/* Panel 1: 4-Column Category Summary Tiles (ONLY 1 active tile in --accent) */}
                <section className="workspace-panel p-5">
                  <h3 className="mb-4 text-[16px] font-semibold text-[var(--ink-primary)]">
                    {isEn ? 'Quick Actions' : 'Akses Cepat'}
                  </h3>
                  <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
                    {/* 1 Active Featured Tile (--accent fill): ID PC Ini (langsung tampil di beranda dasbor!) */}
                    <button
                      type="button"
                      onClick={() => {
                        if (persisted?.deviceId9) {
                          navigator.clipboard?.writeText(persisted.deviceId9);
                          showToast(`ID PC disalin: ${formatId9(persisted.deviceId9)}`);
                        }
                      }}
                      className="workspace-tile-active flex flex-col justify-between p-4 text-left"
                    >
                      <div className="mb-4 flex items-center justify-between">
                        <div className="flex h-10 w-10 items-center justify-center rounded-full bg-white text-[var(--accent)]">
                          <Smartphone className="h-5 w-5" aria-hidden="true" />
                        </div>
                        <span className="rounded-full bg-white/20 px-2.5 py-0.5 text-[11px] font-semibold">
                          {isEn ? 'Copy ID' : 'Salin ID'}
                        </span>
                      </div>
                      <div>
                        <div className="text-[11.5px] opacity-85">
                          {isEn ? 'This PC ID' : 'ID PC Ini'}
                        </div>
                        <div className="tabular-nums mt-0.5 font-mono text-[16px] font-bold tracking-tight">
                          {persisted ? formatId9(persisted.deviceId9) : '---'}
                        </div>
                      </div>
                    </button>

                    {/* Sibling White Tile 2 */}
                    <button
                      type="button"
                      onClick={() => api?.scanLan()}
                      className="workspace-tile flex flex-col justify-between p-4 text-left"
                    >
                      <div className="mb-5 flex h-10 w-10 items-center justify-center rounded-xl bg-[var(--accent-soft)] text-[var(--accent)]">
                        <Wifi className="h-5 w-5" aria-hidden="true" />
                      </div>
                      <div>
                        <div className="text-[14px] font-semibold text-[var(--ink-primary)]">
                          {isEn ? 'LAN Devices' : 'Perangkat LAN'}
                        </div>
                        <div className="tabular-nums mt-0.5 text-[12px] text-[var(--ink-muted)]">
                          {devices.length} {isEn ? 'online' : 'ditemukan'}
                        </div>
                      </div>
                    </button>

                    {/* Sibling White Tile 3 */}
                    <button
                      type="button"
                      onClick={() => setTab('history')}
                      className="workspace-tile flex flex-col justify-between p-4 text-left"
                    >
                      <div className="mb-5 flex h-10 w-10 items-center justify-center rounded-xl bg-[var(--accent-soft)] text-[var(--accent)]">
                        <ShieldCheck className="h-5 w-5" aria-hidden="true" />
                      </div>
                      <div>
                        <div className="text-[14px] font-semibold text-[var(--ink-primary)]">
                          {isEn ? 'Trusted Hosts' : 'Tepercaya'}
                        </div>
                        <div className="tabular-nums mt-0.5 text-[12px] text-[var(--ink-muted)]">
                          {persisted?.trustedHosts.length ?? 0} {isEn ? 'devices' : 'perangkat'}
                        </div>
                      </div>
                    </button>

                    {/* Sibling White Tile 4 */}
                    <button
                      type="button"
                      onClick={() => setTab('files')}
                      className="workspace-tile flex flex-col justify-between p-4 text-left"
                    >
                      <div className="mb-5 flex h-10 w-10 items-center justify-center rounded-xl bg-[var(--accent-soft)] text-[var(--accent)]">
                        <Upload className="h-5 w-5" aria-hidden="true" />
                      </div>
                      <div>
                        <div className="text-[14px] font-semibold text-[var(--ink-primary)]">
                          {isEn ? 'File Transfers' : 'Transfer File'}
                        </div>
                        <div className="tabular-nums mt-0.5 text-[12px] text-[var(--ink-muted)]">
                          {session.transfers.length} {isEn ? 'items' : 'berkas'}
                        </div>
                      </div>
                    </button>
                  </div>
                </section>

                {/* Panel 2: Airy Clean Data Table of Discovered LAN Devices */}
                <section className="workspace-panel flex-1 p-5">
                  <div className="mb-4 flex items-center justify-between">
                    <h3 className="text-[16px] font-semibold text-[var(--ink-primary)]">
                      {isEn ? 'Available Android Devices' : 'Daftar HP Android di Wi-Fi Lokal'}
                    </h3>
                    <span className="text-[12px] text-[var(--ink-muted)]">mDNS & UDP 47801</span>
                  </div>

                  {devices.length === 0 ? (
                    <div className="flex flex-col items-center justify-center py-12 text-center">
                      <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl bg-[var(--accent-soft)] text-[var(--accent)]">
                        <Wifi className="h-6 w-6" aria-hidden="true" />
                      </div>
                      <p className="text-[14px] font-semibold text-[var(--ink-primary)]">
                        {isEn ? 'No Android devices detected yet' : 'Belum ada HP Android terdeteksi'}
                      </p>
                      <p className="mt-1 max-w-sm text-[13px] text-[var(--ink-muted)]">
                        {isEn
                          ? 'Open Moremta on your Android phone on the same Wi-Fi, then click Scan or enter its 9-digit ID above.'
                          : 'Buka aplikasi Moremta di HP Android pada Wi-Fi yang sama, lalu klik Pindai atau ketik ID 9 digit di atas.'}
                      </p>
                      <button
                        type="button"
                        onClick={() => api?.scanLan()}
                        className="btn-capsule-primary mt-4 px-5 py-2 text-[13px] font-semibold"
                      >
                        {isEn ? 'Scan Network Now' : 'Pindai Jaringan Sekarang'}
                      </button>
                    </div>
                  ) : (
                    <div className="overflow-x-auto">
                      <table className="w-full border-collapse text-left">
                        <thead>
                          <tr className="border-b border-[var(--border-row)] text-[12px] font-medium text-[var(--ink-muted)]">
                            <th className="pb-3 font-medium">{isEn ? 'Device Name' : 'Nama Perangkat'}</th>
                            <th className="pb-3 font-medium">ID 9 Digit</th>
                            <th className="pb-3 font-medium">IP LAN</th>
                            <th className="pb-3 font-medium">Status</th>
                            <th className="pb-3 text-right font-medium">{isEn ? 'Action' : 'Aksi'}</th>
                          </tr>
                        </thead>
                        <tbody>
                          {devices.map((dev) => (
                            <tr
                              key={`${dev.id}-${dev.ip}`}
                              className="border-b border-[var(--border-row)] text-[13px] transition-colors last:border-b-0 hover:bg-[var(--surface-hover)]"
                            >
                              <td className="py-3 font-semibold text-[var(--ink-primary)]">
                                <div className="flex items-center gap-2.5">
                                  <span className="flex h-7 w-7 items-center justify-center rounded-full bg-[var(--accent-soft)] text-[11px] font-bold text-[var(--accent)]">
                                    {dev.name.slice(0, 1).toUpperCase()}
                                  </span>
                                  <span>{dev.name}</span>
                                </div>
                              </td>
                              <td className="tabular-nums py-3 font-mono text-[var(--ink-secondary)]">
                                {formatId9(dev.id)}
                              </td>
                              <td className="tabular-nums py-3 font-mono text-[var(--ink-secondary)]">
                                {dev.ip}:{dev.port}
                              </td>
                              <td className="py-3">
                                <span className="inline-flex items-center gap-1.5 text-[12px] font-medium text-[var(--ink-secondary)]">
                                  <span
                                    className="h-2 w-2 rounded-full"
                                    style={{ backgroundColor: dev.busy ? '#f59e0b' : 'var(--success)' }}
                                  />
                                  {dev.busy ? (isEn ? 'Busy' : 'Sibuk') : isEn ? 'Ready' : 'Siap'}
                                </span>
                              </td>
                              <td className="py-3 text-right">
                                <button
                                  type="button"
                                  disabled={dev.busy}
                                  onClick={() => {
                                    setTargetIdInput(formatId9(dev.id));
                                    api?.connect({
                                      ip: dev.ip,
                                      port: dev.port,
                                      connectMethod: 'id',
                                      targetId: dev.id,
                                    });
                                  }}
                                  className="btn-capsule-primary px-4 py-1.5 text-[12px] font-semibold"
                                >
                                  {isEn ? 'Connect' : 'Sambung'}
                                </button>
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </section>
              </>
            ) : isPhoneWindowMode ? (
              /* MODE JENDELA HP (Pop-out Floating Phone Window — geser bebas & drag-drop file langsung!) */
              <section className="flex min-h-0 flex-1 flex-col overflow-hidden rounded-2xl bg-[var(--surface-panel)] p-2 shadow-lg">
                <div className="mb-1.5 flex items-center justify-between gap-1.5 border-b border-[var(--border-row)] pb-1.5">
                  <span className="truncate text-[12px] font-bold text-[var(--ink-primary)]">
                    {session.hostName} • {stats.fps} FPS
                  </span>
                  <div className="flex items-center gap-1">
                    <button
                      type="button"
                      onClick={() => {
                        const nextPin = !phoneWindowPinned;
                        setPhoneWindowPinned(nextPin);
                        api?.setPhoneWindowMode(true, nextPin);
                      }}
                      title={phoneWindowPinned ? 'Lepas Always-on-Top' : 'Sematkan di Atas Aplikasi Lain'}
                      className={`rounded-full p-1 ${
                        phoneWindowPinned ? 'bg-[var(--accent)] text-white' : 'btn-capsule-outline'
                      }`}
                    >
                      <Pin className="h-3 w-3" aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      onClick={() => api?.pickAndSendFile()}
                      title="Kirim File ke HP"
                      className="btn-capsule-outline rounded-full p-1"
                    >
                      <Upload className="h-3 w-3" aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setIsPhoneWindowMode(false);
                        api?.setPhoneWindowMode(false, false);
                      }}
                      title="Kembali ke Mode Penuh"
                      className="btn-capsule-outline rounded-full p-1"
                    >
                      <Maximize2 className="h-3 w-3" aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setIsPhoneWindowMode(false);
                        api?.setPhoneWindowMode(false, false);
                        api?.disconnect();
                      }}
                      className="rounded-full bg-[var(--danger)] px-2.5 py-0.5 text-[11px] font-bold text-white"
                    >
                      Putus
                    </button>
                  </div>
                </div>
                <div className="relative flex min-h-0 flex-1 items-center justify-center overflow-hidden rounded-xl bg-slate-950">
                  <div
                    className="relative flex h-full items-center justify-center"
                    style={{
                      aspectRatio:
                        stats.width > 0 && stats.height > 0
                          ? `${stats.width} / ${stats.height}`
                          : session.videoWidth > 0 && session.videoHeight > 0
                            ? `${session.videoWidth} / ${session.videoHeight}`
                            : '9 / 20',
                      maxWidth: '100%',
                      maxHeight: '100%',
                    }}
                  >
                    <canvas
                      ref={canvasRef}
                      onPointerDown={handleCanvasPointerDown}
                      onPointerMove={handleCanvasPointerMove}
                      onPointerUp={handleCanvasPointerUp}
                      onPointerCancel={handleCanvasPointerCancel}
                      onWheel={handleCanvasWheel}
                      className="h-full w-full object-contain"
                    />
                  </div>
                </div>
                <div className="mt-1.5 flex items-center justify-between gap-1 pt-1">
                  {[
                    { action: 'back', label: 'Back' },
                    { action: 'home', label: 'Home' },
                    { action: 'recents', label: 'Recents' },
                    { action: 'volume_down', label: 'Vol-' },
                    { action: 'volume_up', label: 'Vol+' },
                  ].map((btn) => (
                    <button
                      key={btn.action}
                      type="button"
                      disabled={session.viewOnly}
                      onClick={() => api?.sendKey({ kind: 'system', action: btn.action })}
                      className="btn-capsule-outline flex-1 py-1 text-[11px] font-semibold"
                    >
                      {btn.label}
                    </button>
                  ))}
                </div>
              </section>
            ) : (
              /* LIVE CONNECTED STAGE (Full-Screen Landscape Mode with Accessible Navigation) */
              <section className="workspace-panel flex min-h-0 flex-1 flex-col overflow-hidden p-3">
                {/* Stage Action Toolbar */}
                <div className="mb-2.5 flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-row)] pb-2.5">
                  <div className="flex items-center gap-2 text-[12.5px]">
                    {isLandscapeFullRemote && (
                      <button
                        type="button"
                        onClick={() => setShowSidebarInRemote((v) => !v)}
                        title={isEn ? 'Toggle Sidebar' : 'Tampilkan/Sembunyikan Menu'}
                        className="btn-capsule-outline flex items-center justify-center p-1.5"
                      >
                        <PanelLeft className="h-3.5 w-3.5" aria-hidden="true" />
                      </button>
                    )}
                    <span className="inline-flex items-center gap-1.5 font-semibold text-[var(--ink-primary)]">
                      <span className="h-2 w-2 rounded-full bg-[var(--success)]" />
                      {session.hostName}
                    </span>
                    {session.viewOnly && (
                      <span className="rounded-full bg-amber-100 px-2.5 py-0.5 text-[11px] font-semibold text-amber-800 dark:bg-amber-900/50 dark:text-amber-200">
                        {isEn ? 'View Only' : 'Lihat Saja'}
                      </span>
                    )}
                    <span className="tabular-nums text-[var(--ink-muted)]">
                      {stats.width > 0 ? `${stats.width}x${stats.height}` : `${session.videoWidth}x${session.videoHeight}`} • {stats.fps} FPS • {session.pingMs ?? '-'} ms
                    </span>
                  </div>

                  <div className="flex flex-wrap items-center gap-1.5">
                    {session.monitors.length > 1 && (
                      <select
                        aria-label="Pilih Monitor"
                        value={session.activeMonitorIndex}
                        onChange={(e) =>
                          api?.sendVideoControl({ action: 'switch_monitor', monitorIndex: Number(e.target.value) })
                        }
                        className="rounded-full border border-[var(--border-hairline)] bg-[var(--surface-panel)] px-2.5 py-1 text-[12px] font-medium text-[var(--ink-primary)]"
                      >
                        {session.monitors.map((m) => (
                          <option key={m.index} value={m.index}>
                            {m.name}
                          </option>
                        ))}
                      </select>
                    )}
                    <select
                      aria-label="Preset kualitas video"
                      value={session.videoPreset}
                      onChange={(e) => api?.sendVideoControl({ action: 'set_preset', preset: e.target.value })}
                      className="rounded-full border border-[var(--border-hairline)] bg-[var(--surface-panel)] px-2.5 py-1 text-[12px] font-medium text-[var(--ink-primary)]"
                    >
                      <option value="default">1080p</option>
                      <option value="balanced">720p</option>
                      <option value="data_saver">540p</option>
                    </select>
                    <button
                      type="button"
                      onClick={() => setShowShortcutsBar((v) => !v)}
                      title={isEn ? 'Keyboard Shortcuts' : 'Pintasan Keyboard'}
                      className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                        showShortcutsBar ? 'btn-capsule-primary' : 'btn-capsule-outline'
                      }`}
                    >
                      <Keyboard className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>Keys</span>
                    </button>
                    {session.hostPlatform === 'windows' && (
                      <>
                        <button
                          type="button"
                          onClick={() => api?.sendVideoControl({ action: 'toggle_privacy_screen' })}
                          title={isEn ? 'Privacy Black Screen on Host' : 'Layar Privasi Hitam di PC Target'}
                          className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                            session.privacyScreen ? 'btn-capsule-primary' : 'btn-capsule-outline'
                          }`}
                        >
                          <EyeOff className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{isEn ? 'Privacy' : 'Privasi'}</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => api?.sendVideoControl({ action: 'toggle_lock_input' })}
                          title={isEn ? 'Lock Physical Mouse/Keyboard on Host' : 'Kunci Mouse/Keyboard Fisik PC Target'}
                          className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                            session.inputLocked ? 'bg-amber-600 text-white' : 'btn-capsule-outline'
                          }`}
                        >
                          <Lock className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{session.inputLocked ? (isEn ? 'Locked' : 'Terkunci') : isEn ? 'Lock Input' : 'Kunci Input'}</span>
                        </button>
                      </>
                    )}
                    <button
                      type="button"
                      onClick={() => setShowChatPanel((v) => !v)}
                      title="Chat 2 Arah"
                      className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                        showChatPanel ? 'btn-capsule-primary' : 'btn-capsule-outline'
                      }`}
                    >
                      <MessageSquare className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>Chat{session.chatMessages.length > 0 ? ` (${session.chatMessages.length})` : ''}</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => setShowStatsOverlay((v) => !v)}
                      title="Stats Overlay"
                      className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                        showStatsOverlay ? 'btn-capsule-primary' : 'btn-capsule-outline'
                      }`}
                    >
                      <Activity className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>Stats</span>
                    </button>
                    <button
                      type="button"
                      onClick={async () => {
                        const r = await api?.sendClipboard();
                        showToast(r?.ok ? `Clipboard dikirim (${r.length} karakter)` : r?.error || 'Gagal');
                      }}
                      className="btn-capsule-outline flex items-center gap-1.5 px-2.5 py-1 text-[12px] font-medium"
                    >
                      <Clipboard className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>Clipboard</span>
                    </button>
                    <button
                      type="button"
                      onClick={handleScreenshot}
                      className="btn-capsule-outline flex items-center gap-1.5 px-2.5 py-1 text-[12px] font-medium"
                    >
                      <Camera className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>Screenshot</span>
                    </button>
                    <button
                      type="button"
                      onClick={handleToggleRecord}
                      className={`flex items-center gap-1.5 rounded-full px-2.5 py-1 text-[12px] font-semibold ${
                        isRecording ? 'bg-[var(--danger)] text-white' : 'btn-capsule-outline'
                      }`}
                    >
                      <Video className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{isRecording ? 'Stop' : isEn ? 'Record' : 'Rekam'}</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => api?.pickAndSendFile()}
                      className="btn-capsule-primary flex items-center gap-1.5 px-3 py-1 text-[12px] font-semibold"
                    >
                      <Upload className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{isEn ? 'Send File' : 'Kirim File'}</span>
                    </button>
                    <button
                      type="button"
                      onClick={toggleDayNight}
                      title={isDarkTheme ? (isEn ? 'Day Mode' : 'Mode Siang') : (isEn ? 'Night Mode' : 'Mode Malam')}
                      className="btn-capsule-outline flex items-center justify-center p-1.5"
                    >
                      {isDarkTheme ? (
                        <Sun className="h-3.5 w-3.5 text-amber-400" aria-hidden="true" />
                      ) : (
                        <Moon className="h-3.5 w-3.5 text-[var(--accent)]" aria-hidden="true" />
                      )}
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setIsPhoneWindowMode(true);
                        api?.setPhoneWindowMode(true, phoneWindowPinned);
                      }}
                      title={isEn ? 'Pop-out Floating Phone Window' : 'Mode Jendela HP Mengambang (bisa geser & drag-drop file)'}
                      className="btn-capsule-outline flex items-center gap-1 px-2.5 py-1 text-[12px] font-semibold text-[var(--accent)]"
                    >
                      <PictureInPicture2 className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{isEn ? 'Phone Window' : 'Jendela HP'}</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => setIsFullStage((v) => !v)}
                      title={isFullStage ? (isEn ? 'Compact Layout' : 'Mode Ringkas') : (isEn ? 'Full Landscape' : 'Layar Penuh')}
                      className="btn-capsule-outline flex items-center justify-center p-1.5"
                    >
                      {isFullStage ? (
                        <Minimize2 className="h-3.5 w-3.5" aria-hidden="true" />
                      ) : (
                        <Maximize2 className="h-3.5 w-3.5" aria-hidden="true" />
                      )}
                    </button>
                    <button
                      type="button"
                      onClick={() => api?.disconnect()}
                      className="rounded-full bg-[var(--danger)] px-3 py-1 text-[12px] font-semibold text-white transition-transform active:scale-95"
                    >
                      {isEn ? 'Disconnect' : 'Putus'}
                    </button>
                  </div>
                </div>

                {/* Keyboard Shortcuts Quick Strip (TryDesk-style Keys Panel) */}
                {showShortcutsBar && (
                  <div className="mb-2 flex flex-wrap items-center gap-1.5 rounded-xl bg-[var(--bg-canvas)] px-3 py-2">
                    {[
                      { action: 'alt+tab', label: 'Alt+Tab' },
                      { action: 'win', label: 'Win' },
                      { action: 'win+d', label: 'Win+D' },
                      { action: 'win+e', label: 'Explorer' },
                      { action: 'esc', label: 'Esc' },
                      { action: 'tab', label: 'Tab' },
                      { action: 'enter', label: 'Enter' },
                      { action: 'backspace', label: 'Bksp' },
                      { action: 'ctrl+c', label: 'Ctrl+C' },
                      { action: 'ctrl+v', label: 'Ctrl+V' },
                      { action: 'ctrl+a', label: 'Ctrl+A' },
                      { action: 'ctrl+z', label: 'Ctrl+Z' },
                      { action: 'ctrl+shift+esc', label: 'Task Mgr' },
                      { action: 'alt+f4', label: 'Alt+F4' },
                    ].map((sc) => (
                      <button
                        key={sc.action}
                        type="button"
                        disabled={session.viewOnly}
                        onClick={() => api?.sendKey({ kind: 'combo', action: sc.action })}
                        className="btn-capsule-outline px-2.5 py-1 font-mono text-[11.5px] font-semibold"
                      >
                        {sc.label}
                      </button>
                    ))}
                  </div>
                )}

                {/* Exact Aspect-Ratio Full-Screen Landscape Viewport */}
                <div className="relative flex min-h-0 flex-1 items-center justify-center overflow-hidden rounded-2xl bg-[var(--bg-canvas)] p-2">
                  {showStatsOverlay && (
                    <div className="pointer-events-none absolute right-3 top-3 z-20 flex items-center gap-2.5 rounded-full bg-slate-950/75 px-3 py-1 font-mono text-[11px] font-medium text-slate-100 backdrop-blur-xs">
                      <span className="inline-flex items-center gap-1">
                        <Monitor className="h-3 w-3 text-sky-400" aria-hidden="true" />
                        {stats.width > 0 ? `${stats.width}x${stats.height}` : `${session.videoWidth}x${session.videoHeight}`}
                      </span>
                      <span>•</span>
                      <span className="tabular-nums">{stats.fps} FPS</span>
                      <span>•</span>
                      <span className="tabular-nums">{session.pingMs ?? '-'} ms</span>
                      <span>•</span>
                      <span className="tabular-nums">{stats.bitrateKbps} kbps</span>
                      <span>•</span>
                      <span className="text-emerald-400">LAN WSS</span>
                    </div>
                  )}

                  {showChatPanel && (
                    <div className="workspace-panel absolute bottom-3 right-3 z-30 flex h-72 w-80 flex-col border border-[var(--border-hairline)] p-3 shadow-2xl">
                      <div className="mb-2 flex items-center justify-between border-b border-[var(--border-row)] pb-1.5">
                        <span className="text-[12.5px] font-bold text-[var(--ink-primary)]">
                          Chat • {session.hostName}
                        </span>
                        <button
                          type="button"
                          onClick={() => setShowChatPanel(false)}
                          className="text-[11.5px] font-semibold text-[var(--ink-muted)] hover:text-[var(--ink-primary)]"
                        >
                          Tutup
                        </button>
                      </div>
                      <div className="airy-scroll flex-1 space-y-2 overflow-y-auto pr-1 text-[12.5px]">
                        {session.chatMessages.length === 0 ? (
                          <p className="py-8 text-center text-[12px] text-[var(--ink-muted)]">Belum ada pesan.</p>
                        ) : (
                          session.chatMessages.map((m) => (
                            <div
                              key={m.id}
                              className={`flex flex-col ${m.fromMe ? 'items-end' : 'items-start'}`}
                            >
                              <div
                                className={`max-w-[85%] rounded-2xl px-3 py-1.5 ${
                                  m.fromMe
                                    ? 'bg-[var(--accent)] text-white'
                                    : 'bg-[var(--bg-canvas)] text-[var(--ink-primary)]'
                                }`}
                              >
                                {m.text}
                              </div>
                            </div>
                          ))
                        )}
                      </div>
                      <form
                        className="mt-2 flex gap-1.5"
                        onSubmit={(e) => {
                          e.preventDefault();
                          if (chatDraft.trim()) {
                            api?.sendChat(chatDraft.trim());
                            setChatDraft('');
                          }
                        }}
                      >
                        <input
                          type="text"
                          value={chatDraft}
                          onChange={(e) => setChatDraft(e.target.value)}
                          placeholder="Tulis pesan..."
                          className="flex-1 rounded-full border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3 py-1 text-[12px]"
                        />
                        <button type="submit" className="btn-capsule-primary px-3 py-1 text-[12px] font-semibold">
                          Kirim
                        </button>
                      </form>
                    </div>
                  )}
                  <div
                    className="relative flex items-center justify-center"
                    style={{
                      aspectRatio:
                        stats.width > 0 && stats.height > 0
                          ? `${stats.width} / ${stats.height}`
                          : session.videoWidth > 0 && session.videoHeight > 0
                            ? `${session.videoWidth} / ${session.videoHeight}`
                            : '16 / 9',
                      height:
                        (stats.height || session.videoHeight || 9) >= (stats.width || session.videoWidth || 16)
                          ? isLandscapeFullRemote
                            ? 'min(100%, calc(100vh - 148px))'
                            : 'min(100%, calc(100vh - 255px))'
                          : 'auto',
                      width:
                        (stats.width || session.videoWidth || 16) > (stats.height || session.videoHeight || 9)
                          ? '100%'
                          : 'auto',
                      maxHeight: isLandscapeFullRemote ? 'calc(100vh - 148px)' : 'calc(100vh - 255px)',
                      maxWidth: '100%',
                    }}
                  >
                    <canvas
                      ref={canvasRef}
                      onPointerDown={handleCanvasPointerDown}
                      onPointerMove={handleCanvasPointerMove}
                      onPointerUp={handleCanvasPointerUp}
                      onPointerCancel={handleCanvasPointerCancel}
                      onWheel={handleCanvasWheel}
                      className="h-full w-full rounded-[22px] border border-[var(--border-hairline)] bg-slate-950 object-contain shadow-xl"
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

                {/* Bottom Keyboard + Android Navigation Bar */}
                <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-[var(--border-row)] pt-3">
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
                      placeholder={isEn ? 'Type text to send to phone...' : 'Ketik teks lalu Enter untuk dikirim ke HP...'}
                      className="w-full max-w-md rounded-full border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-4 py-1.5 text-[13px]"
                    />
                    <button
                      type="submit"
                      disabled={session.viewOnly || !textDraft}
                      className="btn-capsule-primary flex items-center gap-1.5 px-4 py-1.5 text-[12px] font-semibold"
                    >
                      <Send className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{isEn ? 'Send' : 'Kirim'}</span>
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
                        className="btn-capsule-outline px-3 py-1 text-[12px] font-medium"
                      >
                        {btn.label}
                      </button>
                    ))}
                  </div>
                </div>
              </section>
            )}
          </div>
        )}

        {/* TAB 2: FILE TRANSFER */}
        {tab === 'files' && (
          <div className="flex flex-col gap-5">
            <div className="flex items-center justify-between">
              <h2 className="text-[16px] font-semibold text-[var(--accent)]">
                {isEn ? 'Dedicated /ws/file Channel' : 'Jalur Transfer Terpisah (/ws/file)'}
              </h2>
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => api?.openDownloadDir()}
                  className="btn-capsule-outline px-4 py-2 text-[12.5px] font-medium"
                >
                  {isEn ? 'Open Downloads' : 'Buka Folder Unduhan'}
                </button>
                <button
                  type="button"
                  disabled={session.status !== 'connected'}
                  onClick={() => api?.pickAndSendFile()}
                  className="btn-capsule-primary px-4 py-2 text-[12.5px] font-semibold"
                >
                  {isEn ? '+ Send File' : '+ Kirim File'}
                </button>
              </div>
            </div>

            <section className="workspace-panel p-5">
              {session.transfers.length === 0 ? (
                <div className="py-12 text-center">
                  <p className="text-[14px] font-semibold text-[var(--ink-primary)]">
                    {isEn ? 'No file transfers yet' : 'Belum ada riwayat transfer file'}
                  </p>
                  <p className="mt-1 text-[13px] text-[var(--ink-muted)]">
                    {isEn
                      ? 'Drag and drop files anywhere in this window while connected.'
                      : 'Tarik dan lepaskan file ke jendela ini saat terhubung ke HP.'}
                  </p>
                </div>
              ) : (
                <div className="divide-y divide-[var(--border-row)]">
                  {session.transfers.map((item) => {
                    const pct =
                      item.sizeBytes > 0 ? Math.min(100, Math.round((item.bytesTransferred / item.sizeBytes) * 100)) : 0;
                    return (
                      <div key={item.transferId} className="py-3.5 first:pt-0 last:pb-0">
                        <div className="flex items-center justify-between text-[13.5px]">
                          <span className="font-semibold text-[var(--ink-primary)]">
                            {item.direction === 'incoming' ? '↓ ' : '↑ '}
                            {item.fileName}
                          </span>
                          <span className="tabular-nums text-[12px] font-medium uppercase text-[var(--ink-muted)]">
                            {item.status} ({pct}%)
                          </span>
                        </div>
                        <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-[var(--accent-soft)]">
                          <div className="h-full rounded-full bg-[var(--accent)]" style={{ width: `${pct}%` }} />
                        </div>
                        <div className="mt-1.5 flex items-center justify-between text-[12px] text-[var(--ink-muted)]">
                          <span className="tabular-nums">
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
                      </div>
                    );
                  })}
                </div>
              )}
            </section>
          </div>
        )}

        {/* TAB 3: HISTORY & TRUSTED HOSTS */}
        {tab === 'history' && (
          <div className="flex flex-col gap-5">
            <section className="workspace-panel p-5">
              <h3 className="mb-4 text-[16px] font-semibold text-[var(--ink-primary)]">
                {isEn ? 'Trusted Android Hosts (TOFU)' : 'Perangkat Tepercaya (TOFU)'}
              </h3>
              {!persisted || persisted.trustedHosts.length === 0 ? (
                <p className="text-[13px] text-[var(--ink-muted)]">
                  {isEn ? 'No trusted devices yet.' : 'Belum ada perangkat tepercaya.'}
                </p>
              ) : (
                <div className="divide-y divide-[var(--border-row)]">
                  {persisted.trustedHosts.map((h) => (
                    <div key={h.hostUuid} className="flex items-center justify-between py-3 first:pt-0 last:pb-0">
                      <div>
                        <div className="text-[14px] font-semibold text-[var(--ink-primary)]">{h.hostName}</div>
                        <div className="tabular-nums font-mono text-[12px] text-[var(--ink-muted)]">
                          ID {formatId9(h.hostId)} • {h.lastIp}:{h.port}
                        </div>
                      </div>
                      <div className="flex gap-2">
                        <button
                          type="button"
                          onClick={() => {
                            setTab('remote');
                            api?.connect({ ip: h.lastIp, port: h.port, connectMethod: 'id', targetId: h.hostId });
                          }}
                          className="btn-capsule-primary px-4 py-1.5 text-[12px] font-semibold"
                        >
                          {isEn ? 'Connect' : 'Sambung'}
                        </button>
                        <button
                          type="button"
                          onClick={async () => {
                            const next = await api?.revokeHost(h.hostUuid);
                            if (next) setPersisted(next);
                          }}
                          className="btn-capsule-outline px-3.5 py-1.5 text-[12px] font-semibold text-[var(--danger)]"
                        >
                          {isEn ? 'Revoke' : 'Cabut'}
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </section>

            <section className="workspace-panel p-5">
              <div className="mb-4 flex items-center justify-between">
                <h3 className="text-[16px] font-semibold text-[var(--ink-primary)]">
                  {isEn ? 'Recent Sessions' : 'Riwayat Sesi'}
                </h3>
                {persisted && persisted.history.length > 0 && (
                  <button
                    type="button"
                    onClick={async () => {
                      const next = await api?.clearHistory();
                      if (next) setPersisted(next);
                    }}
                    className="btn-capsule-outline px-3.5 py-1 text-[12px] font-medium"
                  >
                    {isEn ? 'Clear' : 'Bersihkan'}
                  </button>
                )}
              </div>
              {!persisted || persisted.history.length === 0 ? (
                <p className="text-[13px] text-[var(--ink-muted)]">
                  {isEn ? 'No connection history yet.' : 'Belum ada riwayat sesi.'}
                </p>
              ) : (
                <div className="divide-y divide-[var(--border-row)]">
                  {persisted.history.map((item) => (
                    <div key={item.id} className="flex items-center justify-between py-3 text-[13px] first:pt-0 last:pb-0">
                      <div>
                        <div className="font-semibold text-[var(--ink-primary)]">{item.hostName}</div>
                        <div className="tabular-nums font-mono text-[12px] text-[var(--ink-muted)]">
                          {item.hostIp}:{item.port} • {item.durationSeconds}s • {item.status}
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={() => {
                          setTab('remote');
                          api?.connect({ ip: item.hostIp, port: item.port, connectMethod: 'id', targetId: item.hostId });
                        }}
                        className="btn-capsule-outline px-3.5 py-1 text-[12px] font-medium"
                      >
                        {isEn ? 'Reconnect' : 'Sambung Ulang'}
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </section>
          </div>
        )}

        {/* TAB 4: 7 MENU PENGATURAN */}
        {tab === 'settings' && persisted && (
          <div className="flex flex-col gap-5">
            <section className="workspace-panel space-y-4 p-5">
              <h3 className="text-[15px] font-semibold text-[var(--accent)]">1. {isEn ? 'General' : 'Umum'}</h3>
              <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
                <div>
                  <label htmlFor="pc-name" className="mb-1 block text-[12px] text-[var(--ink-muted)]">
                    {isEn ? 'PC Name' : 'Nama Perangkat'}
                  </label>
                  <input
                    id="pc-name"
                    type="text"
                    value={persisted.settings.deviceName}
                    onChange={(e) => updateSetting({ deviceName: e.target.value })}
                    className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 text-[13.5px]"
                  />
                </div>
                <div>
                  <label htmlFor="lang-select" className="mb-1 block text-[12px] text-[var(--ink-muted)]">
                    {isEn ? 'Language' : 'Bahasa'}
                  </label>
                  <select
                    id="lang-select"
                    value={persisted.settings.language}
                    onChange={(e) => updateSetting({ language: e.target.value as 'id' | 'en' })}
                    className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 text-[13.5px]"
                  >
                    <option value="id">Bahasa Indonesia</option>
                    <option value="en">English</option>
                  </select>
                </div>
                <div>
                  <label htmlFor="theme-select" className="mb-1 block text-[12px] text-[var(--ink-muted)]">
                    {isEn ? 'Theme' : 'Tema'}
                  </label>
                  <select
                    id="theme-select"
                    value={persisted.settings.theme}
                    onChange={(e) => updateSetting({ theme: e.target.value as 'light' | 'dark' | 'system' })}
                    className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 text-[13.5px]"
                  >
                    <option value="light">{isEn ? 'Light (Default)' : 'Terang (Bawaan)'}</option>
                    <option value="dark">{isEn ? 'Dark' : 'Gelap'}</option>
                    <option value="system">{isEn ? 'System' : 'Ikuti Sistem'}</option>
                  </select>
                </div>
                <label className="flex items-center gap-2.5 self-end pb-2 text-[13.5px] text-[var(--ink-secondary)]">
                  <input
                    type="checkbox"
                    checked={persisted.settings.minimizeToTray}
                    onChange={(e) => updateSetting({ minimizeToTray: e.target.checked })}
                  />
                  <span>{isEn ? 'Minimize to System Tray' : 'Perkecil ke System Tray saat ditutup'}</span>
                </label>
              </div>
              <div className="flex items-center justify-between border-t border-[var(--border-row)] pt-3">
                <div>
                  <div className="text-[13.5px] font-semibold text-[var(--ink-primary)]">
                    {isEn ? 'This PC 9-Digit ID' : 'ID 9 Digit PC Ini'}
                  </div>
                  <div className="tabular-nums font-mono text-[12.5px] text-[var(--ink-muted)]">
                    {formatId9(persisted.deviceId9)}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={async () => {
                    const next = await api?.regenerateId();
                    if (next) {
                      setPersisted(next);
                      showToast(`ID PC diganti ke ${formatId9(next.deviceId9)}`);
                    }
                  }}
                  className="btn-capsule-outline px-4 py-1.5 text-[12.5px] font-semibold"
                >
                  {isEn ? 'Change ID' : 'Ganti ID'}
                </button>
              </div>
            </section>

            <div className="grid grid-cols-1 gap-5 md:grid-cols-2">
              <section className="workspace-panel space-y-3 p-5">
                <h3 className="text-[15px] font-semibold text-[var(--accent)]">2. {isEn ? 'Security & Host Access' : 'Keamanan & Akses Host PC'}</h3>
                <label className="flex items-center gap-2.5 text-[13px] text-[var(--ink-secondary)]">
                  <input
                    type="checkbox"
                    checked={persisted.settings.hostEnabled}
                    onChange={(e) => updateSetting({ hostEnabled: e.target.checked })}
                  />
                  <span>Izinkan PC ini dikontrol perangkat lain via ID</span>
                </label>
                <label className="flex items-center gap-2.5 text-[13px] text-[var(--ink-secondary)]">
                  <input
                    type="checkbox"
                    checked={persisted.settings.hostPasswordAutoApprove}
                    onChange={(e) => updateSetting({ hostPasswordAutoApprove: e.target.checked })}
                  />
                  <span>Password benar langsung masuk (tanpa Terima/Tolak)</span>
                </label>
                <label className="flex items-center gap-2.5 text-[13px] text-[var(--ink-secondary)]">
                  <input
                    type="checkbox"
                    checked={persisted.settings.hostViewOnly}
                    onChange={(e) => updateSetting({ hostViewOnly: e.target.checked })}
                  />
                  <span>Mode Lihat Saja saat PC ini dikontrol</span>
                </label>
                <div className="flex items-center gap-2 pt-1">
                  <input
                    type="password"
                    value={hostPasswordDraft}
                    onChange={(e) => setHostPasswordDraft(e.target.value)}
                    placeholder="Password Host PC (min 8 karakter)"
                    className="flex-1 rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3 py-1.5 text-[12.5px]"
                  />
                  <button
                    type="button"
                    disabled={hostPasswordDraft.length < 8}
                    onClick={async () => {
                      const r = await api?.setHostPassword(hostPasswordDraft);
                      if (r?.ok && r.persisted) {
                        setPersisted(r.persisted);
                        setHostPasswordDraft('');
                        showToast('Password Host PC tersimpan.');
                      } else {
                        showToast(r?.error || 'Gagal menyimpan password.');
                      }
                    }}
                    className="btn-capsule-primary px-3.5 py-1.5 text-[12px] font-semibold"
                  >
                    Simpan
                  </button>
                  {persisted.settings.hostPasswordEnabled && (
                    <button
                      type="button"
                      onClick={async () => {
                        const r = await api?.clearHostPassword();
                        if (r?.persisted) {
                          setPersisted(r.persisted);
                          showToast('Password Host PC dihapus.');
                        }
                      }}
                      className="btn-capsule-outline px-3 py-1.5 text-[12px] text-[var(--danger)]"
                    >
                      Hapus
                    </button>
                  )}
                </div>
              </section>

              <section className="workspace-panel space-y-3 p-5">
                <h3 className="text-[15px] font-semibold text-[var(--accent)]">3. {isEn ? 'Quality & Smoothness' : 'Kualitas & Kelancaran'}</h3>
                <div>
                  <label htmlFor="smooth-profile" className="mb-1 block text-[12px] text-[var(--ink-muted)]">
                    Satu pengaturan untuk kualitas gambar, kecepatan & kelancaran
                  </label>
                  <select
                    id="smooth-profile"
                    value={persisted.settings.networkProfile}
                    onChange={(e) =>
                      updateSetting({
                        networkProfile: e.target.value as 'lan_smooth' | 'balanced' | 'cross_network',
                        videoPreset:
                          e.target.value === 'lan_smooth'
                            ? 'default'
                            : e.target.value === 'cross_network'
                              ? 'data_saver'
                              : 'balanced',
                      })
                    }
                    className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 text-[13px]"
                  >
                    <option value="lan_smooth">Lancar — 60 FPS, Latensi Rendah (LAN)</option>
                    <option value="balanced">Seimbang — 30 FPS, Stabil (720p)</option>
                    <option value="cross_network">Hemat Data — 15 FPS, Ringan (540p)</option>
                  </select>
                </div>
                <label className="flex items-center gap-2.5 text-[13px] text-[var(--ink-secondary)]">
                  <input
                    type="checkbox"
                    checked={persisted.settings.autoReconnect}
                    onChange={(e) => updateSetting({ autoReconnect: e.target.checked })}
                  />
                  <span>Sambung ulang otomatis saat terputus</span>
                </label>
                <label className="flex items-center gap-2.5 text-[13px] text-[var(--ink-secondary)]">
                  <input
                    type="checkbox"
                    checked={persisted.settings.enableKeyboardShortcuts}
                    onChange={(e) => updateSetting({ enableKeyboardShortcuts: e.target.checked })}
                  />
                  <span>Pintasan keyboard (Alt+Kiri, Alt+H, Alt+R)</span>
                </label>
              </section>
            </div>

            <section className="workspace-panel space-y-3 p-5">
              <h3 className="text-[15px] font-semibold text-[var(--accent)]">4. {isEn ? 'File Transfer' : 'Transfer File'}</h3>
              <div className="truncate font-mono text-[12px] text-[var(--ink-muted)]">
                {persisted.settings.downloadDir}
              </div>
              <label className="flex items-center gap-2.5 text-[13px] text-[var(--ink-secondary)]">
                <input
                  type="checkbox"
                  checked={persisted.settings.autoAcceptFilesFromTrusted}
                  onChange={(e) => updateSetting({ autoAcceptFilesFromTrusted: e.target.checked })}
                />
                <span>Terima otomatis file masuk</span>
              </label>
            </section>

            <section className="workspace-panel space-y-3 p-5">
              <h3 className="text-[15px] font-semibold text-[var(--accent)]">
                5. {isEn ? 'App Updates (GitHub Release)' : 'Pembaruan Aplikasi (GitHub Release)'}
              </h3>
              <div className="flex flex-wrap items-center gap-3">
                <span className="text-[13px] text-[var(--ink-secondary)]">
                  Versi saat ini: <strong className="text-[var(--ink-primary)]">v{api?.appVersion || '1.6.0'}</strong>
                </span>
                <button
                  type="button"
                  disabled={checkingUpdate}
                  onClick={async () => {
                    setCheckingUpdate(true);
                    setUpdateDownloadPct(null);
                    try {
                      const res = await api?.checkUpdate();
                      if (res) setUpdateResult(res);
                    } finally {
                      setCheckingUpdate(false);
                    }
                  }}
                  className="rounded-full bg-emerald-600 px-4 py-1.5 text-[12.5px] font-semibold text-white transition-colors hover:bg-emerald-700 active:scale-95"
                >
                  {checkingUpdate ? 'Memeriksa GitHub...' : 'Cek Pembaruan'}
                </button>
              </div>
              {updateResult && (
                <div className="rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] p-3.5 text-[13px]">
                  {!updateResult.ok ? (
                    <span className="text-[var(--danger)]">{updateResult.error}</span>
                  ) : updateResult.hasUpdate && updateResult.downloadUrl ? (
                    <div className="space-y-2">
                      <div className="font-semibold text-[var(--ink-primary)]">
                        Tersedia versi baru: v{updateResult.latestVersion} ({updateResult.releaseName})
                      </div>
                      {updateResult.releaseNotes && (
                        <p className="text-[12px] text-[var(--ink-secondary)]">{updateResult.releaseNotes}</p>
                      )}
                      <button
                        type="button"
                        onClick={async () => {
                          setUpdateDownloadPct(0);
                          const dl = await api?.downloadUpdate(
                            updateResult.downloadUrl!,
                            updateResult.assetName || 'Moremta.exe',
                          );
                          if (dl?.ok) showToast(`Pembaruan selesai diunduh: ${dl.filePath}`);
                          else showToast(dl?.error || 'Gagal mengunduh pembaruan.');
                        }}
                        className="btn-capsule-primary px-4 py-1.5 text-[12.5px] font-semibold"
                      >
                        Unduh Pembaruan ({updateResult.assetName || 'Moremta.exe'})
                      </button>
                      {updateDownloadPct !== null && (
                        <div className="tabular-nums text-[12px] text-[var(--accent)]">
                          Mengunduh: {updateDownloadPct}%
                        </div>
                      )}
                    </div>
                  ) : (
                    <span className="font-medium text-[var(--success)]">
                      Aplikasi sudah versi terbaru (v{updateResult.latestVersion}).
                    </span>
                  )}
                </div>
              )}
            </section>

            <section className="workspace-panel space-y-3 p-5">
              <h3 className="text-[15px] font-semibold text-[var(--accent)]">
                7. {isEn ? 'Diagnostics & Windows Firewall' : 'Diagnosa & Wizard Firewall'}
              </h3>
              <div className="flex flex-wrap gap-2">
                <button
                  type="button"
                  onClick={async () => {
                    const res = await api?.diagnoseNetwork(undefined, Number(manualPort) || DEFAULT_PORT);
                    if (res) setDiagResult(res);
                  }}
                  className="btn-capsule-primary px-4 py-2 text-[12.5px] font-semibold"
                >
                  {isEn ? 'Run Diagnostics' : 'Jalankan Diagnosa'}
                </button>
                <button
                  type="button"
                  onClick={async () => {
                    const r = await api?.configureFirewall();
                    showToast(r?.ok ? 'Aturan Windows Firewall berhasil ditambahkan.' : `Gagal: ${r?.error || 'dibatalkan'}`);
                  }}
                  className="btn-capsule-outline px-4 py-2 text-[12.5px] font-medium"
                >
                  Wizard Firewall (TCP 47800 / UDP 47801)
                </button>
                <button
                  type="button"
                  onClick={async () => {
                    await api?.exportLogs();
                    showToast(isEn ? 'Safe logs copied' : 'Log aman disalin ke clipboard');
                  }}
                  className="btn-capsule-outline px-4 py-2 text-[12.5px] font-medium"
                >
                  {isEn ? 'Copy Safe Logs' : 'Salin Log Aman'}
                </button>
              </div>
              {diagResult && (
                <div className="rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] p-3 font-mono text-[12px] text-[var(--ink-secondary)]">
                  <div>IP LAN Utama: {diagResult.localIp}</div>
                  <div>Adapter: {diagResult.interfaces.map((i) => `${i.name} (${i.address})`).join(', ') || '-'}</div>
                </div>
              )}
            </section>
          </div>
        )}
      </main>

      {/* PANE 3: Right Inspector / Summary Rail (hidden during Full-Screen Remote) */}
      {!isLandscapeFullRemote && (
      <aside className="airy-scroll hidden w-[296px] shrink-0 flex-col gap-5 overflow-y-auto py-6 pr-6 xl:flex">
        {/* Card 1: PC Identity, Radial Ring & Compact Accent Callout Banner */}
        <section className="workspace-panel p-5">
          <div className="flex items-center gap-3">
            <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[var(--accent-soft)] text-[15px] font-bold text-[var(--accent)]">
              {(persisted?.settings.deviceName || 'PC').slice(0, 2).toUpperCase()}
            </div>
            <div className="min-w-0">
              <div className="truncate text-[14px] font-semibold text-[var(--ink-primary)]">
                {persisted?.settings.deviceName || 'Windows PC'}
              </div>
              <div className="tabular-nums truncate font-mono text-[12px] text-[var(--ink-muted)]">
                IP {localIp}
              </div>
            </div>
          </div>

          {/* Radial Donut Progress Ring + Real Status Metric */}
          <div className="my-5 flex items-center gap-4">
            <div className="relative flex h-20 w-20 shrink-0 items-center justify-center">
              <svg className="h-20 w-20 -rotate-90" viewBox="0 0 80 80" aria-hidden="true">
                <circle
                  cx="40"
                  cy="40"
                  r="34"
                  fill="none"
                  stroke="var(--accent-soft)"
                  strokeWidth="7"
                />
                <circle
                  cx="40"
                  cy="40"
                  r="34"
                  fill="none"
                  stroke="var(--accent)"
                  strokeWidth="7"
                  strokeLinecap="round"
                  strokeDasharray={ringCircumference}
                  strokeDashoffset={ringOffset}
                />
              </svg>
              <span className="tabular-nums absolute text-[15px] font-bold text-[var(--ink-primary)]">
                {session.status === 'connected' ? `${stats.fps}f` : `${devices.length}`}
              </span>
            </div>
            <div>
              <div className="text-[12px] font-medium text-[var(--ink-muted)]">
                {session.status === 'connected' ? 'Status Sesi' : 'Status LAN'}
              </div>
              <div className="text-[20px] font-bold text-[var(--ink-primary)]">
                {session.status === 'connected' ? 'Aktif' : 'Siaga'}
              </div>
              <div className="tabular-nums font-mono text-[11.5px] text-[var(--ink-muted)]">
                ID {persisted ? formatId9(persisted.deviceId9) : '---'}
              </div>
            </div>
          </div>

          {/* Compact --accent Callout Banner with Pure White Pill Button */}
          <div className="flex items-center justify-between gap-3 rounded-[14px] bg-[var(--accent)] p-4 text-[var(--accent-fg)]">
            <div className="text-[12.5px] leading-snug font-medium">
              {session.status === 'connected'
                ? isEn
                  ? 'Send files directly over /ws/file'
                  : 'Kirim file cepat lewat /ws/file'
                : isEn
                  ? 'Allow LAN ports in Firewall'
                  : 'Buka port LAN di Firewall'}
            </div>
            <button
              type="button"
              onClick={async () => {
                if (session.status === 'connected') {
                  await api?.pickAndSendFile();
                } else {
                  const r = await api?.configureFirewall();
                  showToast(r?.ok ? 'Firewall dikonfigurasi.' : r?.error || 'Dibatalkan');
                }
              }}
              className="shrink-0 rounded-full bg-white px-3.5 py-1.5 text-[12px] font-semibold text-[var(--accent)] transition-transform active:scale-95"
            >
              {session.status === 'connected' ? (isEn ? 'Send' : 'Kirim') : isEn ? 'Setup' : 'Atur'}
            </button>
          </div>
        </section>

        {/* Card 2: Breakdown Details Card (Real Live Metrics) */}
        <section className="workspace-panel p-5">
          <h3 className="mb-3 text-[16px] font-semibold text-[var(--ink-primary)]">
            {isEn ? 'Session Telemetry' : 'Detail Sesi'}
          </h3>
          <div className="divide-y divide-[var(--border-row)]">
            {[
              {
                icon: <Activity className="h-4 w-4" />,
                title: 'Ping RTT',
                sub: isEn ? 'Local Wi-Fi latency' : 'Latensi jaringan LAN',
                value: session.pingMs !== null ? `${session.pingMs} ms` : '-',
              },
              {
                icon: <MonitorSmartphone className="h-4 w-4" />,
                title: isEn ? 'Resolution' : 'Resolusi',
                sub: session.videoPreset,
                value: stats.width > 0 ? `${stats.width}x${stats.height}` : '-',
              },
              {
                icon: <Wifi className="h-4 w-4" />,
                title: 'Bitrate',
                sub: 'H.264 Annex B',
                value: stats.bitrateKbps > 0 ? `${stats.bitrateKbps} kbps` : '-',
              },
              {
                icon: <Lock className="h-4 w-4" />,
                title: isEn ? 'Encryption' : 'Enkripsi',
                sub: 'TOFU + SAS 6-digit',
                value: 'TLS WSS',
              },
            ].map((row) => (
              <div key={row.title} className="flex items-center justify-between py-3 first:pt-1 last:pb-0">
                <div className="flex items-center gap-3">
                  <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-[var(--accent-soft)] text-[var(--accent)]">
                    {row.icon}
                  </span>
                  <div>
                    <div className="text-[13.5px] font-semibold text-[var(--ink-primary)]">{row.title}</div>
                    <div className="text-[11.5px] text-[var(--ink-muted)]">{row.sub}</div>
                  </div>
                </div>
                <span className="tabular-nums text-[13px] font-bold text-[var(--ink-primary)]">{row.value}</span>
              </div>
            ))}
          </div>
        </section>
      </aside>
      )}

      {/* MODAL: SAS 6 DIGIT & AUTH */}
      {session.status === 'awaiting_auth' && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/40 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel w-full max-w-md space-y-4 p-6">
            <h2 className="text-[18px] font-bold text-[var(--ink-primary)]">
              {isEn ? `Verify ${session.hostName}` : `Verifikasi ${session.hostName}`}
            </h2>
            {session.requireSas && (
              <div className="rounded-2xl bg-[var(--bg-canvas)] p-4 text-center">
                <p className="text-[12px] text-[var(--ink-muted)]">
                  {isEn ? 'Confirm this 6-digit SAS code matches your phone:' : 'Pastikan kode SAS 6 digit ini sama dengan di HP:'}
                </p>
                <div className="tabular-nums mt-1 font-mono text-[30px] font-bold tracking-widest text-[var(--accent)]">
                  {session.sasCode}
                </div>
              </div>
            )}
            {session.supportedAuthModes.includes('password') && (
              <div>
                <label htmlFor="auth-pwd" className="mb-1 block text-[12px] text-[var(--ink-muted)]">
                  Password Host
                </label>
                <input
                  id="auth-pwd"
                  type="password"
                  value={authPassword}
                  onChange={(e) => setAuthPassword(e.target.value)}
                  placeholder="Minimal 8 karakter"
                  className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 text-[13.5px]"
                />
              </div>
            )}
            <label className="flex items-center gap-2 text-[13px] text-[var(--ink-secondary)]">
              <input type="checkbox" checked={rememberDevice} onChange={(e) => setRememberDevice(e.target.checked)} />
              <span>{isEn ? 'Remember this device' : 'Ingat perangkat ini'}</span>
            </label>
            {session.errorText && <p className="text-[12px] text-[var(--danger)]">{session.errorText}</p>}
            <div className="flex flex-wrap justify-end gap-2">
              <button type="button" onClick={() => api?.disconnect()} className="btn-capsule-outline px-4 py-2 text-[13px] font-medium">
                {isEn ? 'Cancel' : 'Batal'}
              </button>
              {session.supportedAuthModes.includes('accept_reject') && (
                <button
                  type="button"
                  onClick={() => api?.submitAuth({ mode: 'accept_reject', password: null, rememberDevice })}
                  className="btn-capsule-primary px-4 py-2 text-[13px] font-semibold"
                >
                  {isEn ? 'Request Accept on Phone' : 'Minta Terima di HP'}
                </button>
              )}
              {session.supportedAuthModes.includes('password') && (
                <button
                  type="button"
                  onClick={() => api?.submitAuth({ mode: 'password', password: authPassword, rememberDevice })}
                  className="btn-capsule-primary px-4 py-2 text-[13px] font-semibold"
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
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/50 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel w-full max-w-md space-y-4 border-2 border-[var(--danger)] p-6">
            <h2 className="text-[18px] font-bold text-[var(--danger)]">
              {isEn ? 'Security Warning: Certificate Changed' : 'Peringatan Keamanan: Sertifikat Berubah'}
            </h2>
            <p className="text-[13.5px] text-[var(--ink-secondary)]">{session.errorText}</p>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => api?.disconnect()} className="btn-capsule-outline px-4 py-2 text-[13px]">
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
                className="rounded-full bg-[var(--danger)] px-4 py-2 text-[13px] font-semibold text-white"
              >
                {isEn ? 'Revoke Old Trust' : 'Cabut Kepercayaan Lama'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* MODAL: INCOMING HOST CONNECTION TO THIS WINDOWS PC */}
      {hostStatus.pendingAuth && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/45 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel w-full max-w-md space-y-4 p-6">
            <h2 className="text-[18px] font-bold text-[var(--ink-primary)]">
              {isEn ? 'Incoming Remote Control Request' : 'Permintaan Kontrol Masuk ke PC Ini'}
            </h2>
            <p className="text-[13.5px] text-[var(--ink-secondary)]">
              <strong>{hostStatus.pendingAuth.clientName}</strong> ({hostStatus.pendingAuth.platform} •{' '}
              {hostStatus.pendingAuth.clientIp}) ingin mengontrol layar PC ini.
            </p>
            {hostStatus.pendingAuth.requireSas && (
              <div className="rounded-2xl bg-[var(--bg-canvas)] p-4 text-center">
                <p className="text-[12px] text-[var(--ink-muted)]">Pastikan kode SAS 6 digit cocok:</p>
                <div className="tabular-nums mt-1 font-mono text-[28px] font-bold tracking-widest text-[var(--accent)]">
                  {hostStatus.pendingAuth.sasCode}
                </div>
              </div>
            )}
            <div className="space-y-2 rounded-2xl bg-[var(--bg-canvas)] p-3 text-[13px]">
              <div className="text-[11.5px] font-semibold text-[var(--ink-muted)]">
                {isEn ? 'Session Permissions' : 'Izin Sesi Ini'}
              </div>
              <label className="flex items-center gap-2">
                <input
                  type="checkbox"
                  checked={acceptAllowInput}
                  onChange={(e) => setAcceptAllowInput(e.target.checked)}
                />
                <span>{isEn ? 'Allow mouse & keyboard control' : 'Izinkan kontrol mouse & keyboard'}</span>
              </label>
              <label className="flex items-center gap-2">
                <input
                  type="checkbox"
                  checked={acceptAllowClipboard}
                  onChange={(e) => setAcceptAllowClipboard(e.target.checked)}
                />
                <span>{isEn ? 'Allow clipboard sync' : 'Izinkan sinkronisasi clipboard'}</span>
              </label>
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => api?.hostRespondAuth({ accept: false })}
                className="btn-capsule-outline px-4 py-2 text-[13px]"
              >
                {isEn ? 'Decline' : 'Tolak'}
              </button>
              <button
                type="button"
                onClick={() =>
                  api?.hostRespondAuth({
                    accept: true,
                    allowInput: acceptAllowInput,
                    allowClipboard: acceptAllowClipboard,
                  })
                }
                className="btn-capsule-primary px-5 py-2 text-[13px] font-semibold"
              >
                {isEn ? 'Accept' : 'Terima'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* MODAL: INCOMING FILE OFFER */}
      {session.pendingIncomingOffer && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/40 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel w-full max-w-md space-y-4 p-6">
            <h2 className="text-[18px] font-bold text-[var(--ink-primary)]">
              {isEn ? 'Incoming File Offer' : 'Terima File dari HP?'}
            </h2>
            <div className="text-[13.5px]">
              <div className="font-semibold text-[var(--ink-primary)]">{session.pendingIncomingOffer.fileName}</div>
              <div className="tabular-nums font-mono text-[12px] text-[var(--ink-muted)]">
                {formatBytes(session.pendingIncomingOffer.sizeBytes)} • SHA-256: {session.pendingIncomingOffer.sha256.slice(0, 16)}...
              </div>
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => api?.respondFileOffer(session.pendingIncomingOffer!.transferId, false)}
                className="btn-capsule-outline px-4 py-2 text-[13px]"
              >
                {isEn ? 'Decline' : 'Tolak'}
              </button>
              <button
                type="button"
                onClick={() => api?.respondFileOffer(session.pendingIncomingOffer!.transferId, true)}
                className="btn-capsule-primary px-4 py-2 text-[13px] font-semibold"
              >
                {isEn ? 'Accept & Verify' : 'Terima & Verifikasi'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
