import { DecodedVideoFrame, extractAvcCodecFromAnnexB } from '../protocol/protocol';

export interface PlayerStats {
  fps: number;
  width: number;
  height: number;
  codec: string;
  bitrateKbps: number;
  decodedFrames: number;
  droppedFrames: number;
}

/**
 * Decoder H.264 Annex B berlatensi rendah berbasis WebCodecs VideoDecoder + fallback Emergency JPEG.
 * Selalu memanggil videoFrame.close() segera setelah render agar tidak terjadi memory leak.
 */
export class H264WebCodecsPlayer {
  private canvas: HTMLCanvasElement;
  private ctx: CanvasRenderingContext2D | null;
  private readonly onStats: (stats: PlayerStats) => void;
  private readonly onError: (message: string) => void;
  private readonly onRequestKeyframe?: () => void;
  private lastKeyframeReqMs = 0;

  private decoder: VideoDecoder | null = null;
  private configuredCodec: string | null = null;
  private waitingForKeyframe = true;
  private decodedFrames = 0;
  private droppedFrames = 0;
  private fpsWindowFrames = 0;
  private bytesWindow = 0;
  private fpsWindowStart = performance.now();
  private currentFps = 0;
  private currentBitrateKbps = 0;
  private videoWidth = 0;
  private videoHeight = 0;
  private rotationDeg: 0 | 90 | 180 | 270 = 0;

  constructor(
    canvas: HTMLCanvasElement,
    onStats: (stats: PlayerStats) => void,
    onError: (message: string) => void,
    onRequestKeyframe?: () => void,
  ) {
    this.canvas = canvas;
    this.ctx = canvas.getContext('2d', { alpha: false, desynchronized: true });
    this.onStats = onStats;
    this.onError = onError;
    this.onRequestKeyframe = onRequestKeyframe;
  }

  getCanvas(): HTMLCanvasElement {
    return this.canvas;
  }

  setCanvas(nextCanvas: HTMLCanvasElement): void {
    if (this.canvas === nextCanvas) return;
    this.canvas = nextCanvas;
    this.ctx = nextCanvas.getContext('2d', { alpha: false, desynchronized: true });
  }

  setRotation(deg: 0 | 90 | 180 | 270): void {
    this.rotationDeg = deg;
  }

  private drawRotated(source: CanvasImageSource, srcW: number, srcH: number): void {
    const swap = this.rotationDeg === 90 || this.rotationDeg === 270;
    const outW = swap ? srcH : srcW;
    const outH = swap ? srcW : srcH;
    if (this.canvas.width !== outW || this.canvas.height !== outH) {
      this.canvas.width = outW;
      this.canvas.height = outH;
    }
    this.videoWidth = outW;
    this.videoHeight = outH;
    const ctx = this.ctx;
    if (!ctx) return;
    if (this.rotationDeg === 0) {
      ctx.drawImage(source, 0, 0, srcW, srcH);
      return;
    }
    ctx.save();
    ctx.translate(outW / 2, outH / 2);
    ctx.rotate((this.rotationDeg * Math.PI) / 180);
    ctx.drawImage(source, -srcW / 2, -srcH / 2, srcW, srcH);
    ctx.restore();
  }

  static isSupported(): boolean {
    return typeof window !== 'undefined' && 'VideoDecoder' in window && 'EncodedVideoChunk' in window;
  }

  feedPacket(packet: DecodedVideoFrame): void {
    this.bytesWindow += packet.payload.byteLength;

    if (packet.isEmergencyJpeg) {
      this.renderEmergencyJpeg(packet.payload);
      return;
    }

    if (!H264WebCodecsPlayer.isSupported()) {
      this.onError('WebCodecs VideoDecoder tidak didukung pada lingkungan ini.');
      return;
    }

    const detectedCodec = extractAvcCodecFromAnnexB(packet.payload);
    if (detectedCodec && (!this.decoder || this.configuredCodec !== detectedCodec)) {
      this.configureDecoder(detectedCodec);
    }

    if (packet.isCodecConfig && !packet.isKeyframe) {
      return;
    }

    const decoder = this.decoder;
    if (!decoder || decoder.state !== 'configured') {
      return;
    }

    if (this.waitingForKeyframe) {
      if (!packet.isKeyframe) {
        this.droppedFrames += 1;
        return;
      }
      this.waitingForKeyframe = false;
    }

    if (decoder.decodeQueueSize > 3 && !packet.isKeyframe) {
      // NEVER drop a P-frame and keep decoding subsequent P-frames (that causes H.264 macroblock smear!).
      // Instead, wait for a fresh IDR keyframe and request one immediately.
      this.droppedFrames += 1;
      this.waitingForKeyframe = true;
      const now = performance.now();
      if (now - this.lastKeyframeReqMs > 400) {
        this.lastKeyframeReqMs = now;
        this.onRequestKeyframe?.();
      }
      return;
    }

    try {
      const chunk = new EncodedVideoChunk({
        type: packet.isKeyframe ? 'key' : 'delta',
        timestamp: Number(packet.ptsUs),
        data: packet.payload,
      });
      decoder.decode(chunk);
    } catch (err) {
      this.waitingForKeyframe = true;
      this.onError(`Gagal decode frame H.264: ${err instanceof Error ? err.message : String(err)}`);
    }
  }

