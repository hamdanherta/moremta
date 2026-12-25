import crypto from 'node:crypto';
import fs from 'node:fs';
import https from 'node:https';
import path from 'node:path';
import { BrowserWindow, desktopCapturer, powerSaveBlocker, screen } from 'electron';
import selfsigned from 'selfsigned';
import WebSocket, { WebSocketServer } from 'ws';
import { computeSasCode, formatSasCode, generateRandomHex, sha256Hex } from './crypto';
import { NetworkSmoothProfile, WindowsStore } from './store';
import { WindowsInputInjector } from './windowsInput';
import {
  BINARY_TYPE_VIDEO,
  createEnvelope,
  FLAG_EMERGENCY_JPEG,
  FLAG_KEYFRAME,
  isProtocolVersionCompatible,
  VIDEO_HEADER_SIZE,
  WS_CONTROL_PATH,
} from '../src/protocol/protocol';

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
export class WindowsWssHost {
  private httpsServer: https.Server | null = null;
  private wss: WebSocketServer | null = null;
  private activeClient: WebSocket | null = null;
  private captureTimer: NodeJS.Timeout | null = null;
  private isCapturingFrame = false;
  private captureRunning = false;
  private powerBlockerId: number | null = null;
  private sessionAllowInput = true;
  private sessionAllowClipboard = true;
  private frameSeq = 0;
  private certFp = '';
  private pendingDecision: PendingDecision | null = null;
  private selectedMonitorIndex = 0;
  private privacyWindow: BrowserWindow | null = null;
  private privacyScreenActive = false;
  private inputLocked = false;
  private readonly inputInjector = new WindowsInputInjector();
  private status: HostServerStatus = {
    running: false,
    port: 47800,
    certFingerprint: '',
    connectedClientName: null,
    connectedClientIp: null,
    pendingAuth: null,
    chatMessages: [],
  };

