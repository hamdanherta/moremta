export const PROTOCOL_VERSION = 1;
export const MIN_COMPATIBLE_VERSION = 1;
export const DEFAULT_PORT = 47800;
export const WS_CONTROL_PATH = '/ws/control';

export const BINARY_TYPE_VIDEO = 0x01;
export const VIDEO_HEADER_SIZE = 18;
export const FLAG_KEYFRAME = 0x01;
export const FLAG_CODEC_CONFIG = 0x02;
export const FLAG_EMERGENCY_JPEG = 0x04;

export interface MessageEnvelope<T = Record<string, unknown>> {
  v: number;
  type: string;
  id?: string;
  ts: number;
  payload: T;
}

export interface HelloAckPayload {
  hostUuid: string;
  hostId: string;
  hostName: string;
  platform: string;
  appVersion: string;
  viewOnly: boolean;
  pocUnencrypted?: boolean;
}

export interface VideoConfigPayload {
  codec: string;
  format: string;
  width: number;
  height: number;
  rotation: number;
  fps: number;
  bitrateBps: number;
  preset: string;
}

export interface HostStatePayload {
  screenLocked: boolean;
  captureActive: boolean;
  captureMode: string;
  accessibilityActive: boolean;
  viewOnly: boolean;
  reason?: string | null;
}

export interface ErrorPayload {
  code: string;
  message: string;
  recoverable: boolean;
}

export interface PongPayload {
  seq: number;
  echoSentAtMs: number;
}

export interface VideoFramePacket {
  flags: number;
  isKeyframe: boolean;
  isCodecConfig: boolean;
  isEmergencyJpeg: boolean;
  seq: number;
  ptsUs: number;
  payload: Uint8Array;
}

export function isProtocolVersionCompatible(remoteVersion: number): boolean {
  return (
    Number.isInteger(remoteVersion) &&
    remoteVersion >= MIN_COMPATIBLE_VERSION &&
    remoteVersion <= PROTOCOL_VERSION
  );
}

export function createEnvelope<T>(type: string, payload: T, id?: string): MessageEnvelope<T> {
  return {
    v: PROTOCOL_VERSION,
    type,
    ...(id ? { id } : {}),
    ts: Date.now(),
    payload,
  };
}

/**
 * Decode frame video biner 18-byte (Big-Endian) sesuai protocol/PROTOCOL.md Bagian 6.1.
 */
export function decodeBinaryVideoFrame(buffer: ArrayBuffer): VideoFramePacket {
  if (buffer.byteLength < VIDEO_HEADER_SIZE) {
    throw new Error(`Frame biner terlalu pendek: ${buffer.byteLength} byte`);
  }

  const view = new DataView(buffer);
  const type = view.getUint8(0);
  if (type !== BINARY_TYPE_VIDEO) {
    throw new Error(`Tipe frame biner bukan video: 0x${type.toString(16)}`);
  }

  const flags = view.getUint8(1);
  const seq = view.getUint32(2, false);
  const ptsUsBig = view.getBigUint64(6, false);
  const payloadLen = view.getUint32(14, false);

  if (buffer.byteLength !== VIDEO_HEADER_SIZE + payloadLen) {
    throw new Error(
      `Panjang payload video tidak cocok: header=${payloadLen}, aktual=${buffer.byteLength - VIDEO_HEADER_SIZE}`,
    );
  }

  const payload = new Uint8Array(buffer, VIDEO_HEADER_SIZE, payloadLen);
  return {
    flags,
    isKeyframe: (flags & FLAG_KEYFRAME) !== 0,
    isCodecConfig: (flags & FLAG_CODEC_CONFIG) !== 0,
    isEmergencyJpeg: (flags & FLAG_EMERGENCY_JPEG) !== 0,
    seq,
    ptsUs: Number(ptsUsBig),
    payload,
  };
}

/**
 * Mengekstrak string codec WebCodecs (mis. "avc1.42e01f") dari NAL unit SPS (type 7) pada aliran Annex B.
 */
export function extractAvcCodecFromAnnexB(data: Uint8Array): string | null {
  for (let i = 0; i < data.length - 6; i++) {
    let nalOffset = -1;
    if (
      data[i] === 0x00 &&
      data[i + 1] === 0x00 &&
      data[i + 2] === 0x00 &&
      data[i + 3] === 0x01
    ) {
      nalOffset = i + 4;
    } else if (data[i] === 0x00 && data[i + 1] === 0x00 && data[i + 2] === 0x01) {
      nalOffset = i + 3;
    }

    if (nalOffset !== -1 && nalOffset + 3 < data.length) {
      const nalType = data[nalOffset] & 0x1f;
      if (nalType === 7) {
        const profile = data[nalOffset + 1].toString(16).padStart(2, '0');
        const constraints = data[nalOffset + 2].toString(16).padStart(2, '0');
        const level = data[nalOffset + 3].toString(16).padStart(2, '0');
        return `avc1.${profile}${constraints}${level}`;
      }
      i = nalOffset;
    }
  }
  return null;
}

export interface NormalizedPoint {
  x: number;
  y: number;
}

/**
 * Mengonversi klik mouse di elemen <canvas> menjadi koordinat ternormalisasi 0.0..1.0.
 */
export function computeNormalizedCanvasTap(
  clientX: number,
  clientY: number,
  rect: { left: number; top: number; width: number; height: number },
): NormalizedPoint | null {
  if (rect.width <= 0 || rect.height <= 0) return null;
  const rawX = (clientX - rect.left) / rect.width;
  const rawY = (clientY - rect.top) / rect.height;
  if (rawX < 0 || rawX > 1 || rawY < 0 || rawY > 1) return null;
  return {
    x: Number(Math.min(1, Math.max(0, rawX)).toFixed(4)),
    y: Number(Math.min(1, Math.max(0, rawY)).toFixed(4)),
  };
}
