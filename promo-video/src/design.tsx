import React from 'react';
import { Easing, interpolate, spring, useCurrentFrame } from 'remotion';

// === 100% Moremta Brand Palette + Studio Luminous 3D/2D Motion System ===
export const COLORS = {
  bgCanvas: '#FFFFFF',
  bgSurface: '#F6F8FC',
  inkPrimary: '#0F1D3A',
  inkSecondary: '#4B5874',
  inkMuted: '#8FA2BE',
  accent: '#0B57D0',       // Moremta Royal Cobalt Blue
  accentLight: '#3B82F6',  // Moremta Bright Cobalt
  accentSoft: '#E8F0FE',
  accentGradient: 'linear-gradient(135deg, #0B57D0 0%, #3B82F6 100%)',
  success: '#059669',
  successLight: '#10B981',
  danger: '#DC2626',
  dangerLight: '#EF4444',
  hairline: 'rgba(15, 29, 58, 0.08)',
  shadowTinted: '0 28px 68px -14px rgba(11, 87, 208, 0.18)',
  shadowSoft: '0 14px 36px -8px rgba(15, 29, 58, 0.10)',
};

export const FONT_FAMILY =
  "'Plus Jakarta Sans', 'Inter', 'SF Pro Display', 'Segoe UI', system-ui, sans-serif";
export const MONO_FONT = "'JetBrains Mono', 'Cascadia Code', Consolas, monospace";

// === Non-Negotiable Motion Physics (SKILL.md Section 4.1) ===
export const EXPO_OUT = Easing.bezier(0.16, 1, 0.3, 1);
export const WHIP_EASE = Easing.bezier(0.76, 0, 0.24, 1);
export const SPRING_TACTILE = { mass: 0.9, stiffness: 300, damping: 22 };
export const SPRING_SNAPPY = { mass: 0.85, stiffness: 340, damping: 24 };

// 128.5714 BPM @ 30fps -> EXACTLY 14 frames per beat, 56 frames per bar
export const BEAT_FRAMES = 14;
export const BAR_FRAMES = 56;

export function beatPulse(globalOrLocalFrame: number): number {
  const pos = (((globalOrLocalFrame % BEAT_FRAMES) + BEAT_FRAMES) % BEAT_FRAMES) / BEAT_FRAMES;
  return Math.exp(-pos * 6.5);
}

// === Luminous Studio Canvas + Ambient Atmospheric Glow (ZERO Circular Waves) ===
export const StudioCanvas: React.FC<{
  children: React.ReactNode;
  glowPosition?: 'top-right' | 'bottom-mist' | 'diagonal' | 'center-soft';
  accentTint?: string;
}> = ({ children, glowPosition = 'diagonal', accentTint = COLORS.accentLight }) => {
  const frame = useCurrentFrame();
  const driftX = Math.sin(frame / 42) * 14;
  const driftY = Math.cos(frame / 36) * 12;

  return (
    <div
      style={{
        position: 'absolute',
        inset: 0,
        background: `linear-gradient(180deg, ${COLORS.bgCanvas} 0%, ${COLORS.bgSurface} 100%)`,
        fontFamily: FONT_FAMILY,
        color: COLORS.inkPrimary,
        overflow: 'hidden',
      }}
    >
      {glowPosition === 'diagonal' && (
        <>
          <div
            style={{
              position: 'absolute',
              top: -160 + driftY,
              right: -180 + driftX,
              width: 720,
              height: 720,
              borderRadius: '50%',
              background: `radial-gradient(circle, ${accentTint} 0%, rgba(59,130,246,0) 70%)`,
              opacity: 0.22,
              filter: 'blur(110px)',
              pointerEvents: 'none',
            }}
          />
          <div
            style={{
              position: 'absolute',
              bottom: -220 - driftY,
              left: -180 - driftX,
              width: 780,
              height: 780,
              borderRadius: '50%',
              background: `radial-gradient(circle, ${COLORS.accent} 0%, rgba(11,87,208,0) 70%)`,
              opacity: 0.16,
              filter: 'blur(120px)',
              pointerEvents: 'none',
            }}
          />
        </>
      )}
      {glowPosition === 'top-right' && (
        <div
          style={{
            position: 'absolute',
            top: -140 + driftY,
            right: -140 + driftX,
            width: 820,
            height: 820,
            borderRadius: '50%',
            background: `radial-gradient(circle, ${accentTint} 0%, rgba(59,130,246,0) 70%)`,
            opacity: 0.24,
            filter: 'blur(115px)',
            pointerEvents: 'none',
          }}
        />
      )}
      {glowPosition === 'center-soft' && (
        <div
          style={{
            position: 'absolute',
            top: 420 + driftY,
            left: 140 + driftX,
            width: 800,
            height: 800,
            borderRadius: '50%',
            background: `radial-gradient(circle, ${accentTint} 0%, rgba(59,130,246,0) 72%)`,
            opacity: 0.20,
            filter: 'blur(120px)',
            pointerEvents: 'none',
          }}
        />
      )}
      {glowPosition === 'bottom-mist' && (
        <div
          style={{
            position: 'absolute',
            bottom: -240 + driftY * 0.5,
            left: -120,
            width: 1320,
            height: 760,
            borderRadius: '50%',
            background: `radial-gradient(ellipse, ${accentTint} 0%, rgba(11,87,208,0) 70%)`,
            opacity: 0.28,
            filter: 'blur(110px)',
            pointerEvents: 'none',
          }}
        />
      )}
      {children}
    </div>
  );
};

