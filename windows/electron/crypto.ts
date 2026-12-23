import crypto from 'node:crypto';

export function generateDeviceId9(): string {
  return String(crypto.randomInt(100_000_000, 1_000_000_000));
}

export function formatDeviceId9(raw: string): string {
  const digits = raw.replace(/\D/g, '');
  if (digits.length !== 9) return raw;
  return `${digits.slice(0, 3)} ${digits.slice(3, 6)} ${digits.slice(6, 9)}`;
}

export function generateRandomHex(byteCount: number): string {
  return crypto.randomBytes(byteCount).toString('hex');
}

export function sha256Hex(data: Buffer | Uint8Array): string {
  return crypto.createHash('sha256').update(data).digest('hex');
}

/**
 * SAS 6 digit identik dengan Android CryptoUtils.computeSasCode (PROTOCOL.md §4.2):
 * mac = HMAC-SHA256(key = rawBytes(certFp), data = utf8("moremta-sas-v1|") || clientNonce || serverNonce)
 */
export function computeSasCode(
  certFingerprintHex: string,
  clientNonceHex: string,
  serverNonceHex: string,
): string {
  const key = Buffer.from(certFingerprintHex.trim(), 'hex');
  const data = Buffer.concat([
    Buffer.from('moremta-sas-v1|', 'utf8'),
    Buffer.from(clientNonceHex.trim(), 'hex'),
    Buffer.from(serverNonceHex.trim(), 'hex'),
  ]);
  const mac = crypto.createHmac('sha256', key).update(data).digest();
  const codeInt =
    (((mac[0] & 0x7f) << 24) |
      ((mac[1] & 0xff) << 16) |
      ((mac[2] & 0xff) << 8) |
      (mac[3] & 0xff)) %
    1_000_000;
  return String(codeInt).padStart(6, '0');
}

export function formatSasCode(code: string): string {
  const digits = code.replace(/\D/g, '').padStart(6, '0');
  return `${digits.slice(0, 3)} ${digits.slice(3, 6)}`;
}

export function derivePasswordVerifier(
  password: string,
  saltHex: string,
  iterations = 210_000,
): Buffer {
  const salt = Buffer.from(saltHex.trim(), 'hex');
  return crypto.pbkdf2Sync(password, salt, iterations, 32, 'sha256');
}

export function computeAuthProofHex(
  verifier: Buffer,
  serverNonceHex: string,
  clientNonceHex: string,
  certFingerprintHex: string,
): string {
  const data = Buffer.concat([
    Buffer.from('moremta-auth-v1|', 'utf8'),
    Buffer.from(serverNonceHex.trim(), 'hex'),
    Buffer.from(clientNonceHex.trim(), 'hex'),
    Buffer.from(certFingerprintHex.trim(), 'hex'),
  ]);
  return crypto.createHmac('sha256', verifier).update(data).digest('hex');
}

export interface QrConnectPayload {
  version: number;
  id: string;
  ip: string;
  port: number;
  fp: string;
  name: string;
}

export function parseQrUri(uriString: string): QrConnectPayload | null {
  try {
    const url = new URL(uriString.trim());
    if (url.protocol !== 'moremta:' || url.hostname !== 'connect') return null;
    const version = Number(url.searchParams.get('v'));
    const id = (url.searchParams.get('id') || '').replace(/\D/g, '');
    const ip = (url.searchParams.get('ip') || '').trim();
    const port = Number(url.searchParams.get('port') || '47800');
    const fp = (url.searchParams.get('fp') || '').trim().toLowerCase();
    const name = (url.searchParams.get('name') || 'Moremta Device').trim();
    if (!Number.isInteger(version) || id.length !== 9 || !ip || fp.length !== 64) return null;
    if (!Number.isInteger(port) || port < 1024 || port > 65535) return null;
    return { version, id, ip, port, fp, name };
  } catch {
    return null;
  }
}
