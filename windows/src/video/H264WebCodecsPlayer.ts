import { extractAvcCodecFromAnnexB, VideoFramePacket } from '../protocol/protocol';

export interface PlayerStats {
  fps: number;
  width: number;
  height: number;
  codec: string;
  decodedFrames: number;
  droppedFrames: number;
}

interface PlayerCallbacks {
  onStats: (stats: PlayerStats) => void;
  onError: (message: string) => void;
  onNeedKeyFrame: () => void;
}

/**
 * Decoder H.264 Annex B berbasis WebCodecs (VideoDecoder) berlatensi rendah.
 * Selalu memanggil frame.close() segera setelah render ke canvas agar tidak terjadi memory leak.
 */
export class H264WebCodecsPlayer {
  private readonly canvas: HTMLCanvasElement;
  private readonly ctx: CanvasRenderingContext2D;
  private readonly callbacks: PlayerCallbacks;

  private decoder: VideoDecoder | null = null;
  private configuredCodec: string | null = null;
  private cachedSpsPps: Uint8Array | null = null;
  private waitingForKeyframe = true;
  private isConfiguring = false;
  private destroyed = false;

  private decodedTotal = 0;
  private droppedTotal = 0;
  private fpsFrames = 0;
  private fpsWindowStart = performance.now();
  private lastWidth = 0;
  private lastHeight = 0;
  private lastKeyframeReqAt = 0;

  constructor(canvas: HTMLCanvasElement, callbacks: PlayerCallbacks) {
    this.canvas = canvas;
    const context = canvas.getContext('2d', { alpha: false });
    if (!context) {
      throw new Error('Tidak dapat menginisialisasi Canvas 2D context.');
    }
    this.ctx = context;
    this.callbacks = callbacks;
  }

  public static isSupported(): boolean {
    return typeof window !== 'undefined' && 'VideoDecoder' in window && 'EncodedVideoChunk' in window;
  }

  public reset(): void {
    this.waitingForKeyframe = true;
    this.cachedSpsPps = null;
    this.configuredCodec = null;
    this.closeDecoder();
  }

  public destroy(): void {
    this.destroyed = true;
    this.closeDecoder();
  }

  public async feedPacket(packet: VideoFramePacket): Promise<void> {
    if (this.destroyed) return;

    if (packet.isCodecConfig) {
      this.cachedSpsPps = new Uint8Array(packet.payload);
      const detected = extractAvcCodecFromAnnexB(packet.payload) ?? 'avc1.42e01f';
      await this.ensureConfigured(detected);
      return;
    }

    if (packet.isKeyframe) {
      const detected = extractAvcCodecFromAnnexB(packet.payload);
      const targetCodec = detected ?? this.configuredCodec ?? 'avc1.42e01f';
      if (!this.decoder || this.decoder.state !== 'configured' || (detected && detected !== this.configuredCodec)) {
        await this.ensureConfigured(targetCodec);
      }
    }

    if (!this.decoder || this.decoder.state !== 'configured') {
      this.requestKeyFrameThrottled();
      return;
    }

    if (this.waitingForKeyframe) {
      if (!packet.isKeyframe) {
        this.requestKeyFrameThrottled();
        return;
      }
      this.waitingForKeyframe = false;
    }

    // Jaga latensi rendah: buang P-frame jika antrean decoder menumpuk
    if (!packet.isKeyframe && this.decoder.decodeQueueSize > 3) {
      this.droppedTotal += 1;
      this.waitingForKeyframe = true;
      this.requestKeyFrameThrottled();
      return;
    }

    let chunkData = packet.payload;
    if (packet.isKeyframe && !extractAvcCodecFromAnnexB(chunkData) && this.cachedSpsPps) {
      const merged = new Uint8Array(this.cachedSpsPps.length + chunkData.length);
      merged.set(this.cachedSpsPps, 0);
      merged.set(chunkData, this.cachedSpsPps.length);
      chunkData = merged;
    }

    try {
      const chunk = new EncodedVideoChunk({
        type: packet.isKeyframe ? 'key' : 'delta',
        timestamp: packet.ptsUs,
        data: chunkData,
      });
      this.decoder.decode(chunk);
    } catch (err) {
      this.waitingForKeyframe = true;
      this.requestKeyFrameThrottled();
      const message = err instanceof Error ? err.message : String(err);
      this.callbacks.onError(`Decode chunk gagal: ${message}`);
    }
  }

