import React, { useEffect, useRef, useState } from 'react';
import {
  computeNormalizedCanvasTap,
  createEnvelope,
  decodeBinaryVideoFrame,
  DEFAULT_PORT,
  ErrorPayload,
  HelloAckPayload,
  HostStatePayload,
  isProtocolVersionCompatible,
  MessageEnvelope,
  PongPayload,
  VideoConfigPayload,
  WS_CONTROL_PATH,
} from './protocol/protocol';
import { H264WebCodecsPlayer, PlayerStats } from './video/H264WebCodecsPlayer';

declare global {
  interface Window {
    moremtaDesktop?: {
      deviceName: string;
      platform: string;
      appVersion: string;
    };
  }
}

type ConnectionStatus = 'idle' | 'connecting' | 'connected' | 'error';

interface TapRipple {
  id: number;
  xPercent: number;
  yPercent: number;
}

export default function App() {
  const [hostIp, setHostIp] = useState('');
  const [port, setPort] = useState(String(DEFAULT_PORT));
  const [status, setStatus] = useState<ConnectionStatus>('idle');
  const [statusText, setStatusText] = useState('Masukkan IP HP Android lalu klik Hubungkan.');
  const [errorText, setErrorText] = useState<string | null>(null);
  const [hostName, setHostName] = useState<string | null>(null);
  const [accessibilityActive, setAccessibilityActive] = useState<boolean | null>(null);
  const [pingMs, setPingMs] = useState<number | null>(null);
  const [stats, setStats] = useState<PlayerStats>({
    fps: 0,
    width: 0,
    height: 0,
    codec: '-',
    decodedFrames: 0,
    droppedFrames: 0,
  });
  const [ripple, setRipple] = useState<TapRipple | null>(null);

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const wsRef = useRef<WebSocket | null>(null);
  const playerRef = useRef<H264WebCodecsPlayer | null>(null);
  const pingTimerRef = useRef<number | null>(null);
  const pingSeqRef = useRef(0);

  const webCodecsSupported = H264WebCodecsPlayer.isSupported();

  const cleanupConnection = (nextStatus: ConnectionStatus, message: string, error: string | null = null) => {
    if (pingTimerRef.current !== null) {
      window.clearInterval(pingTimerRef.current);
      pingTimerRef.current = null;
    }
    if (wsRef.current) {
      const ws = wsRef.current;
      wsRef.current = null;
      ws.onopen = null;
      ws.onmessage = null;
      ws.onerror = null;
      ws.onclose = null;
      if (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING) {
        ws.close();
      }
    }
    playerRef.current?.reset();
    setStatus(nextStatus);
    setStatusText(message);
    setErrorText(error);
    setPingMs(null);
    if (nextStatus !== 'connected') {
      setHostName(null);
      setAccessibilityActive(null);
    }
  };

  useEffect(() => {
    return () => {
      cleanupConnection('idle', 'Terputus');
      playerRef.current?.destroy();
      playerRef.current = null;
    };
  }, []);

  const sendJson = (type: string, payload: Record<string, unknown>) => {
    const ws = wsRef.current;
    if (!ws || ws.readyState !== WebSocket.OPEN) return;
    ws.send(JSON.stringify(createEnvelope(type, payload)));
  };

  const handleConnect = (e: React.FormEvent) => {
    e.preventDefault();
    if (!webCodecsSupported) {
      setErrorText('Browser/Electron ini tidak mendukung WebCodecs VideoDecoder.');
      return;
    }

    const trimmedIp = hostIp.trim();
    const numericPort = Number(port.trim());
    if (!trimmedIp) {
      setErrorText('Alamat IP HP Android belum diisi.');
      return;
    }
    if (!Number.isInteger(numericPort) || numericPort < 1024 || numericPort > 65535) {
      setErrorText('Port harus angka antara 1024 sampai 65535.');
      return;
    }

    cleanupConnection('connecting', `Menghubungkan ke ${trimmedIp}:${numericPort}...`, null);

    if (!playerRef.current && canvasRef.current) {
      playerRef.current = new H264WebCodecsPlayer(canvasRef.current, {
        onStats: (nextStats) => setStats(nextStats),
        onError: (msg) => setErrorText(msg),
        onNeedKeyFrame: () => sendJson('video_control', { action: 'request_keyframe' }),
      });
    }

    const wsUrl = `ws://${trimmedIp}:${numericPort}${WS_CONTROL_PATH}`;
    const ws = new WebSocket(wsUrl);
    ws.binaryType = 'arraybuffer';
    wsRef.current = ws;

    ws.onopen = () => {
      const desktopInfo = window.moremtaDesktop;
      sendJson('hello', {
        clientId: 'windows-poc-client',
        clientName: desktopInfo?.deviceName ?? 'Windows PC',
        platform: 'windows',
        appVersion: desktopInfo?.appVersion ?? '0.1.0-poc',
        connectMethod: 'ip',
        purpose: 'control',
      });

      pingTimerRef.current = window.setInterval(() => {
        pingSeqRef.current += 1;
        sendJson('ping', { seq: pingSeqRef.current, sentAtMs: Date.now() });
      }, 3000);
    };

    ws.onmessage = (event) => {
      if (event.data instanceof ArrayBuffer) {
        try {
          const packet = decodeBinaryVideoFrame(event.data);
          void playerRef.current?.feedPacket(packet);
        } catch (err) {
          const message = err instanceof Error ? err.message : String(err);
          setErrorText(`Frame video tidak valid: ${message}`);
        }
        return;
      }

      if (typeof event.data !== 'string') return;
      let env: MessageEnvelope;
      try {
        env = JSON.parse(event.data) as MessageEnvelope;
      } catch {
        return;
      }

      if (!isProtocolVersionCompatible(env.v)) {
        cleanupConnection(
          'error',
          'Koneksi dihentikan.',
          'Versi aplikasi tidak cocok. Silakan perbarui aplikasi Moremta di kedua perangkat.',
        );
        return;
      }

      switch (env.type) {
        case 'hello_ack': {
          const ack = env.payload as unknown as HelloAckPayload;
          setHostName(ack.hostName);
          setStatus('connected');
          setStatusText(`Terhubung ke ${ack.hostName} (${trimmedIp}:${numericPort})`);
          setErrorText(null);
          break;
        }
        case 'video_config': {
          const cfg = env.payload as unknown as VideoConfigPayload;
          setStats((prev) => ({ ...prev, width: cfg.width, height: cfg.height }));
          break;
        }
        case 'host_state': {
          const st = env.payload as unknown as HostStatePayload;
          setAccessibilityActive(st.accessibilityActive);
          if (st.screenLocked || !st.captureActive) {
            setErrorText('Tangkap layar di HP berhenti (kemungkinan layar terkunci atau izin dihentikan).');
          }
          break;
        }
        case 'pong': {
          const pong = env.payload as unknown as PongPayload;
          setPingMs(Math.max(0, Date.now() - pong.echoSentAtMs));
          break;
        }
        case 'error': {
          const err = env.payload as unknown as ErrorPayload;
          setErrorText(`${err.message} (${err.code})`);
          if (!err.recoverable) {
            cleanupConnection('error', 'Koneksi ditolak oleh host.', `${err.message} (${err.code})`);
          }
          break;
        }
        case 'disconnect': {
          cleanupConnection('idle', 'Sesi diputus oleh HP Host.');
          break;
        }
      }
    };

    ws.onerror = () => {
      cleanupConnection(
        'error',
        'Gagal terhubung ke HP Android.',
        `Tidak dapat menjangkau ${trimmedIp}:${numericPort}. Pastikan HP dan PC di Wi-Fi yang sama, Host sudah dijalankan di HP, dan tidak diblokir firewall/AP isolation.`,
      );
    };

    ws.onclose = () => {
      if (wsRef.current === ws) {
        cleanupConnection('idle', 'Koneksi terputus.');
      }
    };
  };

  const handleDisconnect = () => {
    sendJson('disconnect', { reason: 'USER_DISCONNECTED' });
    cleanupConnection('idle', 'Sesi diputus.');
  };

  const handleCanvasClick = (e: React.MouseEvent<HTMLCanvasElement>) => {
    if (status !== 'connected' || !canvasRef.current) return;
    const rect = canvasRef.current.getBoundingClientRect();
    const norm = computeNormalizedCanvasTap(e.clientX, e.clientY, rect);
    if (!norm) return;

    setRipple({
      id: Date.now(),
      xPercent: norm.x * 100,
      yPercent: norm.y * 100,
    });

    sendJson('input_gesture', {
      gesture: 'tap',
      x1: norm.x,
      y1: norm.y,
      durationMs: 50,
    });
  };

  return (
    <div className="min-h-screen flex flex-col bg-[#F4F7FB] text-[#0F172A]">
      {/* Header Kontrol Koneksi */}
      <header className="bg-white border-b border-[#E2E8F0] px-6 py-4 shadow-xs">
        <div className="max-w-6xl mx-auto flex flex-wrap items-center justify-between gap-4">
          <div>
            <div className="flex items-center gap-2.5">
              <span
                className={`inline-block w-2.5 h-2.5 rounded-full ${
                  status === 'connected'
                    ? 'bg-[#22C55E]'
                    : status === 'connecting'
                      ? 'bg-[#2563EB] animate-pulse'
                      : status === 'error'
                        ? 'bg-[#EF4444]'
                        : 'bg-[#94A3B8]'
                }`}
              />
              <h1 className="text-lg font-bold tracking-tight">Moremta</h1>
              <span className="text-xs font-semibold uppercase tracking-wider text-[#64748B]">
                Fase 1 — Bukti Teknis
              </span>
            </div>
            <p className="text-xs text-[#64748B] mt-0.5">{statusText}</p>
          </div>

          <form onSubmit={handleConnect} className="flex flex-wrap items-center gap-2">
            <input
              type="text"
              value={hostIp}
              onChange={(e) => setHostIp(e.target.value)}
              placeholder="IP HP (mis. 192.168.1.15)"
              disabled={status === 'connected' || status === 'connecting'}
              className="w-52 px-3 py-2 text-sm bg-white border border-[#E2E8F0] rounded-lg focus:outline-none focus:ring-2 focus:ring-[#2563EB] disabled:bg-slate-100"
            />
            <input
              type="text"
              value={port}
              onChange={(e) => setPort(e.target.value)}
              placeholder="Port"
              disabled={status === 'connected' || status === 'connecting'}
              className="w-24 px-3 py-2 text-sm bg-white border border-[#E2E8F0] rounded-lg font-mono focus:outline-none focus:ring-2 focus:ring-[#2563EB] disabled:bg-slate-100"
            />
            {status === 'connected' ? (
              <>
                <button
                  type="button"
                  onClick={() => sendJson('video_control', { action: 'request_keyframe' })}
                  className="px-3.5 py-2 text-sm font-medium rounded-lg border border-[#E2E8F0] bg-white hover:bg-slate-50 active:scale-[0.98] transition-all cursor-pointer"
                >
                  Segarkan Gambar
                </button>
                <button
                  type="button"
                  onClick={handleDisconnect}
                  className="px-4 py-2 text-sm font-semibold text-white bg-[#EF4444] hover:bg-red-600 active:scale-[0.98] rounded-lg transition-all cursor-pointer"
                >
                  Putuskan
                </button>
              </>
            ) : (
              <button
                type="submit"
                disabled={status === 'connecting'}
                className="px-4 py-2 text-sm font-semibold text-white bg-[#2563EB] hover:bg-[#1D4ED8] active:scale-[0.98] disabled:opacity-60 rounded-lg transition-all cursor-pointer"
              >
                {status === 'connecting' ? 'Menghubungkan...' : '→ Hubungkan'}
              </button>
            )}
          </form>
        </div>
      </header>

      {/* Banner Error / Peringatan Nyata */}
      {(errorText || accessibilityActive === false) && (
        <div className="max-w-6xl w-full mx-auto px-6 pt-4 space-y-2">
          {errorText && (
            <div className="bg-red-50 border border-red-200 text-red-800 px-4 py-2.5 rounded-xl text-sm flex items-center justify-between gap-4">
              <span>{errorText}</span>
              <button
                type="button"
                onClick={() => setErrorText(null)}
                className="text-xs font-semibold underline cursor-pointer"
              >
                Tutup
              </button>
            </div>
          )}
          {accessibilityActive === false && status === 'connected' && (
            <div className="bg-amber-50 border border-amber-200 text-amber-900 px-4 py-2.5 rounded-xl text-sm">
              Layanan Aksesibilitas di HP belum aktif — layar bisa dilihat, tetapi klik dari Windows belum dapat menyentuh layar HP sampai Aksesibilitas diaktifkan.
            </div>
          )}
        </div>
      )}

      {/* Area Layar HP */}
      <main className="flex-1 flex flex-col items-center justify-center p-6">
        <div className="relative bg-[#0B0F17] rounded-2xl border border-[#1F2937] shadow-lg overflow-hidden flex items-center justify-center max-h-[72vh] max-w-full">
          <canvas
            ref={canvasRef}
            onClick={handleCanvasClick}
            className={`max-h-[72vh] max-w-full w-auto h-auto block ${
              status === 'connected' ? 'cursor-pointer' : 'hidden'
            }`}
          />
          {status === 'connected' && ripple && (
            <span
              key={ripple.id}
              style={{ left: `${ripple.xPercent}%`, top: `${ripple.yPercent}%` }}
              className="pointer-events-none absolute -translate-x-1/2 -translate-y-1/2 w-7 h-7 rounded-full border-2 border-[#3B82F6] bg-[#3B82F6]/25 animate-ping"
            />
          )}
          {status !== 'connected' && (
            <div className="px-10 py-16 text-center max-w-md">
              <p className="text-white text-base font-semibold">Belum ada sesi layar aktif</p>
              <p className="text-slate-400 text-sm mt-2">
                Buka aplikasi Moremta di HP Android, tekan &ldquo;Mulai Berbagi Layar&rdquo;, lalu masukkan alamat IP HP di kolom atas.
              </p>
            </div>
          )}
        </div>

        {/* Metrik Terukur */}
        <div className="mt-4 flex flex-wrap items-center justify-center gap-4 text-xs text-[#64748B] font-mono">
          <span>Host: {hostName ?? '-'}</span>
          <span>•</span>
          <span>
            Resolusi: {stats.width > 0 ? `${stats.width}×${stats.height}` : '-'}
          </span>
          <span>•</span>
          <span>FPS: {status === 'connected' ? stats.fps : 0}</span>
          <span>•</span>
          <span>Ping RTT: {pingMs !== null ? `${pingMs} ms` : '-'}</span>
          <span>•</span>
          <span>Codec: {stats.codec}</span>
        </div>
      </main>
    </div>
  );
}