// === Optical Focus-Blur Scene Wrapper (Beat-Synced Entry & Exit) ===
export const OpticalScene: React.FC<{
  durationInFrames: number;
  transitionIn?: 'optical' | 'whip-left' | 'whip-up' | 'dive' | 'none';
  transitionOut?: 'optical' | 'whip-left' | 'dive' | 'none';
  children: React.ReactNode;
}> = ({
  durationInFrames,
  transitionIn = 'optical',
  transitionOut = 'optical',
  children,
}) => {
  const frame = useCurrentFrame();
  const inDur = 10;
  const outDur = 8;

  const inP = interpolate(frame, [0, inDur], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: transitionIn.startsWith('whip') ? WHIP_EASE : EXPO_OUT,
  });

  const outP = interpolate(frame, [durationInFrames - outDur, durationInFrames], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: WHIP_EASE,
  });

  let opacity = 1;
  let blurPx = 0;
  let tx = 0;
  let ty = 0;
  let scale = 1;

  if (frame < inDur && transitionIn !== 'none') {
    opacity = Math.min(opacity, interpolate(inP, [0, 1], [0, 1]));
    if (transitionIn === 'optical') {
      blurPx += (1 - inP) * 14;
      scale *= interpolate(inP, [0, 1], [0.95, 1]);
    } else if (transitionIn === 'whip-left') {
      tx += (1 - inP) * 180;
      blurPx += (1 - inP) * 10;
    } else if (transitionIn === 'whip-up') {
      ty += (1 - inP) * 160;
      blurPx += (1 - inP) * 10;
    } else if (transitionIn === 'dive') {
      scale *= interpolate(inP, [0, 1], [0.84, 1]);
      blurPx += (1 - inP) * 12;
    }
  }

  if (frame > durationInFrames - outDur && transitionOut !== 'none') {
    opacity = Math.min(opacity, interpolate(outP, [0, 1], [1, 0]));
    if (transitionOut === 'optical') {
      blurPx += outP * 16;
      scale *= interpolate(outP, [0, 1], [1, 1.05]);
    } else if (transitionOut === 'whip-left') {
      tx -= outP * 180;
      blurPx += outP * 12;
    } else if (transitionOut === 'dive') {
      scale *= interpolate(outP, [0, 1], [1, 1.24]);
      blurPx += outP * 14;
    }
  }

  return (
    <div
      style={{
        position: 'absolute',
        inset: 0,
        opacity,
        filter: blurPx > 0.2 ? `blur(${blurPx.toFixed(1)}px)` : undefined,
        transform: `translate3d(${tx}px, ${ty}px, 0) scale(${scale})`,
        willChange: 'transform, opacity, filter',
      }}
    >
      {children}
    </div>
  );
};

