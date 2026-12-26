export const PROTOCOL_VERSION = 1;
export const MIN_COMPATIBLE_VERSION = 1;
export const DEFAULT_PORT = 47800;
export const DEFAULT_DISCOVERY_PORT = 47801;
export const WS_CONTROL_PATH = '/ws/control';
export const WS_FILE_PATH = '/ws/file';

export const BINARY_TYPE_VIDEO = 0x01;
export const BINARY_TYPE_AUDIO = 0x02;
export const BINARY_TYPE_FILE_CHUNK = 0x03;

export const VIDEO_HEADER_SIZE = 18;
export const AUDIO_HEADER_SIZE = 10;
export const FILE_CHUNK_HEADER_SIZE = 29;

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
  serverNonce?: string;
  certFingerprint?: string;
  isTrustedClient?: boolean;
  requireSasVerification?: boolean;
  viewOnly?: boolean;
  supportedAuthModes?: string[];
}

export interface AuthChallengePayload {
  modes: string[];
  passwordSalt?: string | null;
  pbkdf2Iterations: number;
  acceptTimeoutSeconds: number;
}

export interface AuthAcceptPayload {
  sessionId: string;
  fileTransferToken: string;
  viewOnly: boolean;
  trusted: boolean;
  capabilities?: {
    touch: boolean;
    keyboard: boolean;
    clipboard: boolean;
    fileTransfer: boolean;
    emergencyScreenshot: boolean;
  };
}

export interface AuthRejectPayload {
  reason: string;
  retryAfterSeconds?: number;
}

export interface VideoConfigPayload {
  codec: string;
  format: string;
  width: number;
  height: number;
  rotation?: number;
  fps: number;
  bitrateBps: number;
  preset?: string;
}

export interface HostStatePayload {
  screenLocked: boolean;
  captureActive: boolean;
  captureMode: string;
  accessibilityActive: boolean;
  viewOnly?: boolean;
  batteryPercent?: number;
  batteryCharging?: boolean;
  reason?: string | null;
}

export interface LocationUpdatePayload {
  lat: number;
  lng: number;
  accuracyM: number;
  provider: string;
  timestampMs: number;
}

export interface PongPayload {
  seq: number;
  echoSentAtMs: number;
}

export interface ErrorPayload {
  code: string;
  message: string;
  recoverable?: boolean;
  retryAfterSeconds?: number;
}

export interface FileOfferPayload {
  transferId: string;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  sha256: string;
  chunkSize: number;
}

export interface DecodedVideoFrame {
  flags: number;
  isKeyframe: boolean;
  isCodecConfig: boolean;
  isEmergencyJpeg: boolean;
  seq: number;
  ptsUs: number;
  payload: Uint8Array;
}

export interface DecodedAudioFrame {
  flags: number;
  seq: number;
  sampleRateHz: number;
  pcm16Le: Uint8Array;
}

export interface DecodedFileChunk {
  transferId: string;
  offset: number;
  payload: Uint8Array;
}

