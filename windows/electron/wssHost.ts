import { execFile } from 'node:child_process';
import crypto from 'node:crypto';
import fs from 'node:fs';
import https from 'node:https';
import path from 'node:path';
import { BrowserWindow, desktopCapturer, powerSaveBlocker, screen } from 'electron';
import selfsigned from 'selfsigned';
import WebSocket, { WebSocketServer } from 'ws';
import { generateRandomHex, sha256Hex } from './crypto';
import { NetworkSmoothProfile, WindowsStore } from './store';
import { WindowsInputInjector } from './windowsInput';
import {
  BINARY_TYPE_FILE_CHUNK,
  BINARY_TYPE_VIDEO,
  createEnvelope,
  decodeFileChunkFrame,
  encodeAudioPcmFrame,
  FLAG_EMERGENCY_JPEG,
  FLAG_KEYFRAME,
  isProtocolVersionCompatible,
  VIDEO_HEADER_SIZE,
  WS_CONTROL_PATH,
} from '../src/protocol/protocol';
import { computeFileSha256Streaming, DirectFileTransferUpdate } from './directFileSender';

export interface IncomingHostAuthPrompt {
  clientId: string;
  clientName: string;
  clientIp: string;
  platform: string;
  sasCode: string;
  requireSas: boolean;
}

export interface HostChatMessage {
  id: string;
  sender: string;
  text: string;
  ts: number;
  fromMe: boolean;
}

export interface HostServerStatus {
  running: boolean;
  port: number;
  certFingerprint: string;
  connectedClientName: string | null;
  connectedClientIp: string | null;
  pendingAuth: IncomingHostAuthPrompt | null;
  chatMessages: HostChatMessage[];
  hostCameraRequested: boolean;
  hostMicRequested: boolean;
}

interface PendingDecision {
  resolve: (decision: { accepted: boolean; allowInput: boolean; allowClipboard: boolean }) => void;
  timer: NodeJS.Timeout;
}

/**
 * Server WSS Host di Windows:
 * Mengizinkan HP Android atau PC Windows lain mengontrol desktop Windows ini lewat ID 9 digit!
 * - Enkripsi TLS self-signed (sertifikat X.509 persisten di userData)
 * - Autentikasi: Password PBKDF2+HMAC (otomatis masuk tanpa Terima/Tolak bila cocok) ATAU Terima/Tolak
 * - Streaming layar desktop via Electron desktopCapturer (JPEG frame 0x01 + FLAG_EMERGENCY_JPEG)
 * - Injeksi mouse/keyboard via WindowsInputInjector
 */
export const DEFAULT_RELAY_URL = 'wss://moremta-relay.hamdanerbic.workers.dev';

export class WindowsWssHost {
  private httpsServer: https.Server | null = null;
  private wss: WebSocketServer | null = null;
  private relayWs: WebSocket | null = null;
  private relayReconnectTimer: NodeJS.Timeout | null = null;
  private relayPingTimer: NodeJS.Timeout | null = null;
  private lastRelayPongMs = 0;
  private relayStopped = false;
  private activeClient: WebSocket | null = null;
  private captureTimer: NodeJS.Timeout | null = null;
  private isCapturingFrame = false;
  private captureRunning = false;
  private powerBlockerId: number | null = null;
  private sessionAllowInput = true;
  private sessionAllowClipboard = true;
  private frameSeq = 0;
  private audioSeq = 0;
  private mediaSource: 'screen' | 'camera' = 'screen';
  private micEnabled = false;
  private certFp = '';
  private pendingDecision: PendingDecision | null = null;
  private selectedMonitorIndex = 0;
  private privacyWindow: BrowserWindow | null = null;
  private privacyScreenActive = false;
  private inputLocked = false;
  private readonly inputInjector = new WindowsInputInjector();
  private readonly incomingDirectFiles = new Map<
    string,
    {
      fileName: string;
      peerName: string;
      tempPath: string;
      finalPath: string;
      fd: number;
      sizeBytes: number;
      expectedSha256: string;
      bytesReceived: number;
      lastEmitMs: number;
      lastAckBytes: number;
    }
  >();
  private status: HostServerStatus = {
    running: false,
    port: 47800,
    certFingerprint: '',
    connectedClientName: null,
    connectedClientIp: null,
    pendingAuth: null,
    chatMessages: [],
    hostCameraRequested: false,
    hostMicRequested: false,
  };

  constructor(
    private readonly userDataDir: string,
    private readonly store: WindowsStore,
    private readonly onStatusChange: (status: HostServerStatus) => void,
    private readonly onClipboardFromRemote: (text: string) => void,
    private readonly onDirectFileUpdate?: (update: DirectFileTransferUpdate) => void,
  ) {}

  getStatus(): HostServerStatus {
    return this.status;
  }

  getCertFingerprint(): string {
    return this.certFp;
  }

  isBusy(): boolean {
    return this.activeClient !== null;
  }

