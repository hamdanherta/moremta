import { DurableObject } from 'cloudflare:workers';

export interface Env {
  RELAY_ROOM: DurableObjectNamespace<RelayRoom>;
}

/**
 * Moremta Internet Relay (Cloudflare Workers + SQLite Durable Object + WebSocket Hibernation).
 * - Host (HP Android / Windows PC) membuka koneksi outbound ke /ws/host?id=<9digit>
 * - Controller membuka koneksi ke /ws/control?target=<9digit>
 * - Semua frame teks (JSON) & biner (video 0x01, audio 0x02) diteruskan transparan secara real-time!
 */
export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === '/' || url.pathname === '/health') {
      return new Response(JSON.stringify({ ok: true, service: 'moremta-relay', ts: Date.now() }), {
        headers: { 'content-type': 'application/json' },
      });
    }

    if (url.pathname === '/status') {
      const rawIds = (url.searchParams.get('ids') || '').split(',').map((s) => s.replace(/\D/g, '')).filter((s) => s.length === 9);
      const uniqueIds = Array.from(new Set(rawIds)).slice(0, 30);
      const result: Record<string, boolean> = {};
      await Promise.all(
        uniqueIds.map(async (id) => {
          try {
            const stub = env.RELAY_ROOM.get(env.RELAY_ROOM.idFromName(id));
            const res = await stub.fetch('https://relay.internal/is-online');
            const data = (await res.json()) as { online?: boolean };
            result[id] = Boolean(data.online);
          } catch {
            result[id] = false;
          }
        }),
      );
      return new Response(JSON.stringify({ ok: true, status: result, ts: Date.now() }), {
        headers: { 'content-type': 'application/json', 'access-control-allow-origin': '*' },
      });
    }

    if (url.pathname === '/ws/host' || url.pathname === '/ws/control') {
      const targetId = (url.searchParams.get('id') || url.searchParams.get('target') || '').replace(/\D/g, '');
      if (targetId.length !== 9) {
        return new Response('Invalid 9-digit device ID', { status: 400 });
      }
      const stub = env.RELAY_ROOM.get(env.RELAY_ROOM.idFromName(targetId));
      return stub.fetch(request);
    }

    return new Response('Moremta Relay', { status: 404 });
  },
};

export class RelayRoom extends DurableObject<Env> {
  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname === '/is-online') {
      const online = this.ctx.getWebSockets('host').length > 0;
      return new Response(JSON.stringify({ online }), {
        headers: { 'content-type': 'application/json' },
      });
    }
    const upgradeHeader = request.headers.get('Upgrade');
    if (!upgradeHeader || upgradeHeader.toLowerCase() !== 'websocket') {
      return new Response('Expected WebSocket upgrade', { status: 426 });
    }

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);

    if (url.pathname === '/ws/host') {
      // Tutup koneksi host lama (jika reconnect)
      for (const oldHost of this.ctx.getWebSockets('host')) {
        try {
          oldHost.close(1000, 'Host reconnected');
        } catch {
          // ignore
        }
      }
      this.ctx.acceptWebSocket(server, ['host']);
      try {
        server.send(JSON.stringify({ v: 1, type: 'relay_registered', ts: Date.now(), payload: { ok: true } }));
      } catch {
        // ignore
      }
      return new Response(null, { status: 101, webSocket: client });
    }

    if (url.pathname === '/ws/control') {
      const hosts = this.ctx.getWebSockets('host');
      if (hosts.length === 0) {
        this.ctx.acceptWebSocket(server, ['rejected']);
        try {
          server.send(
            JSON.stringify({
              v: 1,
              type: 'error',
              ts: Date.now(),
              payload: {
                code: 'ERR_HOST_OFFLINE',
                message: 'Perangkat dengan ID tersebut sedang offline / belum terhubung ke internet.',
                recoverable: false,
              },
            }),
          );
          server.close(1013, 'Host offline');
        } catch {
          // ignore
        }
        return new Response(null, { status: 101, webSocket: client });
      }

      // Hanya 1 controller aktif per host pada satu waktu
      for (const oldCtrl of this.ctx.getWebSockets('controller')) {
        try {
          oldCtrl.close(1000, 'Replaced by new controller');
        } catch {
          // ignore
        }
      }

      this.ctx.acceptWebSocket(server, ['controller']);
      for (const h of hosts) {
        try {
          h.send(JSON.stringify({ v: 1, type: 'relay_peer_connected', ts: Date.now(), payload: {} }));
        } catch {
          // ignore
        }
      }
      return new Response(null, { status: 101, webSocket: client });
    }

    return new Response('Not found', { status: 404 });
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
    const tags = this.ctx.getTags(ws);
    if (tags.includes('host')) {
      // Heartbeat dari host tidak perlu diteruskan ke controller
      if (typeof message === 'string' && message.includes('"relay_ping"')) {
        try {
          ws.send(JSON.stringify({ v: 1, type: 'relay_pong', ts: Date.now(), payload: {} }));
        } catch {
          // ignore
        }
        return;
      }
      const controllers = this.ctx.getWebSockets('controller');
      for (const ctrl of controllers) {
        try {
          ctrl.send(message);
        } catch {
          // ignore
        }
      }
      return;
    }

    if (tags.includes('controller')) {
      const hosts = this.ctx.getWebSockets('host');
      if (hosts.length === 0) {
        try {
          ws.close(1013, 'Host disconnected');
        } catch {
          // ignore
        }
        return;
      }
      let delivered = 0;
      for (const h of hosts) {
        try {
          h.send(message);
          delivered++;
        } catch {
          try {
            h.close(1011, 'Host send failed');
          } catch {
            // ignore
          }
        }
      }
      if (delivered === 0) {
        try {
          ws.close(1013, 'Host unreachable');
        } catch {
          // ignore
        }
      }
    }
  }

  async webSocketClose(ws: WebSocket): Promise<void> {
    const tags = this.ctx.getTags(ws);
    if (tags.includes('controller')) {
      for (const h of this.ctx.getWebSockets('host')) {
        try {
          h.send(JSON.stringify({ v: 1, type: 'relay_peer_disconnected', ts: Date.now(), payload: {} }));
        } catch {
          // ignore
        }
      }
    } else if (tags.includes('host')) {
      const remainingHosts = this.ctx.getWebSockets('host').filter((h) => h !== ws);
      if (remainingHosts.length === 0) {
        for (const ctrl of this.ctx.getWebSockets('controller')) {
          try {
            ctrl.close(1012, 'Host offline');
          } catch {
            // ignore
          }
        }
      }
    }
  }

  async webSocketError(ws: WebSocket): Promise<void> {
    await this.webSocketClose(ws);
  }
}
