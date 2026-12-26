import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import tls from 'node:tls';
import WebSocket from 'ws';
import {
  computeAuthProofHex,
  computeSasCode,
  derivePasswordVerifier,
  formatSasCode,
  generateRandomHex,
  sha256Hex,
} from './crypto';
import { WindowsStore } from './store';
import {
  BINARY_TYPE_AUDIO,
  BINARY_TYPE_FILE_CHUNK,
  BINARY_TYPE_VIDEO,
  createEnvelope,
  decodeFileChunkFrame,
  encodeFileChunkFrame,
  isProtocolVersionCompatible,
  WS_CONTROL_PATH,
  WS_FILE_PATH,
} from '../src/protocol/protocol';

export interface ConnectRequest {
  ip: string;
  port: number;
  connectMethod: 'id' | 'ip' | 'qr' | 'relay';
  targetId?: string | null;
  expectedQrFp?: string | null;
  relayUrl?: string | null;
}

export interface TransferUiRecord {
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

export interface ChatMessageRecord {
  id: string;
  sender: string;
  text: string;
  ts: number;
  fromMe: boolean;
}

export interface SessionSnapshot {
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
  cameraFacing: 'back' | 'front';
  torchEnabled: boolean;
  micEnabled: boolean;
  mediaSource: 'screen' | 'camera';
  batteryPercent: number;
  batteryCharging: boolean;
  remoteLocation: {
    lat: number;
    lng: number;
    accuracyM: number;
    provider: string;
    timestampMs: number;
  } | null;
  chatMessages: ChatMessageRecord[];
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
  transfers: TransferUiRecord[];
  pendingIncomingOffer: {
    transferId: string;
    fileName: string;
    sizeBytes: number;
    sha256: string;
  } | null;
}

/**
 * Klien WebSocket TLS (wss://) untuk Windows Controller:
 * - Verifikasi sertifikat TLS DER SHA-256 (TOFU + SAS 6 digit + QR pin)
 * - Autentikasi PBKDF2-HMAC-SHA256 + Accept/Reject
 * - Koneksi terpisah /ws/file (Zero Head-of-Line Blocking) dengan resume & SHA-256
 * - Auto-reconnect saat koneksi terputus tak terduga
 */
export class MoremtaWssClient {
  private controlWs: WebSocket | null = null;
  private fileWs: WebSocket | null = null;
  private pingTimer: NodeJS.Timeout | null = null;
  private reconnectTimer: NodeJS.Timeout | null = null;
  private reconnectAttempt = 0;
  private manualDisconnect = false;
  private lastRequest: ConnectRequest | null = null;

  private clientNonce = '';
  private serverNonce = '';
  private observedCertFp = '';
  private fileTransferToken = '';
  private pingSeq = 0;
  private connectedAtMs = 0;

  private readonly outgoingFiles = new Map<string, { filePath: string; fileName: string; sizeBytes: number; sha256: string }>();
  private readonly incomingStreams = new Map<
    string,
    {
      tempPath: string;
      finalPath: string;
      fd: number;
      sizeBytes: number;
      expectedSha256: string;
      bytesReceived: number;
    }
  >();
  private readonly cancelledTransfers = new Set<string>();

  private snapshot: SessionSnapshot = this.createIdleSnapshot();

  constructor(
    private readonly store: WindowsStore,
    private readonly onSnapshot: (snap: SessionSnapshot) => void,
    private readonly onVideoPacket: (rawBytes: Uint8Array) => void,
    private readonly onAudioPacket: (rawBytes: Uint8Array) => void,
    private readonly onClipboardFromHost: (text: string) => void,
  ) {}

  getSnapshot(): SessionSnapshot {
    return this.snapshot;
  }

  connect(req: ConnectRequest) {
    this.manualDisconnect = false;
    this.lastRequest = req;
    this.reconnectAttempt = 0;
    this.openControlConnection(req, false);
  }