  constructor(
    private readonly userDataDir: string,
    private readonly store: WindowsStore,
    private readonly onStatusChange: (status: HostServerStatus) => void,
    private readonly onClipboardFromRemote: (text: string) => void,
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

  private handleControlConnection(ws: WebSocket, remoteIp: string) {
    const cleanIp = remoteIp.replace(/^::ffff:/, '');
    if (this.activeClient && this.activeClient.readyState === WebSocket.OPEN) {
      this.sendJson(ws, 'error', { code: 'ERR_HOST_BUSY', message: 'PC sedang dikontrol perangkat lain.', recoverable: false });
      ws.close(1013, 'Host busy');
      return;
    }

    let authenticated = false;
    let clientId = '';
    let clientName = 'Remote';
    let clientPlatform = 'android';
    let clientNonce = '';
    let serverNonce = '';
    let sasCode = '';

    ws.on('message', async (raw, isBinary) => {
      if (isBinary) return;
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
        case 'hello': {
          clientId = String(p.clientId || '');
          clientName = String(p.clientName || 'Remote Controller');
          clientPlatform = String(p.platform || 'android');
          clientNonce = String(p.clientNonce || generateRandomHex(32));
          serverNonce = generateRandomHex(32);
          sasCode = formatSasCode(computeSasCode(this.certFp, clientNonce, serverNonce));

          const persisted = this.store.getState();
          const hasPwd = Boolean(persisted.settings.hostPasswordEnabled && persisted.hostPassword);
          const modes: string[] = [];
          if (persisted.settings.hostRequireAcceptReject || !hasPwd) modes.push('accept_reject');
          if (hasPwd) modes.push('password');

          const isTrusted = this.store.isClientTrusted(clientId);

          this.sendJson(
            ws,
            'hello_ack',
            {
              hostUuid: persisted.clientId,
              hostId: persisted.deviceId9,
              hostName: persisted.settings.deviceName,
              platform: 'windows',
              appVersion: '1.8.0',
              serverNonce,
              certFingerprint: this.certFp,
              isTrustedClient: isTrusted,
              requireSasVerification: !isTrusted,
              viewOnly: persisted.settings.hostViewOnly,
              supportedAuthModes: modes,
            },
            env.id,
          );

          this.sendJson(ws, 'auth_challenge', {
            modes,
            passwordSalt: hasPwd ? persisted.hostPassword!.saltHex : null,
            pbkdf2Iterations: hasPwd ? persisted.hostPassword!.iterations : 210_000,
            acceptTimeoutSeconds: 60,
          });
          break;
        }

        case 'auth_request': {
          const mode = String(p.mode || 'accept_reject');
          const remember = Boolean(p.rememberDevice);
          const persisted = this.store.getState();
          let approved = false;
          let allowInput = !persisted.settings.hostViewOnly;
          let allowClipboard = true;
          let rejectReason = 'USER_REJECTED';

          if (mode === 'password') {
            const proof = String(p.passwordProof || '');
            const valid = this.store.verifyHostPasswordProof(proof, serverNonce, clientNonce, this.certFp);
            if (!valid) {
              this.sendJson(ws, 'auth_reject', { reason: 'INVALID_PASSWORD', retryAfterSeconds: 0 }, env.id);
              return;
            }
            if (persisted.settings.hostPasswordAutoApprove) {
              approved = true;
            } else {
              const dec = await this.requestUserApproval({
                clientId,
                clientName,
                clientIp: cleanIp,
                platform: clientPlatform,
                sasCode,
                requireSas: !this.store.isClientTrusted(clientId),
              });
              approved = dec.accepted;
              allowInput = dec.allowInput && !persisted.settings.hostViewOnly;
              allowClipboard = dec.allowClipboard;
            }
          } else {
            const dec = await this.requestUserApproval({
              clientId,
              clientName,
              clientIp: cleanIp,
              platform: clientPlatform,
              sasCode,
              requireSas: !this.store.isClientTrusted(clientId),
            });
            approved = dec.accepted;
            allowInput = dec.allowInput && !persisted.settings.hostViewOnly;
            allowClipboard = dec.allowClipboard;
          }

          if (!approved) {
            this.sendJson(ws, 'auth_reject', { reason: rejectReason }, env.id);
            ws.close(1000, rejectReason);
            return;
          }

          authenticated = true;
          this.activeClient = ws;
          this.sessionAllowInput = allowInput;
          this.sessionAllowClipboard = allowClipboard;
          if (remember && clientId) {
            this.store.trustClient(clientId, clientName, clientPlatform);
          }

          const { width, height, fps } = this.getProfileParams(persisted.settings.networkProfile);
          const fileToken = generateRandomHex(32);

          this.sendJson(
            ws,
            'auth_accept',
            {
              sessionId: crypto.randomUUID(),
              fileTransferToken: fileToken,
              viewOnly: !allowInput,
              trusted: true,
              capabilities: {
                touch: allowInput,
                keyboard: allowInput,
                clipboard: allowClipboard,
                fileTransfer: false,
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
          } else if (action === 'toggle_lock_input') {
            this.inputLocked = !this.inputLocked;
            this.inputInjector.setInputLocked(this.inputLocked);
            this.sendMonitorsState(ws);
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
          ws.terminate();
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

  private cleanupRemoteOverrides() {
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
    win.setContentProtection(true);
    win.setIgnoreMouseEvents(true);
    win.loadURL(
      'data:text/html;charset=utf-8,' +
        encodeURIComponent(
          '<!doctype html><html><body style="margin:0;background:#000;color:#222;display:flex;align-items:flex-end;justify-content:center;height:100vh;font-family:sans-serif;font-size:12px;padding:12px;">Moremta Privacy Screen Active</body></html>',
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

  private requestUserApproval(
    prompt: IncomingHostAuthPrompt,
  ): Promise<{ accepted: boolean; allowInput: boolean; allowClipboard: boolean }> {
    this.respondPendingAuth(false);
    return new Promise((resolve) => {
      const timer = setTimeout(() => {
        this.pendingDecision = null;
        this.updateStatus({ ...this.status, pendingAuth: null });
        resolve({ accepted: false, allowInput: false, allowClipboard: false });
      }, 60_000);
      this.pendingDecision = { resolve, timer };
      this.updateStatus({ ...this.status, pendingAuth: prompt });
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
