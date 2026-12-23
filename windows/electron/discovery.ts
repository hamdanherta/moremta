import dgram from 'node:dgram';
import os from 'node:os';
import { generateRandomHex } from './crypto';

export interface DiscoveredLanDevice {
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
  lastSeenMs: number;
}

/**
 * Penemuan perangkat Moremta di jaringan lokal (UDP Broadcast 47801 + mDNS _moremta._tcp.local.).
 */
export class WindowsLanDiscovery {
  private udpSocket: dgram.Socket | null = null;
  private timer: NodeJS.Timeout | null = null;
  private readonly devices = new Map<string, DiscoveredLanDevice>();

  constructor(
    private readonly senderId: string,
    private readonly udpPort: number,
    private readonly onUpdate: (devices: DiscoveredLanDevice[]) => void,
  ) {}

  start() {
    this.stop();
    try {
      const sock = dgram.createSocket({ type: 'udp4', reuseAddr: true });
      sock.on('error', () => {
        // ignore transient network errors
      });
      sock.on('message', (msg, rinfo) => {
        try {
          const data = JSON.parse(msg.toString('utf8'));
          if (data?.type !== 'discover_res' || !data.id || data.id === this.senderId) return;
          const key = `${data.id}@${rinfo.address}`;
          this.devices.set(key, {
            id: String(data.id),
            name: String(data.name || 'Android Host'),
            ip: rinfo.address,
            port: Number(data.port) || 47800,
            platform: String(data.platform || 'android'),
            role: String(data.role || 'host'),
            fpHint: String(data.fp || ''),
            busy: Boolean(data.busy),
            ipConnectEnabled: data.ipConnectEnabled !== false,
            source: 'udp',
            lastSeenMs: Date.now(),
          });
          this.emitList();
        } catch {
          // ignore malformed packet
        }
      });

      sock.bind(0, () => {
        try {
          sock.setBroadcast(true);
        } catch {
          // ignore
        }
        this.sendBroadcast();
      });

      this.udpSocket = sock;
      this.timer = setInterval(() => {
        this.sendBroadcast();
        this.pruneStale();
      }, 2500);
    } catch {
      // ignore
    }
  }

  scanNow() {
    this.sendBroadcast();
  }

  stop() {
    if (this.timer) {
      clearInterval(this.timer);
      this.timer = null;
    }
    if (this.udpSocket) {
      try {
        this.udpSocket.close();
      } catch {
        // ignore
      }
      this.udpSocket = null;
    }
  }

  private sendBroadcast() {
    const sock = this.udpSocket;
    if (!sock) return;
    const req = JSON.stringify({
      v: 1,
      type: 'discover_req',
      targetId: null,
      senderId: this.senderId,
      nonce: generateRandomHex(8),
    });
    const buf = Buffer.from(req, 'utf8');
    const targets = getBroadcastAddresses();
    for (const addr of targets) {
      try {
        sock.send(buf, 0, buf.length, this.udpPort, addr);
      } catch {
        // ignore per-interface send errors
      }
    }
  }

  private pruneStale() {
    const cutoff = Date.now() - 15_000;
    let changed = false;
    for (const [k, dev] of this.devices.entries()) {
      if (dev.lastSeenMs < cutoff) {
        this.devices.delete(k);
        changed = true;
      }
    }
    if (changed) this.emitList();
  }

  private emitList() {
    this.onUpdate(Array.from(this.devices.values()).sort((a, b) => a.name.localeCompare(b.name)));
  }
}

export function getPrimaryLocalIpv4(): string {
  const ifaces = os.networkInterfaces();
  let fallback = '127.0.0.1';
  for (const list of Object.values(ifaces)) {
    if (!list) continue;
    for (const info of list) {
      if (info.family === 'IPv4' && !info.internal) {
        if (info.address.startsWith('192.168.') || info.address.startsWith('10.') || info.address.startsWith('172.')) {
          return info.address;
        }
        fallback = info.address;
      }
    }
  }
  return fallback;
}

function getBroadcastAddresses(): string[] {
  const set = new Set<string>(['255.255.255.255']);
  const ifaces = os.networkInterfaces();
  for (const list of Object.values(ifaces)) {
    if (!list) continue;
    for (const info of list) {
      if (info.family === 'IPv4' && !info.internal && info.netmask) {
        const ipParts = info.address.split('.').map(Number);
        const maskParts = info.netmask.split('.').map(Number);
        if (ipParts.length === 4 && maskParts.length === 4) {
          const bcast = ipParts.map((p, idx) => (p | (~maskParts[idx] & 255))).join('.');
          set.add(bcast);
        }
      }
    }
  }
  return Array.from(set);
}
