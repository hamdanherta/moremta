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
    const fn = activeCancelFn;
    activeCancelFn = null;
    fn();
    return true;
  }
  return false;
}

export function computeFileSha256Streaming(filePath: string, isCancelled?: () => boolean): Promise<string> {
  return new Promise((resolve, reject) => {
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(filePath, { highWaterMark: 256 * 1024 });
    stream.on('data', (chunk) => {
      if (isCancelled?.()) {
        stream.destroy(new Error('CANCELLED'));
        return;
      }
      hash.update(chunk);
    });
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

interface BatchFileItem {
  transferId: string;
  filePath: string;
  fileName: string;
  sizeBytes: number;
  sha256: string;
  batchIndex: number;
  sending: boolean;
  done: boolean;
  ackedBytes: number;
  wakeAckWaiter: (() => void) | null;
}

/**
 * Kirim SATU atau BANYAK file sekaligus SECARA PARALEL (multiplexed) lewat 1 koneksi WebSocket!
 * Semua file langsung tampil & berjalan progresnya secara bersamaan, dengan Sliding-Window ACK
 * per file, LAN Fast-Path otomatis, dan pembatalan real-time ke perangkat tujuan.
 */
export async function sendFilesDirectBatchViaRelay(params: {
  targetDeviceId9: string;
  targetDeviceName: string;
  targetLastIp?: string | null;
  targetPort?: number;
  senderClientId: string;
  senderName: string;
  filePaths: string[];
  relayBaseUrl?: string;
  onUpdate: (u: DirectFileTransferUpdate) => void;
}): Promise<{ ok: boolean; error?: string; count?: number }> {
  const cleanId = params.targetDeviceId9.replace(/\D/g, '');
  if (cleanId.length !== 9) {
    return { ok: false, error: 'ID perangkat tujuan tidak valid.' };
  }
  if (!params.filePaths.length) {
    return { ok: false, error: 'Tidak ada file yang dipilih.' };
  }

  let cancelled = false;
  let viaLan = false;
  const total = params.filePaths.length;
  const items: BatchFileItem[] = [];

  for (let i = 0; i < total; i++) {
    const fp = params.filePaths[i];
    const stat = fs.statSync(fp);
    if (stat.size > MAX_FILE_SIZE_BYTES) {
      return { ok: false, error: `Ukuran file ${path.basename(fp)} melebihi batas maksimal 10 GB.` };
    }
    items.push({
      transferId: crypto.randomUUID(),
      filePath: fp,
      fileName: path.basename(fp),
      sizeBytes: stat.size,
      sha256: '',
      batchIndex: i + 1,
      sending: false,
      done: false,
      ackedBytes: 0,
      wakeAckWaiter: null,
    });
  }

  const emitItem = (item: BatchFileItem, partial: Partial<DirectFileTransferUpdate>) => {
    if (cancelled && partial.status !== 'cancelled') return;
    params.onUpdate({
      transferId: item.transferId,
      direction: 'outgoing',
      peerName: params.targetDeviceName || cleanId,
      fileName: item.fileName,
      sizeBytes: item.sizeBytes,
      bytesTransferred: item.ackedBytes,
      status: 'connecting',
      viaLan,
      batchIndex: item.batchIndex,
      batchTotal: total,
      ...partial,
    });
  };

  activeCancelFn = () => {
    cancelled = true;
  };

  // Emit semua file sekaligus agar langsung muncul berbaris di UI
  for (const item of items) {
    emitItem(item, { status: 'connecting', bytesTransferred: 0 });
  }

  // Hitung SHA-256 streaming semua file secara paralel (aman hingga 10 GB!)
  try {
    await Promise.all(
      items.map(async (item) => {
        item.sha256 = await computeFileSha256Streaming(item.filePath, () => cancelled);
      }),
    );
  } catch (err) {
    activeCancelFn = null;
    if (cancelled) {
      return { ok: false, error: 'Pengiriman dibatalkan.' };
    }
    const msg = err instanceof Error ? err.message : 'Gagal membaca file.';
    for (const item of items) emitItem(item, { status: 'failed', errorMessage: msg });
    return { ok: false, error: msg };
  }

  if (cancelled) {
    activeCancelFn = null;
    return { ok: false, error: 'Pengiriman dibatalkan.' };
  }

  // LAN Fast-Path jika satu jaringan lokal, fallback otomatis ke Cloudflare Relay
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

  if (!ws || cancelled) {
    activeCancelFn = null;
    try {
      ws?.close(1000, 'Cancelled');
    } catch {
      // ignore
    }
    if (!cancelled) {
      for (const item of items) {
        emitItem(item, { status: 'failed', errorMessage: 'Gagal terhubung ke perangkat tujuan. Pastikan perangkat online.' });
      }
    }
    return { ok: false, error: cancelled ? 'Pengiriman dibatalkan.' : 'Gagal terhubung.' };
  }

  const chunkSize = viaLan ? LAN_CHUNK_SIZE : RELAY_CHUNK_SIZE;
  const maxInFlightPerFile = viaLan ? 2 * 1024 * 1024 : 512 * 1024;
  const maxSocketBuffer = viaLan ? 6 * 1024 * 1024 : 2 * 1024 * 1024;
  const itemMap = new Map<string, BatchFileItem>(items.map((it) => [it.transferId, it]));

  return new Promise((resolve) => {
    let settled = false;
    let anyAccepted = false;
    let completedCount = 0;

    const finish = (ok: boolean, error?: string, delayCloseMs = 0) => {
      if (settled) return;
      settled = true;
      activeCancelFn = null;
      for (const it of items) {
        if (it.wakeAckWaiter) {
          const fn = it.wakeAckWaiter;
          it.wakeAckWaiter = null;
          fn();
        }
      }
      const doClose = () => {
        try {
          ws!.close(1000, ok ? 'Done' : 'Cancelled');
        } catch {
          // ignore
        }
      };
      if (delayCloseMs > 0) {
        setTimeout(doClose, delayCloseMs);
      } else {
        doClose();
      }
      resolve({ ok, error, count: completedCount });
    };

    activeCancelFn = () => {
      if (settled) return;
      cancelled = true;
      try {
        if (ws!.readyState === WebSocket.OPEN) {
          for (const it of items) {
            if (!it.done) {
              ws!.send(JSON.stringify(createEnvelope('file_cancel', { transferId: it.transferId, reason: 'USER_CANCELLED' })));
            }
          }
        }
      } catch {
        // ignore
      }
      finish(false, 'Pengiriman dibatalkan.', 150);
    };

    const timeout = setTimeout(() => {
      if (!anyAccepted && !settled) {
        for (const it of items) {
          if (!it.done) {
            emitItem(it, { status: 'failed', errorMessage: 'Waktu koneksi habis. Pastikan perangkat tujuan sedang online.' });
          }
        }
        finish(false, 'Waktu koneksi habis.');
      }
    }, 15000);

    const streamFileWorker = async (item: BatchFileItem, startOffset: number) => {
      item.ackedBytes = startOffset;
      emitItem(item, { status: 'transferring', bytesTransferred: startOffset });

      try {
        const fd = fs.openSync(item.filePath, 'r');
        const buf = Buffer.allocUnsafe(chunkSize);
        let offset = startOffset;

        try {
          while (offset < item.sizeBytes) {
            if (cancelled || settled || item.done) break;
            if (ws!.readyState !== WebSocket.OPEN) {
              throw new Error('Koneksi terputus saat mengirim file.');
            }

            // Sliding-Window ACK per file
            while (offset - item.ackedBytes >= maxInFlightPerFile && !cancelled && !settled && !item.done && ws!.readyState === WebSocket.OPEN) {
              await new Promise<void>((resWait) => {
                const t = setTimeout(() => {
                  if (item.wakeAckWaiter === onWake) item.wakeAckWaiter = null;
                  resWait();
                }, 1200);
                const onWake = () => {
                  clearTimeout(t);
                  resWait();
                };
                item.wakeAckWaiter = onWake;
              });
            }
            if (cancelled || settled || item.done) break;

            // Backpressure bersama untuk semua file paralel
            while (ws!.bufferedAmount > maxSocketBuffer && !cancelled && !settled && !item.done && ws!.readyState === WebSocket.OPEN) {
              await new Promise((r) => setTimeout(r, 15));
            }
            if (cancelled || settled || item.done) break;

            const bytesRead = fs.readSync(fd, buf, 0, chunkSize, offset);
            if (bytesRead <= 0) break;
            const slice = new Uint8Array(buf.buffer, buf.byteOffset, bytesRead);
            const frame = encodeFileChunkFrame(item.transferId, offset, slice);
            ws!.send(Buffer.from(frame));
            offset += bytesRead;

            if (item.ackedBytes === 0 && item.sizeBytes > 0) {
              const softDisplay = Math.min(Math.floor(item.sizeBytes * 0.95), offset);
              emitItem(item, { status: 'transferring', bytesTransferred: softDisplay });
            }

            // Yield singkat agar semua file paralel bergiliran mulus di event loop
            if (total > 1) {
              await new Promise((r) => setImmediate(r));
            }
          }
        } finally {
          fs.closeSync(fd);
        }

        if (cancelled || settled || item.done) return;

        while (ws!.bufferedAmount > maxSocketBuffer && !cancelled && !settled && ws!.readyState === WebSocket.OPEN) {
          await new Promise((r) => setTimeout(r, 20));
        }
        if (cancelled || settled || item.done) return;

        emitItem(item, { status: 'verifying', bytesTransferred: Math.max(item.ackedBytes, Math.floor(item.sizeBytes * 0.98)) });
        ws!.send(
          JSON.stringify(
            createEnvelope('file_complete', {
              transferId: item.transferId,
              sha256: item.sha256,
              sizeBytes: item.sizeBytes,
            }),
          ),
        );
      } catch (err) {
        if (!cancelled && !settled) {
          const msg = err instanceof Error ? err.message : 'Gagal mengirim file.';
          item.done = true;
          emitItem(item, { status: 'failed', errorMessage: msg });
          finish(false, msg);
        }
      }
    };

    // Send hello (file_only)
    ws!.send(
      JSON.stringify(
        createEnvelope('hello', {
          clientId: params.senderClientId,
          clientName: params.senderName,
          platform: 'windows',
          appVersion: '4.7.2',
          connectMethod: 'id',
          targetId: cleanId,
          clientNonce: crypto.randomBytes(16).toString('hex'),
          purpose: 'file_only',
        }),
      ),
    );

    ws!.on('message', (raw, isBinary) => {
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
          for (const it of items) emitItem(it, { status: 'failed', errorMessage: 'ID perangkat LAN tidak cocok. Silakan coba lagi.' });
          finish(false, 'ID tidak cocok.');
        }
        return;
      }

      if (env.type === 'error') {
        clearTimeout(timeout);
        const rawMsg = String(p.message || 'Perangkat tujuan sedang offline.');
        const cleanMsg = rawMsg.replace(/^ERR_[A-Z0-9_]+\s*[:\-–]?\s*/i, '').trim() || 'Perangkat tujuan sedang offline.';
        for (const it of items) {
          if (!it.done) emitItem(it, { status: 'failed', errorMessage: cleanMsg });
        }
        finish(false, cleanMsg);
        return;
      }

      if (env.type === 'file_cancel') {
        clearTimeout(timeout);
        cancelled = true;
        const tid = String(p.transferId || '');
        const it = itemMap.get(tid) || items[0];
        if (it) {
          emitItem(it, { status: 'cancelled', errorMessage: 'Pengiriman dibatalkan oleh perangkat tujuan.' });
        }
        finish(false, 'Dibatalkan.');
        return;
      }

      if (env.type === 'file_progress') {
        const tid = String(p.transferId || '');
        const it = itemMap.get(tid);
        if (!it || it.done) return;
        const rec = Number(p.bytesReceived || 0);
        if (rec > it.ackedBytes) {
          it.ackedBytes = Math.min(it.sizeBytes, rec);
          emitItem(it, { status: 'transferring', bytesTransferred: it.ackedBytes });
          if (it.wakeAckWaiter) {
            const fn = it.wakeAckWaiter;
            it.wakeAckWaiter = null;
            fn();
          }
        }
        return;
      }

      if (env.type === 'auth_accept') {
        // Kirim file_offer untuk SEMUA file sekaligus agar penerima membuka semua stream paralel!
        for (const it of items) {
          ws!.send(
            JSON.stringify(
              createEnvelope('file_offer', {
                transferId: it.transferId,
                fileName: it.fileName,
                mimeType: 'application/octet-stream',
                sizeBytes: it.sizeBytes,
                sha256: it.sha256,
                chunkSize,
              }),
            ),
          );
        }
        return;
      }

      if (env.type === 'file_reject') {
        clearTimeout(timeout);
        const tid = String(p.transferId || '');
        const it = itemMap.get(tid);
        if (it) {
          it.done = true;
          emitItem(it, { status: 'rejected', errorMessage: 'Pengiriman file ditolak perangkat tujuan.' });
        }
        finish(false, 'Ditolak perangkat tujuan.');
        return;
      }

      if (env.type === 'file_accept') {
        const tid = String(p.transferId || '');
        const it = itemMap.get(tid);
        if (!it || it.sending || it.done) return;
        it.sending = true;
        anyAccepted = true;
        clearTimeout(timeout);
        const startOffset = Number(p.resumeOffset || 0);
        void streamFileWorker(it, startOffset);
        return;
      }

      if (env.type === 'file_complete') {
        const tid = String(p.transferId || '');
        const it = itemMap.get(tid);
        if (!it || it.done) return;
        it.done = true;
        completedCount += 1;
        emitItem(it, {
          status: 'completed',
          bytesTransferred: it.sizeBytes,
          savedPath: typeof p.savedPath === 'string' ? p.savedPath : undefined,
        });
        if (completedCount >= total) {
          finish(true);
        }
      }
    });

    ws!.on('error', () => {
      clearTimeout(timeout);
      if (!settled && !cancelled) {
        for (const it of items) {
          if (!it.done) emitItem(it, { status: 'failed', errorMessage: 'Gagal terhubung ke perangkat tujuan. Periksa koneksi internet.' });
        }
        finish(false, 'Gagal terhubung.');
      }
    });

    ws!.on('close', () => {
      clearTimeout(timeout);
      if (!settled && !cancelled) {
        for (const it of items) {
          if (!it.done) emitItem(it, { status: 'failed', errorMessage: 'Koneksi terputus sebelum pengiriman selesai.' });
        }
        finish(false, 'Koneksi terputus.');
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
  const res = await sendFilesDirectBatchViaRelay({
    targetDeviceId9: params.targetDeviceId9,
    targetDeviceName: params.targetDeviceName,
    targetLastIp: params.targetLastIp,
    targetPort: params.targetPort,
    senderClientId: params.senderClientId,
    senderName: params.senderName,
    filePaths: [params.filePath],
    relayBaseUrl: params.relayBaseUrl,
    onUpdate: params.onUpdate,
  });
  return { ok: res.ok, error: res.error };
}
