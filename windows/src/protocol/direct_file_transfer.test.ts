import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { describe, expect, it } from 'vitest';
import { WebSocketServer } from 'ws';
import { sendFileDirectViaRelay, DirectFileTransferUpdate } from '../../electron/directFileSender';
import { BINARY_TYPE_FILE_CHUNK, createEnvelope, decodeFileChunkFrame } from './protocol';

describe('Direct File Transfer via Relay (file_only — PC/HP 4-way protocol)', () => {
  it('completes end-to-end multi-chunk transfer with SHA-256 verification without screen/camera', async () => {
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'moremta-file-test-'));
    const srcFile = path.join(tmpDir, 'sample_video_chunk.bin');
    const payload = crypto.randomBytes(2 * 1024 * 1024 + 50 * 1024); // > 2 MB (triggers sliding-window ACK!)
    fs.writeFileSync(srcFile, payload);
    const expectedSha = crypto.createHash('sha256').update(payload).digest('hex');

    const receivedChunks: Buffer[] = [];
    let receivedBytes = 0;
    let receivedPurpose = '';
    let receivedFileName = '';
    let receivedSha = '';

    const wss = new WebSocketServer({ host: '127.0.0.1', port: 0 });
    await new Promise<void>((resolve) => wss.once('listening', () => resolve()));
    const port = (wss.address() as { port: number }).port;

    wss.on('connection', (ws) => {
      ws.on('message', (raw, isBinary) => {
        if (isBinary) {
          const bytes = raw instanceof Buffer ? new Uint8Array(raw.buffer, raw.byteOffset, raw.byteLength) : new Uint8Array(raw as ArrayBuffer);
          expect(bytes[0]).toBe(BINARY_TYPE_FILE_CHUNK);
          const decoded = decodeFileChunkFrame(bytes);
          expect(decoded).not.toBeNull();
          if (decoded) {
            receivedChunks.push(Buffer.from(decoded.payload));
            receivedBytes += decoded.payload.byteLength;
            ws.send(JSON.stringify(createEnvelope('file_progress', { transferId: decoded.transferId, bytesReceived: receivedBytes })));
          }
          return;
        }
        const env = JSON.parse(raw.toString('utf8'));
        if (env.type === 'hello') {
          receivedPurpose = env.payload.purpose;
          ws.send(JSON.stringify(createEnvelope('hello_ack', { hostId: '542991905', hostName: 'HP SAYA' }, env.id)));
          ws.send(JSON.stringify(createEnvelope('auth_accept', { sessionId: 'test-sess', trusted: true }, env.id)));
        } else if (env.type === 'file_offer') {
          receivedFileName = env.payload.fileName;
          ws.send(JSON.stringify(createEnvelope('file_accept', { transferId: env.payload.transferId, resumeOffset: 0 })));
        } else if (env.type === 'file_complete') {
          const assembled = Buffer.concat(receivedChunks);
          receivedSha = crypto.createHash('sha256').update(assembled).digest('hex');
          ws.send(
            JSON.stringify(
              createEnvelope('file_complete', {
                transferId: env.payload.transferId,
                verified: receivedSha === expectedSha,
                savedPath: path.join(tmpDir, 'saved_' + receivedFileName),
              }),
            ),
          );
        }
      });
    });

    const updates: DirectFileTransferUpdate[] = [];
    try {
      const res = await sendFileDirectViaRelay({
        targetDeviceId9: '542991905',
        targetDeviceName: 'HP SAYA',
        senderClientId: 'pc-test',
        senderName: 'LAPTOP SAYA',
        filePath: srcFile,
        relayBaseUrl: `ws://127.0.0.1:${port}`,
        onUpdate: (u) => updates.push(u),
      });

      expect(res).toEqual({ ok: true, error: undefined });
      expect(receivedPurpose).toBe('file_only');
      expect(receivedFileName).toBe('sample_video_chunk.bin');
      expect(receivedSha).toBe(expectedSha);
      expect(updates.some((u) => u.status === 'transferring')).toBe(true);
      expect(updates[updates.length - 1]?.status).toBe('completed');
    } finally {
      wss.close();
      try {
        fs.rmSync(tmpDir, { recursive: true, force: true, maxRetries: 5, retryDelay: 50 });
      } catch {
        // ignore Windows temp cleanup delay
      }
    }
  });
});
