import { app, BrowserWindow, clipboard, dialog, ipcMain, Menu, nativeImage, shell, Tray } from 'electron';
import { execFile, spawn } from 'node:child_process';
import fs from 'node:fs';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import QRCode from 'qrcode';
import { parseQrUri } from './crypto';
import { cancelActiveDirectTransfer, sendFileDirectViaRelay } from './directFileSender';
import { getPrimaryLocalIpv4, WindowsLanDiscovery } from './discovery';
import { WindowsStore } from './store';
import { checkGitHubRelease, downloadReleaseAsset } from './updater';
import { ConnectRequest, MoremtaWssClient } from './wssClient';
import { DEFAULT_RELAY_URL, WindowsWssHost } from './wssHost';

const APP_VERSION = '4.7.0';
const START_HIDDEN = process.argv.includes('--hidden');

function applyAutoStartSetting(enabled: boolean) {
  if (!app.isPackaged) return;
  try {
    // Gunakan PORTABLE_EXECUTABLE_FILE untuk portable EXE agar Windows Startup menunjuk ke Moremta.exe asli (bukan folder temp!)
    const exePath = process.env.PORTABLE_EXECUTABLE_FILE || process.execPath;
    app.setLoginItemSettings({
      openAtLogin: enabled,
      path: exePath,
      args: enabled ? ['--hidden'] : [],
    });
  } catch {
    // ignore
  }
}

function getTailscaleIpv4(): string | null {
  const ifaces = os.networkInterfaces();
  for (const list of Object.values(ifaces)) {
    for (const info of list || []) {
      if (info.family === 'IPv4' && !info.internal) {
        const parts = info.address.split('.').map(Number);
        if (parts.length === 4 && parts[0] === 100 && parts[1] >= 64 && parts[1] <= 127) {
          return info.address;
        }
      }
    }
  }
  return null;
}

// Single-Instance Lock: jika Moremta.exe sudah berjalan di System Tray, buka jendela yang sudah ada (anti EADDRINUSE!)
const gotSingleInstanceLock = app.requestSingleInstanceLock();
if (!gotSingleInstanceLock) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (mainWindow && !mainWindow.isDestroyed()) {
      if (mainWindow.isMinimized()) mainWindow.restore();
      mainWindow.show();
      mainWindow.focus();
    }
  });
}

let mainWindow: BrowserWindow | null = null;
let savedNormalBounds: Electron.Rectangle | null = null;
let tray: Tray | null = null;
let isQuitting = false;
let store: WindowsStore;
let discovery: WindowsLanDiscovery;
let wssClient: MoremtaWssClient;
let wssHost: WindowsWssHost;

function createTrayIcon(): Electron.NativeImage {
  const iconPath = path.join(__dirname, '../build/icon.png');
  if (fs.existsSync(iconPath)) {
    const img = nativeImage.createFromPath(iconPath);
    if (!img.isEmpty()) return img;
  }
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64" viewBox="0 0 64 64"><rect width="64" height="64" rx="14" fill="#0B57D0"/><rect x="12" y="16" width="28" height="20" rx="3" fill="none" stroke="#FFFFFF" stroke-width="3.5"/><line x1="20" y1="44" x2="32" y2="44" stroke="#FFFFFF" stroke-width="3.5" stroke-linecap="round"/><rect x="34" y="24" width="17" height="24" rx="3" fill="#1665DC" stroke="#FFFFFF" stroke-width="3.5"/><circle cx="42.5" cy="43" r="1.8" fill="#FFFFFF"/></svg>`;
  return nativeImage.createFromDataURL(`data:image/svg+xml;base64,${Buffer.from(svg).toString('base64')}`);
}

function setupTray() {
  if (tray) return;
  tray = new Tray(createTrayIcon());
  tray.setToolTip('Moremta Controller');
  const menu = Menu.buildFromTemplate([
    {
      label: 'Buka Moremta',
      click: () => {
        mainWindow?.show();
        mainWindow?.focus();
      },
    },
    { type: 'separator' },
    {
      label: 'Keluar',
      click: () => {
        isQuitting = true;
        app.quit();
      },
    },
  ]);
  tray.setContextMenu(menu);
  tray.on('double-click', () => {
    mainWindow?.show();
    mainWindow?.focus();
  });
}