  private async ensureConfigured(codecString: string): Promise<void> {
    if (this.isConfiguring || this.destroyed) return;
    if (this.decoder && this.decoder.state === 'configured' && this.configuredCodec === codecString) {
      return;
    }

    this.isConfiguring = true;
    try {
      this.closeDecoder();

      const baseConfig: VideoDecoderConfig = {
        codec: codecString,
        optimizeForLatency: true,
        hardwareAcceleration: 'prefer-hardware',
        // Annex B stream tanpa AVCC description box
        avc: { format: 'annexb' },
      } as VideoDecoderConfig;

      let chosenConfig = baseConfig;
      const hwCheck = await VideoDecoder.isConfigSupported(baseConfig).catch(() => ({
        supported: false,
      }));
      if (!hwCheck.supported) {
        const fallbackConfig = {
          ...baseConfig,
          hardwareAcceleration: 'no-preference',
        } as VideoDecoderConfig;
        const fbCheck = await VideoDecoder.isConfigSupported(fallbackConfig).catch(() => ({
          supported: false,
        }));
        if (!fbCheck.supported) {
          this.callbacks.onError(`WebCodecs tidak mendukung profil H.264 (${codecString}).`);
          return;
        }
        chosenConfig = fallbackConfig;
      }

      if (this.destroyed) return;

      const decoder = new VideoDecoder({
        output: (frame) => this.handleDecodedFrame(frame),
        error: (err) => {
          this.waitingForKeyframe = true;
          this.callbacks.onError(`WebCodecs VideoDecoder error: ${err.message}`);
          this.requestKeyFrameThrottled();
        },
      });

      decoder.configure(chosenConfig);
      this.decoder = decoder;
      this.configuredCodec = codecString;
      this.waitingForKeyframe = true;
    } finally {
      this.isConfiguring = false;
    }
  }

  private handleDecodedFrame(frame: VideoFrame): void {
    try {
      const width = frame.displayWidth || frame.codedWidth;
      const height = frame.displayHeight || frame.codedHeight;
      if (width > 0 && height > 0) {
        if (this.canvas.width !== width || this.canvas.height !== height) {
          this.canvas.width = width;
          this.canvas.height = height;
        }
        this.ctx.drawImage(frame, 0, 0, width, height);
        this.lastWidth = width;
        this.lastHeight = height;
      }

      this.decodedTotal += 1;
      this.fpsFrames += 1;

      const now = performance.now();
      const elapsed = now - this.fpsWindowStart;
      if (elapsed >= 1000) {
        const fps = Math.round((this.fpsFrames * 1000) / elapsed);
        this.fpsFrames = 0;
        this.fpsWindowStart = now;
        this.callbacks.onStats({
          fps,
          width: this.lastWidth,
          height: this.lastHeight,
          codec: this.configuredCodec ?? '-',
          decodedFrames: this.decodedTotal,
          droppedFrames: this.droppedTotal,
        });
      }
    } finally {
      // WAJIB: lepaskan frame GPU segera untuk mencegah kebocoran memori
      frame.close();
    }
  }

  private requestKeyFrameThrottled(): void {
    const now = performance.now();
    if (now - this.lastKeyframeReqAt >= 1200) {
      this.lastKeyframeReqAt = now;
      this.callbacks.onNeedKeyFrame();
    }
  }

  private closeDecoder(): void {
    if (this.decoder) {
      try {
        if (this.decoder.state !== 'closed') {
          this.decoder.close();
        }
      } catch {
        // ignore close errors
      }
      this.decoder = null;
    }
  }
}
