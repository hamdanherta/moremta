import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import WebSocket from 'ws';
import {
  createEnvelope,
  encodeFileChunkFrame,
} from '../src/protocol/protocol';

const DEFAULT_RELAY_URL = 'wss://moremta-relay.hamdanerbic.workers.dev';
const MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024 * 1024; // 10 GB
const LAN_CHUNK_SIZE = 256 * 1024; // 256 KB on local LAN
const RELAY_CHUNK_SIZE = 128 * 1024; // 128 KB over Internet Relay

export interface DirectFileTransferUpdate {
  transferId: string;
  direction: 'outgoing' | 'incoming';
  peerName: string;
  fileName: string;
  sizeBytes: number;
  bytesTransferred: number;
  status: 'connecting' | 'transferring' | 'verifying' | 'completed' | 'failed' | 'rejected' | 'cancelled';
  viaLan?: boolean;
  batchIndex?: number;
  batchTotal?: number;
  savedPath?: string;
  errorMessage?: string;
}

let activeCancelFn: (() => void) | null = null;

export function cancelActiveDirectTransfer(): boolean {
  if (activeCancelFn) {
    activeCancelFn();
    activeCancelFn = null;
    return true;
  }
  return false;
}

export function computeFileSha256Streaming(filePath: string): Promise<string> {
  return new Promise((resolve, reject) => {
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(filePath, { highWaterMark: 256 * 1024 });
    stream.on('data', (chunk) => hash.update(chunk));
    stream.on('end', () => resolve(hash.digest('hex')));
    stream.on('error', reject);
  });
}

function isPrivateLanIp(ip?: string | null): boolean {
  if (!ip) return false;
  return /^(192\.168\.|10\.|172\.(1[6-9]|2\d|3[0-1])\.)/.test(ip.trim());
}

function tryOpenSocket(url: string, isLan: boolean, timeoutMs: number): Promise<WebSocket | null> {
  return new Promise((resolve) => {
    let done = false;
    const ws = new WebSocket(url, {
      handshakeTimeout: timeoutMs,
      rejectUnauthorized: !isLan,
    });
    const timer = setTimeout(() => {
      if (!done) {
        done = true;
        try {
          ws.terminate();
        } catch {
          // ignore
        }
        resolve(null);
      }
    }, timeoutMs);
    ws.once('open', () => {
      if (!done) {
        done = true;
        clearTimeout(timer);
        resolve(ws);
      }
    });
    ws.once('error', () => {
      if (!done) {
        done = true;
        clearTimeout(timer);
        resolve(null);
      }
    });
  });
}