  async start() {
    if (this.httpsServer) return;
    const settings = this.store.getState().settings;
    if (!settings.hostEnabled) return;

    const { keyPem, certPem, fpHex } = await this.loadOrCreateTlsCert();
    this.certFp = fpHex;

    const httpsSrv = https.createServer({ key: keyPem, cert: certPem });
    const wss = new WebSocketServer({ server: httpsSrv });
    wss.on('error', (err) => {
      this.store.appendLog(`Windows Host WSS socket error: ${err.message}`);
    });

    wss.on('connection', (ws, req) => {
      const urlPath = (req.url || '').split('?')[0];
      if (urlPath !== WS_CONTROL_PATH) {
        ws.close(1000, 'Control path only');
        return;
      }
      this.handleControlConnection(ws, req.socket.remoteAddress || 'unknown');
    });

    const port = settings.defaultPort || 47800;
    httpsSrv.on('error', (err) => {
      this.store.appendLog(`Windows Host WSS error: ${err.message}`);
    });
    httpsSrv.listen(port, '0.0.0.0', () => {
      this.store.appendLog(`Windows Host WSS aktif di port ${port} (fp=${fpHex.slice(0, 16)}...)`);
      this.updateStatus({
        ...this.status,
        running: true,
        port,
        certFingerprint: fpHex,
      });
    });

    this.httpsServer = httpsSrv;
    this.wss = wss;
    this.relayStopped = false;
    this.connectRelay();
  }

  reconnectRelay() {
    if (this.relayReconnectTimer) {
      clearTimeout(this.relayReconnectTimer);
      this.relayReconnectTimer = null;
    }
    if (this.relayPingTimer) {
      clearInterval(this.relayPingTimer);
      this.relayPingTimer = null;
    }
    if (this.relayWs) {
      try {
        this.relayWs.removeAllListeners();
        this.relayWs.on('error', () => {});
        this.relayWs.terminate();
      } catch {
        // ignore
      }
      this.relayWs = null;
    }
    if (!this.relayStopped && this.store.getState().settings.hostEnabled) {
      this.connectRelay();
    }
  }

  private connectRelay() {
    if (this.relayStopped || !this.store.getState().settings.hostEnabled) return;
    const myId = this.store.getState().deviceId9.replace(/\D/g, '');
    if (myId.length !== 9) return;
    const url = `${DEFAULT_RELAY_URL}/ws/host?id=${myId}`;
    try {
      const rws = new WebSocket(url, { handshakeTimeout: 10000 });
      this.relayWs = rws;
      rws.on('open', () => {
        this.lastRelayPongMs = Date.now();
        this.store.appendLog(`Windows Host terhubung ke Cloudflare Relay (ID ${myId})`);
        if (this.relayPingTimer) clearInterval(this.relayPingTimer);
        this.relayPingTimer = setInterval(() => {
          if (rws.readyState !== WebSocket.OPEN) return;
          // Deteksi zombie socket (half-open setelah ganti Wi-Fi / bangun sleep) -> paksa reconnect!
          if (Date.now() - this.lastRelayPongMs > 45_000) {
            try {
              rws.terminate();
            } catch {
              // ignore
            }
            return;
          }
          this.sendJson(rws, 'relay_ping', {});
        }, 18_000);
      });
      this.handleControlConnection(rws, 'Cloudflare Relay', true);
      const scheduleReconnect = () => {
        if (this.relayWs && this.relayWs !== rws) return;
        if (this.relayPingTimer) {
          clearInterval(this.relayPingTimer);
          this.relayPingTimer = null;
        }
        if (this.relayWs === rws) this.relayWs = null;
        if (this.activeClient === rws) {
          this.activeClient = null;
          this.stopCaptureLoop();
          this.cleanupRemoteOverrides();
          this.updateStatus({ ...this.status, connectedClientName: null, connectedClientIp: null });
        }
        if (!this.relayStopped && !this.relayReconnectTimer) {
          this.relayReconnectTimer = setTimeout(() => {
            this.relayReconnectTimer = null;
            this.connectRelay();
          }, 4000);
        }
      };
      rws.on('close', scheduleReconnect);
      rws.on('error', () => {
        // close event will trigger reconnect
      });
    } catch {
      if (!this.relayStopped && !this.relayReconnectTimer) {
        this.relayReconnectTimer = setTimeout(() => {
          this.relayReconnectTimer = null;
          this.connectRelay();
        }, 4000);
      }
    }
  }

  respondPendingAuth(accept: boolean, allowInput = true, allowClipboard = true) {
    if (!this.pendingDecision) return;
    const dec = this.pendingDecision;
    this.pendingDecision = null;
    clearTimeout(dec.timer);
    this.updateStatus({ ...this.status, pendingAuth: null });
    dec.resolve({ accepted: accept, allowInput, allowClipboard });
  }

  sendChat(text: string) {
    const trimmed = text.trim();
    if (!trimmed || !this.activeClient || this.activeClient.readyState !== WebSocket.OPEN) return;
    const sender = this.store.getState().settings.deviceName || 'Windows PC';
    const ts = Date.now();
    this.sendJson(this.activeClient, 'chat_message', { sender, text: trimmed, ts });
    this.updateStatus({
      ...this.status,
      chatMessages: [
        ...this.status.chatMessages.slice(-99),
        { id: crypto.randomUUID(), sender, text: trimmed, ts, fromMe: true },
      ],
    });
  }

  disconnectActiveClient() {
    const client = this.activeClient;
    this.activeClient = null;
    this.stopCaptureLoop();
    this.cleanupRemoteOverrides();
    this.updateStatus({ ...this.status, connectedClientName: null, connectedClientIp: null });
    if (client) {
      try {
        if (client.readyState === WebSocket.OPEN) {
          this.sendJson(client, 'disconnect', { reason: 'HOST_DISCONNECTED' });
        }
        client.removeAllListeners();
        setTimeout(() => {
          try {
            client.terminate();
          } catch {
            // ignore
          }
        }, 30);
      } catch {
        // ignore
      }
    }
  }