// === Two-Tone Kinetic Display Text (ZERO Pill/Tag Wrappers!) ===
export interface WordToken {
  text: string;
  accent?: boolean;
  danger?: boolean;
  success?: boolean;
  lineBreakAfter?: boolean;
}

export const KineticText: React.FC<{
  words: WordToken[];
  startFrame?: number;
  stagger?: number;
  fontSize?: number;
  fontWeight?: number;
  align?: 'left' | 'center' | 'right';
  lineHeight?: number;
  letterSpacing?: string;
}> = ({
  words,
  startFrame = 4,
  stagger = 4,
  fontSize = 86,
  fontWeight = 700,
  align = 'center',
  lineHeight = 1.08,
  letterSpacing = '-0.038em',
}) => {
  const frame = useCurrentFrame();

  return (
    <div
      style={{
        textAlign: align,
        fontSize,
        fontWeight,
        lineHeight,
        letterSpacing,
        fontFamily: FONT_FAMILY,
      }}
    >
      {words.map((w, idx) => {
        const f0 = startFrame + idx * stagger;
        const p = interpolate(frame, [f0, f0 + 9], [0, 1], {
          extrapolateLeft: 'clamp',
          extrapolateRight: 'clamp',
          easing: EXPO_OUT,
        });
        const y = (1 - p) * 16;
        const blur = (1 - p) * 8;

        const accentStyle: React.CSSProperties = w.accent
          ? {
              backgroundImage: COLORS.accentGradient,
              WebkitBackgroundClip: 'text',
              WebkitTextFillColor: 'transparent',
              color: COLORS.accent,
            }
          : w.danger
          ? { color: COLORS.danger }
          : w.success
          ? { color: COLORS.success }
          : { color: COLORS.inkPrimary };

        return (
          <React.Fragment key={idx}>
            <span
              style={{
                display: 'inline-block',
                marginRight: '0.24em',
                opacity: p,
                transform: `translate3d(0, ${y}px, 0)`,
                filter: blur > 0.2 ? `blur(${blur.toFixed(1)}px)` : undefined,
                ...accentStyle,
              }}
            >
              {w.text}
            </span>
            {w.lineBreakAfter && <br />}
          </React.Fragment>
        );
      })}
    </div>
  );
};

