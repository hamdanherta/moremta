import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Activity,
  AlertCircle,
  Battery,
  BatteryCharging,
  BellRing,
  Briefcase,
  Camera,
  Eye,
  EyeOff,
  Fingerprint,
  Flashlight,
  FolderOpen,
  Home,
  Image as ImageIcon,
  Keyboard,
  Lock,
  MapPin,
  Mic,
  MicOff,
  Monitor,
  MonitorSmartphone,
  Moon,
  Pencil,
  Power,
  QrCode,
  RefreshCw,
  RotateCw,
  Search,
  Send,
  Settings,
  Shield,
  Smartphone,
  Star,
  Sun,
  Trash2,
  Upload,
  Video,
  Wifi,
} from 'lucide-react';
import {
  computeNormalizedCanvasTap,
  decodeBinaryAudioFrame,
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

interface DirectFileTransferUpdate {
  transferId: string;
  direction: 'outgoing' | 'incoming';
  peerName: string;
  fileName: string;
  sizeBytes: number;
  bytesTransferred: number;
  status: 'connecting' | 'transferring' | 'verifying' | 'completed' | 'failed' | 'rejected' | 'cancelled';
  viaLan?: boolean;
  savedPath?: string;
  errorMessage?: string;
  batchIndex?: number;
  batchTotal?: number;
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
  cameraFacing?: 'back' | 'front';
  torchEnabled?: boolean;
  micEnabled?: boolean;
  mediaSource?: 'screen' | 'camera';
  batteryPercent?: number;
  batteryCharging?: boolean;
  remoteLocation?: {
    lat: number;
    lng: number;
    accuracyM: number;
    provider: string;
    timestampMs: number;
  } | null;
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
  autoStartBackground?: boolean;
  requireSasFirstPair: boolean;
  viewOnlyDefault: boolean;
  hostEnabled: boolean;
  hostRequireAcceptReject: boolean;
  hostPasswordEnabled: boolean;
  hostPasswordAutoApprove: boolean;
  hostViewOnly: boolean;
  lockAfterSession?: boolean;
  preventSleepWhileHosting?: boolean;
  defaultCameraDeviceId?: string;
  defaultMicDeviceId?: string;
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
  idPinHash?: string;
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
  hostCameraRequested?: boolean;
  hostMicRequested?: boolean;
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
  savedDevices: Array<{
    deviceId9: string;
    name: string;
    lastIp: string;
    port: number;
    platform: string;
    avatar?: string;
    lastConnectedAtMs: number;
  }>;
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
    tailscaleIp?: string | null;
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
  renameSavedDevice: (deviceId9: string, newName: string) => Promise<PersistedState>;
  updateSavedDeviceProfile: (deviceId9: string, newName: string, avatar: string) => Promise<PersistedState>;
  checkOnlineStatus: (ids: string[]) => Promise<{ status: Record<string, boolean> }>;
  verifyOsAuth: () => Promise<{ ok: boolean; error?: string }>;
  openExternal: (url: string) => Promise<{ ok: boolean }>;
  deleteSavedDevice: (deviceId9: string) => Promise<PersistedState>;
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
  sendVideoControl: (payload: {
    action: string;
    preset?: string;
    targetFps?: number;
    monitorIndex?: number;
    facing?: string;
    enabled?: boolean;
    source?: string;
  }) => void;
  hostPushCameraJpeg: (bytes: Uint8Array, width: number, height: number) => void;
  hostPushAudioPcm: (bytes: Uint8Array, sampleRateHz: number) => void;
  sendClipboard: () => Promise<{ ok: boolean; length?: number; error?: string }>;
  pickAndSendFile: () => Promise<{ ok: boolean; count: number }>;
  sendFileToDevice: (deviceId9: string, deviceName: string) => Promise<{ ok: boolean; canceled?: boolean; error?: string }>;
  cancelDirectFile: () => Promise<boolean>;
  sendFilePath: (filePath: string) => Promise<{ ok: boolean }>;
  respondFileOffer: (transferId: string, accept: boolean) => Promise<boolean>;
  cancelTransfer: (transferId: string) => Promise<boolean>;
  openDownloadDir: () => Promise<boolean>;
  pickDownloadDir: () => Promise<{ ok: boolean; dir?: string; persisted?: PersistedState }>;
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
  generateHostQr: () => Promise<{ uri: string; dataUrl: string }>;
  onSessionUpdate: (cb: (snap: SessionSnapshot) => void) => () => void;
  onDiscoveryUpdate: (cb: (devices: DiscoveredDevice[]) => void) => () => void;
  onVideoPacket: (cb: (bytes: Uint8Array) => void) => () => void;
  onAudioPacket: (cb: (bytes: Uint8Array) => void) => () => void;
  onClipboardReceived: (cb: (text: string) => void) => () => void;
  onHostStatusUpdate: (cb: (status: HostServerStatus) => void) => () => void;
  onUpdateDownloadProgress: (cb: (progress: { percent: number; downloadedBytes: number; totalBytes: number }) => void) => () => void;
  onDirectFileUpdate: (cb: (update: DirectFileTransferUpdate) => void) => () => void;
  onDirectFileBatch: (cb: (batch: { direction: 'outgoing' | 'incoming'; peerName: string; files: Array<{ fileName: string; sizeBytes: number; index: number }> }) => void) => () => void;
}

declare global {
  interface Window {
    moremtaDesktop?: MoremtaDesktopApi;
  }
}

type NavTab = 'remote' | 'files' | 'history' | 'settings';

function formatId9(raw: string): string {
  const d = raw.replace(/\D/g, '').slice(0, 9);
  if (d.length <= 3) return d;
  if (d.length <= 6) return `${d.slice(0, 3)} ${d.slice(3)}`;
  return `${d.slice(0, 3)} ${d.slice(3, 6)} ${d.slice(6)}`;
}

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  const kb = bytes / 1024;
  if (kb < 1024) return `${kb.toFixed(1)} KB`;
  return `${(kb / 1024).toFixed(2)} MB`;
}

function cleanErrorMessage(raw: string): string {
  const trimmed = String(raw || '').trim();
  if (!trimmed) return 'Terjadi kesalahan koneksi.';
  const stripped = trimmed.replace(/^ERR_[A-Z0-9_]+\s*[:\-–]?\s*/i, '').trim();
  if (stripped) return stripped;
  if (/ERR_HOST_OFFLINE/i.test(trimmed)) return 'Perangkat target sedang offline atau tidak terhubung ke internet.';
  if (/ERR_AUTH_FAILED/i.test(trimmed)) return 'Autentikasi gagal. Periksa kembali ID perangkat.';
  if (/ERR_HOST_BUSY/i.test(trimmed)) return 'Perangkat target sedang digunakan sesi lain.';
  return 'Gagal terhubung ke perangkat target.';
}

async function sha256Hex(text: string): Promise<string> {
  const bytes = new TextEncoder().encode(text);
  const hashBuf = await window.crypto.subtle.digest('SHA-256', bytes);
  return Array.from(new Uint8Array(hashBuf))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

const AVATAR_TEMPLATES = [
  { id: 'tpl:blue_phone', bg: '#2563EB', label: 'HP Biru', icon: Smartphone },
  { id: 'tpl:emerald_laptop', bg: '#059669', label: 'Laptop Hijau', icon: Monitor },
  { id: 'tpl:violet_shield', bg: '#7C3AED', label: 'Keamanan', icon: Shield },
  { id: 'tpl:amber_star', bg: '#D97706', label: 'Favorit', icon: Star },
  { id: 'tpl:rose_home', bg: '#E11D48', label: 'Rumah', icon: Home },
  { id: 'tpl:cyan_work', bg: '#0891B2', label: 'Kerja', icon: Briefcase },
  { id: 'tpl:indigo_camera', bg: '#4F46E5', label: 'Kamera', icon: Camera },
  { id: 'tpl:slate_device', bg: '#475569', label: 'Perangkat', icon: MonitorSmartphone },
];

function cropImageFileToSquareBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const img = new Image();
      img.onload = () => {
        const side = Math.min(img.width, img.height);
        const sx = (img.width - side) / 2;
        const sy = (img.height - side) / 2;
        const canvas = document.createElement('canvas');
        canvas.width = 128;
        canvas.height = 128;
        const ctx = canvas.getContext('2d');
        if (!ctx) return reject(new Error('Canvas error'));
        ctx.drawImage(img, sx, sy, side, side, 0, 0, 128, 128);
        resolve(canvas.toDataURL('image/jpeg', 0.82));
      };
      img.onerror = reject;
      img.src = String(reader.result || '');
    };
    reader.onerror = reject;
    reader.readAsDataURL(file);
  });
}

function DeviceAvatarBadge({ avatar, name, size = 'md' }: { avatar?: string; name: string; size?: 'sm' | 'md' | 'lg' }) {
  const sizeClass = size === 'sm' ? 'h-6 w-6 rounded-lg text-[11px]' : size === 'lg' ? 'h-14 w-14 rounded-2xl text-[18px]' : 'h-8 w-8 rounded-xl text-[12px]';
  const iconClass = size === 'sm' ? 'h-3.5 w-3.5' : size === 'lg' ? 'h-7 w-7' : 'h-4 w-4';
  if (avatar && avatar.startsWith('data:image')) {
    return <img src={avatar} alt={name} className={`${sizeClass} shrink-0 object-cover`} />;
  }
  const tpl = AVATAR_TEMPLATES.find((t) => t.id === avatar);
  if (tpl) {
    const IconComp = tpl.icon;
    return (
      <span
        className={`${sizeClass} flex shrink-0 items-center justify-center text-white`}
        style={{ backgroundColor: tpl.bg }}
      >
        <IconComp className={iconClass} aria-hidden="true" />
      </span>
    );
  }
  return (
    <span className={`${sizeClass} flex shrink-0 items-center justify-center bg-[var(--accent-soft)] font-bold text-[var(--accent)]`}>
      {(name || 'M').slice(0, 1).toUpperCase()}
    </span>
  );
}