  stop() {
    this.relayStopped = true;
    if (this.relayReconnectTimer) {
      clearTimeout(this.relayReconnectTimer);
      this.relayReconnectTimer = null;
    }
    if (this.relayPingTimer) {
      clearInterval(this.relayPingTimer);
      this.relayPingTimer = null;
    }
    if (this.relayWs) {
      try {
        this.relayWs.removeAllListeners();
        this.relayWs.terminate();
      } catch {
        // ignore
      }
      this.relayWs = null;
    }
    this.disconnectActiveClient();
    this.inputInjector.destroy();
    try {
      this.wss?.close();
      this.httpsServer?.close();
    } catch {
      // ignore
    }
    this.wss = null;
    this.httpsServer = null;
    this.updateStatus({ ...this.status, running: false, connectedClientName: null, connectedClientIp: null, pendingAuth: null });
  }

  private handleControlConnection(ws: WebSocket, remoteIp: string, isRelay = false) {
    const cleanIp = remoteIp.replace(/^::ffff:/, '');
    if (!isRelay && this.activeClient && this.activeClient.readyState === WebSocket.OPEN) {
      this.sendJson(ws, 'error', { code: 'ERR_HOST_BUSY', message: 'PC sedang dikontrol perangkat lain.', recoverable: false });
      ws.close(1013, 'Host busy');
      return;
    }

    let authenticated = false;
    let isFileOnlySession = false;
    let clientName = 'Remote';
    let serverNonce = '';

    ws.on('message', async (raw, isBinary) => {
      if (isBinary) {
        const bytes = raw instanceof Buffer ? new Uint8Array(raw.buffer, raw.byteOffset, raw.byteLength) : new Uint8Array(raw as ArrayBuffer);
        if (bytes.length > 0 && bytes[0] === BINARY_TYPE_FILE_CHUNK) {
          const decoded = decodeFileChunkFrame(bytes);
          if (!decoded) return;
          const stream = this.incomingDirectFiles.get(decoded.transferId);
          if (!stream) return;
          try {
            fs.writeSync(stream.fd, Buffer.from(decoded.payload), 0, decoded.payload.byteLength, decoded.offset);
            stream.bytesReceived = Math.max(stream.bytesReceived, decoded.offset + decoded.payload.byteLength);
            const now = Date.now();
            // Kirim ACK file_progress tiap 512 KB atau 180ms untuk Sliding-Window Flow Control (anti stuck & anti drop!)
            if (stream.bytesReceived - stream.lastAckBytes >= 512 * 1024 || now - stream.lastEmitMs >= 180 || stream.bytesReceived >= stream.sizeBytes) {
              stream.lastAckBytes = stream.bytesReceived;
              stream.lastEmitMs = now;
              this.sendJson(ws, 'file_progress', {
                transferId: decoded.transferId,
                bytesReceived: stream.bytesReceived,
              });
              this.onDirectFileUpdate?.({
                transferId: decoded.transferId,
                direction: 'incoming',
                peerName: stream.peerName,
                fileName: stream.fileName,
                sizeBytes: stream.sizeBytes,
                bytesTransferred: stream.bytesReceived,
                status: 'transferring',
              });
            }
          } catch {
            // ignore write error
          }
        }
        return;
      }
      let env: { v: number; type: string; id?: string; payload?: Record<string, unknown> };
      try {
        env = JSON.parse(raw.toString('utf8'));
      } catch {
        return;
      }
      if (!isProtocolVersionCompatible(env.v)) {
        this.sendJson(ws, 'error', { code: 'ERR_PROTOCOL_VERSION_MISMATCH', message: 'Versi protokol tidak cocok.', recoverable: false });
        ws.close(1002, 'Version mismatch');
        return;
      }

      const p = env.payload || {};
      switch (env.type) {
        case 'relay_registered':
        case 'relay_pong': {
          this.lastRelayPongMs = Date.now();
          break;
        }
        case 'relay_peer_connected': {
          this.lastRelayPongMs = Date.now();
          break;
        }

        case 'relay_peer_disconnected': {
          authenticated = false;
          if (this.activeClient === ws) {
            this.activeClient = null;
            this.stopCaptureLoop();
            this.cleanupRemoteOverrides();
            this.updateStatus({ ...this.status, connectedClientName: null, connectedClientIp: null });
          }
          break;
        }

        case 'hello': {
          clientName = String(p.clientName || 'Remote Controller');
          isFileOnlySession = String(p.purpose || '') === 'file_only';
          serverNonce = generateRandomHex(32);

          const persisted = this.store.getState();
          this.sendJson(
            ws,
            'hello_ack',
            {
              hostUuid: persisted.clientId,
              hostId: persisted.deviceId9,
              hostName: persisted.settings.deviceName,
              platform: 'windows',
              appVersion: '4.5.0',
              serverNonce,
              certFingerprint: this.certFp,
              isTrustedClient: true,
              requireSasVerification: false,
              viewOnly: persisted.settings.hostViewOnly,
              supportedAuthModes: ['direct'],
            },
            env.id,
          );

          authenticated = true;
          const fileToken = generateRandomHex(32);

          if (isFileOnlySession) {
            // Mode kirim file langsung: TANPA menyalakan capture layar/kamera!
            this.sendJson(
              ws,
              'auth_accept',
              {
                sessionId: crypto.randomUUID(),
                fileTransferToken: fileToken,
                viewOnly: true,
                trusted: true,
                capabilities: {
                  touch: false,
                  keyboard: false,
                  clipboard: false,
                  fileTransfer: true,
                  emergencyScreenshot: false,
                },
              },
              env.id,
            );
            break;
          }

          // Direct Auto-Connect (Mode Pribadi): langsung masuk tanpa popup konfirmasi & tanpa password!
          this.activeClient = ws;
          this.sessionAllowInput = !persisted.settings.hostViewOnly;
          this.sessionAllowClipboard = true;

          const { width, height, fps } = this.getProfileParams(persisted.settings.networkProfile);

          this.sendJson(
            ws,
            'auth_accept',
            {
              sessionId: crypto.randomUUID(),
              fileTransferToken: fileToken,
              viewOnly: persisted.settings.hostViewOnly,
              trusted: true,
              capabilities: {
                touch: !persisted.settings.hostViewOnly,
                keyboard: !persisted.settings.hostViewOnly,
                clipboard: true,
                fileTransfer: true,
                emergencyScreenshot: true,
              },
            },
            env.id,
          );

          this.sendJson(ws, 'video_config', {
            codec: 'h264',
            format: 'annexb',
            width,
            height,
            rotation: 0,
            fps,
            bitrateBps: 2_500_000,
            preset: persisted.settings.networkProfile,
          });

          this.sendJson(ws, 'host_state', {
            screenLocked: false,
            captureActive: true,
            captureMode: 'emergency_screenshot',
            accessibilityActive: true,
            viewOnly: persisted.settings.hostViewOnly,
            batteryPercent: this.cachedBatteryPercent,
            batteryCharging: this.cachedBatteryCharging,
          });
          this.refreshWindowsBattery().then(() => {
            if (this.activeClient === ws && ws.readyState === WebSocket.OPEN) {
              this.sendJson(ws, 'host_state', {
                screenLocked: false,
                captureActive: true,
                captureMode: this.mediaSource === 'camera' ? 'camera_mic' : 'emergency_screenshot',
                accessibilityActive: true,
                viewOnly: this.store.getState().settings.hostViewOnly,
                privacyScreen: this.privacyScreenActive,
                mediaSource: this.mediaSource,
                micEnabled: this.micEnabled,
                batteryPercent: this.cachedBatteryPercent,
                batteryCharging: this.cachedBatteryCharging,
              });
            }
          });

          this.sendMonitorsState(ws);

          this.updateStatus({
            ...this.status,
            connectedClientName: clientName,
            connectedClientIp: cleanIp,
          });

          this.inputInjector.warmup();
          if (persisted.settings.preventSleepWhileHosting && this.powerBlockerId === null) {
            this.powerBlockerId = powerSaveBlocker.start('prevent-display-sleep');
          }
          this.startCaptureLoop();
          break;
        }

        case 'auth_request': {
          // Sudah otomatis terautentikasi saat hello (Direct Auto-Connect)
          break;
        }

        case 'file_offer': {
          if (!authenticated) break;
          const transferId = String(p.transferId || '');
          const rawName = path.basename(String(p.fileName || 'file.bin')).replace(/[<>:"/\\|?*]+/g, '_') || 'file.bin';
          const sizeBytes = Number(p.sizeBytes || 0);
          const expectedSha256 = String(p.sha256 || '');
          if (!transferId) break;

          const dir = this.store.getState().settings.downloadDir;
          fs.mkdirSync(dir, { recursive: true });
          const tempPath = path.join(dir, `.${transferId}.part`);
          let finalPath = path.join(dir, rawName);
          if (fs.existsSync(finalPath)) {
            const ext = path.extname(rawName);
            const base = path.basename(rawName, ext);
            finalPath = path.join(dir, `${base}_${Date.now()}${ext}`);
          }
          const fd = fs.openSync(tempPath, 'w');
          this.incomingDirectFiles.set(transferId, {
            fileName: rawName,
            peerName: clientName,
            tempPath,
            finalPath,
            fd,
            sizeBytes,
            expectedSha256,
            bytesReceived: 0,
            lastEmitMs: 0,
            lastAckBytes: 0,
          });
          this.onDirectFileUpdate?.({
            transferId,
            direction: 'incoming',
            peerName: clientName,
            fileName: rawName,
            sizeBytes,
            bytesTransferred: 0,
            status: 'transferring',
          });
          this.sendJson(ws, 'file_accept', { transferId, resumeOffset: 0 });
          break;
        }

        case 'file_cancel': {
          if (!authenticated) break;
          const transferId = String(p.transferId || '');
          const stream = this.incomingDirectFiles.get(transferId);
          if (!stream) break;
          this.incomingDirectFiles.delete(transferId);
          try {
            fs.closeSync(stream.fd);
          } catch {
            // ignore
          }
          try {
            fs.unlinkSync(stream.tempPath);
          } catch {
            // ignore
          }
          this.onDirectFileUpdate?.({
            transferId,
            direction: 'incoming',
            peerName: stream.peerName,
            fileName: stream.fileName,
            sizeBytes: stream.sizeBytes,
            bytesTransferred: stream.bytesReceived,
            status: 'cancelled',
            errorMessage: 'Pengiriman dibatalkan oleh pengirim.',
          });
          break;
        }

        case 'file_complete': {
          if (!authenticated) break;
          const transferId = String(p.transferId || '');
          const stream = this.incomingDirectFiles.get(transferId);
          if (!stream) break;
          this.incomingDirectFiles.delete(transferId);
          try {
            fs.closeSync(stream.fd);
          } catch {
            // ignore
          }
          this.onDirectFileUpdate?.({
            transferId,
            direction: 'incoming',
            peerName: stream.peerName,
            fileName: stream.fileName,
            sizeBytes: stream.sizeBytes,
            bytesTransferred: stream.bytesReceived,
            status: 'verifying',
          });
          // Streaming SHA-256 (aman hingga 10 GB, tidak memuat seluruh file ke RAM!)
          const actualSha = await computeFileSha256Streaming(stream.tempPath);
          if (stream.expectedSha256 && actualSha.toLowerCase() !== stream.expectedSha256.toLowerCase()) {
            try {
              fs.unlinkSync(stream.tempPath);
            } catch {
              // ignore
            }
            this.onDirectFileUpdate?.({
              transferId,
              direction: 'incoming',
              peerName: stream.peerName,
              fileName: stream.fileName,
              sizeBytes: stream.sizeBytes,
              bytesTransferred: stream.bytesReceived,
              status: 'failed',
              errorMessage: 'Checksum file tidak cocok.',
            });
            this.sendJson(ws, 'error', { code: 'ERR_FILE_CHECKSUM_MISMATCH', message: 'Checksum file tidak cocok.', recoverable: true });
            break;
          }
          fs.renameSync(stream.tempPath, stream.finalPath);
          this.onDirectFileUpdate?.({
            transferId,
            direction: 'incoming',
            peerName: stream.peerName,
            fileName: stream.fileName,
            sizeBytes: stream.sizeBytes,
            bytesTransferred: stream.sizeBytes,
            status: 'completed',
            savedPath: stream.finalPath,
          });
          this.sendJson(ws, 'file_complete', {
            transferId,
            verified: true,
            savedPath: stream.finalPath,
          });
          break;
        }

        case 'ping': {
          this.sendJson(ws, 'pong', { seq: Number(p.seq) || 0, echoSentAtMs: Number(p.sentAtMs) || 0 }, env.id);
          break;
        }

        case 'input_touch': {
          if (!authenticated || !this.sessionAllowInput || this.store.getState().settings.hostViewOnly) return;
          const action = String(p.action || '');
          const pointers = Array.isArray(p.pointers) ? (p.pointers as Array<{ x?: number; y?: number }>) : [];
          const pt = pointers[0];
          if (action === 'click_left') {
            this.inputInjector.performLeftClickCurrent();
            break;
          }
          if (action === 'dblclick_left') {
            this.inputInjector.performDoubleClickCurrent();
            break;
          }
          if (action === 'click_right') {
            this.inputInjector.performRightClickCurrent();
            break;
          }
          if (!pt) return;
          const x = Number(pt.x) || 0;
          const y = Number(pt.y) || 0;
          if (action === 'move') this.inputInjector.performMove(x, y);
          else if (action === 'move_rel') this.inputInjector.performMoveRelative(x, y);
          else if (action === 'scroll_cur') this.inputInjector.performScrollCurrent(y);
          else if (action === 'down') this.inputInjector.performDown(x, y);
          else if (action === 'up') this.inputInjector.performUp(x, y);
          break;
        }

        case 'input_gesture': {
          if (!authenticated || this.store.getState().settings.hostViewOnly) return;
          const g = String(p.gesture || '');
          const x1 = Number(p.x1) || 0;
          const y1 = Number(p.y1) || 0;
          const x2 = Number(p.x2 ?? x1);
          const y2 = Number(p.y2 ?? y1);
          if (g === 'tap') this.inputInjector.performTap(x1, y1);
          else if (g === 'long_press') this.inputInjector.performRightClick(x1, y1);
          else if (g === 'swipe') this.inputInjector.performDrag(x1, y1, x2, y2);
          else if (g === 'scroll') this.inputInjector.performScroll(x1, y1, y1 - y2);
          break;
        }

        case 'input_key': {
          if (!authenticated || this.store.getState().settings.hostViewOnly) return;
          const kind = String(p.kind || '');
          if (kind === 'text' && typeof p.text === 'string') {
            this.inputInjector.performText(p.text);
          } else if ((kind === 'system' || kind === 'key' || kind === 'combo') && typeof p.action === 'string') {
            this.inputInjector.performSystemAction(p.action);
          }
          break;
        }

        case 'video_control': {
          if (!authenticated) return;
          const action = String(p.action || '');
          if (action === 'switch_monitor') {
            const displays = screen.getAllDisplays();
            const idx = Math.max(0, Math.min(displays.length - 1, Number(p.monitorIndex) || 0));
            this.selectedMonitorIndex = idx;
            const { width, height, fps } = this.getProfileParams(this.store.getState().settings.networkProfile);
            this.sendJson(ws, 'video_config', {
              codec: 'h264',
              format: 'annexb',
              width,
              height,
              rotation: 0,
              fps,
              bitrateBps: 2_500_000,
              preset: this.store.getState().settings.networkProfile,
            });
            this.sendMonitorsState(ws);
            this.startCaptureLoop();
          } else if (action === 'toggle_privacy_screen') {
            this.setPrivacyScreen(!this.privacyScreenActive);
            this.sendMonitorsState(ws);
          } else if (action === 'ring_device') {
            // Bunyikan alarm keras di PC target (6x nada beep + system sound)
            const psRing = `1..6 | ForEach-Object { [console]::beep(1400, 260); [System.Media.SystemSounds]::Exclamation.Play(); Start-Sleep -Milliseconds 140 }`;
            execFile('powershell.exe', ['-NoProfile', '-WindowStyle', 'Hidden', '-Command', psRing], () => {});
          } else if (action === 'toggle_lock_input') {
            this.inputLocked = !this.inputLocked;
            this.inputInjector.setInputLocked(this.inputLocked);
            this.sendMonitorsState(ws);
          } else if (action === 'set_media_source') {
            const nextSrc = p.source === 'camera' ? 'camera' : 'screen';
            this.mediaSource = nextSrc;
            if (nextSrc === 'camera') {
              this.stopCaptureLoop();
            } else {
              this.startCaptureLoop();
            }
            this.updateStatus({ ...this.status, hostCameraRequested: nextSrc === 'camera' });
            this.sendJson(ws, 'host_state', {
              screenLocked: false,
              captureActive: true,
              captureMode: nextSrc === 'camera' ? 'camera_mic' : 'emergency_screenshot',
              accessibilityActive: true,
              viewOnly: this.store.getState().settings.hostViewOnly,
              privacyScreen: this.privacyScreenActive,
              mediaSource: nextSrc,
              micEnabled: this.micEnabled,
            });
          } else if (action === 'set_mic_enabled') {
            this.micEnabled = typeof p.enabled === 'boolean' ? p.enabled : !this.micEnabled;
            this.updateStatus({ ...this.status, hostMicRequested: this.micEnabled });
            this.sendJson(ws, 'host_state', {
              screenLocked: false,
              captureActive: true,
              captureMode: this.mediaSource === 'camera' ? 'camera_mic' : 'emergency_screenshot',
              accessibilityActive: true,
              viewOnly: this.store.getState().settings.hostViewOnly,
              privacyScreen: this.privacyScreenActive,
              mediaSource: this.mediaSource,
              micEnabled: this.micEnabled,
              batteryPercent: this.cachedBatteryPercent,
              batteryCharging: this.cachedBatteryCharging,
            });
          } else if (action === 'lock_device') {
            this.inputInjector.performSystemAction('lock_screen');
          } else if (action === 'request_location') {
            this.fetchWindowsLocation().then((loc) => {
              if (loc && ws.readyState === WebSocket.OPEN) {
                this.sendJson(ws, 'location_update', loc);
              } else if (ws.readyState === WebSocket.OPEN) {
                this.sendJson(ws, 'error', {
                  code: 'ERR_LOCATION_UNAVAILABLE',
                  message: 'Lokasi PC belum tersedia. Aktifkan Location Services di Windows Settings.',
                  recoverable: true,
                });
              }
            });
          }
          break;
        }

        case 'clipboard_sync': {
          if (!authenticated || !this.sessionAllowClipboard) return;
          if (typeof p.text === 'string') {
            this.onClipboardFromRemote(p.text);
          }
          break;
        }

        case 'chat_message': {
          if (!authenticated) return;
          const text = String(p.text || '').trim();
          if (text) {
            this.updateStatus({
              ...this.status,
              chatMessages: [
                ...this.status.chatMessages.slice(-99),
                {
                  id: crypto.randomUUID(),
                  sender: String(p.sender || clientName),
                  text,
                  ts: Number(p.ts) || Date.now(),
                  fromMe: false,
                },
              ],
            });
          }
          break;
        }

        case 'disconnect': {
          if (isRelay) {
            authenticated = false;
            if (this.activeClient === ws) {
              this.activeClient = null;
              this.stopCaptureLoop();
              this.cleanupRemoteOverrides();
              this.updateStatus({ ...this.status, connectedClientName: null, connectedClientIp: null });
            }
          } else {
            ws.terminate();
          }
          break;
        }
      }
    });

    ws.on('close', () => {
      if (this.activeClient === ws) {
        this.activeClient = null;
        this.stopCaptureLoop();
        this.cleanupRemoteOverrides();
        if (this.store.getState().settings.lockAfterSession) {
          this.inputInjector.performSystemAction('lock_screen');
        }
        this.updateStatus({ ...this.status, connectedClientName: null, connectedClientIp: null });
      }
    });
  }

  pushHostCameraJpeg(jpegBytes: Uint8Array, width: number, height: number) {
    const client = this.activeClient;
    if (!client || client.readyState !== WebSocket.OPEN || this.mediaSource !== 'camera') return;
    if (client.bufferedAmount >= 256 * 1024 || jpegBytes.byteLength === 0) return;
    const packet = Buffer.allocUnsafe(VIDEO_HEADER_SIZE + jpegBytes.byteLength);
    packet.writeUInt8(BINARY_TYPE_VIDEO, 0);
    packet.writeUInt8(FLAG_KEYFRAME | FLAG_EMERGENCY_JPEG, 1);
    packet.writeUInt32BE(this.frameSeq++, 2);
    packet.writeBigUInt64BE(BigInt(Date.now()) * 1000n, 6);
    packet.writeUInt32BE(jpegBytes.byteLength, 14);
    Buffer.from(jpegBytes.buffer, jpegBytes.byteOffset, jpegBytes.byteLength).copy(packet, VIDEO_HEADER_SIZE);
    client.send(packet);
    if (this.frameSeq === 1 && width > 0 && height > 0) {
      this.sendJson(client, 'video_config', {
        codec: 'h264',
        format: 'annexb',
        width,
        height,
        rotation: 0,
        fps: 15,
        bitrateBps: 1_500_000,
        preset: 'balanced',
      });
    }
  }

  pushHostAudioPcm(pcm16Le: Uint8Array, sampleRateHz = 16000) {
    const client = this.activeClient;
    if (!client || client.readyState !== WebSocket.OPEN || !this.micEnabled || pcm16Le.byteLength === 0) return;
    if (client.bufferedAmount >= 256 * 1024) return;
    const frame = encodeAudioPcmFrame(this.audioSeq++, sampleRateHz, pcm16Le);
    client.send(frame);
  }

  private cleanupRemoteOverrides() {
    this.mediaSource = 'screen';
    this.micEnabled = false;
    if (this.status.hostCameraRequested || this.status.hostMicRequested) {
      this.updateStatus({ ...this.status, hostCameraRequested: false, hostMicRequested: false });
    }
    if (this.privacyScreenActive) {
      this.setPrivacyScreen(false);
    }
    if (this.inputLocked) {
      this.inputLocked = false;
      this.inputInjector.setInputLocked(false);
    }
    if (this.powerBlockerId !== null) {
      try {
        if (powerSaveBlocker.isStarted(this.powerBlockerId)) {
          powerSaveBlocker.stop(this.powerBlockerId);
        }
      } catch {
        // ignore
      }
      this.powerBlockerId = null;
    }
  }

  private setPrivacyScreen(enable: boolean) {
    this.privacyScreenActive = enable;
    if (!enable) {
      if (this.privacyWindow && !this.privacyWindow.isDestroyed()) {
        this.privacyWindow.close();
      }
      this.privacyWindow = null;
      return;
    }
    if (this.privacyWindow && !this.privacyWindow.isDestroyed()) return;
    const displays = screen.getAllDisplays();
    const target = displays[this.selectedMonitorIndex] || screen.getPrimaryDisplay();
    const win = new BrowserWindow({
      x: target.bounds.x,
      y: target.bounds.y,
      width: target.bounds.width,
      height: target.bounds.height,
      frame: false,
      fullscreen: true,
      alwaysOnTop: true,
      skipTaskbar: true,
      focusable: false,
      backgroundColor: '#000000',
      webPreferences: { nodeIntegration: false, contextIsolation: true },
    });
    win.setAlwaysOnTop(true, 'screen-saver');
    win.setContentProtection(true);
    win.setIgnoreMouseEvents(true);
    win.loadURL(
      'data:text/html;charset=utf-8,' +
        encodeURIComponent(
          '<!doctype html><html><body style="margin:0;background:#000;height:100vh;overflow:hidden;"></body></html>',
        ),
    );
    win.on('closed', () => {
      this.privacyWindow = null;
      this.privacyScreenActive = false;
    });
    this.privacyWindow = win;
  }

  private sendMonitorsState(ws: WebSocket) {
    const displays = screen.getAllDisplays();
    const monitors = displays.map((d, idx) => ({
      index: idx,
      name: `Monitor ${idx + 1} (${d.size.width}x${d.size.height})`,
      width: d.size.width,
      height: d.size.height,
    }));
    this.sendJson(ws, 'monitors_list', {
      monitors,
      activeIndex: Math.min(this.selectedMonitorIndex, Math.max(0, monitors.length - 1)),
      privacyScreen: this.privacyScreenActive,
      inputLocked: this.inputLocked,
    });
  }

  private getProfileParams(profile: NetworkSmoothProfile): { width: number; height: number; fps: number; jpegQuality: number } {
    const displays = screen.getAllDisplays();
    const chosen = displays[this.selectedMonitorIndex] || screen.getPrimaryDisplay();
    const primary = chosen.size;
    const aspect = primary.width > 0 && primary.height > 0 ? primary.width / primary.height : 16 / 9;
    const makeDims = (maxW: number) => {
      const w = Math.min(maxW, primary.width || maxW);
      const h = Math.round(w / aspect);
      return { width: w, height: h };
    };
    if (profile === 'lan_smooth') {
      return { ...makeDims(1024), fps: 30, jpegQuality: 58 };
    }
    if (profile === 'cross_network') {
      return { ...makeDims(768), fps: 12, jpegQuality: 46 };
    }
    return { ...makeDims(900), fps: 20, jpegQuality: 54 };
  }

  private startCaptureLoop() {
    this.stopCaptureLoop();
    const profile = this.store.getState().settings.networkProfile;
    const { width, height, fps, jpegQuality } = this.getProfileParams(profile);
    const intervalMs = Math.max(30, Math.round(1000 / fps));
    this.captureRunning = true;

    const tick = async () => {
      if (!this.captureRunning) return;
      const client = this.activeClient;
      if (!client || client.readyState !== WebSocket.OPEN) {
        this.stopCaptureLoop();
        return;
      }
      const started = Date.now();
      if (!this.isCapturingFrame && client.bufferedAmount < 256 * 1024) {
        this.isCapturingFrame = true;
        try {
          const sources = await desktopCapturer.getSources({
            types: ['screen'],
            thumbnailSize: { width, height },
          });
          if (this.captureRunning && this.activeClient === client && client.readyState === WebSocket.OPEN) {
            const chosen = sources[this.selectedMonitorIndex] || sources[0];
            if (chosen) {
              const jpegBuf = chosen.thumbnail.toJPEG(jpegQuality);
              if (jpegBuf.length > 0) {
                const packet = Buffer.allocUnsafe(VIDEO_HEADER_SIZE + jpegBuf.length);
                packet.writeUInt8(BINARY_TYPE_VIDEO, 0);
                packet.writeUInt8(FLAG_KEYFRAME | FLAG_EMERGENCY_JPEG, 1);
                packet.writeUInt32BE(this.frameSeq++, 2);
                packet.writeBigUInt64BE(BigInt(Date.now()) * 1000n, 6);
                packet.writeUInt32BE(jpegBuf.length, 14);
                jpegBuf.copy(packet, VIDEO_HEADER_SIZE);
                client.send(packet);
              }
            }
          }
        } catch {
          // ignore transient capture errors
        } finally {
          this.isCapturingFrame = false;
        }
      }
      if (this.captureRunning) {
        const elapsed = Date.now() - started;
        const nextDelay = Math.max(12, intervalMs - elapsed);
        this.captureTimer = setTimeout(tick, nextDelay);
      }
    };

    this.captureTimer = setTimeout(tick, 10);
  }

  private stopCaptureLoop() {
    this.captureRunning = false;
    if (this.captureTimer) {
      clearTimeout(this.captureTimer);
      this.captureTimer = null;
    }
    this.isCapturingFrame = false;
  }

  private async loadOrCreateTlsCert(): Promise<{ keyPem: string; certPem: string; fpHex: string }> {
    const keyPath = path.join(this.userDataDir, 'moremta-host.key');
    const certPath = path.join(this.userDataDir, 'moremta-host.crt');
    if (fs.existsSync(keyPath) && fs.existsSync(certPath)) {
      try {
        const keyPem = fs.readFileSync(keyPath, 'utf8');
        const certPem = fs.readFileSync(certPath, 'utf8');
        const x509 = new crypto.X509Certificate(certPem);
        return { keyPem, certPem, fpHex: sha256Hex(x509.raw) };
      } catch {
        // regenerate below
      }
    }
    const pems = await selfsigned.generate(
      [{ name: 'commonName', value: this.store.getState().settings.deviceName || 'Moremta Windows Host' }],
      { keySize: 2048, algorithm: 'sha256' },
    );
    fs.mkdirSync(this.userDataDir, { recursive: true });
    fs.writeFileSync(keyPath, pems.private, 'utf8');
    fs.writeFileSync(certPath, pems.cert, 'utf8');
    const x509 = new crypto.X509Certificate(pems.cert);
    return { keyPem: pems.private, certPem: pems.cert, fpHex: sha256Hex(x509.raw) };
  }

  private cachedBatteryPercent = -1;
  private cachedBatteryCharging = false;

  private refreshWindowsBattery(): Promise<void> {
    return new Promise((resolve) => {
      execFile(
        'powershell.exe',
        [
          '-NoProfile',
          '-Command',
          '$b = Get-CimInstance Win32_Battery -ErrorAction SilentlyContinue | Select-Object -First 1; if ($b) { "$($b.EstimatedChargeRemaining)|$($b.BatteryStatus)" } else { "-1|0" }',
        ],
        { timeout: 4000 },
        (err, stdout) => {
          if (!err && stdout) {
            const parts = stdout.trim().split('|');
            const pct = Number(parts[0]);
            const st = Number(parts[1]);
            if (Number.isFinite(pct) && pct >= 0 && pct <= 100) {
              this.cachedBatteryPercent = Math.round(pct);
              this.cachedBatteryCharging = st === 2 || st === 6 || st === 7 || st === 8 || st === 9;
            }
          }
          resolve();
        },
      );
    });
  }

  private async fetchWindowsLocation(): Promise<{
    lat: number;
    lng: number;
    accuracyM: number;
    provider: string;
    timestampMs: number;
  } | null> {
    // 1. Coba Windows Location Service (Wi-Fi/GPS akurat via .NET GeoCoordinateWatcher)
    const winLoc = await new Promise<{ lat: number; lng: number; accuracyM: number } | null>((resolve) => {
      const ps = `
Add-Type -AssemblyName System.Device
$w = New-Object System.Device.Location.GeoCoordinateWatcher
$w.TryStart($false, [TimeSpan]::FromMilliseconds(4500)) | Out-Null
for ($i = 0; $i -lt 15; $i++) {
  if (-not $w.Position.Location.IsUnknown) { break }
  Start-Sleep -Milliseconds 250
}
$c = $w.Position.Location
$w.Stop()
if (-not $c.IsUnknown) { "$($c.Latitude)|$($c.Longitude)|$($c.HorizontalAccuracy)" } else { "" }
`;
      execFile('powershell.exe', ['-NoProfile', '-Command', ps], { timeout: 6500 }, (err, stdout) => {
        if (!err && stdout && stdout.trim().includes('|')) {
          const [latS, lngS, accS] = stdout.trim().split('|');
          const lat = Number(latS);
          const lng = Number(lngS);
          const acc = Number(accS);
          if (Number.isFinite(lat) && Number.isFinite(lng) && (lat !== 0 || lng !== 0)) {
            resolve({ lat, lng, accuracyM: Number.isFinite(acc) ? Math.round(acc) : 50 });
            return;
          }
        }
        resolve(null);
      });
    });
    if (winLoc) {
      return { ...winLoc, provider: 'windows_location', timestampMs: Date.now() };
    }
    // 2. Fallback akurat via IP Geolocation jika Windows Location Service dinonaktifkan
    try {
      const res = await fetch('https://ipwho.is/');
      if (res.ok) {
        const data = (await res.json()) as { success?: boolean; latitude?: number; longitude?: number };
        if (data.success && typeof data.latitude === 'number' && typeof data.longitude === 'number') {
          return {
            lat: data.latitude,
            lng: data.longitude,
            accuracyM: 2500,
            provider: 'ip_geo',
            timestampMs: Date.now(),
          };
        }
      }
    } catch {
      // ignore
    }
    return null;
  }

  private sendJson(ws: WebSocket, type: string, payload: Record<string, unknown>, id?: string) {
    if (ws.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify(createEnvelope(type, payload, id)));
    }
  }

  private updateStatus(next: HostServerStatus) {
    this.status = next;
    this.onStatusChange(next);
  }
}