// === Glossy Soft-Clay 3D Primitives with Z-Depth DoF Blur & Living Idle Motion ===
export const ClayPrimitive: React.FC<{
  kind: 'cube' | 'torus' | 'star' | 'diamond' | 'shield-tile';
  x: number;
  y: number;
  size: number;
  depthBlur?: number;
  phase?: number;
  tint?: 'cobalt' | 'light' | 'emerald';
  rotateBase?: number;
}> = ({
  kind,
  x,
  y,
  size,
  depthBlur = 0,
  phase = 0,
  tint = 'cobalt',
  rotateBase = 0,
}) => {
  const frame = useCurrentFrame();
  const bobY = Math.sin(frame / 22 + phase) * 10;
  const bobRot = rotateBase + Math.cos(frame / 28 + phase) * 6;
  const pulse = 1 + beatPulse(frame) * 0.025;

  const gradId = `clay-${kind}-${tint}-${x}-${y}`;
  const c1 = tint === 'emerald' ? '#34D399' : tint === 'light' ? '#93C5FD' : '#3B82F6';
  const c2 = tint === 'emerald' ? '#059669' : tint === 'light' ? '#3B82F6' : '#0B57D0';

  return (
    <div
      style={{
        position: 'absolute',
        left: x,
        top: y + bobY,
        width: size,
        height: size,
        transform: `rotate(${bobRot}deg) scale(${pulse})`,
        filter: depthBlur > 0 ? `blur(${depthBlur}px)` : undefined,
        pointerEvents: 'none',
      }}
    >
      <svg width={size} height={size} viewBox="0 0 120 120" fill="none">
        <defs>
          <linearGradient id={gradId} x1="15%" y1="10%" x2="88%" y2="92%">
            <stop offset="0%" stopColor={c1} />
            <stop offset="100%" stopColor={c2} />
          </linearGradient>
          <radialGradient id={`${gradId}-spec`} cx="30%" cy="24%" r="55%">
            <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.72" />
            <stop offset="45%" stopColor="#FFFFFF" stopOpacity="0.12" />
            <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
          </radialGradient>
        </defs>

        {kind === 'cube' && (
          <g>
            <rect x="14" y="14" width="92" height="92" rx="26" fill={`url(#${gradId})`} />
            <rect x="14" y="14" width="92" height="92" rx="26" fill={`url(#${gradId}-spec)`} />
            <rect
              x="16"
              y="16"
              width="88"
              height="88"
              rx="24"
              stroke="rgba(255,255,255,0.45)"
              strokeWidth="2.5"
            />
          </g>
        )}

        {kind === 'torus' && (
          <g>
            <circle cx="60" cy="60" r="38" stroke={`url(#${gradId})`} strokeWidth="22" />
            <circle
              cx="60"
              cy="60"
              r="38"
              stroke="rgba(255,255,255,0.45)"
              strokeWidth="6"
              strokeDasharray="65 180"
              strokeLinecap="round"
            />
          </g>
        )}

        {kind === 'star' && (
          <g>
            <path
              d="M60 10 C64 42 78 56 110 60 C78 64 64 78 60 110 C56 78 42 64 10 60 C42 56 56 42 60 10 Z"
              fill={`url(#${gradId})`}
            />
            <path
              d="M60 10 C64 42 78 56 110 60 C78 64 64 78 60 110 C56 78 42 64 10 60 C42 56 56 42 60 10 Z"
              fill={`url(#${gradId}-spec)`}
            />
          </g>
        )}

        {kind === 'diamond' && (
          <g>
            <rect
              x="22"
              y="22"
              width="76"
              height="76"
              rx="20"
              transform="rotate(45 60 60)"
              fill={`url(#${gradId})`}
            />
            <rect
              x="22"
              y="22"
              width="76"
              height="76"
              rx="20"
              transform="rotate(45 60 60)"
              fill={`url(#${gradId}-spec)`}
            />
          </g>
        )}

        {kind === 'shield-tile' && (
          <g>
            <rect x="12" y="12" width="96" height="96" rx="28" fill={`url(#${gradId})`} />
            <rect x="12" y="12" width="96" height="96" rx="28" fill={`url(#${gradId}-spec)`} />
            <path
              d="M60 32 L82 41 V59 C82 74 72 85 60 90 C48 85 38 74 38 59 V41 L60 32 Z"
              stroke="#FFFFFF"
              strokeWidth="5"
              strokeLinejoin="round"
              fill="rgba(255,255,255,0.18)"
            />
            <path
              d="M51 60 L57 66 L70 53"
              stroke="#FFFFFF"
              strokeWidth="5"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </g>
        )}
      </svg>
    </div>
  );
};