export async function sendFileDirectViaRelay(params: {
  targetDeviceId9: string;
  targetDeviceName: string;
  targetLastIp?: string | null;
  targetPort?: number;
  senderClientId: string;
  senderName: string;
  filePath: string;
  batchIndex?: number;
  batchTotal?: number;
  relayBaseUrl?: string;
  onUpdate: (u: DirectFileTransferUpdate) => void;
}): Promise<{ ok: boolean; error?: string }> {
  const cleanId = params.targetDeviceId9.replace(/\D/g, '');
  if (cleanId.length !== 9) {
    return { ok: false, error: 'ID perangkat tujuan tidak valid.' };
  }
  const stat = fs.statSync(params.filePath);
  if (stat.size > MAX_FILE_SIZE_BYTES) {
    return { ok: false, error: 'Ukuran file melebihi batas maksimal 10 GB.' };
  }
  const fileName = path.basename(params.filePath);
  const transferId = crypto.randomUUID();
  let cancelled = false;
  let viaLan = false;

  const emit = (partial: Partial<DirectFileTransferUpdate>) => {
    params.onUpdate({
      transferId,
      direction: 'outgoing',
      peerName: params.targetDeviceName || cleanId,
      fileName,
      sizeBytes: stat.size,
      bytesTransferred: 0,
      status: 'connecting',
      viaLan,
      batchIndex: params.batchIndex,
      batchTotal: params.batchTotal,
      ...partial,
    });
  };

  emit({ status: 'connecting', bytesTransferred: 0 });

  // Streaming SHA-256 (aman hingga 10 GB, RAM < 5 MB!)
  let sha256: string;
  try {
    sha256 = await computeFileSha256Streaming(params.filePath);
  } catch (err) {
    const msg = err instanceof Error ? err.message : 'Gagal membaca file.';
    emit({ status: 'failed', errorMessage: msg });
    return { ok: false, error: msg };
  }
  if (cancelled) {
    emit({ status: 'cancelled', errorMessage: 'Pengiriman dibatalkan.' });
    return { ok: false, error: 'Dibatalkan' };
  }

  // LAN Fast-Path jika satu jaringan lokal (jauh lebih cepat!), otomatis fallback ke Cloudflare Relay
  let ws: WebSocket | null = null;
  if (!params.relayBaseUrl && isPrivateLanIp(params.targetLastIp)) {
    const lanPort = params.targetPort || 47800;
    const lanWs = await tryOpenSocket(`wss://${params.targetLastIp}:${lanPort}/ws/control`, true, 900);
    if (lanWs) {
      ws = lanWs;
      viaLan = true;
    }
  }
  if (!ws) {
    const baseUrl = (params.relayBaseUrl || DEFAULT_RELAY_URL).replace(/\/+$/, '');
    const wsUrl = `${baseUrl}/ws/control?target=${cleanId}`;
    ws = await tryOpenSocket(wsUrl, false, 10000);
    viaLan = false;
  }

  if (!ws) {
    emit({ status: 'failed', errorMessage: 'Gagal terhubung ke perangkat tujuan. Pastikan perangkat online.' });
    return { ok: false, error: 'Gagal terhubung.' };
  }

  const chunkSize = viaLan ? LAN_CHUNK_SIZE : RELAY_CHUNK_SIZE;
  const maxInFlight = viaLan ? 4 * 1024 * 1024 : 1 * 1024 * 1024; // Sliding window: 4 MB LAN / 1 MB Relay

  return new Promise((resolve) => {
    let settled = false;
    let sending = false;
    let ackedBytes = 0;
    let wakeAckWaiter: (() => void) | null = null;

    const finish = (ok: boolean, error?: string) => {
      if (settled) return;
      settled = true;
      activeCancelFn = null;
      if (wakeAckWaiter) wakeAckWaiter();
      try {
        ws!.close(1000, ok ? 'Done' : 'Error');
      } catch {
        // ignore
      }
      resolve({ ok, error });
    };

    activeCancelFn = () => {
      if (settled) return;
      cancelled = true;
      try {
        if (ws!.readyState === WebSocket.OPEN) {
          ws!.send(JSON.stringify(createEnvelope('file_cancel', { transferId, reason: 'USER_CANCELLED' })));
        }
      } catch {
        // ignore
      }
      emit({ status: 'cancelled', bytesTransferred: ackedBytes, errorMessage: 'Pengiriman dibatalkan.' });
      finish(false, 'Pengiriman dibatalkan.');
    };

    const timeout = setTimeout(() => {
      if (!sending && !settled) {
        emit({ status: 'failed', errorMessage: 'Waktu koneksi habis. Pastikan perangkat tujuan sedang online.' });
        finish(false, 'Waktu koneksi habis.');
      }
    }, 15000);

    // Send hello (file_only)
    ws!.send(
      JSON.stringify(
        createEnvelope('hello', {
          clientId: params.senderClientId,
          clientName: params.senderName,
          platform: 'windows',
          appVersion: '4.6.0',
          connectMethod: 'id',
          targetId: cleanId,
          clientNonce: crypto.randomBytes(16).toString('hex'),
          purpose: 'file_only',
        }),
      ),
    );

    ws!.on('message', async (raw, isBinary) => {
      if (isBinary) return;
      let env: { type: string; payload?: Record<string, unknown> };
      try {
        env = JSON.parse(raw.toString('utf8'));
      } catch {
        return;
      }
      const p = env.payload || {};

      if (env.type === 'hello_ack') {
        const remoteId = String(p.hostId || '').replace(/\D/g, '');
        if (viaLan && remoteId && remoteId !== cleanId) {
          clearTimeout(timeout);
          emit({ status: 'failed', errorMessage: 'ID perangkat LAN tidak cocok. Silakan coba lagi.' });
          finish(false, 'ID tidak cocok.');
        }
        return;
      }

      if (env.type === 'error') {
        clearTimeout(timeout);
        const rawMsg = String(p.message || 'Perangkat tujuan sedang offline.');
        const cleanMsg = rawMsg.replace(/^ERR_[A-Z0-9_]+\s*[:\-–]?\s*/i, '').trim() || 'Perangkat tujuan sedang offline.';
        emit({ status: 'failed', errorMessage: cleanMsg });
        finish(false, cleanMsg);
        return;
      }

      if (env.type === 'file_cancel') {
        clearTimeout(timeout);
        cancelled = true;
        emit({ status: 'cancelled', bytesTransferred: ackedBytes, errorMessage: 'Pengiriman dibatalkan oleh perangkat tujuan.' });
        finish(false, 'Dibatalkan.');
        return;
      }

      if (env.type === 'file_progress') {
        const rec = Number(p.bytesReceived || 0);
        if (rec > ackedBytes) {
          ackedBytes = Math.min(stat.size, rec);
          emit({ status: 'transferring', bytesTransferred: ackedBytes });
          if (wakeAckWaiter) {
            const fn = wakeAckWaiter;
            wakeAckWaiter = null;
            fn();
          }
        }
        return;
      }

      if (env.type === 'auth_accept') {
        ws!.send(
          JSON.stringify(
            createEnvelope('file_offer', {
              transferId,
              fileName,
              mimeType: 'application/octet-stream',
              sizeBytes: stat.size,
              sha256,
              chunkSize,
            }),
          ),
        );
        return;
      }

      if (env.type === 'file_reject') {
        clearTimeout(timeout);
        emit({ status: 'rejected', errorMessage: 'Pengiriman file ditolak perangkat tujuan.' });
        finish(false, 'Ditolak perangkat tujuan.');
        return;
      }

      if (env.type === 'file_accept' && !sending) {
        sending = true;
        clearTimeout(timeout);
        const startOffset = Number(p.resumeOffset || 0);
        ackedBytes = startOffset;
        emit({ status: 'transferring', bytesTransferred: startOffset });

        try {
          const fd = fs.openSync(params.filePath, 'r');
          const buf = Buffer.allocUnsafe(chunkSize);
          let offset = startOffset;

          try {
            while (offset < stat.size) {
              if (cancelled || settled) break;
              if (ws!.readyState !== WebSocket.OPEN) {
                throw new Error('Koneksi terputus saat mengirim file.');
              }

              // Sliding-Window Flow Control: tunggu ACK penerima agar tidak pernah drop chunk / stuck!
              while (offset - ackedBytes >= maxInFlight && !cancelled && !settled && ws!.readyState === WebSocket.OPEN) {
                await new Promise<void>((resWait) => {
                  const t = setTimeout(() => {
                    if (wakeAckWaiter === onWake) wakeAckWaiter = null;
                    resWait();
                  }, 1500);
                  const onWake = () => {
                    clearTimeout(t);
                    resWait();
                  };
                  wakeAckWaiter = onWake;
                });
              }
              if (cancelled || settled) break;

              // Socket write buffer backpressure
              while (ws!.bufferedAmount > maxInFlight && !cancelled && !settled && ws!.readyState === WebSocket.OPEN) {
                await new Promise((r) => setTimeout(r, 15));
              }
              if (cancelled || settled) break;

              const bytesRead = fs.readSync(fd, buf, 0, chunkSize, offset);
              if (bytesRead <= 0) break;
              const slice = new Uint8Array(buf.buffer, buf.byteOffset, bytesRead);
              const frame = encodeFileChunkFrame(transferId, offset, slice);
              ws!.send(Buffer.from(frame));
              offset += bytesRead;

              // Jika belum ada ACK (file kecil < 512KB), tampilkan progres mulus maksimal 95% sampai diverifikasi penerima
              if (ackedBytes === 0 && stat.size > 0) {
                const softDisplay = Math.min(Math.floor(stat.size * 0.95), offset);
                emit({ status: 'transferring', bytesTransferred: softDisplay });
              }
            }
          } finally {
            fs.closeSync(fd);
          }

          if (cancelled || settled) return;

          // Tunggu socket flush penuh sebelum kirim file_complete
          while (ws!.bufferedAmount > 0 && !cancelled && !settled && ws!.readyState === WebSocket.OPEN) {
            await new Promise((r) => setTimeout(r, 20));
          }
          if (cancelled || settled) return;

          emit({ status: 'verifying', bytesTransferred: Math.max(ackedBytes, Math.floor(stat.size * 0.98)) });
          ws!.send(
            JSON.stringify(
              createEnvelope('file_complete', {
                transferId,
                sha256,
                sizeBytes: stat.size,
              }),
            ),
          );
        } catch (err) {
          if (!cancelled && !settled) {
            const msg = err instanceof Error ? err.message : 'Gagal mengirim file.';
            emit({ status: 'failed', errorMessage: msg });
            finish(false, msg);
          }
        }
        return;
      }

      if (env.type === 'file_complete') {
        emit({
          status: 'completed',
          bytesTransferred: stat.size,
          savedPath: typeof p.savedPath === 'string' ? p.savedPath : undefined,
        });
        finish(true);
      }
    });

    ws!.on('error', () => {
      clearTimeout(timeout);
      if (!settled) {
        emit({ status: 'failed', errorMessage: 'Gagal terhubung ke perangkat tujuan. Periksa koneksi internet.' });
        finish(false, 'Gagal terhubung.');
      }
    });

    ws!.on('close', () => {
      clearTimeout(timeout);
      if (!settled) {
        emit({ status: 'failed', errorMessage: 'Koneksi terputus sebelum pengiriman selesai.' });
        finish(false, 'Koneksi terputus.');
      }
    });
  });
}