  private openControlConnection(req: ConnectRequest, isReconnect: boolean) {
    this.closeSocketsOnly();
    this.clientNonce = generateRandomHex(32);
    this.serverNonce = '';
    this.observedCertFp = '';
    this.fileTransferToken = '';

    this.updateSnapshot({
      ...this.createIdleSnapshot(),
      status: isReconnect ? 'reconnecting' : 'connecting',
      targetIp: req.ip,
      targetPort: req.port,
      statusText: isReconnect
        ? `Menyambung ulang ke ${req.ip}:${req.port} (percobaan #${this.reconnectAttempt})...`
        : `Menghubungkan secara aman (WSS) ke ${req.ip}:${req.port}...`,
      transfers: this.snapshot.transfers,
    });

    const isRelay = req.connectMethod === 'relay' && Boolean(req.relayUrl);
    const url = isRelay ? req.relayUrl! : `wss://${req.ip}:${req.port}${WS_CONTROL_PATH}`;
    const ws = new WebSocket(url, {
      rejectUnauthorized: isRelay,
      handshakeTimeout: 10000,
    });
    this.controlWs = ws;

    ws.on('open', () => {
      const sock = (ws as unknown as { _socket?: tls.TLSSocket })._socket;
      if (sock && typeof sock.getPeerCertificate === 'function') {
        const peer = sock.getPeerCertificate(true);
        if (peer && peer.raw && peer.raw.length > 0) {
          this.observedCertFp = sha256Hex(peer.raw);
        }
      }

      if (req.expectedQrFp && this.observedCertFp && this.observedCertFp !== req.expectedQrFp.toLowerCase()) {
        this.updateSnapshot({
          ...this.snapshot,
          status: 'error',
          tofuMismatch: true,
          errorText: 'PERINGATAN KEAMANAN: Sertifikat TLS tidak cocok dengan QR Code!',
          statusText: 'Koneksi diputus demi keamanan.',
        });
        this.manualDisconnect = true;
        ws.close(1008, 'QR fingerprint mismatch');
        return;
      }

      const persisted = this.store.getState();
      this.sendControl('hello', {
        clientId: persisted.clientId,
        clientName: persisted.settings.deviceName,
        platform: 'windows',
        appVersion: '1.0.0',
        connectMethod: req.connectMethod,
        targetId: req.targetId ?? null,
        clientNonce: this.clientNonce,
        purpose: 'control',
      });
    });

    ws.on('message', (data, isBinary) => {
      if (isBinary) {
        const buf = Buffer.isBuffer(data) ? data : Buffer.from(data as ArrayBuffer);
        if (buf.length > 0 && buf[0] === BINARY_TYPE_VIDEO) {
          this.onVideoPacket(new Uint8Array(buf.buffer, buf.byteOffset, buf.byteLength));
        } else if (buf.length > 0 && buf[0] === BINARY_TYPE_AUDIO) {
          this.onAudioPacket(new Uint8Array(buf.buffer, buf.byteOffset, buf.byteLength));
        }
        return;
      }
      this.handleControlText(data.toString('utf8'), req);
    });

    ws.on('error', (err) => {
      this.store.appendLog(`WSS error: ${err.message}`);
      this.updateSnapshot({
        ...this.snapshot,
        status: 'error',
        errorText: `Gagal terhubung ke ${req.ip}:${req.port}: ${err.message}`,
        statusText: 'Koneksi gagal.',
      });
    });

    ws.on('close', (_code, reasonBuf) => {
      const reason = reasonBuf.toString('utf8') || 'CLOSED';
      this.stopPing();
      const wasConnected = this.snapshot.status === 'connected';
      if (wasConnected && this.connectedAtMs > 0) {
        this.store.addHistory({
          hostName: this.snapshot.hostName || req.ip,
          hostId: this.snapshot.hostId,
          hostIp: req.ip,
          port: req.port,
          connectedAtMs: this.connectedAtMs,
          durationSeconds: Math.max(0, Math.round((Date.now() - this.connectedAtMs) / 1000)),
          status: reason,
        });
        this.connectedAtMs = 0;
      }

      if (!this.manualDisconnect && wasConnected && this.store.getState().settings.autoReconnect && this.reconnectAttempt < 5) {
        this.reconnectAttempt += 1;
        const delayMs = Math.min(8000, 1500 * this.reconnectAttempt);
        this.updateSnapshot({
          ...this.snapshot,
          status: 'reconnecting',
          statusText: `Koneksi terputus (${reason}). Menyambung ulang dalam ${Math.round(delayMs / 1000)} dtk...`,
        });
        this.reconnectTimer = setTimeout(() => {
          if (!this.manualDisconnect && this.lastRequest) {
            this.openControlConnection(this.lastRequest, true);
          }
        }, delayMs);
      } else if (!this.manualDisconnect && this.snapshot.status !== 'error') {
        this.updateSnapshot({
          ...this.snapshot,
          status: 'idle',
          statusText: `Sesi berakhir (${reason}).`,
        });
      }
    });
  }