// === Continuous-Stroke Moremta Brand Mark (SKILL.md Section 5.1) ===
export const MoremtaLogoSvg: React.FC<{
  size?: number;
  strokeProgress?: number;
  withTile?: boolean;
}> = ({ size = 180, strokeProgress = 1, withTile = true }) => {
  const p = Math.max(0, Math.min(1, strokeProgress));
  const dash = 190;
  const offset = dash * (1 - p);

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 80 80"
      fill="none"
      style={{
        filter: withTile ? 'drop-shadow(0 22px 42px rgba(11, 87, 208, 0.28))' : undefined,
      }}
    >
      <defs>
        <linearGradient id="moremta-tile-grad" x1="0%" y1="0%" x2="100%" y2="100%">
          <stop offset="0%" stopColor="#0B57D0" />
          <stop offset="100%" stopColor="#3B82F6" />
        </linearGradient>
      </defs>
      {withTile && (
        <rect
          x="4"
          y="4"
          width="72"
          height="72"
          rx="20"
          fill="url(#moremta-tile-grad)"
          opacity={interpolate(p, [0, 0.25], [0, 1], { extrapolateRight: 'clamp' })}
        />
      )}
      {/* Desktop Monitor Silhouette */}
      <rect
        x="15"
        y="20"
        width="34"
        height="25"
        rx="5"
        stroke={withTile ? '#FFFFFF' : COLORS.accent}
        strokeWidth="4.2"
        strokeLinecap="round"
        strokeLinejoin="round"
        strokeDasharray={dash}
        strokeDashoffset={offset}
      />
      <line
        x1="24"
        y1="53"
        x2="40"
        y2="53"
        stroke={withTile ? '#FFFFFF' : COLORS.accent}
        strokeWidth="4.2"
        strokeLinecap="round"
        strokeDasharray={30}
        strokeDashoffset={30 * (1 - p)}
      />
      {/* Overlapping Protected Smartphone */}
      <rect
        x="42"
        y="30"
        width="23"
        height="32"
        rx="6"
        fill={withTile ? '#1D6AE5' : '#FFFFFF'}
        stroke={withTile ? '#FFFFFF' : COLORS.accent}
        strokeWidth="4.2"
        strokeLinecap="round"
        strokeLinejoin="round"
        strokeDasharray={dash}
        strokeDashoffset={offset}
      />
      <circle
        cx="53.5"
        cy="55"
        r="2.4"
        fill={withTile ? '#FFFFFF' : COLORS.accent}
        opacity={p > 0.72 ? 1 : 0}
      />
    </svg>
  );
};

// === Clean Frameless / Thin-Bezel Smartphone (NO Decorative Outer Boxes) ===
export const StudioPhone: React.FC<{
  width?: number;
  height?: number;
  rotateDeg?: number;
  darkScreen?: boolean;
  children: React.ReactNode;
}> = ({ width = 440, height = 880, rotateDeg = 0, darkScreen = false, children }) => {
  return (
    <div
      style={{
        width,
        height,
        borderRadius: 54,
        background: '#111827',
        padding: 12,
        boxShadow: `${COLORS.shadowTinted}, 0 0 0 1.5px rgba(255,255,255,0.14) inset`,
        transform: `rotate(${rotateDeg}deg)`,
        position: 'relative',
      }}
    >
      <div
        style={{
          width: '100%',
          height: '100%',
          borderRadius: 43,
          background: darkScreen ? '#0F172A' : '#FFFFFF',
          overflow: 'hidden',
          position: 'relative',
          display: 'flex',
          flexDirection: 'column',
        }}
      >
        {/* Status bar + Dynamic Island */}
        <div
          style={{
            height: 46,
            padding: '0 26px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            fontSize: 15,
            fontWeight: 600,
            color: darkScreen ? '#F8FAFC' : COLORS.inkPrimary,
            fontVariantNumeric: 'tabular-nums',
            position: 'relative',
            zIndex: 10,
            flexShrink: 0,
          }}
        >
          <span>09:41</span>
          <div
            style={{
              position: 'absolute',
              left: '50%',
              top: 11,
              transform: 'translateX(-50%)',
              width: 104,
              height: 24,
              borderRadius: 14,
              background: '#090D16',
            }}
          />
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <svg width="16" height="12" viewBox="0 0 16 12" fill="none">
              <rect x="0" y="7" width="3" height="5" rx="1" fill="currentColor" />
              <rect x="4.5" y="4.5" width="3" height="7.5" rx="1" fill="currentColor" />
              <rect x="9" y="2" width="3" height="10" rx="1" fill="currentColor" />
              <rect x="13" y="0" width="3" height="12" rx="1" fill="currentColor" opacity="0.35" />
            </svg>
            <div
              style={{
                width: 24,
                height: 12,
                borderRadius: 3.5,
                border: `1.5px solid ${darkScreen ? '#F8FAFC' : COLORS.inkPrimary}`,
                padding: 1.5,
              }}
            >
              <div
                style={{
                  width: '82%',
                  height: '100%',
                  borderRadius: 1.5,
                  background: darkScreen ? '#34D399' : COLORS.inkPrimary,
                }}
              />
            </div>
          </div>
        </div>

        {/* Screen Content */}
        <div style={{ flex: 1, position: 'relative', overflow: 'hidden' }}>{children}</div>

        {/* Subtle Studio Screen Glare */}
        <div
          style={{
            position: 'absolute',
            inset: 0,
            background:
              'linear-gradient(125deg, rgba(255,255,255,0.12) 0%, rgba(255,255,255,0) 36%)',
            pointerEvents: 'none',
          }}
        />
      </div>
    </div>
  );
};

