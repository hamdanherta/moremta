import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import WebSocket from 'ws';
import {
  createEnvelope,
  encodeFileChunkFrame,
} from '../src/protocol/protocol';

const DEFAULT_RELAY_URL = 'wss://moremta-relay.hamdanerbic.workers.dev';
const CHUNK_SIZE = 65_536;

export interface DirectFileTransferUpdate {
  transferId: string;
  direction: 'outgoing' | 'incoming';
  peerName: string;
  fileName: string;
  sizeBytes: number;
  bytesTransferred: number;
  status: 'connecting' | 'transferring' | 'verifying' | 'completed' | 'failed' | 'rejected';
  savedPath?: string;
  errorMessage?: string;
  batchIndex?: number;
  batchTotal?: number;
}

function computeFileSha256(filePath: string): Promise<string> {
  return new Promise((resolve, reject) => {
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(filePath);
    stream.on('data', (chunk) => hash.update(chunk));
    stream.on('end', () => resolve(hash.digest('hex')));
    stream.on('error', reject);
  });
}

export async function sendFileDirectViaRelay(params: {
  targetDeviceId9: string;
  targetDeviceName: string;
  senderClientId: string;
  senderName: string;
  filePath: string;
  relayBaseUrl?: string;
  batchIndex?: number;
  batchTotal?: number;
  onUpdate: (u: DirectFileTransferUpdate) => void;
}): Promise<{ ok: boolean; error?: string }> {
  const cleanId = params.targetDeviceId9.replace(/\D/g, '');
  if (cleanId.length !== 9) {
    return { ok: false, error: 'ID perangkat tujuan tidak valid.' };
  }
  const stat = fs.statSync(params.filePath);
  const fileName = path.basename(params.filePath);
  const transferId = crypto.randomUUID();

  const emit = (partial: Partial<DirectFileTransferUpdate>) => {
    params.onUpdate({
      transferId,
      direction: 'outgoing',
      peerName: params.targetDeviceName || cleanId,
      fileName,
      sizeBytes: stat.size,
      bytesTransferred: 0,
      status: 'connecting',
      batchIndex: params.batchIndex,
      batchTotal: params.batchTotal,
      ...partial,
    });
  };

  emit({ status: 'connecting', bytesTransferred: 0 });
  const sha256 = await computeFileSha256(params.filePath);

  const baseUrl = (params.relayBaseUrl || DEFAULT_RELAY_URL).replace(/\/+$/, '');
  const wsUrl = `${baseUrl}/ws/control?target=${cleanId}`;

  return new Promise((resolve) => {
    let settled = false;
    let sending = false;
    const finish = (ok: boolean, error?: string) => {
      if (settled) return;
      settled = true;
      try {
        ws.close(1000, ok ? 'Done' : 'Error');
      } catch {
        // ignore
      }
      resolve({ ok, error });
    };

    const ws = new WebSocket(wsUrl, { handshakeTimeout: 10000 });
    const timeout = setTimeout(() => {
      if (!sending) {
        emit({ status: 'failed', errorMessage: 'Waktu koneksi habis. Pastikan perangkat tujuan sedang online.' });
        finish(false, 'Waktu koneksi habis.');
      }
    }, 15000);

    ws.on('open', () => {
      ws.send(
        JSON.stringify(
          createEnvelope('hello', {
            clientId: params.senderClientId,
            clientName: params.senderName,
            platform: 'windows',
            appVersion: '4.5.2',
            connectMethod: 'id',
            targetId: cleanId,
            clientNonce: crypto.randomBytes(16).toString('hex'),
            purpose: 'file_only',
          }),
        ),
      );
    });

    ws.on('message', async (raw, isBinary) => {
      if (isBinary) return;
      let env: { type: string; payload?: Record<string, unknown> };
      try {
        env = JSON.parse(raw.toString('utf8'));
      } catch {
        return;
      }
      const p = env.payload || {};

      if (env.type === 'error') {
        clearTimeout(timeout);
        const rawMsg = String(p.message || 'Perangkat tujuan sedang offline.');
        const cleanMsg = rawMsg.replace(/^ERR_[A-Z0-9_]+\s*[:\-–]?\s*/i, '').trim() || 'Perangkat tujuan sedang offline.';
        emit({ status: 'failed', errorMessage: cleanMsg });
        finish(false, cleanMsg);
        return;
      }

      if (env.type === 'auth_accept') {
        ws.send(
          JSON.stringify(
            createEnvelope('file_offer', {
              transferId,
              fileName,
              mimeType: 'application/octet-stream',
              sizeBytes: stat.size,
              sha256,
              chunkSize: CHUNK_SIZE,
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
        emit({ status: 'transferring', bytesTransferred: startOffset });

        try {
          const fd = fs.openSync(params.filePath, 'r');
          const buf = Buffer.allocUnsafe(CHUNK_SIZE);
          let offset = startOffset;
          let lastEmit = 0;

          try {
            while (offset < stat.size) {
              if (ws.readyState !== WebSocket.OPEN) {
                throw new Error('Koneksi terputus saat mengirim file.');
              }
              // Backpressure guard
              while (ws.bufferedAmount > 512 * 1024 && ws.readyState === WebSocket.OPEN) {
                await new Promise((r) => setTimeout(r, 15));
              }
              const bytesRead = fs.readSync(fd, buf, 0, CHUNK_SIZE, offset);
              if (bytesRead <= 0) break;
              const slice = new Uint8Array(buf.buffer, buf.byteOffset, bytesRead);
              const frame = encodeFileChunkFrame(transferId, offset, slice);
              ws.send(Buffer.from(frame));
              offset += bytesRead;

              const now = Date.now();
              if (now - lastEmit >= 80 || offset >= stat.size) {
                lastEmit = now;
                emit({ status: 'transferring', bytesTransferred: offset });
              }
            }
          } finally {
            fs.closeSync(fd);
          }

          emit({ status: 'verifying', bytesTransferred: stat.size });
          ws.send(
            JSON.stringify(
              createEnvelope('file_complete', {
                transferId,
                sha256,
                sizeBytes: stat.size,
              }),
            ),
          );
        } catch (err) {
          const msg = err instanceof Error ? err.message : 'Gagal mengirim file.';
          emit({ status: 'failed', errorMessage: msg });
          finish(false, msg);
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

    ws.on('error', () => {
      clearTimeout(timeout);
      if (!settled) {
        emit({ status: 'failed', errorMessage: 'Gagal terhubung ke server relay. Periksa koneksi internet.' });
        finish(false, 'Gagal terhubung.');
      }
    });

    ws.on('close', () => {
      clearTimeout(timeout);
      if (!settled) {
        emit({ status: 'failed', errorMessage: 'Koneksi terputus sebelum pengiriman selesai.' });
        finish(false, 'Koneksi terputus.');
      }
    });
  });
}