export default function App() {
  const api = window.moremtaDesktop;

  const [tab, setTab] = useState<NavTab>('remote');
  const [showSplash, setShowSplash] = useState(true);
  const [persisted, setPersisted] = useState<PersistedState | null>(null);
  const [hostStatus, setHostStatus] = useState<HostServerStatus>({
    running: false,
    port: DEFAULT_PORT,
    certFingerprint: '',
    connectedClientName: null,
    connectedClientIp: null,
    pendingAuth: null,
    hostCameraRequested: false,
    hostMicRequested: false,
  });
  const [qrModalData, setQrModalData] = useState<{ uri: string; dataUrl: string } | null>(null);
  const [availableCameras, setAvailableCameras] = useState<Array<{ deviceId: string; label: string }>>([]);
  const [availableMics, setAvailableMics] = useState<Array<{ deviceId: string; label: string }>>([]);
  const [renameTarget, setRenameTarget] = useState<{ deviceId9: string; name: string; avatar: string } | null>(null);
  const [onlineMap, setOnlineMap] = useState<Record<string, boolean>>({});
  const [isRefreshingOnline, setIsRefreshingOnline] = useState(false);
  const [idUnlocked, setIdUnlocked] = useState(false);
  const [pendingPinAction, setPendingPinAction] = useState<(() => void) | null>(null);
  const [unlockPinInput, setUnlockPinInput] = useState('');
  const [unlockPinError, setUnlockPinError] = useState<string | null>(null);
  const [createPin1, setCreatePin1] = useState('');
  const [createPin2, setCreatePin2] = useState('');
  const [createPinError, setCreatePinError] = useState<string | null>(null);
  const [showChangePinModal, setShowChangePinModal] = useState(false);
  const [changePinVerified, setChangePinVerified] = useState(false);
  const [oldPinInput, setOldPinInput] = useState('');
  const [newPin1, setNewPin1] = useState('');
  const [newPin2, setNewPin2] = useState('');
  const [changePinError, setChangePinError] = useState<string | null>(null);
  const [checkingUpdate, setCheckingUpdate] = useState(false);
  const [updateResult, setUpdateResult] = useState<GitHubUpdateResult | null>(null);
  const [mandatoryUpdate, setMandatoryUpdate] = useState<GitHubUpdateResult | null>(null);
  const [updateDownloadPct, setUpdateDownloadPct] = useState<number | null>(null);
  const [directFileModal, setDirectFileModal] = useState<DirectFileTransferUpdate | null>(null);
  const [directFileList, setDirectFileList] = useState<Array<{
    id: string;
    fileName: string;
    sizeBytes: number;
    bytesTransferred: number;
    status: 'waiting' | 'connecting' | 'transferring' | 'verifying' | 'completed' | 'failed' | 'rejected' | 'cancelled';
    direction: 'outgoing' | 'incoming';
    errorMessage?: string;
  }>>([]);
  const [transferStats, setTransferStats] = useState<{ sent: number; received: number }>({ sent: 0, received: 0 });
  const countedTransferIdsRef = useRef<Set<string>>(new Set());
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
  const [deleteConfirmTarget, setDeleteConfirmTarget] = useState<{ deviceId9: string; name: string } | null>(null);
  const [isResolvingId, setIsResolvingId] = useState(false);
  const [textDraft, setTextDraft] = useState('');
  const [toast, setToast] = useState<string | null>(null);
  const [isRecording, setIsRecording] = useState(false);
  const [isDraggingFile, setIsDraggingFile] = useState(false);
  const [previewRotation, setPreviewRotation] = useState<0 | 90 | 180 | 270>(0);
  const [showLocationModal, setShowLocationModal] = useState(false);
  const [dismissedErrorText, setDismissedErrorText] = useState<string | null>(null);
  const [showShortcutsBar, setShowShortcutsBar] = useState(false);
  const [livePointer, setLivePointer] = useState<{ xPct: number; yPct: number; active: boolean } | null>(null);
  const lastMoveSentRef = useRef<number>(0);
  const disconnectingRef = useRef<boolean>(false);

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
    const t = window.setTimeout(() => setShowSplash(false), 2000);
    return () => window.clearTimeout(t);
  }, []);

  useEffect(() => {
    const theme = persisted?.settings.theme ?? 'dark';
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

  // Pastikan H264WebCodecsPlayer selalu menempel ke <canvas> yang sedang tampil (anti layar hitam!)
  useEffect(() => {
    if (canvasRef.current && playerRef.current && playerRef.current.getCanvas() !== canvasRef.current) {
      playerRef.current.setCanvas(canvasRef.current);
      api?.sendVideoControl({ action: 'request_keyframe' });
    }
  }, [session.status, tab, api]);

  useEffect(() => {
    playerRef.current?.setRotation(previewRotation);
  }, [previewRotation]);

  const audioCtxRef = useRef<AudioContext | null>(null);
  const audioNextTimeRef = useRef<number>(0);

  useEffect(() => {
    if (!api) return;
    api.getState().then((res) => {
      setPersisted(res.persisted);
      setSession(res.session);
      if (res.hostStatus) setHostStatus(res.hostStatus);
    });

    const offSession = api.onSessionUpdate((snap) => {
      if (disconnectingRef.current) {
        if (snap.status === 'idle' || snap.status === 'connecting' || snap.status === 'awaiting_auth') {
          disconnectingRef.current = false;
        } else {
          return;
        }
      }
      setSession(snap);
      if (snap.status === 'connected') {
        api.getState().then((res) => setPersisted(res.persisted));
      }
      if (snap.status === 'idle') {
        playerRef.current?.reset();
        audioNextTimeRef.current = 0;
      }
    });
    const offHost = api.onHostStatusUpdate((hs) => setHostStatus(hs));
    const offUpd = api.onUpdateDownloadProgress((p) => setUpdateDownloadPct(p.percent));
    const offDirectFileBatch = api.onDirectFileBatch((batch) => {
      setDirectFileList(
        batch.files.map((f) => ({
          id: `batch-${f.index}-${f.fileName}`,
          fileName: f.fileName,
          sizeBytes: f.sizeBytes,
          bytesTransferred: 0,
          status: 'waiting',
          direction: batch.direction,
        })),
      );
    });
    const offDirectFile = api.onDirectFileUpdate((u) => {
      // Pengirim sudah langsung menutup modal & menampilkan feedback saat klik Batalkan
      if (u.direction === 'outgoing' && u.status === 'cancelled') {
        return;
      }
      setDirectFileModal(u);
      setDirectFileList((prev) => {
        const base =
          prev.length > 0 && prev[0].direction !== u.direction
            ? []
            : [...prev];
        const idxById = base.findIndex((item) => item.id === u.transferId);
        const idxByName =
          idxById >= 0
            ? idxById
            : u.batchIndex && u.batchIndex >= 1 && u.batchIndex <= base.length
              ? u.batchIndex - 1
              : base.findIndex((item) => item.fileName === u.fileName && item.status !== 'completed');
        const nextRow = {
          id: u.transferId,
          fileName: u.fileName,
          sizeBytes: u.sizeBytes,
          bytesTransferred: u.bytesTransferred,
          status: u.status,
          direction: u.direction,
          errorMessage: u.errorMessage,
        };
        if (idxByName >= 0) {
          base[idxByName] = nextRow;
          return base;
        }
        return [...base, nextRow];
      });
      if (u.status === 'completed' && !countedTransferIdsRef.current.has(u.transferId)) {
        countedTransferIdsRef.current.add(u.transferId);
        setTransferStats((st) => ({
          sent: st.sent + (u.direction === 'outgoing' ? 1 : 0),
          received: st.received + (u.direction === 'incoming' ? 1 : 0),
        }));
      }
    });
    const offDiscovery = () => {};
    // Cek pembaruan wajib otomatis saat aplikasi dibuka
    api.checkUpdate().then((res) => {
      if (res?.ok && res.hasUpdate && res.downloadUrl) {
        setMandatoryUpdate(res);
      }
    }).catch(() => {});
    const offAudio = api.onAudioPacket((bytes) => {
      if (disconnectingRef.current) return;
      const decoded = decodeBinaryAudioFrame(bytes);
      if (!decoded || decoded.pcm16Le.byteLength < 2) return;
      try {
        if (!audioCtxRef.current || audioCtxRef.current.state === 'closed') {
          audioCtxRef.current = new AudioContext({ sampleRate: decoded.sampleRateHz });
          audioNextTimeRef.current = 0;
        }
        const ctx = audioCtxRef.current;
        if (ctx.state === 'suspended') {
          ctx.resume().catch(() => {});
        }
        const sampleCount = Math.floor(decoded.pcm16Le.byteLength / 2);
        const view = new DataView(
          decoded.pcm16Le.buffer,
          decoded.pcm16Le.byteOffset,
          decoded.pcm16Le.byteLength,
        );
        const audioBuf = ctx.createBuffer(1, sampleCount, decoded.sampleRateHz);
        const ch = audioBuf.getChannelData(0);
        for (let i = 0; i < sampleCount; i++) {
          ch[i] = view.getInt16(i * 2, true) / 32768;
        }
        const src = ctx.createBufferSource();
        src.buffer = audioBuf;
        src.connect(ctx.destination);
        const now = ctx.currentTime;
        if (audioNextTimeRef.current < now || audioNextTimeRef.current > now + 0.35) {
          audioNextTimeRef.current = now + 0.02;
        }
        src.start(audioNextTimeRef.current);
        audioNextTimeRef.current += audioBuf.duration;
      } catch {
        // ignore audio playback glitch
      }
    });
    const offVideo = api.onVideoPacket((bytes) => {
      if (disconnectingRef.current) return;
      let decoded;
      try {
        decoded = decodeBinaryVideoFrame(bytes);
      } catch {
        return;
      }
      if (canvasRef.current) {
        if (!playerRef.current) {
          playerRef.current = new H264WebCodecsPlayer(
            canvasRef.current,
            (s) => setStats(s),
            (err) => showToast(err),
            () => api.sendVideoControl({ action: 'request_keyframe' }),
          );
          playerRef.current.setRotation(previewRotation);
        } else if (playerRef.current.getCanvas() !== canvasRef.current) {
          playerRef.current.setCanvas(canvasRef.current);
        }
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
      offDirectFile();
      offDirectFileBatch();
      offDiscovery();
      offAudio();
      offVideo();
      offClip();
      playerRef.current?.destroy();
      playerRef.current = null;
    };
  }, [api]);

  const refreshMediaDevices = async (requestLabels = false) => {
    try {
      if (requestLabels) {
        const probe = await navigator.mediaDevices.getUserMedia({ video: true, audio: true }).catch(() => null);
        probe?.getTracks().forEach((t) => t.stop());
      }
      const list = await navigator.mediaDevices.enumerateDevices();
      const cams = list
        .filter((d) => d.kind === 'videoinput')
        .map((d, idx) => ({ deviceId: d.deviceId, label: d.label || `Kamera ${idx + 1}` }));
      const mics = list
        .filter((d) => d.kind === 'audioinput')
        .map((d, idx) => ({ deviceId: d.deviceId, label: d.label || `Mikrofon ${idx + 1}` }));
      setAvailableCameras(cams);
      setAvailableMics(mics);
    } catch {
      // ignore
    }
  };

  useEffect(() => {
    if (tab === 'settings') {
      refreshMediaDevices(false);
    }
  }, [tab]);

  const refreshOnlineStatus = async () => {
    if (!api || !persisted?.savedDevices?.length) return;
    setIsRefreshingOnline(true);
    try {
      const ids = persisted.savedDevices.map((d) => d.deviceId9);
      const res = await api.checkOnlineStatus(ids);
      if (res?.status) {
        setOnlineMap(res.status);
      }
    } finally {
      setIsRefreshingOnline(false);
    }
  };

  // Polling status Online/Offline via Cloudflare Relay setiap 15 detik
  useEffect(() => {
    if (!api || !persisted?.savedDevices?.length) return;
    let active = true;
    const poll = async () => {
      const ids = persisted.savedDevices.map((d) => d.deviceId9);
      const res = await api.checkOnlineStatus(ids);
      if (active && res?.status) {
        setOnlineMap(res.status);
      }
    };
    poll();
    const timer = window.setInterval(poll, 15000);
    return () => {
      active = false;
      window.clearInterval(timer);
    };
  }, [api, persisted?.savedDevices]);

  const requireIdPin = (action: () => void) => {
    if (idUnlocked || !persisted?.settings.idPinHash) {
      action();
    } else {
      setUnlockPinInput('');
      setUnlockPinError(null);
      setPendingPinAction(() => action);
    }
  };

  // Windows Host Webcam + Microphone Capturer (saat HP meminta Kamera/Mic Laptop)
  useEffect(() => {
    if (!api) return;
    let camStream: MediaStream | null = null;
    let camTimer: number | null = null;
    let cancelled = false;

    if (hostStatus.hostCameraRequested) {
      const preferredCamId = persisted?.settings.defaultCameraDeviceId || '';
      const videoConstraints: MediaTrackConstraints = preferredCamId
        ? { deviceId: { exact: preferredCamId }, width: { ideal: 640 }, height: { ideal: 480 } }
        : { width: { ideal: 640 }, height: { ideal: 480 } };
      navigator.mediaDevices
        .getUserMedia({ video: videoConstraints, audio: false })
        .catch(() => navigator.mediaDevices.getUserMedia({ video: { width: { ideal: 640 }, height: { ideal: 480 } }, audio: false }))
        .then((stream) => {
          if (cancelled) {
            stream.getTracks().forEach((t) => t.stop());
            return;
          }
          camStream = stream;
          const video = document.createElement('video');
          video.srcObject = stream;
          video.muted = true;
          video.play().catch(() => {});
          const canvas = document.createElement('canvas');
          const ctx2d = canvas.getContext('2d');
          camTimer = window.setInterval(() => {
            if (!ctx2d || video.videoWidth <= 0 || video.videoHeight <= 0) return;
            canvas.width = video.videoWidth;
            canvas.height = video.videoHeight;
            ctx2d.drawImage(video, 0, 0, canvas.width, canvas.height);
            canvas.toBlob(
              (blob) => {
                if (!blob || cancelled) return;
                blob.arrayBuffer().then((buf) => {
                  api.hostPushCameraJpeg(new Uint8Array(buf), canvas.width, canvas.height);
                });
              },
              'image/jpeg',
              0.7,
            );
          }, 85);
        })
        .catch(() => {});
    }

    return () => {
      cancelled = true;
      if (camTimer !== null) window.clearInterval(camTimer);
      if (camStream) camStream.getTracks().forEach((t) => t.stop());
    };
  }, [api, hostStatus.hostCameraRequested, persisted?.settings.defaultCameraDeviceId]);

  useEffect(() => {
    if (!api) return;
    let micStream: MediaStream | null = null;
    let micCtx: AudioContext | null = null;
    let cancelled = false;

    if (hostStatus.hostMicRequested) {
      const preferredMicId = persisted?.settings.defaultMicDeviceId || '';
      const audioConstraints: boolean | MediaTrackConstraints = preferredMicId
        ? { deviceId: { exact: preferredMicId } }
        : true;
      navigator.mediaDevices
        .getUserMedia({ audio: audioConstraints, video: false })
        .catch(() => navigator.mediaDevices.getUserMedia({ audio: true, video: false }))
        .then((stream) => {
          if (cancelled) {
            stream.getTracks().forEach((t) => t.stop());
            return;
          }
          micStream = stream;
          const targetRate = 16000;
          const ctx = new AudioContext({ sampleRate: targetRate });
          micCtx = ctx;
          const src = ctx.createMediaStreamSource(stream);
          const proc = ctx.createScriptProcessor(1024, 1, 1);
          proc.onaudioprocess = (ev) => {
            if (cancelled) return;
            const input = ev.inputBuffer.getChannelData(0);
            const pcm = new Int16Array(input.length);
            for (let i = 0; i < input.length; i++) {
              const s = Math.max(-1, Math.min(1, input[i]));
              pcm[i] = s < 0 ? s * 32768 : s * 32767;
            }
            api.hostPushAudioPcm(new Uint8Array(pcm.buffer), ctx.sampleRate);
          };
          src.connect(proc);
          proc.connect(ctx.destination);
        })
        .catch(() => {});
    }

    return () => {
      cancelled = true;
      if (micCtx) micCtx.close().catch(() => {});
      if (micStream) micStream.getTracks().forEach((t) => t.stop());
    };
  }, [api, hostStatus.hostMicRequested, persisted?.settings.defaultMicDeviceId]);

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
      showToast(
        isEn
          ? 'Enter a valid 9-digit ID (e.g. 552 491 675).'
          : 'Masukkan ID 9 digit yang valid (contoh: 552 491 675).',
      );
      return;
    }
    if (persisted?.deviceId9 && digits === persisted.deviceId9.replace(/\D/g, '')) {
      showToast(
        isEn
          ? 'That is this PC’s own ID. Enter another device’s ID.'
          : 'ID ini milik PC Anda sendiri. Masukkan ID perangkat lain.',
      );
      return;
    }
    setTab('remote');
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

  // Putus koneksi SECARA INSTAN (0ms): tutup preview di React segera tanpa menunggu antrean frame IPC!
  const handleDisconnectNow = () => {
    disconnectingRef.current = true;
    playerRef.current?.reset();
    setShowShortcutsBar(false);
    setSession((prev) => ({
      ...prev,
      status: 'idle',
      statusText: 'Terputus oleh pengguna.',
      errorText: null,
    }));
    api?.disconnect();
  };

  const navItems: Array<{ id: NavTab; label: string; icon: React.ReactNode }> = useMemo(
    () => [
      { id: 'remote', label: 'Remote', icon: <MonitorSmartphone className="h-[18px] w-[18px]" /> },
      { id: 'files', label: isEn ? 'File Transfer' : 'Transfer File', icon: <FolderOpen className="h-[18px] w-[18px]" /> },
      { id: 'settings', label: isEn ? 'Settings' : 'Pengaturan', icon: <Settings className="h-[18px] w-[18px]" /> },
    ],
    [isEn],
  );

  const isBusyConnecting =
    session.status === 'connected' || session.status === 'connecting' || session.status === 'reconnecting';
  const isDarkTheme =
    persisted?.settings.theme === 'dark' ||
    (persisted?.settings.theme === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches);
  const toggleDayNight = () => updateSetting({ theme: isDarkTheme ? 'light' : 'dark' });
  const showMetrics = persisted?.settings.showPerformanceMetrics ?? true;
  const savedDevices = persisted?.savedDevices ?? [];
  const connectToSavedDevice = (dev: { deviceId9: string; lastIp: string; port: number }) => {
    setTab('remote');
    api?.connectById(dev.deviceId9);
  };
  const isCompactPhonePopup = false;

  if (showSplash) {
    return (
      <div className="relative flex h-screen w-screen flex-col items-center justify-center bg-[var(--bg-canvas)] text-[var(--ink-primary)] select-none">
        <div className="flex flex-col items-center gap-4">
          <div className="flex h-24 w-24 items-center justify-center rounded-[26px] bg-[#0B57D0] shadow-xl">
            <MonitorSmartphone className="h-12 w-12 text-white" aria-hidden="true" />
          </div>
          <h1 className="text-[28px] font-bold tracking-tight">Moremta</h1>
          <div className="mt-1 flex items-center gap-2">
            <span className="h-2.5 w-2.5 animate-bounce rounded-full bg-[var(--accent)] [animation-delay:-0.3s]" />
            <span className="h-2.5 w-2.5 animate-bounce rounded-full bg-[var(--accent)] [animation-delay:-0.15s]" />
            <span className="h-2.5 w-2.5 animate-bounce rounded-full bg-[var(--accent)]" />
          </div>
        </div>
        <div className="absolute bottom-8 text-[13px] font-medium text-[var(--ink-muted)]">
          Dikembangkan oleh Herta Devlabs
        </div>
      </div>
    );
  }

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
      {/* PANE 1: Left Navigation Rail (tersembunyi hanya saat Mode Jendela HP) */}
      {!isCompactPhonePopup && (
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

        {/* Secondary Group: Perangkat Tersimpan */}
        <div className="mt-8 flex-1 overflow-y-auto airy-scroll">
          <div className="mb-3 flex items-center justify-between px-2.5">
            <span className="text-[12px] font-medium text-[var(--ink-muted)]">
              {isEn ? 'Saved Devices' : 'Perangkat Tersimpan'}
            </span>
          </div>

          {savedDevices.length === 0 ? (
            <p className="px-2.5 text-[12px] text-[var(--ink-muted)]">
              {isEn ? 'No saved devices yet. Connect via 9-digit ID.' : 'Belum ada perangkat tersimpan. Hubungkan lewat ID 9 digit.'}
            </p>
          ) : (
            <div className="flex flex-col gap-1">
              {savedDevices.map((dev) => {
                const isOnline = Boolean(onlineMap[dev.deviceId9]);
                return (
                  <button
                    key={dev.deviceId9}
                    type="button"
                    onClick={() => connectToSavedDevice(dev)}
                    className="flex items-center gap-2.5 rounded-xl px-2.5 py-2 text-left transition-colors hover:bg-[var(--surface-hover)]"
                  >
                    <DeviceAvatarBadge avatar={dev.avatar} name={dev.name} size="sm" />
                    <span className="min-w-0 flex-1 truncate text-[13px] font-medium text-[var(--ink-secondary)]">
                      {dev.name}
                    </span>
                    <span
                      className="h-2 w-2 shrink-0 rounded-full"
                      title={isOnline ? 'Online' : 'Offline'}
                      style={{ backgroundColor: isOnline ? '#10b981' : '#ef4444' }}
                    />
                  </button>
                );
              })}
            </div>
          )}
        </div>

        {/* Bottom Utility Anchor (hanya muncul saat terhubung untuk Putuskan Sesi) */}
        {isBusyConnecting && (
          <div className="pt-4">
            <button
              type="button"
              onClick={handleDisconnectNow}
              className="flex w-full items-center justify-center gap-2 rounded-full bg-red-600 px-4 py-2.5 text-[13px] font-semibold text-white shadow-sm transition-colors hover:bg-red-700 active:scale-95"
            >
              <Power className="h-4 w-4" aria-hidden="true" />
              <span>{isEn ? 'Disconnect' : 'Putuskan Sesi'}</span>
            </button>
          </div>
        )}
      </aside>
      )}

      {/* PANE 2: Center Main Workspace */}
      <main
        className={`airy-scroll relative flex flex-1 flex-col ${
          isCompactPhonePopup
            ? 'overflow-hidden p-1.5'
            : tab === 'remote' && session.status === 'connected'
              ? 'overflow-hidden px-6 py-4'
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

        {/* Top Header Row: Title + Quick Day/Night Toggle + Pill 9-Digit ID Connect Bar (hidden in Phone Window) */}
        {!isCompactPhonePopup && (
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

          {/* Day/Night Quick Toggle di Header (input ID 9 digit dipindah ke Dasbor) */}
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
          </div>
        </header>
        )}

        {session.errorText && session.errorText !== dismissedErrorText && (
          <div className="mb-3 flex items-center justify-between gap-3 rounded-2xl border border-red-200 bg-red-50 px-4 py-2.5 text-[12.5px] font-medium text-red-700 dark:border-red-900/50 dark:bg-red-950/40 dark:text-red-300">
            <div className="flex min-w-0 flex-1 items-center gap-2.5">
              <AlertCircle className="h-4 w-4 shrink-0 text-red-500" aria-hidden="true" />
              <span className="min-w-0 flex-1">{cleanErrorMessage(session.errorText)}</span>
            </div>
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
                {/* Panel 1: Hero Kartu ID Perangkat Ini + Tombol QR Code (mirip dasbor Android, tanpa kartu berulang) */}
                <section className="workspace-tile-active flex flex-wrap items-center justify-between gap-4 p-5">
                  <div className="flex items-center gap-4">
                    <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-white/15 text-white">
                      <Smartphone className="h-6 w-6" aria-hidden="true" />
                    </div>
                    <div>
                      <div className="text-[12px] font-medium uppercase tracking-wide opacity-80">
                        {isEn ? 'This PC 9-Digit ID' : 'ID 9 Digit Perangkat Ini'}
                      </div>
                      <div className="tabular-nums mt-0.5 flex items-center gap-2.5 font-mono text-[26px] font-bold tracking-tight">
                        <span>{persisted ? (idUnlocked ? formatId9(persisted.deviceId9) : '••• ••• •••') : '---'}</span>
                        <button
                          type="button"
                          title={idUnlocked ? 'Sembunyikan ID' : 'Lihat ID (PIN 8 Angka)'}
                          onClick={() => {
                            if (idUnlocked) setIdUnlocked(false);
                            else requireIdPin(() => setIdUnlocked(true));
                          }}
                          className="rounded-full bg-white/15 p-1.5 text-white transition-colors hover:bg-white/25"
                        >
                          {idUnlocked ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                        </button>
                      </div>
                    </div>
                  </div>
                  <div className="flex items-center gap-2.5">
                    <button
                      type="button"
                      onClick={() =>
                        requireIdPin(() => {
                          if (persisted?.deviceId9) {
                            navigator.clipboard?.writeText(persisted.deviceId9);
                            showToast(`ID PC disalin: ${formatId9(persisted.deviceId9)}`);
                          }
                        })
                      }
                      className="rounded-full bg-white px-4 py-2 text-[12.5px] font-semibold text-[var(--accent)] transition-transform active:scale-95"
                    >
                      {isEn ? 'Copy ID' : 'Salin ID'}
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        requireIdPin(async () => {
                          const qr = await api?.generateHostQr();
                          if (qr) setQrModalData(qr);
                        })
                      }
                      className="flex items-center gap-1.5 rounded-full bg-white/20 px-4 py-2 text-[12.5px] font-semibold text-white transition-colors hover:bg-white/30"
                    >
                      <QrCode className="h-4 w-4" aria-hidden="true" />
                      <span>QR Code</span>
                    </button>
                  </div>
                </section>

                {/* Panel 1.5: Sambung murni via ID 9 Digit (tanpa deteksi otomatis LAN & tanpa IP) */}
                <section className="workspace-panel p-5">
                  <h3 className="mb-3 text-[15px] font-semibold text-[var(--ink-primary)]">
                    {isEn ? 'Connect via 9-Digit ID' : 'Sambung via ID 9 Digit'}
                  </h3>
                  <form onSubmit={handleConnectById} className="flex flex-wrap items-center gap-2.5">
                    <div className="flex flex-1 min-w-[220px] items-center gap-2 rounded-full border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-4 py-2.5">
                      <Search className="h-4 w-4 shrink-0 text-[var(--ink-muted)]" aria-hidden="true" />
                      <input
                        ref={idInputRef}
                        type="text"
                        aria-label="ID 9 Digit"
                        value={targetIdInput}
                        onChange={(e) => {
                          setTargetIdInput(formatId9(e.target.value));
                        }}
                        placeholder={isEn ? 'Enter 9-digit ID (e.g. 123 456 789)' : 'Masukkan ID 9 digit (contoh: 123 456 789)'}
                        className="tabular-nums w-full bg-transparent font-mono text-[14.5px] font-semibold tracking-wider text-[var(--ink-primary)] placeholder:font-sans placeholder:font-normal placeholder:tracking-normal placeholder:text-[var(--ink-muted)] focus:outline-none"
                      />
                    </div>
                    <button
                      type="submit"
                      disabled={isResolvingId}
                      className="btn-capsule-primary px-6 py-2.5 text-[13px] font-semibold"
                    >
                      {isResolvingId ? (isEn ? 'Connecting...' : 'Menghubungkan...') : isEn ? 'Connect' : 'Hubungkan'}
                    </button>
                  </form>
                </section>

                {/* Panel 2: Perangkat Tersimpan (bukan deteksi otomatis — bisa sambung, ganti nama & hapus!) */}
                <section className="workspace-panel flex-1 p-5">
                  <div className="mb-4 flex items-center justify-between">
                    <h3 className="text-[16px] font-semibold text-[var(--ink-primary)]">
                      {isEn ? 'Saved Devices' : 'Perangkat Tersimpan'}
                    </h3>
                    <button
                      type="button"
                      onClick={refreshOnlineStatus}
                      disabled={isRefreshingOnline}
                      title={isEn ? 'Refresh Online/Offline status' : 'Segarkan status Online/Offline'}
                      aria-label={isEn ? 'Refresh Online/Offline status' : 'Segarkan status Online/Offline'}
                      className="btn-capsule-outline flex h-8 w-8 items-center justify-center rounded-full text-[var(--ink-secondary)] hover:text-[var(--accent)]"
                    >
                      <RefreshCw className={`h-4 w-4 ${isRefreshingOnline ? 'animate-spin text-[var(--accent)]' : ''}`} aria-hidden="true" />
                    </button>
                  </div>

                  {savedDevices.length === 0 ? (
                    <div className="flex flex-col items-center justify-center py-12 text-center">
                      <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl bg-[var(--accent-soft)] text-[var(--accent)]">
                        <Wifi className="h-6 w-6" aria-hidden="true" />
                      </div>
                      <p className="text-[14px] font-semibold text-[var(--ink-primary)]">
                        {isEn ? 'No saved devices yet' : 'Belum ada perangkat tersimpan'}
                      </p>
                      <p className="mt-1 max-w-sm text-[13px] text-[var(--ink-muted)]">
                        {isEn
                          ? 'Enter a 9-digit device ID above to connect. Connected devices will be saved here automatically.'
                          : 'Masukkan ID 9 digit perangkat di atas untuk menyambung. Perangkat yang pernah terhubung akan tersimpan otomatis di sini.'}
                      </p>
                    </div>
                  ) : (
                    <div className="overflow-x-auto">
                      <table className="w-full border-collapse text-left">
                        <thead>
                          <tr className="border-b border-[var(--border-row)] text-[12px] font-medium text-[var(--ink-muted)]">
                            <th className="pb-3 font-medium">{isEn ? 'Device Name' : 'Nama Perangkat'}</th>
                            <th className="pb-3 text-right font-medium">{isEn ? 'Action' : 'Aksi'}</th>
                          </tr>
                        </thead>
                        <tbody>
                          {savedDevices.map((dev) => {
                            const isOnline = Boolean(onlineMap[dev.deviceId9]);
                            return (
                              <tr
                                key={dev.deviceId9}
                                className="border-b border-[var(--border-row)] text-[13px] transition-colors last:border-b-0 hover:bg-[var(--surface-hover)]"
                              >
                                <td className="py-3 font-semibold text-[var(--ink-primary)]">
                                  <div className="flex items-center gap-2.5">
                                    <DeviceAvatarBadge avatar={dev.avatar} name={dev.name} size="md" />
                                    <span>{dev.name}</span>
                                    <span
                                      className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
                                        isOnline
                                          ? 'bg-emerald-500/15 text-emerald-500'
                                          : 'bg-red-500/15 text-red-500'
                                      }`}
                                    >
                                      <span
                                        className="h-1.5 w-1.5 rounded-full"
                                        style={{ backgroundColor: isOnline ? '#10b981' : '#ef4444' }}
                                      />
                                      {isOnline ? 'Online' : 'Offline'}
                                    </span>
                                  </div>
                                </td>
                                <td className="py-3 text-right">
                                  <div className="inline-flex items-center gap-1.5">
                                    <button
                                      type="button"
                                      onClick={() => connectToSavedDevice(dev)}
                                      className="btn-capsule-primary px-4 py-1.5 text-[12px] font-semibold"
                                    >
                                      {isEn ? 'Connect' : 'Sambung'}
                                    </button>
                                    <button
                                      type="button"
                                      title={isEn ? 'Edit Profile' : 'Edit Nama & Foto Profil'}
                                      onClick={() =>
                                        setRenameTarget({
                                          deviceId9: dev.deviceId9,
                                          name: dev.name,
                                          avatar: dev.avatar || '',
                                        })
                                      }
                                      className="btn-capsule-outline p-1.5 text-[var(--ink-secondary)]"
                                    >
                                      <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                                    </button>
                                    <button
                                      type="button"
                                      title={isEn ? 'Delete' : 'Hapus'}
                                      onClick={() =>
                                        setDeleteConfirmTarget({
                                          deviceId9: dev.deviceId9,
                                          name: dev.name,
                                        })
                                      }
                                      className="btn-capsule-outline p-1.5 text-[var(--danger)]"
                                    >
                                      <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                                    </button>
                                  </div>
                                </td>
                              </tr>
                            );
                          })}
                        </tbody>
                      </table>
                    </div>
                  )}
                </section>
              </>
            ) : (
              /* LIVE CONNECTED STAGE */
              <section className="workspace-panel flex min-h-0 flex-1 flex-col overflow-hidden p-3">
                {/* Stage Action Toolbar */}
                <div className="mb-2.5 flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-row)] pb-2.5">
                  <div className="flex items-center gap-2 text-[12.5px]">
                    <span className="inline-flex items-center gap-1.5 font-semibold text-[var(--ink-primary)]">
                      <span className="h-2 w-2 rounded-full bg-[var(--success)]" />
                      {session.hostName}
                    </span>
                    {typeof session.batteryPercent === 'number' && session.batteryPercent >= 0 && (
                      <span
                        title={session.batteryCharging ? 'Sedang mengisi daya' : 'Status baterai perangkat target'}
                        className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 font-mono text-[11.5px] font-semibold ${
                          session.batteryPercent <= 20
                            ? 'bg-red-500/15 text-red-500'
                            : 'bg-emerald-500/15 text-emerald-500'
                        }`}
                      >
                        {session.batteryCharging ? (
                          <BatteryCharging className="h-3.5 w-3.5" aria-hidden="true" />
                        ) : (
                          <Battery className="h-3.5 w-3.5" aria-hidden="true" />
                        )}
                        <span>{session.batteryPercent}%</span>
                      </span>
                    )}
                    {showMetrics && (
                      <span className="tabular-nums text-[var(--ink-muted)]">
                        {stats.width > 0 ? `${stats.width}x${stats.height}` : `${session.videoWidth}x${session.videoHeight}`} • {stats.fps} FPS • {session.pingMs ?? '-'} ms
                      </span>
                    )}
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
                    {session.hostPlatform === 'android' ? (
                      <>
                        <button
                          type="button"
                          onClick={() =>
                            api?.sendVideoControl({
                              action: 'set_camera_facing',
                              facing: session.cameraFacing === 'front' ? 'back' : 'front',
                            })
                          }
                          title="Ganti Kamera Depan / Belakang HP"
                          className="btn-capsule-primary flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-semibold"
                        >
                          <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{session.cameraFacing === 'front' ? 'Kamera Depan' : 'Kamera Belakang'}</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => api?.sendVideoControl({ action: 'toggle_torch' })}
                          disabled={session.cameraFacing === 'front'}
                          title="Nyalakan / Matikan Senter HP"
                          className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                            session.torchEnabled ? 'bg-amber-500 text-white' : 'btn-capsule-outline'
                          }`}
                        >
                          <Flashlight className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{session.torchEnabled ? 'Senter On' : 'Senter'}</span>
                        </button>
                        <button
                          type="button"
                          onClick={() =>
                            api?.sendVideoControl({
                              action: 'set_mic_enabled',
                              enabled: session.micEnabled === false,
                            })
                          }
                          title="Aktifkan / Matikan Mikrofon HP"
                          className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                            session.micEnabled !== false ? 'btn-capsule-primary' : 'btn-capsule-outline'
                          }`}
                        >
                          {session.micEnabled !== false ? (
                            <Mic className="h-3.5 w-3.5" aria-hidden="true" />
                          ) : (
                            <MicOff className="h-3.5 w-3.5" aria-hidden="true" />
                          )}
                          <span>{session.micEnabled !== false ? 'Mic On' : 'Mic Off'}</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => setPreviewRotation((r) => (((r + 90) % 360) as 0 | 90 | 180 | 270))}
                          title="Ubah tampilan preview HP antara Portrait dan Landscape"
                          className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                            previewRotation === 90 || previewRotation === 270 ? 'btn-capsule-primary' : 'btn-capsule-outline'
                          }`}
                        >
                          <RotateCw className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{previewRotation === 90 || previewRotation === 270 ? 'Landscape' : 'Portrait'}</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => api?.sendVideoControl({ action: 'toggle_privacy_screen' })}
                          title={isEn ? 'Darken Target Phone Screen' : 'Gelapkan Layar HP Target (butuh izin Overlay di HP)'}
                          className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                            session.privacyScreen ? 'btn-capsule-primary' : 'btn-capsule-outline'
                          }`}
                        >
                          <EyeOff className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{session.privacyScreen ? (isEn ? 'Screen Dark' : 'Layar Gelap') : isEn ? 'Darken Screen' : 'Gelapkan Layar'}</span>
                        </button>
                      </>
                    ) : (
                      <>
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
                        <button
                          type="button"
                          onClick={() => api?.sendVideoControl({ action: 'toggle_privacy_screen' })}
                          title={isEn ? 'Dim/Blackout Target PC Screen' : 'Gelapkan / Matikan Layar PC Target'}
                          className={`flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ${
                            session.privacyScreen ? 'btn-capsule-primary' : 'btn-capsule-outline'
                          }`}
                        >
                          <EyeOff className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{session.privacyScreen ? (isEn ? 'Screen Dark' : 'Layar Gelap') : isEn ? 'Darken Screen' : 'Gelapkan Layar'}</span>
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
                      onClick={() => {
                        setShowLocationModal(true);
                        api?.sendVideoControl({ action: 'request_location' });
                      }}
                      title="Deteksi & lihat lokasi perangkat di peta"
                      className="btn-capsule-outline flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium"
                    >
                      <MapPin className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{isEn ? 'Location' : 'Lokasi'}</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        api?.sendVideoControl({ action: 'ring_device' });
                        showToast(isEn ? 'Ringing target device...' : 'Membunyikan perangkat target...');
                      }}
                      title="Bunyikan alarm/nada dering di perangkat target"
                      className="btn-capsule-outline flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium"
                    >
                      <BellRing className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{isEn ? 'Ring' : 'Bunyikan'}</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        api?.sendVideoControl({ action: 'lock_device' });
                        showToast(isEn ? 'Lock command sent.' : 'Perintah kunci perangkat dikirim.');
                      }}
                      title="Kunci layar perangkat target jarak jauh"
                      className="btn-capsule-outline flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium"
                    >
                      <Lock className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{isEn ? 'Lock Device' : 'Kunci Layar'}</span>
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
                  {showMetrics && (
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
                          ? 'min(100%, calc(100vh - 250px))'
                          : 'auto',
                      width:
                        (stats.width || session.videoWidth || 16) > (stats.height || session.videoHeight || 9)
                          ? '100%'
                          : 'auto',
                      maxHeight: 'calc(100vh - 250px)',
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

                {/* Bottom Keyboard bar — hanya untuk kontrol PC Windows (Laptop -> HP khusus Kamera + Mic + File) */}
                {session.hostPlatform === 'windows' && (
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
                      placeholder={isEn ? 'Type text to send to PC...' : 'Ketik teks lalu Enter untuk dikirim ke PC...'}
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
                </div>
                )}
              </section>
            )}
          </div>
        )}

        {/* TAB 2: FILE TRANSFER (Kirim File Langsung Tanpa Mode Layar / Kamera!) */}
        {tab === 'files' && (
          <div className="flex flex-col gap-5">
            <section className="workspace-panel p-5">
              <div className="mb-4 flex items-center justify-between">
                <div>
                  <h2 className="text-[16px] font-semibold text-[var(--ink-primary)]">
                    {isEn ? 'Send File Directly to Saved Devices' : 'Kirim File Langsung ke Perangkat Tersimpan'}
                  </h2>
                  <p className="mt-0.5 text-[12.5px] text-[var(--ink-muted)]">
                    Kirim satu atau banyak file sekaligus antar PC &amp; HP tanpa harus membuka mode layar atau kamera.
                  </p>
                  <div className="mt-1.5 flex flex-wrap items-center gap-2 text-[11.5px] font-semibold">
                    <span className="tabular-nums rounded-full bg-[var(--accent-soft)] px-2.5 py-0.5 text-[var(--accent)]">
                      Dikirim: {transferStats.sent} file
                    </span>
                    <span className="tabular-nums rounded-full bg-emerald-500/15 px-2.5 py-0.5 text-emerald-500">
                      Diterima: {transferStats.received} file
                    </span>
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={refreshOnlineStatus}
                    disabled={isRefreshingOnline}
                    title="Segarkan status Online/Offline"
                    className="btn-capsule-outline flex h-8 w-8 items-center justify-center rounded-full text-[var(--ink-secondary)]"
                  >
                    <RefreshCw className={`h-4 w-4 ${isRefreshingOnline ? 'animate-spin text-[var(--accent)]' : ''}`} aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    onClick={() => api?.openDownloadDir()}
                    className="btn-capsule-outline px-4 py-1.5 text-[12.5px] font-semibold"
                  >
                    {isEn ? 'Open Folder' : 'Buka Folder Simpan'}
                  </button>
                </div>
              </div>

              {savedDevices.length === 0 ? (
                <div className="py-10 text-center text-[13px] text-[var(--ink-muted)]">
                  Belum ada perangkat tersimpan. Hubungkan perangkat terlebih dahulu lewat ID 9 digit di Beranda.
                </div>
              ) : (
                <div className="divide-y divide-[var(--border-row)]">
                  {savedDevices.map((dev) => {
                    const isOnline = Boolean(onlineMap[dev.deviceId9]);
                    return (
                      <div key={dev.deviceId9} className="flex items-center justify-between py-3 first:pt-0 last:pb-0">
                        <div className="flex items-center gap-3">
                          <DeviceAvatarBadge avatar={dev.avatar} name={dev.name} size="md" />
                          <div>
                            <div className="flex items-center gap-2">
                              <span className="text-[14px] font-semibold text-[var(--ink-primary)]">{dev.name}</span>
                              <span
                                className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
                                  isOnline ? 'bg-emerald-500/15 text-emerald-500' : 'bg-red-500/15 text-red-500'
                                }`}
                              >
                                <span
                                  className="h-1.5 w-1.5 rounded-full"
                                  style={{ backgroundColor: isOnline ? '#10b981' : '#ef4444' }}
                                />
                                {isOnline ? 'Online' : 'Offline'}
                              </span>
                            </div>
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={async () => {
                            const r = await api?.sendFileToDevice(dev.deviceId9, dev.name);
                            if (r && !r.ok && !r.canceled && r.error) {
                              showToast(cleanErrorMessage(r.error));
                            }
                          }}
                          className="btn-capsule-primary flex items-center gap-1.5 px-4 py-1.5 text-[12.5px] font-semibold"
                        >
                          <Upload className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{isEn ? 'Send File' : 'Kirim File'}</span>
                        </button>
                      </div>
                    );
                  })}
                </div>
              )}
            </section>
          </div>
        )}

        {/* TAB 3: RIWAYAT SESI (Perangkat Tepercaya TOFU dihapus) */}
        {tab === 'history' && (
          <div className="flex flex-col gap-5">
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
              <div className="flex items-center justify-between border-t border-[var(--border-row)] pt-3">
                <div>
                  <div className="text-[13.5px] font-semibold text-[var(--ink-primary)]">
                    {isEn ? 'This PC 9-Digit ID' : 'ID 9 Digit PC Ini'}
                  </div>
                  <div className="tabular-nums font-mono text-[12.5px] text-[var(--ink-muted)]">
                    ••• ••• ••• (Terkunci PIN)
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() =>
                    requireIdPin(async () => {
                      const next = await api?.regenerateId();
                      if (next) {
                        setPersisted(next);
                        showToast('ID PC diperbarui.');
                      }
                    })
                  }
                  className="btn-capsule-outline px-4 py-1.5 text-[12.5px] font-semibold"
                >
                  {isEn ? 'Change ID' : 'Ganti ID'}
                </button>
              </div>
              <div className="flex items-center justify-between border-t border-[var(--border-row)] pt-3">
                <div>
                  <div className="text-[13.5px] font-semibold text-[var(--ink-primary)]">
                    PIN Keamanan ID (8 Angka)
                  </div>
                  <div className="text-[12px] text-[var(--ink-muted)]">
                    Wajib aktif & tidak dapat dihapus. Ubah via PIN lama atau Windows Hello / Kunci Layar.
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    setChangePinVerified(false);
                    setOldPinInput('');
                    setNewPin1('');
                    setNewPin2('');
                    setChangePinError(null);
                    setShowChangePinModal(true);
                  }}
                  className="btn-capsule-outline px-4 py-1.5 text-[12.5px] font-semibold"
                >
                  Ubah PIN
                </button>
              </div>
            </section>

            <section className="workspace-panel space-y-4 p-5">
              <h3 className="text-[15px] font-semibold text-[var(--accent)]">
                2. {isEn ? 'Language & Day/Night Mode' : 'Bahasa & Mode Siang / Malam'}
              </h3>
              <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
                <div>
                  <label htmlFor="lang-select" className="mb-1 block text-[12.5px] font-semibold text-[var(--ink-primary)]">
                    {isEn ? 'App Language' : 'Bahasa Aplikasi'}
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
                  <label htmlFor="theme-select" className="mb-1 block text-[12.5px] font-semibold text-[var(--ink-primary)]">
                    {isEn ? 'Day / Night Mode' : 'Mode Siang & Malam'}
                  </label>
                  <select
                    id="theme-select"
                    value={persisted.settings.theme}
                    onChange={(e) => updateSetting({ theme: e.target.value as 'light' | 'dark' | 'system' })}
                    className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 text-[13.5px]"
                  >
                    <option value="light">{isEn ? 'Day (Light)' : 'Mode Siang (Terang)'}</option>
                    <option value="dark">{isEn ? 'Night (Dark)' : 'Mode Malam (Gelap)'}</option>
                    <option value="system">{isEn ? 'Follow System' : 'Ikuti Sistem'}</option>
                  </select>
                </div>
              </div>
            </section>

            <div className="grid grid-cols-1 gap-5 md:grid-cols-2">
              <section className="workspace-panel space-y-3 p-5">
                <h3 className="text-[15px] font-semibold text-[var(--accent)]">3. {isEn ? 'PC Camera & Microphone' : 'Kamera & Mikrofon PC'}</h3>
                <div className="space-y-2.5">
                  <div className="flex items-center justify-between">
                    <span className="text-[12.5px] font-semibold text-[var(--ink-primary)]">
                      {isEn ? 'Default PC Camera & Mic' : 'Kamera & Mikrofon Default PC'}
                    </span>
                    <button
                      type="button"
                      onClick={() => refreshMediaDevices(true)}
                      className="btn-capsule-outline px-3 py-1 text-[11.5px] font-semibold"
                    >
                      {isEn ? 'Refresh Devices' : 'Deteksi Kamera'}
                    </button>
                  </div>
                  <div>
                    <label htmlFor="default-cam-select" className="mb-1 block text-[12px] text-[var(--ink-muted)]">
                      {isEn ? 'Default Webcam' : 'Kamera Default (Webcam)'}
                    </label>
                    <select
                      id="default-cam-select"
                      value={persisted.settings.defaultCameraDeviceId || ''}
                      onChange={(e) => updateSetting({ defaultCameraDeviceId: e.target.value })}
                      className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3 py-1.5 text-[13px]"
                    >
                      <option value="">{isEn ? 'Auto (System Default)' : 'Otomatis (Default Sistem)'}</option>
                      {availableCameras.map((cam) => (
                        <option key={cam.deviceId} value={cam.deviceId}>
                          {cam.label}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div>
                    <label htmlFor="default-mic-select" className="mb-1 block text-[12px] text-[var(--ink-muted)]">
                      {isEn ? 'Default Microphone' : 'Mikrofon Default'}
                    </label>
                    <select
                      id="default-mic-select"
                      value={persisted.settings.defaultMicDeviceId || ''}
                      onChange={(e) => updateSetting({ defaultMicDeviceId: e.target.value })}
                      className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3 py-1.5 text-[13px]"
                    >
                      <option value="">{isEn ? 'Auto (System Default)' : 'Otomatis (Default Sistem)'}</option>
                      {availableMics.map((mic) => (
                        <option key={mic.deviceId} value={mic.deviceId}>
                          {mic.label}
                        </option>
                      ))}
                    </select>
                  </div>
                </div>
              </section>

              <section className="workspace-panel space-y-3 p-5">
                <h3 className="text-[15px] font-semibold text-[var(--accent)]">4. {isEn ? 'Performance & Controls' : 'Performa & Kontrol'}</h3>
                <p className="text-[12px] text-[var(--ink-muted)]">
                  Mode video otomatis dikunci pada performa tertinggi & paling stabil (60 FPS+).
                </p>
                <label className="flex items-center gap-2.5 text-[13px] text-[var(--ink-secondary)]">
                  <input
                    type="checkbox"
                    checked={persisted.settings.showPerformanceMetrics}
                    onChange={(e) => updateSetting({ showPerformanceMetrics: e.target.checked })}
                  />
                  <span>{isEn ? 'Show WSS / FPS / Ping statistics overlay' : 'Tampilkan statistik WSS / FPS / Ping'}</span>
                </label>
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
              <h3 className="text-[15px] font-semibold text-[var(--accent)]">5. {isEn ? 'File Transfer' : 'Transfer File'}</h3>
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2.5">
                <div className="min-w-0 flex-1">
                  <div className="text-[11px] text-[var(--ink-muted)]">Lokasi Folder Simpan</div>
                  <div className="truncate font-mono text-[12.5px] font-medium text-[var(--ink-primary)]">
                    {persisted.settings.downloadDir}
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={async () => {
                      const res = await api?.pickDownloadDir();
                      if (res?.ok && res.persisted) {
                        setPersisted(res.persisted);
                        showToast(`Folder simpan diubah ke: ${res.dir}`);
                      }
                    }}
                    className="btn-capsule-primary flex items-center gap-1.5 px-3.5 py-1.5 text-[12px] font-semibold"
                  >
                    <FolderOpen className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>Pilih Folder</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => api?.openDownloadDir()}
                    className="btn-capsule-outline px-3 py-1.5 text-[12px] font-semibold"
                  >
                    Buka
                  </button>
                </div>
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
                6. {isEn ? 'App Updates (GitHub Release)' : 'Pembaruan Aplikasi (GitHub Release)'}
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

            <section className="workspace-panel space-y-2 p-5">
              <h3 className="text-[15px] font-semibold text-[var(--accent)]">
                7. {isEn ? 'About App' : 'Tentang Aplikasi'}
              </h3>
              <div className="text-[13.5px] font-semibold text-[var(--ink-primary)]">
                Moremta v{api?.appVersion || '3.9.5'}
              </div>
              <div className="text-[13px] text-[var(--ink-secondary)]">Dikembangkan oleh Herta Devlabs</div>
              <div className="text-[13px] text-[var(--ink-secondary)]">Pengembang: Hamdani</div>
            </section>
          </div>
        )}
      </main>

      {/* PANE 3: Right Telemetry Rail (hanya muncul saat sesi aktif & statistik diaktifkan; kartu identitas PC kanan dihapus!) */}
      {!isCompactPhonePopup && showMetrics && session.status === 'connected' && (
      <aside className="airy-scroll hidden w-[296px] shrink-0 flex-col gap-5 overflow-y-auto py-6 pr-6 xl:flex">
        {/* Session Telemetry Card */}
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

      {/* MODAL: EDIT PROFIL PERANGKAT (NAMA + FOTO 1:1 / TEMPLATE IKON BERWARNA) */}
      {renameTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/50 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <form
            className="modal-enter workspace-panel w-full max-w-md space-y-4 p-6"
            onSubmit={async (e) => {
              e.preventDefault();
              if (renameTarget.name.trim()) {
                const next = await api?.updateSavedDeviceProfile(
                  renameTarget.deviceId9,
                  renameTarget.name.trim(),
                  renameTarget.avatar,
                );
                if (next) setPersisted(next);
              }
              setRenameTarget(null);
            }}
          >
            <h2 className="text-[17px] font-bold text-[var(--ink-primary)]">
              {isEn ? 'Edit Device Profile' : 'Edit Profil Perangkat'}
            </h2>
            <div className="flex items-center gap-3.5">
              <DeviceAvatarBadge avatar={renameTarget.avatar} name={renameTarget.name} size="lg" />
              <div className="flex flex-col gap-1.5">
                <label className="btn-capsule-outline inline-flex cursor-pointer items-center gap-1.5 px-3.5 py-1.5 text-[12px] font-semibold">
                  <ImageIcon className="h-3.5 w-3.5" />
                  <span>Pilih Foto Galeri (1:1)</span>
                  <input
                    type="file"
                    accept="image/*"
                    className="hidden"
                    onChange={async (ev) => {
                      const f = ev.target.files?.[0];
                      if (!f) return;
                      try {
                        const b64 = await cropImageFileToSquareBase64(f);
                        setRenameTarget((cur) => (cur ? { ...cur, avatar: b64 } : null));
                      } catch {
                        showToast('Gagal memproses gambar.');
                      }
                    }}
                  />
                </label>
                {renameTarget.avatar && (
                  <button
                    type="button"
                    onClick={() => setRenameTarget((cur) => (cur ? { ...cur, avatar: '' } : null))}
                    className="text-left text-[11.5px] font-medium text-[var(--danger)] hover:underline"
                  >
                    Reset ikon default
                  </button>
                )}
              </div>
            </div>
            <div>
              <label className="mb-1 block text-[12px] text-[var(--ink-muted)]">Nama Perangkat</label>
              <input
                type="text"
                autoFocus
                value={renameTarget.name}
                onChange={(e) => setRenameTarget({ ...renameTarget, name: e.target.value })}
                className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 text-[13.5px]"
              />
            </div>
            <div>
              <div className="mb-2 text-[12px] font-semibold text-[var(--ink-muted)]">Template Ikon Berwarna (1:1)</div>
              <div className="grid grid-cols-8 gap-2">
                {AVATAR_TEMPLATES.map((tpl) => {
                  const IconComp = tpl.icon;
                  const active = renameTarget.avatar === tpl.id;
                  return (
                    <button
                      key={tpl.id}
                      type="button"
                      title={tpl.label}
                      onClick={() => setRenameTarget({ ...renameTarget, avatar: tpl.id })}
                      className={`flex h-9 w-9 items-center justify-center rounded-xl text-white transition-transform hover:scale-105 ${
                        active ? 'ring-2 ring-[var(--ink-primary)] ring-offset-2 ring-offset-[var(--surface-panel)]' : ''
                      }`}
                      style={{ backgroundColor: tpl.bg }}
                    >
                      <IconComp className="h-4 w-4" />
                    </button>
                  );
                })}
              </div>
            </div>
            <div className="flex justify-end gap-2 pt-1">
              <button type="button" onClick={() => setRenameTarget(null)} className="btn-capsule-outline px-4 py-1.5 text-[12.5px]">
                {isEn ? 'Cancel' : 'Batal'}
              </button>
              <button type="submit" className="btn-capsule-primary px-5 py-1.5 text-[12.5px] font-semibold">
                {isEn ? 'Save' : 'Simpan'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* MODAL: LOKASI PERANGKAT (KOORDINAT LATITUDE & LONGITUDE AKURAT + SALIN CEPAT) */}
      {showLocationModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/60 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel flex w-full max-w-md flex-col gap-4 p-6">
            <div className="flex items-center justify-between gap-2">
              <div>
                <h2 className="text-[17px] font-bold text-[var(--ink-primary)]">
                  {isEn ? `Device Location • ${session.hostName}` : `Lokasi Perangkat • ${session.hostName}`}
                </h2>
                <p className="text-[12px] text-[var(--ink-muted)]">
                  Koordinat GPS akurat perangkat target
                </p>
              </div>
              <button
                type="button"
                onClick={() => setShowLocationModal(false)}
                className="btn-capsule-outline px-3.5 py-1 text-[12px] font-semibold"
              >
                Tutup
              </button>
            </div>

            {session.remoteLocation ? (
              <div className="space-y-3">
                <div className="grid grid-cols-2 gap-3">
                  <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] p-3.5">
                    <div className="text-[11px] font-medium uppercase tracking-wide text-[var(--ink-muted)]">Latitude</div>
                    <div className="tabular-nums mt-1 font-mono text-[16px] font-bold text-[var(--ink-primary)]">
                      {session.remoteLocation.lat.toFixed(6)}
                    </div>
                  </div>
                  <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] p-3.5">
                    <div className="text-[11px] font-medium uppercase tracking-wide text-[var(--ink-muted)]">Longitude</div>
                    <div className="tabular-nums mt-1 font-mono text-[16px] font-bold text-[var(--ink-primary)]">
                      {session.remoteLocation.lng.toFixed(6)}
                    </div>
                  </div>
                </div>
                <div className="flex items-center justify-between rounded-2xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2.5">
                  <div>
                    <div className="text-[11px] text-[var(--ink-muted)]">Koordinat (Lat, Lng)</div>
                    <div className="tabular-nums font-mono text-[13.5px] font-semibold text-[var(--ink-primary)]">
                      {session.remoteLocation.lat.toFixed(6)}, {session.remoteLocation.lng.toFixed(6)}
                    </div>
                  </div>
                  <span className="rounded-full bg-[var(--accent-soft)] px-2.5 py-0.5 text-[11px] font-semibold text-[var(--accent)]">
                    ±{Math.round(session.remoteLocation.accuracyM)}m • {session.remoteLocation.provider}
                  </span>
                </div>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      const coord = `${session.remoteLocation!.lat.toFixed(6)}, ${session.remoteLocation!.lng.toFixed(6)}`;
                      navigator.clipboard?.writeText(coord);
                      showToast(`Koordinat disalin: ${coord}`);
                    }}
                    className="btn-capsule-primary flex-1 py-2 text-[12.5px] font-semibold"
                  >
                    Salin Koordinat
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      api?.openExternal(
                        `https://maps.google.com/?q=${session.remoteLocation!.lat.toFixed(6)},${session.remoteLocation!.lng.toFixed(6)}`,
                      )
                    }
                    className="btn-capsule-outline px-4 py-2 text-[12.5px] font-semibold"
                  >
                    Buka Google Maps
                  </button>
                </div>
                <button
                  type="button"
                  onClick={() => api?.sendVideoControl({ action: 'request_location' })}
                  className="btn-capsule-outline w-full py-1.5 text-[12px] font-semibold"
                >
                  Perbarui GPS
                </button>
              </div>
            ) : (
              <div className="space-y-3 py-6 text-center">
                <p className="text-[13px] text-[var(--ink-muted)]">
                  Sedang mengambil titik koordinat GPS akurat dari {session.hostName}...
                </p>
                <button
                  type="button"
                  onClick={() => api?.sendVideoControl({ action: 'request_location' })}
                  className="btn-capsule-outline px-4 py-1.5 text-[12px] font-semibold"
                >
                  Minta Ulang GPS
                </button>
              </div>
            )}
          </div>
        </div>
      )}

      {/* MODAL WAJIB: BUAT PIN ID (8 ANGKA) SAAT PERTAMA KALI BUKA */}
      {persisted && !persisted.settings.idPinHash && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/70 p-4 backdrop-blur-sm" role="dialog" aria-modal="true">
          <form
            className="modal-enter workspace-panel w-full max-w-sm space-y-4 p-6"
            onSubmit={async (e) => {
              e.preventDefault();
              if (createPin1.length !== 8) {
                setCreatePinError('PIN harus tepat 8 angka.');
                return;
              }
              if (createPin1 !== createPin2) {
                setCreatePinError('Konfirmasi PIN tidak cocok.');
                return;
              }
              const hash = await sha256Hex(createPin1);
              await updateSetting({ idPinHash: hash });
              setCreatePin1('');
              setCreatePin2('');
              setCreatePinError(null);
              showToast('PIN ID 8 angka berhasil disimpan.');
            }}
          >
            <div className="flex items-center gap-2.5">
              <Lock className="h-5 w-5 text-[var(--accent)]" />
              <h2 className="text-[17px] font-bold text-[var(--ink-primary)]">Buat PIN ID (8 Angka)</h2>
            </div>
            <p className="text-[12.5px] text-[var(--ink-muted)]">
              PIN 8 angka ini wajib dibuat untuk melindungi ID perangkat Anda agar tidak mudah dilihat orang lain.
            </p>
            <input
              type="password"
              inputMode="numeric"
              maxLength={8}
              placeholder="PIN Baru (8 angka)"
              value={createPin1}
              onChange={(e) => {
                setCreatePin1(e.target.value.replace(/\D/g, '').slice(0, 8));
                setCreatePinError(null);
              }}
              className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 font-mono text-[14px]"
            />
            <input
              type="password"
              inputMode="numeric"
              maxLength={8}
              placeholder="Konfirmasi PIN (8 angka)"
              value={createPin2}
              onChange={(e) => {
                setCreatePin2(e.target.value.replace(/\D/g, '').slice(0, 8));
                setCreatePinError(null);
              }}
              className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 font-mono text-[14px]"
            />
            {createPinError && <p className="text-[12px] font-medium text-[var(--danger)]">{createPinError}</p>}
            <button type="submit" className="btn-capsule-primary w-full py-2 text-[13px] font-semibold">
              Simpan PIN ID
            </button>
          </form>
        </div>
      )}

      {/* MODAL: MASUKKAN PIN ID UNTUK MELIHAT / SALIN / QR ID */}
      {pendingPinAction && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/60 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <form
            className="modal-enter workspace-panel w-full max-w-sm space-y-4 p-6"
            onSubmit={async (e) => {
              e.preventDefault();
              if (unlockPinInput.length !== 8) {
                setUnlockPinError('Masukkan tepat 8 angka.');
                return;
              }
              const hash = await sha256Hex(unlockPinInput);
              if (hash === persisted?.settings.idPinHash) {
                setIdUnlocked(true);
                const act = pendingPinAction;
                setPendingPinAction(null);
                setUnlockPinInput('');
                setUnlockPinError(null);
                act();
              } else {
                setUnlockPinError('PIN salah. Silakan coba lagi.');
              }
            }}
          >
            <div className="flex items-center gap-2.5">
              <Lock className="h-5 w-5 text-[var(--accent)]" />
              <h2 className="text-[17px] font-bold text-[var(--ink-primary)]">Masukkan PIN ID</h2>
            </div>
            <p className="text-[12.5px] text-[var(--ink-muted)]">
              Masukkan PIN 8 angka untuk melihat, menyalin, atau menampilkan QR ID perangkat ini.
            </p>
            <input
              type="password"
              autoFocus
              inputMode="numeric"
              maxLength={8}
              placeholder="PIN 8 angka"
              value={unlockPinInput}
              onChange={(e) => {
                setUnlockPinInput(e.target.value.replace(/\D/g, '').slice(0, 8));
                setUnlockPinError(null);
              }}
              className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 font-mono text-[14px]"
            />
            {unlockPinError && <p className="text-[12px] font-medium text-[var(--danger)]">{unlockPinError}</p>}
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setPendingPinAction(null)}
                className="btn-capsule-outline px-4 py-1.5 text-[12.5px]"
              >
                Batal
              </button>
              <button type="submit" className="btn-capsule-primary px-5 py-1.5 text-[12.5px] font-semibold">
                Buka ID
              </button>
            </div>
          </form>
        </div>
      )}

      {/* MODAL: UBAH PIN ID (VERIFIKASI PIN LAMA ATAU WINDOWS HELLO / KUNCI LAYAR) */}
      {showChangePinModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/60 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel w-full max-w-sm space-y-4 p-6">
            <h2 className="text-[17px] font-bold text-[var(--ink-primary)]">Ubah PIN ID (8 Angka)</h2>
            {!changePinVerified ? (
              <div className="space-y-3">
                <p className="text-[12.5px] text-[var(--ink-muted)]">
                  Verifikasi terlebih dahulu dengan PIN ID lama atau Windows Hello / Kunci Layar laptop Anda.
                </p>
                <input
                  type="password"
                  inputMode="numeric"
                  maxLength={8}
                  placeholder="PIN ID Lama (8 angka)"
                  value={oldPinInput}
                  onChange={(e) => {
                    setOldPinInput(e.target.value.replace(/\D/g, '').slice(0, 8));
                    setChangePinError(null);
                  }}
                  className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 font-mono text-[14px]"
                />
                <button
                  type="button"
                  onClick={async () => {
                    const hash = await sha256Hex(oldPinInput);
                    if (hash === persisted?.settings.idPinHash) {
                      setChangePinVerified(true);
                      setChangePinError(null);
                    } else {
                      setChangePinError('PIN lama salah.');
                    }
                  }}
                  className="btn-capsule-primary w-full py-2 text-[12.5px] font-semibold"
                >
                  Verifikasi PIN Lama
                </button>
                <button
                  type="button"
                  onClick={async () => {
                    setChangePinError(null);
                    const res = await api?.verifyOsAuth();
                    if (res?.ok) {
                      setChangePinVerified(true);
                    } else {
                      setChangePinError(res?.error || 'Verifikasi Windows Hello gagal atau dibatalkan.');
                    }
                  }}
                  className="btn-capsule-outline flex w-full items-center justify-center gap-2 py-2 text-[12.5px] font-semibold"
                >
                  <Fingerprint className="h-4 w-4" />
                  <span>Verifikasi Windows Hello / Kunci Layar</span>
                </button>
              </div>
            ) : (
              <div className="space-y-3">
                <p className="text-[12.5px] font-medium text-emerald-500">
                  Verifikasi berhasil! Masukkan PIN ID baru (8 angka).
                </p>
                <input
                  type="password"
                  inputMode="numeric"
                  maxLength={8}
                  placeholder="PIN Baru (8 angka)"
                  value={newPin1}
                  onChange={(e) => {
                    setNewPin1(e.target.value.replace(/\D/g, '').slice(0, 8));
                    setChangePinError(null);
                  }}
                  className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 font-mono text-[14px]"
                />
                <input
                  type="password"
                  inputMode="numeric"
                  maxLength={8}
                  placeholder="Konfirmasi PIN Baru"
                  value={newPin2}
                  onChange={(e) => {
                    setNewPin2(e.target.value.replace(/\D/g, '').slice(0, 8));
                    setChangePinError(null);
                  }}
                  className="w-full rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] px-3.5 py-2 font-mono text-[14px]"
                />
              </div>
            )}
            {changePinError && <p className="text-[12px] font-medium text-[var(--danger)]">{changePinError}</p>}
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowChangePinModal(false)}
                className="btn-capsule-outline px-4 py-1.5 text-[12.5px]"
              >
                Batal
              </button>
              {changePinVerified && (
                <button
                  type="button"
                  onClick={async () => {
                    if (newPin1.length !== 8) {
                      setChangePinError('PIN baru harus tepat 8 angka.');
                      return;
                    }
                    if (newPin1 !== newPin2) {
                      setChangePinError('Konfirmasi PIN baru tidak cocok.');
                      return;
                    }
                    const hash = await sha256Hex(newPin1);
                    await updateSetting({ idPinHash: hash });
                    setShowChangePinModal(false);
                    showToast('PIN ID 8 angka berhasil diperbarui.');
                  }}
                  className="btn-capsule-primary px-5 py-1.5 text-[12.5px] font-semibold"
                >
                  Simpan PIN Baru
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      {/* MODAL: QR CODE HOST PC */}
      {qrModalData && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/50 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel w-full max-w-sm space-y-4 p-6 text-center">
            <h2 className="text-[18px] font-bold text-[var(--ink-primary)]">QR Code Moremta PC</h2>
            <div className="flex justify-center">
              <img
                src={qrModalData.dataUrl}
                alt="QR Code Moremta PC"
                className="h-56 w-56 rounded-2xl bg-white p-2 shadow-sm"
              />
            </div>
            <div className="tabular-nums font-mono text-[20px] font-bold text-[var(--accent)]">
              {persisted ? formatId9(persisted.deviceId9) : ''}
            </div>
            <p className="text-[12.5px] text-[var(--ink-muted)]">
              {isEn ? 'Scan from another device or enter the 9-digit ID above.' : 'Pindai dari perangkat lain atau masukkan ID 9 digit di atas.'}
            </p>
            <div className="flex justify-center gap-2">
              <button
                type="button"
                onClick={() => {
                  navigator.clipboard?.writeText(qrModalData.uri);
                  showToast('URI QR disalin.');
                }}
                className="btn-capsule-outline px-4 py-2 text-[12.5px] font-semibold"
              >
                {isEn ? 'Copy URI' : 'Salin URI'}
              </button>
              <button
                type="button"
                onClick={() => setQrModalData(null)}
                className="btn-capsule-primary px-5 py-2 text-[12.5px] font-semibold"
              >
                {isEn ? 'Close' : 'Tutup'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* MODAL: KONFIRMASI HAPUS PERANGKAT TERSIMPAN */}
      {deleteConfirmTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/60 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel w-full max-w-sm space-y-4 p-6">
            <div className="flex items-center gap-3">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-red-500/15 text-red-500">
                <Trash2 className="h-5 w-5" aria-hidden="true" />
              </div>
              <div>
                <h2 className="text-[16px] font-bold text-[var(--ink-primary)]">
                  {isEn ? 'Delete Saved Device?' : 'Hapus Perangkat Tersimpan?'}
                </h2>
                <p className="text-[12px] text-[var(--ink-muted)]">{deleteConfirmTarget.name}</p>
              </div>
            </div>
            <p className="text-[13px] leading-relaxed text-[var(--ink-secondary)]">
              {isEn
                ? `Are you sure you want to remove "${deleteConfirmTarget.name}" from your saved devices? You can add it again later using its 9-digit ID.`
                : `Apakah Anda yakin ingin menghapus "${deleteConfirmTarget.name}" dari daftar perangkat tersimpan? Anda dapat menambahkannya kembali kapan saja lewat ID 9 digit.`}
            </p>
            <div className="flex justify-end gap-2 pt-1">
              <button
                type="button"
                onClick={() => setDeleteConfirmTarget(null)}
                className="btn-capsule-outline px-4 py-2 text-[12.5px] font-semibold"
              >
                {isEn ? 'Cancel' : 'Batal'}
              </button>
              <button
                type="button"
                onClick={async () => {
                  const target = deleteConfirmTarget;
                  setDeleteConfirmTarget(null);
                  const next = await api?.deleteSavedDevice(target.deviceId9);
                  if (next) {
                    setPersisted(next);
                    showToast(isEn ? `"${target.name}" removed.` : `"${target.name}" dihapus dari daftar.`);
                  }
                }}
                className="rounded-full bg-red-600 px-5 py-2 text-[12.5px] font-semibold text-white transition-colors hover:bg-red-700 active:scale-95"
              >
                {isEn ? 'Delete' : 'Hapus'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* MODAL: PROGRESS & SELESAI TRANSFER FILE LANGSUNG (MULTI-FILE PARALEL) */}
      {directFileModal && (() => {
        // Feedback bersih di perangkat PENERIMA saat pengirim membatalkan transfer
        if (directFileModal.direction === 'incoming' && directFileModal.status === 'cancelled') {
          return (
            <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/60 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
              <div className="modal-enter workspace-panel w-full max-w-sm space-y-4 p-6">
                <div className="flex items-center gap-3">
                  <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-red-500/15 text-red-500">
                    <AlertCircle className="h-5 w-5" aria-hidden="true" />
                  </div>
                  <h2 className="text-[16px] font-bold text-[var(--ink-primary)]">
                    Pengiriman Dibatalkan
                  </h2>
                </div>
                <p className="text-[13px] leading-relaxed text-[var(--ink-secondary)]">
                  Pengiriman file dari <span className="font-semibold text-[var(--ink-primary)]">{directFileModal.peerName}</span> dibatalkan oleh pengirim.
                </p>
                <div className="flex justify-end pt-1">
                  <button
                    type="button"
                    onClick={() => {
                      setDirectFileModal(null);
                      setDirectFileList([]);
                    }}
                    className="btn-capsule-primary px-6 py-2 text-[12.5px] font-semibold"
                  >
                    Oke
                  </button>
                </div>
              </div>
            </div>
          );
        }

        const rows = directFileList.length > 0
          ? directFileList
          : [{
              id: directFileModal.transferId,
              fileName: directFileModal.fileName,
              sizeBytes: directFileModal.sizeBytes,
              bytesTransferred: directFileModal.bytesTransferred,
              status: directFileModal.status,
              direction: directFileModal.direction,
              errorMessage: directFileModal.errorMessage,
            }];
        const completedCount = rows.filter((r) => r.status === 'completed').length;
        const totalCount = Math.max(rows.length, directFileModal.batchTotal ?? 1);
        const allCompleted = rows.length > 0 && completedCount >= totalCount && rows.every((r) => r.status === 'completed');
        const hasError = rows.some((r) => r.status === 'failed' || r.status === 'rejected');
        const isFinished = allCompleted || hasError;

        return (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0F1D3A]/60 p-4 backdrop-blur-xs" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel w-full max-w-lg space-y-4 p-6">
            <div className="flex items-center justify-between gap-2">
              <div>
                <h2 className="text-[17px] font-bold text-[var(--ink-primary)]">
                  {allCompleted
                    ? directFileModal.direction === 'incoming'
                      ? `${totalCount > 1 ? `${totalCount} ` : ''}File Berhasil Diterima!`
                      : `${totalCount > 1 ? `${totalCount} ` : ''}File Berhasil Dikirim!`
                    : hasError
                      ? 'Pengiriman File Gagal'
                      : directFileModal.direction === 'incoming'
                        ? `Menerima ${totalCount} File dari ${directFileModal.peerName}`
                        : `Mengirim ${totalCount} File ke ${directFileModal.peerName}`}
                </h2>
                <div className="tabular-nums mt-0.5 text-[12px] text-[var(--ink-muted)]">
                  {completedCount} dari {totalCount} file selesai • Total sesi: {transferStats.sent} dikirim, {transferStats.received} diterima
                </div>
              </div>
              <span className="tabular-nums shrink-0 rounded-full bg-[var(--accent-soft)] px-2.5 py-0.5 text-[11.5px] font-semibold text-[var(--accent)]">
                {completedCount}/{totalCount}
              </span>
            </div>

            <div className="max-h-72 space-y-2 overflow-y-auto pr-1">
              {rows.map((item, idx) => {
                const pct =
                  item.status === 'completed'
                    ? 100
                    : item.sizeBytes > 0
                      ? Math.min(100, Math.round((item.bytesTransferred / item.sizeBytes) * 100))
                      : item.status === 'waiting'
                        ? 0
                        : 10;
                return (
                  <div
                    key={`${item.id}-${idx}`}
                    className="rounded-xl border border-[var(--border-hairline)] bg-[var(--bg-canvas)] p-3"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <div className="min-w-0 truncate text-[13px] font-semibold text-[var(--ink-primary)]">
                        {idx + 1}. {item.fileName}
                      </div>
                      <span
                        className={`tabular-nums shrink-0 text-[11.5px] font-semibold ${
                          item.status === 'completed'
                            ? 'text-emerald-500'
                            : item.status === 'failed' || item.status === 'rejected' || item.status === 'cancelled'
                              ? 'text-[var(--danger)]'
                              : item.status === 'waiting'
                                ? 'text-[var(--ink-muted)]'
                                : 'text-[var(--accent)]'
                        }`}
                      >
                        {item.status === 'completed'
                          ? '✓ Selesai'
                          : item.status === 'waiting'
                            ? 'Menunggu'
                            : item.status === 'connecting'
                              ? 'Menghubungkan...'
                              : item.status === 'verifying'
                                ? 'Verifikasi...'
                                : item.status === 'cancelled'
                                  ? 'Dibatalkan'
                                  : item.status === 'failed' || item.status === 'rejected'
                                    ? 'Gagal'
                                    : `${pct}%`}
                      </span>
                    </div>
                    <div className="tabular-nums mt-1 flex items-center justify-between font-mono text-[11px] text-[var(--ink-muted)]">
                      <span>{formatBytes(item.bytesTransferred)} / {formatBytes(item.sizeBytes)}</span>
                    </div>
                    <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-[var(--accent-soft)]">
                      <div
                        className={`h-full rounded-full transition-all ${
                          item.status === 'completed'
                            ? 'bg-emerald-500'
                            : item.status === 'failed' || item.status === 'rejected' || item.status === 'cancelled'
                              ? 'bg-[var(--danger)]'
                              : 'bg-[var(--accent)]'
                        }`}
                        style={{ width: `${pct}%` }}
                      />
                    </div>
                    {(item.status === 'failed' || item.status === 'rejected' || item.status === 'cancelled') && item.errorMessage && (
                      <div className="mt-1.5 flex items-center gap-1.5 text-[11.5px] font-medium text-[var(--danger)]">
                        <AlertCircle className="h-3.5 w-3.5 shrink-0" />
                        <span>{cleanErrorMessage(item.errorMessage)}</span>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>

            {directFileModal.direction === 'outgoing' && !isFinished && (
              <div className="flex justify-end">
                <button
                  type="button"
                  onClick={() => {
                    api?.cancelDirectFile();
                    setDirectFileModal(null);
                    setDirectFileList([]);
                    showToast('Pengiriman file dibatalkan.');
                  }}
                  className="rounded-full bg-red-600 px-5 py-2 text-[12.5px] font-semibold text-white transition-colors hover:bg-red-700 active:scale-95"
                >
                  Batalkan Pengiriman
                </button>
              </div>
            )}

            {isFinished && (
              <div className="flex justify-end gap-2">
                {allCompleted && directFileModal.direction === 'incoming' && (
                  <button
                    type="button"
                    onClick={() => api?.openDownloadDir()}
                    className="btn-capsule-primary flex items-center gap-1.5 px-4 py-2 text-[12.5px] font-semibold"
                  >
                    <FolderOpen className="h-4 w-4" />
                    <span>Buka Folder</span>
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => {
                    setDirectFileModal(null);
                    setDirectFileList([]);
                  }}
                  className="btn-capsule-outline px-4 py-2 text-[12.5px] font-semibold"
                >
                  Tutup
                </button>
              </div>
            )}
          </div>
        </div>
        );
      })()}

      {/* MODAL WAJIB UPDATE (BLOCKING — TIDAK BISA DIBUKA SEBELUM UPDATE!) */}
      {mandatoryUpdate && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center bg-[#0F1D3A]/85 p-4 backdrop-blur-md" role="dialog" aria-modal="true">
          <div className="modal-enter workspace-panel w-full max-w-md space-y-4 border-2 border-emerald-500/40 p-6">
            <div className="flex items-center gap-2.5">
              <div className="flex h-10 w-10 items-center justify-center rounded-2xl bg-emerald-600 text-white">
                <Upload className="h-5 w-5" />
              </div>
              <div>
                <h2 className="text-[18px] font-bold text-[var(--ink-primary)]">
                  Pembaruan Wajib (v{mandatoryUpdate.latestVersion})
                </h2>
                <p className="text-[12px] text-[var(--ink-muted)]">
                  Versi saat ini: v{mandatoryUpdate.currentVersion}
                </p>
              </div>
            </div>
            <p className="text-[13px] leading-relaxed text-[var(--ink-secondary)]">
              Versi terbaru Moremta sudah tersedia di GitHub. Anda wajib memperbarui aplikasi sekarang sebelum dapat melanjutkan penggunaan.
            </p>
            {updateDownloadPct !== null && (
              <div className="space-y-1.5">
                <div className="h-2 w-full overflow-hidden rounded-full bg-emerald-500/15">
                  <div className="h-full rounded-full bg-emerald-600 transition-all" style={{ width: `${updateDownloadPct}%` }} />
                </div>
                <div className="tabular-nums text-[12px] font-semibold text-emerald-500">
                  Mengunduh pembaruan: {updateDownloadPct}%
                </div>
              </div>
            )}
            <button
              type="button"
              onClick={async () => {
                if (!mandatoryUpdate.downloadUrl) return;
                setUpdateDownloadPct(0);
                const dl = await api?.downloadUpdate(
                  mandatoryUpdate.downloadUrl,
                  mandatoryUpdate.assetName || 'Moremta.exe',
                );
                if (dl?.ok) {
                  showToast(`Pembaruan selesai diunduh: ${dl.filePath}. Jalankan file baru untuk update.`);
                } else {
                  showToast(cleanErrorMessage(dl?.error || 'Gagal mengunduh pembaruan.'));
                }
              }}
              className="w-full rounded-full bg-emerald-600 py-2.5 text-[13.5px] font-bold text-white transition-colors hover:bg-emerald-700 active:scale-95"
            >
              Update Sekarang ({mandatoryUpdate.assetName || 'Moremta-Setup.exe'})
            </button>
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
