import { describe, expect, it } from 'vitest';
import {
  BINARY_TYPE_VIDEO,
  computeNormalizedCanvasTap,
  decodeBinaryVideoFrame,
  extractAvcCodecFromAnnexB,
  FLAG_KEYFRAME,
  isProtocolVersionCompatible,
  VIDEO_HEADER_SIZE,
} from './protocol';

describe('Moremta Windows Protocol', () => {
  it('memvalidasi versi protokol dengan benar', () => {
    expect(isProtocolVersionCompatible(1)).toBe(true);
    expect(isProtocolVersionCompatible(0)).toBe(false);
    expect(isProtocolVersionCompatible(2)).toBe(false);
  });

  it('mendekode frame biner video 18-byte Big-Endian sesuai PROTOCOL.md', () => {
    const payload = new Uint8Array([0x00, 0x00, 0x00, 0x01, 0x65, 0x88, 0x42]);
    const buf = new ArrayBuffer(VIDEO_HEADER_SIZE + payload.length);
    const view = new DataView(buf);
    view.setUint8(0, BINARY_TYPE_VIDEO);
    view.setUint8(1, FLAG_KEYFRAME);
    view.setUint32(2, 123456, false);
    view.setBigUint64(6, 9876543210n, false);
    view.setUint32(14, payload.length, false);
    new Uint8Array(buf, VIDEO_HEADER_SIZE).set(payload);

    const decoded = decodeBinaryVideoFrame(buf);
    expect(decoded.isKeyframe).toBe(true);
    expect(decoded.isCodecConfig).toBe(false);
    expect(decoded.seq).toBe(123456);
    expect(decoded.ptsUs).toBe(9876543210);
    expect(Array.from(decoded.payload)).toEqual(Array.from(payload));
  });

  it('menolak frame biner terpotong atau tipe salah', () => {
    expect(() => decodeBinaryVideoFrame(new ArrayBuffer(10))).toThrow();
    const badType = new ArrayBuffer(VIDEO_HEADER_SIZE);
    new DataView(badType).setUint8(0, 0x7f);
    expect(() => decodeBinaryVideoFrame(badType)).toThrow();
  });

  it('mengekstrak string codec avc1 dari SPS Annex B (4-byte dan 3-byte start code)', () => {
    const sps4Byte = new Uint8Array([0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0xe0, 0x1f, 0xaa]);
    expect(extractAvcCodecFromAnnexB(sps4Byte)).toBe('avc1.42e01f');

    const sps3Byte = new Uint8Array([0x00, 0x00, 0x01, 0x67, 0x64, 0x00, 0x28, 0xbb]);
    expect(extractAvcCodecFromAnnexB(sps3Byte)).toBe('avc1.640028');

    const noSps = new Uint8Array([0x00, 0x00, 0x00, 0x01, 0x65, 0x88, 0x10]);
    expect(extractAvcCodecFromAnnexB(noSps)).toBeNull();
  });

  it('menghitung koordinat sentuh ternormalisasi 0..1 dari klik canvas', () => {
    const rect = { left: 100, top: 50, width: 400, height: 800 };
    expect(computeNormalizedCanvasTap(300, 450, rect)).toEqual({ x: 0.5, y: 0.5 });
    expect(computeNormalizedCanvasTap(100, 50, rect)).toEqual({ x: 0, y: 0 });
    expect(computeNormalizedCanvasTap(500, 850, rect)).toEqual({ x: 1, y: 1 });
    expect(computeNormalizedCanvasTap(50, 50, rect)).toBeNull();
  });
});
