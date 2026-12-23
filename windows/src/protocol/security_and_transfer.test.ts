import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { describe, expect, it } from 'vitest';
import {
  computeAuthProofHex,
  computeSasCode,
  derivePasswordVerifier,
  formatDeviceId9,
  formatSasCode,
  generateDeviceId9,
  generateRandomHex,
  parseQrUri,
  sha256Hex,
} from '../../electron/crypto';
import { WindowsStore } from '../../electron/store';
import { decodeFileChunkFrame, encodeFileChunkFrame } from './protocol';

describe('Windows Security, Crypto, TOFU & File Transfer', () => {
  it('generates valid 9-digit device IDs without leading zero', () => {
    for (let i = 0; i < 30; i++) {
      const id = generateDeviceId9();
      expect(id).toMatch(/^[1-9]\d{8}$/);
      expect(formatDeviceId9(id)).toMatch(/^\d{3} \d{3} \d{3}$/);
    }
  });

  it('computes deterministic 6-digit SAS and detects MITM certificate mismatch', () => {
    const fpA = 'a'.repeat(64);
    const fpMitm = 'b'.repeat(64);
    const cNonce = '11'.repeat(32);
    const sNonce = '22'.repeat(32);

    const sas1 = computeSasCode(fpA, cNonce, sNonce);
    const sas2 = computeSasCode(fpA, cNonce, sNonce);
    const sasMitm = computeSasCode(fpMitm, cNonce, sNonce);

    expect(sas1).toMatch(/^\d{6}$/);
    expect(sas1).toBe(sas2);
    expect(sas1).not.toBe(sasMitm);
    expect(formatSasCode(sas1)).toMatch(/^\d{3} \d{3}$/);
  });

  it('derives PBKDF2 verifier and HMAC auth proof accurately', () => {
    const salt = generateRandomHex(16);
    const sNonce = generateRandomHex(32);
    const cNonce = generateRandomHex(32);
    const certFp = sha256Hex(Buffer.from('test-cert'));

    const vGood = derivePasswordVerifier('rahasia1234', salt, 10_000);
    const vBad = derivePasswordVerifier('salah9999', salt, 10_000);

    const pGood = computeAuthProofHex(vGood, sNonce, cNonce, certFp);
    const pBad = computeAuthProofHex(vBad, sNonce, cNonce, certFp);

    expect(pGood).toHaveLength(64);
    expect(pGood).not.toBe(pBad);
  });

  it('parses valid moremta:// QR URI and rejects malformed URIs', () => {
    const fp = '0123456789abcdef'.repeat(4);
    const uri = `moremta://connect?v=1&id=482917305&ip=192.168.1.25&port=47800&fp=${fp}&name=Pixel%208`;
    const parsed = parseQrUri(uri);
    expect(parsed).toEqual({
      version: 1,
      id: '482917305',
      ip: '192.168.1.25',
      port: 47800,
      fp,
      name: 'Pixel 8',
    });
    expect(parseQrUri('https://example.com')).toBeNull();
  });

  it('roundtrips 29-byte binary file chunk frame (0x03)', () => {
    const uuid = '550e8400-e29b-41d4-a716-446655440000';
    const payload = new Uint8Array([1, 2, 3, 4, 5, 250, 251]);
    const encoded = encodeFileChunkFrame(uuid, 131072, payload);
    expect(encoded.byteLength).toBe(29 + payload.byteLength);

    const decoded = decodeFileChunkFrame(encoded);
    expect(decoded).not.toBeNull();
    expect(decoded?.transferId).toBe(uuid);
    expect(decoded?.offset).toBe(131072);
    expect(Array.from(decoded!.payload)).toEqual(Array.from(payload));
  });

  it('enforces TOFU trust pinning and redacts secrets from exported logs', () => {
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'moremta-win-store-'));
    try {
      const store = new WindowsStore(tmpDir);
      const fp1 = '1'.repeat(64);
      const fp2 = '2'.repeat(64);

      expect(store.verifyHostTofu('host-1', fp1)).toBe('unknown');
      store.saveTrustedHost({
        hostUuid: 'host-1',
        hostId: '482917305',
        hostName: 'Pixel 8',
        certFingerprint: fp1,
        lastIp: '192.168.1.25',
        port: 47800,
        pairedAtMs: Date.now(),
      });
      expect(store.verifyHostTofu('host-1', fp1)).toBe('match');
      expect(store.verifyHostTofu('host-1', fp2)).toBe('mismatch');

      store.revokeTrustedHost('host-1');
      expect(store.verifyHostTofu('host-1', fp2)).toBe('unknown');

      store.appendLog('Attempt password=secret123 proof=abcdef1234');
      const logs = store.exportSafeLogs();
      expect(logs).not.toContain('secret123');
      expect(logs).not.toContain('abcdef1234');
      expect(logs).toContain('password=[REDACTED]');
      expect(logs).toContain('proof=[REDACTED]');
    } finally {
      fs.rmSync(tmpDir, { recursive: true, force: true });
    }
  });
});
