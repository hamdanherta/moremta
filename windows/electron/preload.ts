import { contextBridge } from 'electron';
import os from 'node:os';

contextBridge.exposeInMainWorld('moremtaDesktop', {
  deviceName: os.hostname() || 'Windows PC',
  platform: process.platform,
  appVersion: '0.1.0-poc',
});
