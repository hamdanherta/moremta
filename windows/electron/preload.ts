import { contextBridge, ipcRenderer, webUtils } from 'electron';
import os from 'node:os';

contextBridge.exposeInMainWorld('moremtaDesktop', {
  deviceName: os.hostname() || 'Windows PC',
  platform: process.platform,
  appVersion: '4.7.2',
  getPathForFile: (file: File) => webUtils.getPathForFile(file),

  getState: () => ipcRenderer.invoke('moremta:get-state'),
  updateSettings: (partial: Record<string, unknown>) => ipcRenderer.invoke('moremta:update-settings', partial),
  regenerateId: () => ipcRenderer.invoke('moremta:regenerate-id'),
  setHostPassword: (password: string) => ipcRenderer.invoke('moremta:set-host-password', password),
  clearHostPassword: () => ipcRenderer.invoke('moremta:clear-host-password'),
  hostRespondAuth: (payload: boolean | { accept: boolean; allowInput?: boolean; allowClipboard?: boolean }) =>
    ipcRenderer.invoke('moremta:host-respond-auth', payload),
  hostSendChat: (text: string) => ipcRenderer.invoke('moremta:host-send-chat', text),
  sendChat: (text: string) => ipcRenderer.invoke('moremta:chat-send', text),
  setPhoneWindowMode: (enabled: boolean, alwaysOnTop = true) =>
    ipcRenderer.invoke('moremta:set-phone-window-mode', { enabled, alwaysOnTop }),
  hostDisconnectClient: () => ipcRenderer.invoke('moremta:host-disconnect-client'),
  checkUpdate: () => ipcRenderer.invoke('moremta:check-update'),
  downloadUpdate: (url: string, fileName: string) => ipcRenderer.invoke('moremta:download-update', { url, fileName }),
  revokeHost: (hostUuid: string) => ipcRenderer.invoke('moremta:revoke-host', hostUuid),
  renameSavedDevice: (deviceId9: string, newName: string) =>
    ipcRenderer.invoke('moremta:rename-saved-device', { deviceId9, newName }),
  updateSavedDeviceProfile: (deviceId9: string, newName: string, avatar: string) =>
    ipcRenderer.invoke('moremta:update-saved-device-profile', { deviceId9, newName, avatar }),
  checkOnlineStatus: (ids: string[]) => ipcRenderer.invoke('moremta:check-online-status', ids),
  verifyOsAuth: () => ipcRenderer.invoke('moremta:verify-os-auth'),
  openExternal: (url: string) => ipcRenderer.invoke('moremta:open-external', url),
  deleteSavedDevice: (deviceId9: string) => ipcRenderer.invoke('moremta:delete-saved-device', deviceId9),
  clearHistory: () => ipcRenderer.invoke('moremta:clear-history'),
  scanLan: () => ipcRenderer.invoke('moremta:scan-lan'),

  connect: (req: { ip: string; port: number; connectMethod: 'id' | 'ip' | 'qr'; targetId?: string | null; expectedQrFp?: string | null }) =>
    ipcRenderer.invoke('moremta:connect', req),
  connectById: (rawId: string) => ipcRenderer.invoke('moremta:connect-by-id', rawId),
  connectQr: (qrUri: string) => ipcRenderer.invoke('moremta:connect-qr', qrUri),
  submitAuth: (payload: { mode: 'accept_reject' | 'password'; password: string | null; rememberDevice: boolean }) =>
    ipcRenderer.invoke('moremta:submit-auth', payload),
  disconnect: () => ipcRenderer.invoke('moremta:disconnect'),

  sendGesture: (payload: Record<string, unknown>) => ipcRenderer.send('moremta:input-gesture', payload),
  sendTouch: (payload: Record<string, unknown>) => ipcRenderer.send('moremta:input-touch', payload),
  sendKey: (payload: Record<string, unknown>) => ipcRenderer.send('moremta:input-key', payload),
  sendVideoControl: (payload: {
    action: string;
    preset?: string;
    targetFps?: number;
    monitorIndex?: number;
    facing?: string;
    enabled?: boolean;
    source?: string;
  }) => ipcRenderer.send('moremta:video-control', payload),
  hostPushCameraJpeg: (bytes: Uint8Array, width: number, height: number) =>
    ipcRenderer.send('moremta:host-push-camera-jpeg', { bytes, width, height }),
  hostPushAudioPcm: (bytes: Uint8Array, sampleRateHz: number) =>
    ipcRenderer.send('moremta:host-push-audio-pcm', { bytes, sampleRateHz }),

  sendClipboard: () => ipcRenderer.invoke('moremta:clipboard-send'),
  pickAndSendFile: () => ipcRenderer.invoke('moremta:pick-and-send-file'),
  sendFileToDevice: (deviceId9: string, deviceName: string) =>
    ipcRenderer.invoke('moremta:send-file-to-device', { deviceId9, deviceName }),
  cancelDirectFile: () => ipcRenderer.invoke('moremta:cancel-direct-file'),
  sendFilePath: (filePath: string) => ipcRenderer.invoke('moremta:send-file-path', filePath),
  respondFileOffer: (transferId: string, accept: boolean) =>
    ipcRenderer.invoke('moremta:respond-file-offer', { transferId, accept }),
  cancelTransfer: (transferId: string) => ipcRenderer.invoke('moremta:cancel-transfer', transferId),
  openDownloadDir: () => ipcRenderer.invoke('moremta:open-download-dir'),
  pickDownloadDir: () => ipcRenderer.invoke('moremta:pick-download-dir'),

  saveScreenshot: (dataUrl: string) => ipcRenderer.invoke('moremta:save-screenshot', dataUrl),
  saveRecording: (bytes: Uint8Array) => ipcRenderer.invoke('moremta:save-recording', bytes),
  diagnoseNetwork: (targetIp?: string, targetPort?: number) =>
    ipcRenderer.invoke('moremta:diagnose-network', targetIp, targetPort),
  configureFirewall: () => ipcRenderer.invoke('moremta:configure-firewall'),
  exportLogs: () => ipcRenderer.invoke('moremta:export-logs'),
  generateHostQr: () => ipcRenderer.invoke('moremta:generate-host-qr'),

  onSessionUpdate: (cb: (snap: unknown) => void) => {
    const handler = (_e: unknown, snap: unknown) => cb(snap);
    ipcRenderer.on('moremta:session-update', handler);
    return () => ipcRenderer.removeListener('moremta:session-update', handler);
  },
  onDiscoveryUpdate: (cb: (devices: unknown[]) => void) => {
    const handler = (_e: unknown, devices: unknown[]) => cb(devices);
    ipcRenderer.on('moremta:discovery-update', handler);
    return () => ipcRenderer.removeListener('moremta:discovery-update', handler);
  },
  onVideoPacket: (cb: (bytes: Uint8Array) => void) => {
    const handler = (_e: unknown, bytes: Uint8Array) => cb(bytes);
    ipcRenderer.on('moremta:video-packet', handler);
    return () => ipcRenderer.removeListener('moremta:video-packet', handler);
  },
  onAudioPacket: (cb: (bytes: Uint8Array) => void) => {
    const handler = (_e: unknown, bytes: Uint8Array) => cb(bytes);
    ipcRenderer.on('moremta:audio-packet', handler);
    return () => ipcRenderer.removeListener('moremta:audio-packet', handler);
  },
  onClipboardReceived: (cb: (text: string) => void) => {
    const handler = (_e: unknown, text: string) => cb(text);
    ipcRenderer.on('moremta:clipboard-received', handler);
    return () => ipcRenderer.removeListener('moremta:clipboard-received', handler);
  },
  onHostStatusUpdate: (cb: (status: unknown) => void) => {
    const handler = (_e: unknown, status: unknown) => cb(status);
    ipcRenderer.on('moremta:host-status-update', handler);
    return () => ipcRenderer.removeListener('moremta:host-status-update', handler);
  },
  onUpdateDownloadProgress: (cb: (progress: { percent: number; downloadedBytes: number; totalBytes: number }) => void) => {
    const handler = (_e: unknown, progress: { percent: number; downloadedBytes: number; totalBytes: number }) => cb(progress);
    ipcRenderer.on('moremta:update-download-progress', handler);
    return () => ipcRenderer.removeListener('moremta:update-download-progress', handler);
  },
  onDirectFileUpdate: (cb: (update: unknown) => void) => {
    const handler = (_e: unknown, update: unknown) => cb(update);
    ipcRenderer.on('moremta:direct-file-update', handler);
    return () => ipcRenderer.removeListener('moremta:direct-file-update', handler);
  },
  onDirectFileBatch: (cb: (batch: unknown) => void) => {
    const handler = (_e: unknown, batch: unknown) => cb(batch);
    ipcRenderer.on('moremta:direct-file-batch', handler);
    return () => ipcRenderer.removeListener('moremta:direct-file-batch', handler);
  },
});