function createWindow(showWindow = true) {
  mainWindow = new BrowserWindow({
    width: 1320,
    height: 840,
    minWidth: 960,
    minHeight: 640,
    show: showWindow,
    icon: createTrayIcon(),
    autoHideMenuBar: true,
    backgroundColor: '#0E131C',
    title: 'Moremta',
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: false,
    },
  });
  mainWindow.setMenuBarVisibility(false);
  mainWindow.removeMenu();

  const devServerUrl = process.env.VITE_DEV_SERVER_URL;
  if (devServerUrl) {
    mainWindow.loadURL(devServerUrl);
  } else {
    mainWindow.loadFile(path.join(__dirname, '..', 'dist', 'index.html'));
  }

  mainWindow.on('close', (e) => {
    if (!isQuitting && store.getState().settings.minimizeToTray) {
      e.preventDefault();
      mainWindow?.hide();
    }
  });

  mainWindow.on('closed', () => {
    mainWindow = null;
  });
}

function registerIpc() {
  ipcMain.handle('moremta:get-state', () => ({
    persisted: store.getState(),
    session: wssClient.getSnapshot(),
    hostStatus: wssHost.getStatus(),
    localIp: getPrimaryLocalIpv4(),
    tailscaleIp: getTailscaleIpv4(),
    hostname: os.hostname(),
    appVersion: APP_VERSION,
  }));

  ipcMain.handle('moremta:update-settings', (_e, partial) => {
    const next = store.updateSettings(partial);
    syncHostAdvertisement();
    if (typeof partial?.autoStartBackground === 'boolean') {
      applyAutoStartSetting(partial.autoStartBackground);
    }
    return next;
  });

  ipcMain.handle('moremta:regenerate-id', () => {
    const next = store.regenerateDeviceId9();
    syncHostAdvertisement();
    wssHost.reconnectRelay();
    return next;
  });

  ipcMain.handle('moremta:set-host-password', (_e, password: string) => {
    try {
      const next = store.setHostPassword(password);
      return { ok: true, persisted: next };
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : 'Gagal menyimpan password' };
    }
  });

  ipcMain.handle('moremta:clear-host-password', () => {
    const next = store.clearHostPassword();
    return { ok: true, persisted: next };
  });

  ipcMain.handle(
    'moremta:host-respond-auth',
    (_e, acceptOrPayload: boolean | { accept: boolean; allowInput?: boolean; allowClipboard?: boolean }) => {
      if (typeof acceptOrPayload === 'boolean') {
        wssHost.respondPendingAuth(acceptOrPayload);
      } else {
        wssHost.respondPendingAuth(
          Boolean(acceptOrPayload.accept),
          acceptOrPayload.allowInput !== false,
          acceptOrPayload.allowClipboard !== false,
        );
      }
      return true;
    },
  );
  ipcMain.handle('moremta:host-send-chat', (_e, text: string) => {
    wssHost.sendChat(text);
    return true;
  });

  ipcMain.handle('moremta:host-disconnect-client', () => {
    wssHost.disconnectActiveClient();
    return true;
  });

  ipcMain.handle('moremta:check-update', async () => {
    return await checkGitHubRelease(APP_VERSION);
  });

  ipcMain.handle('moremta:download-update', async (_e, payload: { url: string; fileName: string }) => {
    try {
      const dir = store.getState().settings.downloadDir;
      const savedPath = await downloadReleaseAsset(payload.url, dir, payload.fileName, (percent, downloadedBytes, totalBytes) => {
        mainWindow?.webContents.send('moremta:update-download-progress', { percent, downloadedBytes, totalBytes });
      });
      // Otomatis keluar dari versi lama (termasuk System Tray), timpa EXE lama jika portable, lalu buka versi baru!
      if (savedPath.toLowerCase().endsWith('.exe')) {
        const currentExe = process.env.PORTABLE_EXECUTABLE_FILE || '';
        const esc = (p: string) => p.replace(/'/g, "''");
        const script = currentExe && path.resolve(currentExe) !== path.resolve(savedPath)
          ? `Start-Sleep -Milliseconds 1200; try { Copy-Item -LiteralPath '${esc(savedPath)}' -Destination '${esc(currentExe)}' -Force; Start-Process -FilePath '${esc(currentExe)}' } catch { Start-Process -FilePath '${esc(savedPath)}' }`
          : `Start-Sleep -Milliseconds 1200; Start-Process -FilePath '${esc(savedPath)}'`;
        const child = spawn('powershell.exe', ['-NoProfile', '-WindowStyle', 'Hidden', '-Command', script], {
          detached: true,
          stdio: 'ignore',
        });
        child.unref();
        setTimeout(() => {
          isQuitting = true;
          app.quit();
        }, 350);
      } else {
        shell.showItemInFolder(savedPath);
      }
      return { ok: true, filePath: savedPath };
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : 'Gagal mengunduh pembaruan.' };
    }
  });
  ipcMain.handle('moremta:revoke-host', (_e, hostUuid: string) => store.revokeTrustedHost(hostUuid));
  ipcMain.handle('moremta:rename-saved-device', (_e, payload: { deviceId9: string; newName: string }) =>
    store.renameSavedDevice(payload.deviceId9, payload.newName),
  );
  ipcMain.handle('moremta:delete-saved-device', (_e, deviceId9: string) => store.deleteSavedDevice(deviceId9));
  ipcMain.handle('moremta:clear-history', () => store.clearHistory());
  ipcMain.handle('moremta:scan-lan', () => {
    discovery.scanNow();
    return true;
  });

  ipcMain.handle('moremta:connect', (_e, req: ConnectRequest) => {
    wssClient.connect(req);
    return true;
  });

  ipcMain.handle('moremta:connect-by-id', async (_e, rawId: string) => {
    const clean = String(rawId || '').replace(/\D/g, '');
    if (clean.length !== 9) {
      return { ok: false, error: 'Masukkan ID 9 digit yang valid (contoh: 482 917 305).' };
    }
    // Koneksi murni via ID 9 digit lewat Cloudflare Relay (tanpa deteksi otomatis LAN & tanpa IP)
    wssClient.connect({
      ip: 'Cloudflare Relay',
      port: 443,
      connectMethod: 'relay',
      targetId: clean,
      relayUrl: `${DEFAULT_RELAY_URL}/ws/control?target=${clean}`,
    });
    return { ok: true, ip: 'Cloudflare Relay', port: 443, name: clean };
  });

  ipcMain.handle('moremta:connect-qr', (_e, qrUri: string) => {
    const parsed = parseQrUri(qrUri);
    if (!parsed) return { ok: false, error: 'URI QR tidak valid (harus diawali moremta://connect?...)' };
    wssClient.connect({
      ip: parsed.ip,
      port: parsed.port,
      connectMethod: 'qr',
      targetId: parsed.id,
      expectedQrFp: parsed.fp,
    });
    return { ok: true };
  });

  ipcMain.handle('moremta:submit-auth', (_e, payload: { mode: 'accept_reject' | 'password'; password: string | null; rememberDevice: boolean }) => {
    wssClient.submitAuth(payload.mode, payload.password, payload.rememberDevice);
    return true;
  });

  ipcMain.handle('moremta:disconnect', () => {
    wssClient.disconnect();
    return true;
  });

  ipcMain.on('moremta:input-gesture', (_e, payload) => wssClient.sendGesture(payload));
  ipcMain.on('moremta:input-touch', (_e, payload) => wssClient.sendTouch(payload));
  ipcMain.on('moremta:input-key', (_e, payload) => wssClient.sendKey(payload));
  ipcMain.on(
    'moremta:video-control',
    (
      _e,
      payload: {
        action: string;
        preset?: string;
        targetFps?: number;
        monitorIndex?: number;
        facing?: string;
        enabled?: boolean;
        source?: string;
      },
    ) => {
      wssClient.sendVideoControl(payload.action, payload.preset, payload.targetFps, payload.monitorIndex, {
        facing: payload.facing,
        enabled: payload.enabled,
        source: payload.source,
      });
    },
  );
  ipcMain.on('moremta:host-push-camera-jpeg', (_e, payload: { bytes: Uint8Array; width: number; height: number }) => {
    wssHost.pushHostCameraJpeg(payload.bytes, payload.width, payload.height);
  });
  ipcMain.on('moremta:host-push-audio-pcm', (_e, payload: { bytes: Uint8Array; sampleRateHz: number }) => {
    wssHost.pushHostAudioPcm(payload.bytes, payload.sampleRateHz);
  });
  ipcMain.handle('moremta:chat-send', (_e, text: string) => {
    wssClient.sendChat(text);
    return true;
  });

  ipcMain.handle(
    'moremta:set-phone-window-mode',
    (_e, payload: { enabled: boolean; alwaysOnTop?: boolean }) => {
      if (!mainWindow || mainWindow.isDestroyed()) return false;
      if (payload.enabled) {
        if (!savedNormalBounds) {
          savedNormalBounds = mainWindow.getBounds();
        }
        if (mainWindow.isMaximized()) mainWindow.unmaximize();
        mainWindow.setMinimumSize(320, 520);
        mainWindow.setSize(400, 800, true);
        mainWindow.setAlwaysOnTop(Boolean(payload.alwaysOnTop), 'floating');
      } else {
        mainWindow.setAlwaysOnTop(false);
        mainWindow.setMinimumSize(960, 640);
        if (savedNormalBounds) {
          mainWindow.setBounds(savedNormalBounds, true);
          savedNormalBounds = null;
        } else {
          mainWindow.setSize(1320, 840, true);
        }
      }
      return true;
    },
  );

  ipcMain.handle('moremta:clipboard-send', () => {
    const text = clipboard.readText();
    if (!text) return { ok: false, error: 'Clipboard Windows kosong.' };
    wssClient.sendClipboard(text);
    return { ok: true, length: text.length };
  });

  ipcMain.handle('moremta:pick-and-send-file', async () => {
    const res = await dialog.showOpenDialog({
      properties: ['openFile', 'multiSelections'],
    });
    if (res.canceled || res.filePaths.length === 0) return { ok: false, count: 0 };
    for (const fp of res.filePaths) {
      await wssClient.sendFile(fp);
    }
    return { ok: true, count: res.filePaths.length };
  });

  ipcMain.handle('moremta:send-file-path', async (_e, filePath: string) => {
    await wssClient.sendFile(filePath);
    return { ok: true };
  });

  ipcMain.handle('moremta:send-file-to-device', async (_e, payload: { deviceId9: string; deviceName: string }) => {
    if (!mainWindow) return { ok: false, error: 'Jendela tidak aktif.' };
    const res = await dialog.showOpenDialog(mainWindow, {
      title: `Pilih File (bisa lebih dari satu) untuk Dikirim ke ${payload.deviceName}`,
      properties: ['openFile', 'multiSelections'],
    });
    if (res.canceled || res.filePaths.length === 0) return { ok: false, canceled: true };
    const st = store.getState();
    const saved = st.savedDevices.find((d) => d.deviceId9 === payload.deviceId9.replace(/\D/g, ''));
    const total = res.filePaths.length;
    // Kirim daftar lengkap semua file ke UI agar tampil berbaris dengan progress masing-masing!
    const batchItems = res.filePaths.map((fp, idx) => {
      let sz = 0;
      try {
        sz = fs.statSync(fp).size;
      } catch {
        // ignore
      }
      return {
        fileName: path.basename(fp),
        sizeBytes: sz,
        bytesTransferred: 0,
        status: idx === 0 ? 'connecting' : 'queued',
        batchIndex: idx + 1,
        batchTotal: total,
      };
    });
    mainWindow?.webContents.send('moremta:direct-file-batch', {
      direction: 'outgoing',
      peerName: payload.deviceName,
      items: batchItems,
    });
    for (let i = 0; i < total; i++) {
      const fp = res.filePaths[i];
      const isLast = i === total - 1;
      const result = await sendFileDirectViaRelay({
        targetDeviceId9: payload.deviceId9,
        targetDeviceName: payload.deviceName,
        targetLastIp: saved?.lastIp || null,
        targetPort: saved?.port || 47800,
        senderClientId: st.clientId,
        senderName: st.settings.deviceName || os.hostname() || 'Windows PC',
        filePath: fp,
        batchIndex: i + 1,
        batchTotal: total,
        onUpdate: (u) => {
          // Tahan status 'completed' sampai file terakhir dalam antrean selesai terkirim
          if (!isLast && u.status === 'completed') {
            mainWindow?.webContents.send('moremta:direct-file-update', {
              ...u,
              status: 'verifying',
            });
            return;
          }
          mainWindow?.webContents.send('moremta:direct-file-update', u);
        },
      });
      if (!result.ok) {
        return { ok: false, error: result.error, count: i };
      }
    }
    return { ok: true, count: total };
  });

  ipcMain.handle('moremta:respond-file-offer', (_e, payload: { transferId: string; accept: boolean }) => {
    wssClient.respondIncomingFileOffer(payload.transferId, payload.accept);
    return true;
  });

  ipcMain.handle('moremta:cancel-direct-file', () => {
    return cancelActiveDirectTransfer();
  });

  ipcMain.handle('moremta:cancel-transfer', (_e, transferId: string) => {
    wssClient.cancelTransfer(transferId);
    return true;
  });

  ipcMain.handle('moremta:open-download-dir', () => {
    const dir = store.getState().settings.downloadDir;
    fs.mkdirSync(dir, { recursive: true });
    shell.openPath(dir);
    return true;
  });

  ipcMain.handle('moremta:pick-download-dir', async () => {
    if (!mainWindow) return { ok: false };
    const result = await dialog.showOpenDialog(mainWindow, {
      title: 'Pilih Folder Simpan File Masuk Moremta',
      defaultPath: store.getState().settings.downloadDir,
      properties: ['openDirectory', 'createDirectory'],
    });
    if (result.canceled || result.filePaths.length === 0) return { ok: false };
    const chosen = result.filePaths[0];
    const persisted = store.updateSettings({ downloadDir: chosen });
    return { ok: true, dir: chosen, persisted };
  });

  ipcMain.handle('moremta:save-screenshot', async (_e, dataUrl: string) => {
    const dir = store.getState().settings.downloadDir;
    fs.mkdirSync(dir, { recursive: true });
    const base64 = dataUrl.replace(/^data:image\/png;base64,/, '');
    const filePath = path.join(dir, `Moremta_Screenshot_${Date.now()}.png`);
    fs.writeFileSync(filePath, Buffer.from(base64, 'base64'));
    return { ok: true, filePath };
  });

  ipcMain.handle('moremta:save-recording', async (_e, bytes: Uint8Array) => {
    const dir = store.getState().settings.downloadDir;
    fs.mkdirSync(dir, { recursive: true });
    const filePath = path.join(dir, `Moremta_Record_${Date.now()}.webm`);
    fs.writeFileSync(filePath, Buffer.from(bytes));
    return { ok: true, filePath };
  });

  ipcMain.handle('moremta:diagnose-network', async (_e, targetIp?: string, targetPort?: number) => {
    const ifaces = os.networkInterfaces();
    const ipv4List: Array<{ name: string; address: string; netmask: string }> = [];
    for (const [name, list] of Object.entries(ifaces)) {
      for (const info of list || []) {
        if (info.family === 'IPv4' && !info.internal) {
          ipv4List.push({ name, address: info.address, netmask: info.netmask });
        }
      }
    }
    let tcpReachable: boolean | null = null;
    if (targetIp && targetPort) {
      tcpReachable = await new Promise<boolean>((resolve) => {
        const s = net.createConnection({ host: targetIp, port: targetPort, timeout: 2500 });
        s.on('connect', () => {
          s.destroy();
          resolve(true);
        });
        s.on('error', () => {
          s.destroy();
          resolve(false);
        });
        s.on('timeout', () => {
          s.destroy();
          resolve(false);
        });
      });
    }
    return {
      localIp: getPrimaryLocalIpv4(),
      interfaces: ipv4List,
      tcpReachable,
      safeLogs: store.exportSafeLogs(),
    };
  });

  ipcMain.handle('moremta:configure-firewall', async () => {
    const port = store.getState().settings.defaultPort;
    const udpPort = store.getState().settings.udpDiscoveryPort;
    const psScript = `netsh advfirewall firewall add rule name="Moremta TCP ${port}" dir=in action=allow protocol=TCP localport=${port} profile=private; netsh advfirewall firewall add rule name="Moremta UDP ${udpPort}" dir=in action=allow protocol=UDP localport=${udpPort} profile=private`;
    return new Promise((resolve) => {
      execFile(
        'powershell.exe',
        ['-NoProfile', '-Command', `Start-Process powershell -Verb RunAs -ArgumentList '-NoProfile','-Command','${psScript.replace(/'/g, "''")}' -Wait`],
        (err) => {
          if (err) resolve({ ok: false, error: err.message });
          else resolve({ ok: true });
        },
      );
    });
  });

  ipcMain.handle('moremta:export-logs', () => {
    const text = store.exportSafeLogs() || '(Belum ada log sesi)';
    clipboard.writeText(text);
    return { ok: true, text };
  });

  ipcMain.handle('moremta:generate-host-qr', async () => {
    const st = store.getState();
    const ip = getPrimaryLocalIpv4();
    const fp = wssHost.getCertFingerprint() || '0'.repeat(64);
    const params = new URLSearchParams({
      v: '1',
      id: st.deviceId9,
      ip,
      port: String(st.settings.defaultPort || 47800),
      fp,
      name: st.settings.deviceName || os.hostname() || 'Windows PC',
    });
    const uri = `moremta://connect?${params.toString()}`;
    const dataUrl = await QRCode.toDataURL(uri, { width: 280, margin: 2 });
    return { uri, dataUrl };
  });

  ipcMain.handle('moremta:update-saved-device-profile', (_e, payload: { deviceId9: string; newName: string; avatar: string }) => {
    return store.updateSavedDeviceProfile(payload.deviceId9, payload.newName, payload.avatar || '');
  });

  ipcMain.handle('moremta:check-online-status', async (_e, ids: string[]) => {
    const cleanIds = Array.from(new Set((ids || []).map((id) => String(id).replace(/\D/g, '')).filter((id) => id.length === 9)));
    if (cleanIds.length === 0) return { status: {} };
    try {
      const httpBase = DEFAULT_RELAY_URL.replace(/^wss:/i, 'https:').replace(/^ws:/i, 'http:').replace(/\/+$/, '');
      const url = `${httpBase}/status?ids=${cleanIds.join(',')}`;
      const res = await fetch(url, { signal: AbortSignal.timeout(5000) });
      if (!res.ok) return { status: {} };
      const data = (await res.json()) as { status?: Record<string, boolean> };
      return { status: data.status || {} };
    } catch {
      return { status: {} };
    }
  });

  ipcMain.handle('moremta:verify-os-auth', async () => {
    const ps = `
$ErrorActionPreference = 'Stop'
try {
  Add-Type -AssemblyName System.Runtime.WindowsRuntime
  $asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation\`1' })[0]
  Function Await($WinRtTask, $ResultType) {
    $asTask = $asTaskGeneric.MakeGenericMethod($ResultType)
    $netTask = $asTask.Invoke($null, @($WinRtTask))
    $netTask.Wait(-1) | Out-Null
    $netTask.Result
  }
  [Windows.Security.Credentials.UI.UserConsentVerifier, Windows.Security.Credentials.UI, ContentType=WindowsRuntime] | Out-Null
  $res = Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::RequestVerificationAsync('Verifikasi Pemilik Moremta untuk mengubah PIN ID')) ([Windows.Security.Credentials.UI.UserConsentVerificationResult])
  if ($res -eq [Windows.Security.Credentials.UI.UserConsentVerificationResult]::Verified) {
    Write-Output 'VERIFIED'
  } else {
    Write-Output "FAILED:$res"
  }
} catch {
  Write-Output "ERR:$($_.Exception.Message)"
}
`;
    return new Promise((resolve) => {
      execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-Command', ps], { timeout: 60000 }, (err, stdout) => {
        if (err) {
          resolve({ ok: false, error: err.message });
          return;
        }
        const out = String(stdout || '').trim();
        if (out.includes('VERIFIED')) {
          resolve({ ok: true });
        } else {
          resolve({ ok: false, error: out || 'Verifikasi Windows Hello dibatalkan.' });
        }
      });
    });
  });

  ipcMain.handle('moremta:open-external', async (_e, url: string) => {
    if (typeof url === 'string' && (url.startsWith('https://') || url.startsWith('http://'))) {
      await shell.openExternal(url);
      return { ok: true };
    }
    return { ok: false };
  });
}