  reset(): void {
    this.waitingForKeyframe = true;
    this.configuredCodec = null;
    this.decodedFrames = 0;
    this.droppedFrames = 0;
    this.fpsWindowFrames = 0;
    this.bytesWindow = 0;
    this.currentFps = 0;
    this.currentBitrateKbps = 0;
    this.videoWidth = 0;
    this.videoHeight = 0;
    if (this.decoder) {
      try {
        this.decoder.close();
      } catch {
        // ignore
      }
      this.decoder = null;
    }
    if (this.ctx) {
      this.ctx.clearRect(0, 0, this.canvas.width, this.canvas.height);
    }
    this.emitStats();
  }

  destroy(): void {
    this.reset();
  }

  private renderEmergencyJpeg(jpegBytes: Uint8Array): void {
    const blob = new Blob([new Uint8Array(jpegBytes)], { type: 'image/jpeg' });
    createImageBitmap(blob)
      .then((bmp) => {
        try {
          this.drawRotated(bmp, bmp.width, bmp.height);
          this.decodedFrames += 1;
          this.fpsWindowFrames += 1;
          this.updateRateWindow('jpeg-emergency');
        } finally {
          bmp.close();
        }
      })
      .catch(() => {
        // ignore invalid jpeg frame
      });
  }

  private configureDecoder(codec: string): void {
    if (this.decoder) {
      try {
        this.decoder.close();
      } catch {
        // ignore
      }
      this.decoder = null;
    }

    this.decoder = new VideoDecoder({
      output: (frame: VideoFrame) => {
        try {
          this.renderFrame(frame);
        } finally {
          frame.close();
        }
      },
      error: (err: DOMException) => {
        this.waitingForKeyframe = true;
        this.onError(`WebCodecs decoder error: ${err.message}`);
      },
    });

    const config: VideoDecoderConfig = {
      codec,
      optimizeForLatency: true,
      hardwareAcceleration: 'prefer-hardware',
    };

    try {
      this.decoder.configure(config);
      this.configuredCodec = codec;
      this.waitingForKeyframe = true;
    } catch {
      try {
        this.decoder.configure({
          codec,
          optimizeForLatency: true,
          hardwareAcceleration: 'no-preference',
        });
        this.configuredCodec = codec;
        this.waitingForKeyframe = true;
      } catch (fallbackErr) {
        this.onError(
          `Konfigurasi VideoDecoder gagal (${codec}): ${
            fallbackErr instanceof Error ? fallbackErr.message : String(fallbackErr)
          }`,
        );
      }
    }
  }

  private renderFrame(frame: VideoFrame): void {
    const w = frame.displayWidth || frame.codedWidth;
    const h = frame.displayHeight || frame.codedHeight;
    if (w > 0 && h > 0) {
      if (this.canvas.width !== w || this.canvas.height !== h) {
        this.canvas.width = w;
        this.canvas.height = h;
      }
      this.videoWidth = w;
      this.videoHeight = h;
      this.ctx?.drawImage(frame, 0, 0, w, h);
    }

    this.decodedFrames += 1;
    this.fpsWindowFrames += 1;
    this.updateRateWindow(this.configuredCodec ?? '-');
  }

  private updateRateWindow(codecLabel: string): void {
    const now = performance.now();
    const elapsed = now - this.fpsWindowStart;
    if (elapsed >= 1000) {
      this.currentFps = Math.round((this.fpsWindowFrames * 1000) / elapsed);
      this.currentBitrateKbps = Math.round((this.bytesWindow * 8) / elapsed);
      this.fpsWindowFrames = 0;
      this.bytesWindow = 0;
      this.fpsWindowStart = now;
      this.emitStats(codecLabel);
    } else if (this.decodedFrames === 1) {
      this.emitStats(codecLabel);
    }
  }

  private emitStats(codecLabel?: string): void {
    this.onStats({
      fps: this.currentFps,
      width: this.videoWidth,
      height: this.videoHeight,
      codec: codecLabel ?? this.configuredCodec ?? '-',
      bitrateKbps: this.currentBitrateKbps,
      decodedFrames: this.decodedFrames,
      droppedFrames: this.droppedFrames,
    });
  }
}