  submitAuth(mode: 'accept_reject' | 'password', password: string | null, rememberDevice: boolean) {
    if (!this.controlWs || this.controlWs.readyState !== WebSocket.OPEN) return;
    let passwordProof: string | null = null;
    if (mode === 'password') {
      if (!password || !this.snapshot.passwordSalt) {
        this.updateSnapshot({ ...this.snapshot, errorText: 'Password belum diisi.' });
        return;
      }
      const verifier = derivePasswordVerifier(
        password,
        this.snapshot.passwordSalt,
        this.snapshot.pbkdf2Iterations,
      );
      passwordProof = computeAuthProofHex(
        verifier,
        this.serverNonce,
        this.clientNonce,
        this.snapshot.certFingerprint,
      );
    }
    this.sendControl('auth_request', {
      mode,
      passwordProof,
      rememberDevice,
      sasConfirmed: true,
    });
    this.updateSnapshot({
      ...this.snapshot,
      statusText: mode === 'password' ? 'Memverifikasi password (HMAC)...' : 'Menunggu pemilik HP menekan Terima...',
      errorText: null,
    });
  }

  sendGesture(payload: Record<string, unknown>) {
    if (this.snapshot.status !== 'connected' || this.snapshot.viewOnly) return;
    this.sendControl('input_gesture', payload);
  }

  sendTouch(payload: Record<string, unknown>) {
    if (this.snapshot.status !== 'connected' || this.snapshot.viewOnly) return;
    this.sendControl('input_touch', payload);
  }

  sendKey(payload: Record<string, unknown>) {
    if (this.snapshot.status !== 'connected' || this.snapshot.viewOnly) return;
    this.sendControl('input_key', payload);
  }

  sendVideoControl(
    action: string,
    preset?: string,
    targetFps?: number,
    monitorIndex?: number,
    extra?: { facing?: string; enabled?: boolean; source?: string },
  ) {
    if (this.snapshot.status !== 'connected') return;
    this.sendControl('video_control', {
      action,
      ...(preset ? { preset } : {}),
      ...(targetFps ? { targetFps } : {}),
      ...(monitorIndex !== undefined ? { monitorIndex } : {}),
      ...(extra?.facing !== undefined ? { facing: extra.facing } : {}),
      ...(extra?.enabled !== undefined ? { enabled: extra.enabled } : {}),
      ...(extra?.source !== undefined ? { source: extra.source } : {}),
    });
  }

  sendChat(text: string) {
    const trimmed = text.trim();
    if (!trimmed || this.snapshot.status !== 'connected') return;
    const sender = this.store.getState().settings.deviceName || 'Windows PC';
    const ts = Date.now();
    this.sendControl('chat_message', { sender, text: trimmed, ts });
    this.updateSnapshot({
      ...this.snapshot,
      chatMessages: [
        ...this.snapshot.chatMessages.slice(-99),
        { id: crypto.randomUUID(), sender, text: trimmed, ts, fromMe: true },
      ],
    });
  }

  sendClipboard(text: string) {
    if (this.snapshot.status !== 'connected') return;
    this.sendControl('clipboard_sync', { text });
  }

  async sendFile(filePath: string) {
    if (!this.fileWs || this.fileWs.readyState !== WebSocket.OPEN) {
      throw new Error('Koneksi transfer file (/ws/file) belum siap.');
    }
    const stat = fs.statSync(filePath);
    const fileName = path.basename(filePath);
    const sha = await computeFileSha256(filePath);
    const transferId = crypto.randomUUID();
    this.outgoingFiles.set(transferId, { filePath, fileName, sizeBytes: stat.size, sha256: sha });

    this.upsertTransfer({
      transferId,
      fileName,
      mimeType: 'application/octet-stream',
      sizeBytes: stat.size,
      bytesTransferred: 0,
      sha256: sha,
      direction: 'outgoing',
      status: 'offered',
    });

    this.sendFileControl('file_offer', {
      transferId,
      fileName,
      mimeType: 'application/octet-stream',
      sizeBytes: stat.size,
      sha256: sha,
      chunkSize: 65536,
    });
  }

