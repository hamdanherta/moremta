import dgram from 'node:dgram';
import os from 'node:os';
import mdns from 'multicast-dns';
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

export interface HostAdvertInfo {
  id: string;
  name: string;
  port: number;
  fpHint: string;
  busy: boolean;
  ipConnectEnabled: boolean;
}

/**
 * Penemuan perangkat Moremta di jaringan lokal (dua arah: Scanner + Host Responder):
 * 1) mDNS (_moremta._tcp.local.)
 * 2) UDP Broadcast fallback pada port 47801 (PROTOCOL.md §3.2 & §3.3)
 */
export class WindowsLanDiscovery {
  private udpSocket: dgram.Socket | null = null;
  private udpResponderSocket: dgram.Socket | null = null;
  private mdnsClient: ReturnType<typeof mdns> | null = null;
  private timer: NodeJS.Timeout | null = null;
  private readonly devices = new Map<string, DiscoveredLanDevice>();
  private hostAd: HostAdvertInfo | null = null;

  constructor(
    private readonly senderId: string,
    private readonly udpPort: number,
    private readonly onUpdate: (devices: DiscoveredLanDevice[]) => void,
  ) {}

  setHostAdvertisement(info: HostAdvertInfo | null) {
    this.hostAd = info;
  }

  start() {
    this.stop();
    this.startUdp();
    this.startUdpResponder();
    this.startMdns();
    this.timer = setInterval(() => {
      this.sendBroadcast(null);
      this.queryMdns();
      this.pruneStale();
    }, 2500);
  }

  scanNow() {
    this.sendBroadcast(null);
    this.queryMdns();
  }

  getDevices(): DiscoveredLanDevice[] {
    return Array.from(this.devices.values()).sort((a, b) => a.name.localeCompare(b.name));
  }

  async resolveById(targetId: string, timeoutMs = 4500): Promise<DiscoveredLanDevice | null> {
    const clean = targetId.replace(/\D/g, '');
    if (clean.length !== 9) return null;

    const existing = this.findById(clean);
    if (existing) return existing;

    this.sendBroadcast(clean);
    this.queryMdns();

    const deadline = Date.now() + timeoutMs;
    while (Date.now() < deadline) {
      await new Promise((r) => setTimeout(r, 250));
      const found = this.findById(clean);
      if (found) return found;
      if ((deadline - Date.now()) % 1200 < 250) {
        this.sendBroadcast(clean);
      }
    }
    return this.findById(clean);
  }

  private findById(cleanId: string): DiscoveredLanDevice | null {
    for (const dev of this.devices.values()) {
      if (dev.id === cleanId) return dev;
    }
    return null;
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
    if (this.udpResponderSocket) {
      try {
        this.udpResponderSocket.close();
      } catch {
        // ignore
      }
      this.udpResponderSocket = null;
    }
    if (this.mdnsClient) {
      try {
        this.mdnsClient.destroy();
      } catch {
        // ignore
      }
      this.mdnsClient = null;
    }
  }

  private startUdp() {
    try {
      const sock = dgram.createSocket({ type: 'udp4', reuseAddr: true });
      sock.on('error', () => {});
      sock.on('message', (msg, rinfo) => {
        try {
          const data = JSON.parse(msg.toString('utf8'));
          if (data?.type !== 'discover_res' || !data.id || data.id === this.senderId) return;
          this.upsertDevice({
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
        this.sendBroadcast(null);
      });
      this.udpSocket = sock;
    } catch {
      // ignore
    }
  }

  private startUdpResponder() {
    try {
      const sock = dgram.createSocket({ type: 'udp4', reuseAddr: true });
      sock.on('error', () => {});
      sock.on('message', (msg, rinfo) => {
        const ad = this.hostAd;
        if (!ad) return;
        try {
          const req = JSON.parse(msg.toString('utf8'));
          if (req?.type !== 'discover_req') return;
          if (req.senderId === ad.id) return;
          if (req.targetId && String(req.targetId) !== ad.id) return;
          const res = JSON.stringify({
            v: 1,
            type: 'discover_res',
            nonce: String(req.nonce || ''),
            id: ad.id,
            name: ad.name,
            platform: 'windows',
            role: 'both',
            port: ad.port,
            fp: ad.fpHint.slice(0, 16),
            busy: ad.busy,
            ipConnectEnabled: ad.ipConnectEnabled,
          });
          const buf = Buffer.from(res, 'utf8');
          sock.send(buf, 0, buf.length, rinfo.port, rinfo.address);
        } catch {
          // ignore malformed packet
        }
      });
      sock.bind(this.udpPort);
      this.udpResponderSocket = sock;
    } catch {
      // ignore if port busy
    }
  }

  private startMdns() {
    try {
      const client = mdns();
      client.on('error', () => {});
      client.on('response', (response) => {
        const all = [...(response.answers || []), ...(response.additionals || [])] as Array<{
          type: string;
          name: string;
          data?: unknown;
        }>;
        const srv = all.find((r) => r.type === 'SRV' && r.name.includes('_moremta._tcp'));
        const aRec = all.find((r) => r.type === 'A' && typeof r.data === 'string');
        const txt = all.find((r) => r.type === 'TXT' && r.name.includes('_moremta._tcp'));
        if (!srv || !aRec) return;

        const kv: Record<string, string> = {};
        if (txt && Array.isArray(txt.data)) {
          for (const entry of txt.data) {
            const str = Buffer.isBuffer(entry) ? entry.toString('utf8') : String(entry);
            const idx = str.indexOf('=');
            if (idx > 0) kv[str.slice(0, idx)] = str.slice(idx + 1);
          }
        }
        const id = kv.id || srv.name.replace(/^Moremta-/, '').replace(/\..*$/, '');
        if (!id || id === this.senderId) return;
        const srvData = srv.data as { port?: number } | undefined;
        this.upsertDevice({
          id,
          name: kv.name || srv.name.split('.')[0],
          ip: String(aRec.data),
          port: srvData?.port || 47800,
          platform: kv.platform || 'android',
          role: kv.role || 'host',
          fpHint: kv.fp || '',
          busy: kv.busy === '1',
          ipConnectEnabled: kv.ip_ok !== '0',
          source: 'mdns',
          lastSeenMs: Date.now(),
        });
      });
      this.mdnsClient = client;
      this.queryMdns();
    } catch {
      // ignore
    }
  }

  private queryMdns() {
    try {
      this.mdnsClient?.query({
        questions: [{ name: '_moremta._tcp.local', type: 'PTR' }],
      });
    } catch {
      // ignore
    }
  }

  private sendBroadcast(targetId: string | null) {
    const sock = this.udpSocket;
    if (!sock) return;
    const req = JSON.stringify({
      v: 1,
      type: 'discover_req',
      targetId,
      senderId: this.senderId,
      nonce: generateRandomHex(8),
    });
    const buf = Buffer.from(req, 'utf8');
    for (const addr of getBroadcastAddresses()) {
      try {
        sock.send(buf, 0, buf.length, this.udpPort, addr);
      } catch {
        // ignore
      }
    }
  }

  private upsertDevice(dev: DiscoveredLanDevice) {
    const key = `${dev.id}@${dev.ip}`;
    this.devices.set(key, dev);
    this.emitList();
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
    this.onUpdate(this.getDevices());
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
          const bcast = ipParts.map((p, idx) => p | (~maskParts[idx] & 255)).join('.');
          set.add(bcast);
        }
      }
    }
  }
  return Array.from(set);
}