export function isProtocolVersionCompatible(remoteVersion: number): boolean {
  return remoteVersion >= MIN_COMPATIBLE_VERSION && remoteVersion <= PROTOCOL_VERSION;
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

export function decodeBinaryVideoFrame(buffer: ArrayBuffer | Uint8Array): DecodedVideoFrame {
  const bytes = buffer instanceof Uint8Array ? buffer : new Uint8Array(buffer);
  if (bytes.byteLength < VIDEO_HEADER_SIZE) {
    throw new Error(`Frame biner terlalu pendek: ${bytes.byteLength} byte`);
  }
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const frameType = view.getUint8(0);
  if (frameType !== BINARY_TYPE_VIDEO) {
    throw new Error(`Tipe frame tidak dikenal: 0x${frameType.toString(16)}`);
  }
  const flags = view.getUint8(1);
  const seq = view.getUint32(2, false);
  const ptsUs = Number(view.getBigUint64(6, false));
  const payloadLen = view.getUint32(14, false);

  if (bytes.byteLength !== VIDEO_HEADER_SIZE + payloadLen) {
    throw new Error(`Panjang payload tidak cocok: header=${payloadLen}, aktual=${bytes.byteLength - VIDEO_HEADER_SIZE}`);
  }

  const payload = bytes.slice(VIDEO_HEADER_SIZE, VIDEO_HEADER_SIZE + payloadLen);
  return {
    flags,
    isKeyframe: (flags & FLAG_KEYFRAME) !== 0,
    isCodecConfig: (flags & FLAG_CODEC_CONFIG) !== 0,
    isEmergencyJpeg: (flags & FLAG_EMERGENCY_JPEG) !== 0,
    seq,
    ptsUs,
    payload,
  };
}

export function encodeFileChunkFrame(
  transferIdUuid: string,
  offset: number,
  payload: Uint8Array,
): Uint8Array {
  const hex = transferIdUuid.replace(/-/g, '').toLowerCase();
  if (hex.length !== 32) {
    throw new Error(`Invalid UUID: ${transferIdUuid}`);
  }
  const out = new Uint8Array(FILE_CHUNK_HEADER_SIZE + payload.byteLength);
  const view = new DataView(out.buffer);
  view.setUint8(0, BINARY_TYPE_FILE_CHUNK);
  for (let i = 0; i < 16; i++) {
    out[1 + i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  view.setBigUint64(17, BigInt(offset), false);
  view.setUint32(25, payload.byteLength, false);
  out.set(payload, FILE_CHUNK_HEADER_SIZE);
  return out;
}

export function decodeFileChunkFrame(buffer: ArrayBuffer | Uint8Array): DecodedFileChunk | null {
  const bytes = buffer instanceof Uint8Array ? buffer : new Uint8Array(buffer);
  if (bytes.byteLength < FILE_CHUNK_HEADER_SIZE) return null;
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  if (view.getUint8(0) !== BINARY_TYPE_FILE_CHUNK) return null;

  let hex = '';
  for (let i = 0; i < 16; i++) {
    hex += bytes[1 + i].toString(16).padStart(2, '0');
  }
  const transferId = `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  const offset = Number(view.getBigUint64(17, false));
  const len = view.getUint32(25, false);
  if (bytes.byteLength !== FILE_CHUNK_HEADER_SIZE + len) return null;

  return {
    transferId,
    offset,
    payload: bytes.slice(FILE_CHUNK_HEADER_SIZE, FILE_CHUNK_HEADER_SIZE + len),
  };
}

export function encodeAudioPcmFrame(
  seq: number,
  sampleRateHz: number,
  pcm16Le: Uint8Array,
  flags = 0,
): Uint8Array {
  const out = new Uint8Array(AUDIO_HEADER_SIZE + pcm16Le.byteLength);
  const view = new DataView(out.buffer);
  out[0] = BINARY_TYPE_AUDIO;
  out[1] = flags & 0xff;
  view.setUint32(2, seq >>> 0, false);
  view.setUint32(6, sampleRateHz >>> 0, false);
  out.set(pcm16Le, AUDIO_HEADER_SIZE);
  return out;
}

export function decodeBinaryAudioFrame(bytes: Uint8Array): DecodedAudioFrame | null {
  if (bytes.byteLength < AUDIO_HEADER_SIZE || bytes[0] !== BINARY_TYPE_AUDIO) {
    return null;
  }
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const flags = bytes[1];
  const seq = view.getUint32(2, false);
  const sampleRateHz = view.getUint32(6, false);
  return {
    flags,
    seq,
    sampleRateHz,
    pcm16Le: bytes.slice(AUDIO_HEADER_SIZE),
  };
}

/**
 * Mengekstrak string codec WebCodecs "avc1.PPCCLL" dari NAL SPS (type 7) di bitstream H.264 Annex B.
 */
export function extractAvcCodecFromAnnexB(data: Uint8Array): string | null {
  for (let i = 0; i + 7 < data.length; i++) {
    let startCodeLen = 0;
    if (data[i] === 0 && data[i + 1] === 0 && data[i + 2] === 0 && data[i + 3] === 1) {
      startCodeLen = 4;
    } else if (data[i] === 0 && data[i + 1] === 0 && data[i + 2] === 1) {
      startCodeLen = 3;
    }
    if (startCodeLen > 0) {
      const nalStart = i + startCodeLen;
      if (nalStart + 3 < data.length) {
        const nalType = data[nalStart] & 0x1f;
        if (nalType === 7) {
          const profile = data[nalStart + 1].toString(16).padStart(2, '0');
          const compat = data[nalStart + 2].toString(16).padStart(2, '0');
          const level = data[nalStart + 3].toString(16).padStart(2, '0');
          return `avc1.${profile}${compat}${level}`.toLowerCase();
        }
      }
      i += startCodeLen - 1;
    }
  }
  return null;
}

export function computeNormalizedCanvasTap(
  clientX: number,
  clientY: number,
  rect: { left: number; top: number; width: number; height: number },
): { x: number; y: number } | null {
  if (rect.width <= 0 || rect.height <= 0) {
    return null;
  }
  if (
    clientX < rect.left ||
    clientX > rect.left + rect.width ||
    clientY < rect.top ||
    clientY > rect.top + rect.height
  ) {
    return null;
  }
  const x = Math.min(1, Math.max(0, (clientX - rect.left) / rect.width));
  const y = Math.min(1, Math.max(0, (clientY - rect.top) / rect.height));
  return { x, y };
}