  respondIncomingFileOffer(transferId: string, accept: boolean) {
    const offer = this.snapshot.pendingIncomingOffer;
    if (!offer || offer.transferId !== transferId) return;
    this.updateSnapshot({ ...this.snapshot, pendingIncomingOffer: null });

    if (!accept) {
      this.sendFileControl('file_reject', { transferId, reason: 'USER_REJECTED' });
      this.updateTransfer(transferId, (t) => ({ ...t, status: 'rejected' }));
      return;
    }

    const dir = this.store.getState().settings.downloadDir;
    fs.mkdirSync(dir, { recursive: true });
    const safeName = offer.fileName.replace(/[<>:"/\\|?*\x00-\x1f]/g, '_');
    const tempPath = path.join(dir, `.${transferId}.part`);
    const finalPath = resolveUniquePath(dir, safeName);
    let resumeOffset = 0;
    if (fs.existsSync(tempPath)) {
      const sz = fs.statSync(tempPath).size;
      if (sz <= offer.sizeBytes) resumeOffset = sz;
      else fs.unlinkSync(tempPath);
    }
    const fd = fs.openSync(tempPath, 'a+');
    this.incomingStreams.set(transferId, {
      tempPath,
      finalPath,
      fd,
      sizeBytes: offer.sizeBytes,
      expectedSha256: offer.sha256,
      bytesReceived: resumeOffset,
    });
    this.updateTransfer(transferId, (t) => ({ ...t, status: 'transferring', bytesTransferred: resumeOffset, savedPath: finalPath }));
    this.sendFileControl('file_accept', { transferId, resumeOffset });
  }

  cancelTransfer(transferId: string) {
    this.cancelledTransfers.add(transferId);
    const inc = this.incomingStreams.get(transferId);
    if (inc) {
      try {
        fs.closeSync(inc.fd);
      } catch {
        // ignore
      }
      this.incomingStreams.delete(transferId);
    }
    this.updateTransfer(transferId, (t) => ({ ...t, status: 'cancelled' }));
    this.sendFileControl('file_cancel', { transferId, reason: 'USER_CANCELLED' });
  }

  disconnect() {
    this.manualDisconnect = true;
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    const ws = this.controlWs;
    // Update UI IMMEDIATELY (0ms delay!) before socket teardown
    this.updateSnapshot({
      ...this.createIdleSnapshot(),
      transfers: this.snapshot.transfers,
      statusText: 'Terputus oleh pengguna.',
    });
    if (ws && ws.readyState === WebSocket.OPEN) {
      try {
        ws.send(JSON.stringify(createEnvelope('disconnect', { reason: 'USER_DISCONNECTED' })));
      } catch {
        // ignore
      }
    }
    this.closeSocketsOnly();
  }

  private closeSocketsOnly() {
    this.stopPing();
    if (this.controlWs) {
      const ws = this.controlWs;
      this.controlWs = null;
      try {
        ws.removeAllListeners();
        ws.terminate();
      } catch {
        // ignore
      }
    }
    if (this.fileWs) {
      const fws = this.fileWs;
      this.fileWs = null;
      try {
        fws.removeAllListeners();
        fws.terminate();
      } catch {
        // ignore
      }
    }
  }

  private handleControlText(raw: string, req: ConnectRequest) {
    let env: { v: number; type: string; payload: Record<string, unknown> };
    try {
      env = JSON.parse(raw);
    } catch {
      return;
    }

    if (!isProtocolVersionCompatible(env.v)) {
      this.updateSnapshot({
        ...this.snapshot,
        status: 'error',
        errorText: 'Versi aplikasi tidak cocok. Perbarui Moremta di kedua perangkat.',
      });
      this.manualDisconnect = true;
      this.controlWs?.close(1002, 'Version mismatch');
      return;
    }

    const p = env.payload || {};
    switch (env.type) {
      case 'hello_ack': {
        this.serverNonce = String(p.serverNonce || '');
        const fp = (this.observedCertFp || String(p.certFingerprint || '')).toLowerCase();
        const hostUuid = String(p.hostUuid || '');
        const hostName = String(p.hostName || 'Android Host');
        const tofu = req.connectMethod === 'relay' ? 'trusted' : this.store.verifyHostTofu(hostUuid, fp);

        if (tofu === 'mismatch') {
          this.updateSnapshot({
            ...this.snapshot,
            status: 'error',
            tofuMismatch: true,
            hostUuid,
            hostName,
            certFingerprint: fp,
            errorText: `PERINGATAN KEAMANAN: Sertifikat TLS ${hostName} BERUBAH! Cabut kepercayaan lama secara manual jika Anda yakin perangkat diinstal ulang.`,
            statusText: 'Koneksi diblokir oleh TOFU.',
          });
          this.manualDisconnect = true;
          this.controlWs?.close(1008, 'TOFU mismatch');
          return;
        }

        const sas = this.serverNonce && fp ? formatSasCode(computeSasCode(fp, this.clientNonce, this.serverNonce)) : '';
        const qrMatched = Boolean(req.expectedQrFp && fp === req.expectedQrFp.toLowerCase());

        this.updateSnapshot({
          ...this.snapshot,
          hostUuid,
          hostId: String(p.hostId || ''),
          hostName,
          hostPlatform: String(p.platform || 'android'),
          certFingerprint: fp,
          sasCode: sas,
          requireSas: !qrMatched && tofu === 'unknown',
          viewOnly: Boolean(p.viewOnly),
          supportedAuthModes: Array.isArray(p.supportedAuthModes) ? (p.supportedAuthModes as string[]) : ['accept_reject'],
        });
        break;
      }

      case 'monitors_list': {
        const monitors = Array.isArray(p.monitors)
          ? (p.monitors as Array<{ index: number; name: string; width: number; height: number }>)
          : [];
        this.updateSnapshot({
          ...this.snapshot,
          monitors,
          activeMonitorIndex: Number(p.activeIndex) || 0,
          privacyScreen: Boolean(p.privacyScreen),
          inputLocked: Boolean(p.inputLocked),
        });
        break;
      }

      case 'chat_message': {
        const text = String(p.text || '').trim();
        if (text) {
          this.updateSnapshot({
            ...this.snapshot,
            chatMessages: [
              ...this.snapshot.chatMessages.slice(-99),
              {
                id: crypto.randomUUID(),
                sender: String(p.sender || this.snapshot.hostName || 'Remote'),
                text,
                ts: Number(p.ts) || Date.now(),
                fromMe: false,
              },
            ],
          });
        }
        break;
      }

      case 'auth_challenge': {
        // Direct Auto-Connect: langsung kirim persetujuan otomatis jika bertemu host lama
        this.submitAuth('accept_reject', null, true);
        break;
      }

      case 'auth_accept': {
        this.fileTransferToken = String(p.fileTransferToken || '');
        this.connectedAtMs = Date.now();
        this.reconnectAttempt = 0;

        if (this.snapshot.hostUuid && this.snapshot.certFingerprint) {
          this.store.saveTrustedHost({
            hostUuid: this.snapshot.hostUuid,
            hostId: this.snapshot.hostId,
            hostName: this.snapshot.hostName,
            certFingerprint: this.snapshot.certFingerprint,
            lastIp: req.ip,
            port: req.port,
            pairedAtMs: Date.now(),
          });
        }
        if (this.snapshot.hostId) {
          this.store.upsertSavedDevice({
            deviceId9: this.snapshot.hostId,
            name: this.snapshot.hostName || req.ip,
            lastIp: req.ip,
            port: req.port,
            platform: this.snapshot.hostPlatform || 'android',
            lastConnectedAtMs: Date.now(),
          });
        }

        this.updateSnapshot({
          ...this.snapshot,
          status: 'connected',
          viewOnly: Boolean(p.viewOnly) || this.store.getState().settings.viewOnlyDefault,
          statusText: `Terhubung aman (WSS) ke ${this.snapshot.hostName}`,
          errorText: null,
        });

        this.startPing();
        if (req.connectMethod !== 'relay') {
          this.openFileConnection(req);
        }
        break;
      }

      case 'auth_reject': {
        const reason = String(p.reason || 'USER_REJECTED');
        const retry = Number(p.retryAfterSeconds) || 0;
        this.updateSnapshot({
          ...this.snapshot,
          status: reason === 'INVALID_PASSWORD' ? 'awaiting_auth' : 'error',
          errorText:
            reason === 'RATE_LIMITED'
              ? `Terlalu banyak percobaan salah. Diblokir ${retry} detik.`
              : reason === 'INVALID_PASSWORD'
                ? 'Password salah. Silakan coba lagi.'
                : reason === 'TIMEOUT'
                  ? 'Permintaan koneksi habis waktu (30 detik).'
                  : 'Permintaan koneksi ditolak pemilik HP.',
        });
        break;
      }

      case 'video_config': {
        this.updateSnapshot({
          ...this.snapshot,
          videoWidth: Number(p.width) || 0,
          videoHeight: Number(p.height) || 0,
          videoFps: Number(p.fps) || 30,
          videoPreset: String(p.preset || 'balanced'),
        });
        break;
      }

      case 'host_state': {
        this.updateSnapshot({
          ...this.snapshot,
          screenLocked: Boolean(p.screenLocked),
          captureActive: Boolean(p.captureActive),
          captureMode: String(p.captureMode || 'camera_mic'),
          accessibilityActive: Boolean(p.accessibilityActive),
          viewOnly: Boolean(p.viewOnly) || this.store.getState().settings.viewOnlyDefault,
          privacyScreen: typeof p.privacyScreen === 'boolean' ? p.privacyScreen : this.snapshot.privacyScreen,
          cameraFacing: p.cameraFacing === 'front' ? 'front' : 'back',
          torchEnabled: typeof p.torchEnabled === 'boolean' ? p.torchEnabled : this.snapshot.torchEnabled,
          micEnabled: typeof p.micEnabled === 'boolean' ? p.micEnabled : this.snapshot.micEnabled,
          mediaSource: p.mediaSource === 'camera' ? 'camera' : 'screen',
          batteryPercent: typeof p.batteryPercent === 'number' ? p.batteryPercent : this.snapshot.batteryPercent,
          batteryCharging: typeof p.batteryCharging === 'boolean' ? p.batteryCharging : this.snapshot.batteryCharging,
        });
        break;
      }

      case 'location_update': {
        const lat = Number(p.lat);
        const lng = Number(p.lng);
        if (Number.isFinite(lat) && Number.isFinite(lng)) {
          this.updateSnapshot({
            ...this.snapshot,
            remoteLocation: {
              lat,
              lng,
              accuracyM: Number(p.accuracyM) || 0,
              provider: String(p.provider || 'gps'),
              timestampMs: Number(p.timestampMs) || Date.now(),
            },
          });
        }
        break;
      }

      case 'clipboard_sync': {
        if (typeof p.text === 'string') {
          this.onClipboardFromHost(p.text);
        }
        break;
      }

      case 'pong': {
        const sent = Number(p.echoSentAtMs) || 0;
        if (sent > 0) {
          this.updateSnapshot({ ...this.snapshot, pingMs: Math.max(0, Date.now() - sent) });
        }
        break;
      }

      case 'error': {
        this.updateSnapshot({
          ...this.snapshot,
          errorText: `${String(p.code || 'ERR')}: ${String(p.message || '')}`,
        });
        break;
      }
    }
  }

  private openFileConnection(req: ConnectRequest) {
    if (!this.fileTransferToken) return;
    const url = `wss://${req.ip}:${req.port}${WS_FILE_PATH}`;
    const ws = new WebSocket(url, { rejectUnauthorized: false });
    this.fileWs = ws;

    ws.on('open', () => {
      const persisted = this.store.getState();
      this.sendFileControl('hello', {
        clientId: persisted.clientId,
        clientName: persisted.settings.deviceName,
        platform: 'windows',
        appVersion: '1.0.0',
        purpose: 'file',
        fileTransferToken: this.fileTransferToken,
      });
    });

    ws.on('message', (data, isBinary) => {
      if (isBinary) {
        const buf = Buffer.isBuffer(data) ? data : Buffer.from(data as ArrayBuffer);
        if (buf.length > 0 && buf[0] === BINARY_TYPE_FILE_CHUNK) {
          const chunk = decodeFileChunkFrame(new Uint8Array(buf.buffer, buf.byteOffset, buf.byteLength));
          if (chunk) this.handleIncomingFileChunk(chunk);
        }
        return;
      }
      this.handleFileText(data.toString('utf8'));
    });

    ws.on('error', () => {
      // ignore transient errors
    });
  }

  private handleFileText(raw: string) {
    let env: { type: string; payload: Record<string, unknown> };
    try {
      env = JSON.parse(raw);
    } catch {
      return;
    }
    const p = env.payload || {};

    switch (env.type) {
      case 'file_offer': {
        const transferId = String(p.transferId || '');
        const fileName = String(p.fileName || 'file');
        const sizeBytes = Number(p.sizeBytes) || 0;
        const sha256 = String(p.sha256 || '');
        this.upsertTransfer({
          transferId,
          fileName,
          mimeType: String(p.mimeType || 'application/octet-stream'),
          sizeBytes,
          bytesTransferred: 0,
          sha256,
          direction: 'incoming',
          status: 'offered',
        });
        this.updateSnapshot({
          ...this.snapshot,
          pendingIncomingOffer: { transferId, fileName, sizeBytes, sha256 },
        });
        if (this.store.getState().settings.autoAcceptFilesFromTrusted) {
          this.respondIncomingFileOffer(transferId, true);
        }
        break;
      }

      case 'file_accept': {
        const transferId = String(p.transferId || '');
        const resumeOffset = Number(p.resumeOffset) || 0;
        const info = this.outgoingFiles.get(transferId);
        if (info) {
          void this.streamOutgoingFile(transferId, info.filePath, info.sizeBytes, resumeOffset);
        }
        break;
      }

      case 'file_reject': {
        const transferId = String(p.transferId || '');
        this.outgoingFiles.delete(transferId);
        this.updateTransfer(transferId, (t) => ({ ...t, status: 'rejected' }));
        break;
      }

      case 'file_complete': {
        const transferId = String(p.transferId || '');
        void this.finalizeIncomingFile(transferId);
        break;
      }

      case 'file_verify_result': {
        const transferId = String(p.transferId || '');
        const ok = Boolean(p.ok);
        this.updateTransfer(transferId, (t) => ({
          ...t,
          status: ok ? 'completed' : 'failed',
          errorMessage: ok ? undefined : 'Checksum SHA-256 tidak cocok.',
        }));
        break;
      }

      case 'file_cancel': {
        const transferId = String(p.transferId || '');
        this.cancelledTransfers.add(transferId);
        this.updateTransfer(transferId, (t) => ({ ...t, status: 'cancelled' }));
        break;
      }
    }
  }

  private async streamOutgoingFile(transferId: string, filePath: string, sizeBytes: number, resumeOffset: number) {
    const ws = this.fileWs;
    if (!ws || ws.readyState !== WebSocket.OPEN) return;

    this.updateTransfer(transferId, (t) => ({ ...t, status: 'transferring', bytesTransferred: resumeOffset }));
    const chunkSize = 65536;
    const fd = fs.openSync(filePath, 'r');
    const buf = Buffer.alloc(chunkSize);
    let offset = Math.max(0, Math.min(resumeOffset, sizeBytes));

    try {
      while (offset < sizeBytes) {
        if (this.cancelledTransfers.has(transferId) || ws.readyState !== WebSocket.OPEN) {
          this.cancelledTransfers.delete(transferId);
          return;
        }
        const read = fs.readSync(fd, buf, 0, chunkSize, offset);
        if (read <= 0) break;
        const slice = new Uint8Array(buf.buffer, buf.byteOffset, read);
        const packet = encodeFileChunkFrame(transferId, offset, slice);
        ws.send(packet);
        offset += read;
        this.updateTransfer(transferId, (t) => ({ ...t, bytesTransferred: offset }));
        if (ws.bufferedAmount > 1024 * 1024) {
          await new Promise((r) => setTimeout(r, 15));
        }
      }
      this.sendFileControl('file_complete', { transferId });
      this.updateTransfer(transferId, (t) => ({ ...t, status: 'verifying', bytesTransferred: sizeBytes }));
    } catch (err) {
      this.updateTransfer(transferId, (t) => ({
        ...t,
        status: 'failed',
        errorMessage: err instanceof Error ? err.message : 'Gagal mengirim file',
      }));
    } finally {
      fs.closeSync(fd);
    }
  }

  private handleIncomingFileChunk(chunk: { transferId: string; offset: number; payload: Uint8Array }) {
    const inc = this.incomingStreams.get(chunk.transferId);
    if (!inc) return;
    fs.writeSync(inc.fd, chunk.payload, 0, chunk.payload.byteLength, chunk.offset);
    inc.bytesReceived = Math.max(inc.bytesReceived, chunk.offset + chunk.payload.byteLength);
    this.updateTransfer(chunk.transferId, (t) => ({ ...t, bytesTransferred: inc.bytesReceived }));
  }

  private async finalizeIncomingFile(transferId: string) {
    const inc = this.incomingStreams.get(transferId);
    if (!inc) return;
    this.incomingStreams.delete(transferId);
    try {
      fs.fsyncSync(inc.fd);
      fs.closeSync(inc.fd);
      this.updateTransfer(transferId, (t) => ({ ...t, status: 'verifying' }));
      const computed = await computeFileSha256(inc.tempPath);
      const ok = computed.toLowerCase() === inc.expectedSha256.toLowerCase();
      if (ok) {
        fs.renameSync(inc.tempPath, inc.finalPath);
        this.updateTransfer(transferId, (t) => ({
          ...t,
          status: 'completed',
          bytesTransferred: inc.sizeBytes,
          savedPath: inc.finalPath,
        }));
      } else {
        fs.unlinkSync(inc.tempPath);
        this.updateTransfer(transferId, (t) => ({
          ...t,
          status: 'failed',
          errorMessage: 'Checksum SHA-256 tidak cocok (file korup).',
        }));
      }
      this.sendFileControl('file_verify_result', { transferId, ok, computedSha256: computed });
    } catch (err) {
      this.updateTransfer(transferId, (t) => ({
        ...t,
        status: 'failed',
        errorMessage: err instanceof Error ? err.message : 'Gagal menyimpan file',
      }));
    }
  }

  private startPing() {
    this.stopPing();
    this.pingSeq = 0;
    this.pingTimer = setInterval(() => {
      if (this.controlWs?.readyState === WebSocket.OPEN) {
        this.pingSeq += 1;
        this.sendControl('ping', { seq: this.pingSeq, sentAtMs: Date.now() });
      }
    }, 3000);
  }

  private stopPing() {
    if (this.pingTimer) {
      clearInterval(this.pingTimer);
      this.pingTimer = null;
    }
  }

  private sendControl(type: string, payload: Record<string, unknown>) {
    if (this.controlWs?.readyState === WebSocket.OPEN) {
      this.controlWs.send(JSON.stringify(createEnvelope(type, payload)));
    }
  }

  private sendFileControl(type: string, payload: Record<string, unknown>) {
    if (this.fileWs?.readyState === WebSocket.OPEN) {
      this.fileWs.send(JSON.stringify(createEnvelope(type, payload)));
    }
  }

  private upsertTransfer(rec: TransferUiRecord) {
    const rest = this.snapshot.transfers.filter((t) => t.transferId !== rec.transferId);
    this.updateSnapshot({ ...this.snapshot, transfers: [rec, ...rest] });
  }

  private updateTransfer(transferId: string, fn: (t: TransferUiRecord) => TransferUiRecord) {
    this.updateSnapshot({
      ...this.snapshot,
      transfers: this.snapshot.transfers.map((t) => (t.transferId === transferId ? fn(t) : t)),
    });
  }

  private updateSnapshot(next: SessionSnapshot) {
    this.snapshot = next;
    this.onSnapshot(next);
  }

  private createIdleSnapshot(): SessionSnapshot {
    return {
      status: 'idle',
      targetIp: '',
      targetPort: 47800,
      hostUuid: '',
      hostId: '',
      hostName: '',
      hostPlatform: 'android',
      monitors: [],
      activeMonitorIndex: 0,
      privacyScreen: false,
      inputLocked: false,
      cameraFacing: 'back',
      torchEnabled: false,
      micEnabled: true,
      mediaSource: 'screen',
      batteryPercent: -1,
      batteryCharging: false,
      remoteLocation: null,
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
      statusText: 'Pilih perangkat di LAN atau masukkan IP/ID HP Android.',
      errorText: null,
      transfers: [],
      pendingIncomingOffer: null,
    };
  }
}

function computeFileSha256(filePath: string): Promise<string> {
  return new Promise((resolve, reject) => {
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(filePath);
    stream.on('data', (chunk) => hash.update(chunk));
    stream.on('end', () => resolve(hash.digest('hex')));
    stream.on('error', reject);
  });
}

function resolveUniquePath(dir: string, fileName: string): string {
  let candidate = path.join(dir, fileName);
  if (!fs.existsSync(candidate)) return candidate;
  const ext = path.extname(fileName);
  const stem = path.basename(fileName, ext);
  let i = 1;
  while (fs.existsSync(candidate)) {
    candidate = path.join(dir, `${stem}_(${i})${ext}`);
    i += 1;
  }
  return candidate;
}