function syncHostAdvertisement() {
  if (!discovery || !store || !wssHost) return;
  const st = store.getState();
  if (!st.settings.hostEnabled) {
    discovery.setHostAdvertisement(null);
    return;
  }
  discovery.setHostAdvertisement({
    id: st.deviceId9,
    name: st.settings.deviceName,
    port: st.settings.defaultPort,
    fpHint: wssHost.getCertFingerprint(),
    busy: wssHost.isBusy(),
    ipConnectEnabled: true,
  });
}

app.whenReady().then(() => {
  store = new WindowsStore(app.getPath('userData'));
  wssClient = new MoremtaWssClient(
    store,
    (snap) => {
      mainWindow?.webContents.send('moremta:session-update', snap);
    },
    (packet) => {
      mainWindow?.webContents.send('moremta:video-packet', packet);
    },
    (audioPacket) => {
      mainWindow?.webContents.send('moremta:audio-packet', audioPacket);
    },
    (text) => {
      clipboard.writeText(text);
      mainWindow?.webContents.send('moremta:clipboard-received', text);
    },
  );
  wssHost = new WindowsWssHost(
    app.getPath('userData'),
    store,
    (hostStatus) => {
      mainWindow?.webContents.send('moremta:host-status-update', hostStatus);
      syncHostAdvertisement();
      if (hostStatus.pendingAuth) {
        if (!mainWindow || mainWindow.isDestroyed()) {
          createWindow();
        }
        if (mainWindow) {
          if (mainWindow.isMinimized()) mainWindow.restore();
          mainWindow.show();
          mainWindow.setAlwaysOnTop(true, 'screen-saver');
          mainWindow.focus();
          mainWindow.flashFrame(true);
          setTimeout(() => {
            if (mainWindow && !mainWindow.isDestroyed()) {
              mainWindow.setAlwaysOnTop(false);
            }
          }, 1800);
        }
      }
    },
    (text) => {
      clipboard.writeText(text);
      mainWindow?.webContents.send('moremta:clipboard-received', text);
    },
    (directFileUpdate) => {
      mainWindow?.webContents.send('moremta:direct-file-update', directFileUpdate);
    },
  );
  discovery = new WindowsLanDiscovery(
    store.getState().deviceId9,
    store.getState().settings.udpDiscoveryPort,
    (devices) => {
      mainWindow?.webContents.send('moremta:discovery-update', devices);
    },
  );

  registerIpc();
  createWindow(!START_HIDDEN);
  setupTray();
  // Jalankan layanan host & auto-start async agar jendela tampil seketika tanpa delay!
  setImmediate(() => {
    applyAutoStartSetting(true);
    wssHost.start();
  });
  // Deteksi otomatis LAN (mDNS/UDP) dinonaktifkan sesuai mode murni ID 9 digit.

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) {
      createWindow();
    } else {
      mainWindow?.show();
    }
  });
});

app.on('before-quit', () => {
  isQuitting = true;
  discovery?.stop();
  wssClient?.disconnect();
  wssHost?.stop();
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin' && !store?.getState().settings.minimizeToTray) {
    app.quit();
  }
});