// === Minimalist Vector Arrow Cursor (Locked to Exact Coordinates) ===
export const VectorCursor: React.FC<{
  x: number;
  y: number;
  clicking?: boolean;
  opacity?: number;
}> = ({ x, y, clicking = false, opacity = 1 }) => {
  return (
    <div
      style={{
        position: 'absolute',
        left: x,
        top: y,
        opacity,
        transform: `scale(${clicking ? 0.86 : 1})`,
        transformOrigin: 'top left',
        pointerEvents: 'none',
        zIndex: 60,
        filter: 'drop-shadow(0 8px 16px rgba(15, 29, 58, 0.28))',
      }}
    >
      <svg width="46" height="54" viewBox="0 0 36 42" fill="none">
        <path
          d="M4 3 L4 34 L12.5 26.2 L18.4 39 L23.5 36.6 L17.6 24 L29 24 L4 3 Z"
          fill="#0F1D3A"
          stroke="#FFFFFF"
          strokeWidth="2.8"
          strokeLinejoin="round"
        />
      </svg>
    </div>
  );
};

// === Odometer Rolling Metric (tabular-nums + vertical motion blur) ===
export const OdometerMetric: React.FC<{
  value: number;
  suffix?: string;
  decimals?: number;
  startFrame: number;
  durationFrames?: number;
  fontSize?: number;
  color?: string;
}> = ({
  value,
  suffix = '',
  decimals = 0,
  startFrame,
  durationFrames = 32,
  fontSize = 112,
  color = COLORS.inkPrimary,
}) => {
  const frame = useCurrentFrame();
  const p = interpolate(frame, [startFrame, startFrame + durationFrames], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });
  const current = value * p;
  const velocity = p > 0.02 && p < 0.92 ? (1 - p) * 5.5 : 0;

  return (
    <div
      style={{
        fontSize,
        fontWeight: 700,
        letterSpacing: '-0.04em',
        lineHeight: 1.0,
        fontVariantNumeric: 'tabular-nums',
        color,
        filter: velocity > 0.3 ? `blur(${velocity.toFixed(1)}px)` : undefined,
      }}
    >
      {current.toFixed(decimals)}
      {suffix}
    </div>
  );
};

// === Tactile Button Press Scale Helper ===
export function tapPressScale(frame: number, hitFrame: number): number {
  if (frame < hitFrame - 2 || frame > hitFrame + 10) return 1;
  if (frame <= hitFrame + 1) {
    return interpolate(frame, [hitFrame - 2, hitFrame + 1], [1, 0.94], {
      extrapolateLeft: 'clamp',
      extrapolateRight: 'clamp',
    });
  }
  const s = spring({
    frame: frame - (hitFrame + 1),
    fps: 30,
    config: SPRING_TACTILE,
  });
  return 0.94 + 0.06 * s;
}
