import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import {
  beatPulse,
  COLORS,
  EXPO_OUT,
  FONT_FAMILY,
  MONO_FONT,
  MoremtaLogoSvg,
  QUART_IN_OUT,
  SPRING_TACTILE,
  SubtleGridBg,
} from '../design';

// ============================================================================
// SCENE 1 (0-120, 4s): Hook Masalah — Masked Baseline Rise + Highlighter Swap
// ============================================================================
export const Scene1Hook: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  // 3 rapid beats: 0-35 "HP Tertinggal?", 35-70 "Laptop Jauh?", 70-120 "Butuh Akses SEKARANG?"
  const step = frame < 35 ? 0 : frame < 70 ? 1 : 2;
  const localF = step === 0 ? frame : step === 1 ? frame - 35 : frame - 70;

  const riseY = interpolate(localF, [0, 14], [115, 0], {
    easing: EXPO_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const barScaleX = interpolate(localF, [6, 18], [0, 1], {
    easing: EXPO_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  // Radial Iris Expansion transition at frames 104..120
  const irisScale = interpolate(frame, [104, 120], [0, 26], {
    easing: QUART_IN_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const progressPct = interpolate(frame, [0, 108], [0, 100], {
    extrapolateRight: 'clamp',
  });

  const lines = [
    { lead: 'HP Anda', hero: 'Tertinggal?', tag: 'SITUASI DARURAT' },
    { lead: 'Laptop di Rumah', hero: 'Terlalu Jauh?', tag: 'BUTUH FILE & LAYAR' },
    { lead: 'Butuh Akses', hero: 'SEKARANG?', tag: 'SATU SOLUSI INSTAN' },
  ][step];

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        backgroundColor: COLORS.bgLight,
        fontFamily: FONT_FAMILY,
        position: 'relative',
        overflow: 'hidden',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 72,
      }}
    >
      <SubtleGridBg />

      {/* Top segmented beat progress bar */}
      <div
        style={{
          position: 'absolute',
          top: 120,
          left: 80,
          right: 80,
          display: 'flex',
          gap: 14,
        }}
      >
        {[0, 1, 2].map((idx) => (
          <div
            key={idx}
            style={{
              flex: 1,
              height: 8,
              borderRadius: 9999,
              backgroundColor: 'rgba(11, 87, 208, 0.14)',
              overflow: 'hidden',
            }}
          >
            <div
              style={{
                height: '100%',
                width: idx < step ? '100%' : idx === step ? `${Math.min(100, (localF / 35) * 100)}%` : '0%',
                backgroundColor: COLORS.primary,
                borderRadius: 9999,
              }}
            />
          </div>
        ))}
      </div>

      {/* Eyebrow pill */}
      <div
        style={{
          padding: '14px 32px',
          borderRadius: 9999,
          backgroundColor: COLORS.primarySoft,
          color: COLORS.primary,
          fontSize: 26,
          fontWeight: 600,
          letterSpacing: '0.18em',
          marginBottom: 42,
          transform: `scale(${spring({ frame: localF, fps, config: SPRING_TACTILE })})`,
        }}
      >
        {lines.tag}
      </div>

      {/* Masked Baseline Rise Headline (Weight 300 vs 900) */}
      <div style={{ overflow: 'hidden', paddingBottom: 14 }}>
        <div
          style={{
            fontSize: 82,
            fontWeight: 300,
            color: COLORS.inkDark,
            letterSpacing: '-0.02em',
            lineHeight: 1.08,
            textAlign: 'center',
            transform: `translateY(${riseY}%)`,
          }}
        >
          {lines.lead}
        </div>
      </div>

      <div style={{ position: 'relative', marginTop: 12, padding: '14px 36px', overflow: 'hidden' }}>
        <div
          style={{
            position: 'absolute',
            inset: 0,
            backgroundColor: COLORS.primary,
            borderRadius: 34,
            transformOrigin: 'left center',
            transform: `scaleX(${barScaleX})`,
          }}
        />
        <div
          style={{
            position: 'relative',
            fontSize: 98,
            fontWeight: 900,
            color: '#FFFFFF',
            letterSpacing: '-0.03em',
            lineHeight: 1.02,
            textAlign: 'center',
            transform: `translateY(${riseY * 0.6}%)`,
          }}
        >
          {lines.hero}
        </div>
      </div>

      {/* Subtle footer progress indicator */}
      <div
        style={{
          position: 'absolute',
          bottom: 130,
          fontSize: 24,
          fontWeight: 500,
          color: COLORS.inkMuted,
          letterSpacing: '0.08em',
          opacity: 0.7,
        }}
      >
        {Math.round(progressPct)}% • MEMPERKENALKAN SOLUSINYA
      </div>

      {/* Radial Iris Wipe into Scene 2 */}
      {irisScale > 0 && (
        <div
          style={{
            position: 'absolute',
            width: 120,
            height: 120,
            borderRadius: '50%',
            backgroundColor: COLORS.primary,
            transform: `scale(${irisScale})`,
            zIndex: 50,
          }}
        />
      )}
    </div>
  );
};

// ============================================================================
// SCENE 2 (120-240, 4s): Hero Reveal — Apa Itu Moremta?
// ============================================================================
export const Scene2HeroReveal: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const logoScale = spring({ frame, fps, config: SPRING_TACTILE });
  const pulse = beatPulse(frame);
  const titleY = interpolate(frame, [10, 26], [90, 0], { easing: EXPO_OUT, extrapolateRight: 'clamp' });
  const subOpacity = interpolate(frame, [22, 36], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const ribbonX = interpolate(frame, [102, 120], [120, -10], {
    easing: QUART_IN_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        backgroundColor: COLORS.primary,
        fontFamily: FONT_FAMILY,
        position: 'relative',
        overflow: 'hidden',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 76,
      }}
    >
      {/* Diffused ambient glow (NO circular rings!) */}
      <div
        style={{
          position: 'absolute',
          width: 780,
          height: 780,
          borderRadius: '50%',
          background: 'radial-gradient(circle, rgba(96,165,250,0.34) 0%, rgba(11,87,208,0) 70%)',
          filter: 'blur(40px)',
          transform: `scale(${1 + pulse * 0.08})`,
        }}
      />

      {/* Central Shape Morph Logo */}
      <div
        style={{
          transform: `scale(${logoScale * (1 + pulse * 0.03)})`,
          boxShadow: '0 32px 80px rgba(10, 30, 80, 0.35)',
          borderRadius: 44,
        }}
      >
        <MoremtaLogoSvg size={200} inverted />
      </div>

      {/* Brand Name */}
      <div style={{ overflow: 'hidden', marginTop: 46 }}>
        <div
          style={{
            fontSize: 124,
            fontWeight: 900,
            color: '#FFFFFF',
            letterSpacing: '-0.04em',
            lineHeight: 0.98,
            transform: `translateY(${titleY}%)`,
          }}
        >
          MOREMTA
        </div>
      </div>

      {/* Liquid-glass definition pill */}
      <div
        style={{
          marginTop: 34,
          padding: '20px 42px',
          borderRadius: 9999,
          backgroundColor: COLORS.glassBg,
          border: `2px solid ${COLORS.glassBorder}`,
          backdropFilter: 'blur(16px)',
          color: '#FFFFFF',
          fontSize: 34,
          fontWeight: 600,
          textAlign: 'center',
          opacity: subOpacity,
        }}
      >
        Kendali &amp; Pantau Perangkat Pribadi
      </div>

      {/* Clear purpose copy */}
      <div
        style={{
          marginTop: 40,
          fontSize: 44,
          fontWeight: 300,
          color: 'rgba(255,255,255,0.9)',
          textAlign: 'center',
          lineHeight: 1.35,
          maxWidth: 860,
          opacity: subOpacity,
        }}
      >
        Akses layar, kamera, mikrofon, dan lokasi perangkat Anda{' '}
        <span style={{ fontWeight: 800, color: '#FFFFFF' }}>dari mana saja.</span>
      </div>

      {/* Diagonal Ribbon Wipe into Scene 3 */}
      {frame >= 102 && (
        <div
          style={{
            position: 'absolute',
            inset: -260,
            backgroundColor: COLORS.bgSlate,
            transform: `translateX(${ribbonX}%) skewX(-12deg)`,
            zIndex: 50,
          }}
        />
      )}
    </div>
  );
};

// ============================================================================
// SCENE 3 (240-390, 5s): 2 Versi Platform (Android & Windows) — ONLY mockup scene!
// ============================================================================
export const Scene3DualPlatform: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const laptopIn = spring({ frame: frame - 8, fps, config: SPRING_TACTILE });
  const phoneIn = spring({ frame: frame - 20, fps, config: SPRING_TACTILE });
  const beamProgress = interpolate(frame, [32, 65], [0, 1], {
    easing: EXPO_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const floatY = Math.sin(frame * 0.08) * 10;
  const wipeY = interpolate(frame, [134, 150], [100, 0], {
    easing: QUART_IN_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        backgroundColor: COLORS.bgSlate,
        fontFamily: FONT_FAMILY,
        position: 'relative',
        overflow: 'hidden',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 64,
      }}
    >
      <SubtleGridBg dark />

      {/* Eyebrow */}
      <div
        style={{
          padding: '12px 30px',
          borderRadius: 9999,
          backgroundColor: 'rgba(59, 130, 246, 0.18)',
          border: '1.5px solid rgba(59, 130, 246, 0.45)',
          color: '#93C5FD',
          fontSize: 26,
          fontWeight: 600,
          letterSpacing: '0.16em',
          marginBottom: 24,
        }}
      >
        DUA VERSI PLATFORM
      </div>

      {/* Headline */}
      <div
        style={{
          fontSize: 78,
          fontWeight: 300,
          color: COLORS.inkLight,
          textAlign: 'center',
          lineHeight: 1.08,
          letterSpacing: '-0.03em',
          marginBottom: 60,
        }}
      >
        Hadir di <span style={{ fontWeight: 900, color: '#60A5FA' }}>Android</span> &amp;{' '}
        <span style={{ fontWeight: 900, color: '#34D399' }}>Windows</span>
      </div>

      {/* Dual Device Mockup Showcase (Permitted specifically for 2-platform showcase!) */}
      <div
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: 36,
          width: '100%',
          transform: `translateY(${floatY}px)`,
        }}
      >
        {/* Windows Laptop Mockup */}
        <div
          style={{
            transform: `scale(${laptopIn}) perspective(1200px) rotateX(6deg)`,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
          }}
        >
          <div
            style={{
              width: 680,
              height: 400,
              borderRadius: 36,
              backgroundColor: COLORS.bgSlateCard,
              border: '6px solid #334155',
              padding: 28,
              display: 'flex',
              flexDirection: 'column',
              justifyContent: 'space-between',
              boxShadow: '0 28px 65px rgba(0,0,0,0.35)',
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                <MoremtaLogoSvg size={44} />
                <span style={{ color: '#FFFFFF', fontSize: 28, fontWeight: 800 }}>Moremta Windows</span>
              </div>
              <span
                style={{
                  padding: '8px 20px',
                  borderRadius: 9999,
                  backgroundColor: COLORS.emeraldSoft,
                  color: COLORS.emerald,
                  fontSize: 20,
                  fontWeight: 700,
                }}
              >
                ● Online
              </span>
            </div>
            <div
              style={{
                borderRadius: 28,
                backgroundColor: COLORS.primary,
                padding: '26px 32px',
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
              }}
            >
              <div>
                <div style={{ fontSize: 18, color: 'rgba(255,255,255,0.75)', fontWeight: 500 }}>ID 9 DIGIT PC</div>
                <div style={{ fontSize: 40, color: '#FFFFFF', fontWeight: 800, fontFamily: MONO_FONT }}>
                  230 008 292
                </div>
              </div>
              <div
                style={{
                  padding: '12px 24px',
                  borderRadius: 9999,
                  backgroundColor: '#FFFFFF',
                  color: COLORS.primary,
                  fontWeight: 700,
                  fontSize: 20,
                }}
              >
                Desktop App
              </div>
            </div>
            <div style={{ color: COLORS.inkLightMuted, fontSize: 22 }}>
              Kontrol &amp; Pantau HP dari Laptop • Kirim File Langsung
            </div>
          </div>
          {/* Laptop base */}
          <div
            style={{
              width: 780,
              height: 24,
              borderRadius: '0 0 24px 24px',
              background: 'linear-gradient(90deg, #475569, #94A3B8, #475569)',
            }}
          />
        </div>

        {/* Energy Bridge: 2-way Internet Connection */}
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 20,
            padding: '16px 36px',
            borderRadius: 9999,
            backgroundColor: 'rgba(11, 87, 208, 0.28)',
            border: '2px solid #3B82F6',
            opacity: beamProgress,
            transform: `scale(${0.85 + beamProgress * 0.15})`,
          }}
        >
          <span style={{ fontSize: 28, fontWeight: 800, color: '#FFFFFF' }}>⇄</span>
          <span style={{ fontSize: 28, fontWeight: 700, color: '#FFFFFF' }}>
            Terhubung via ID 9 Digit • Wi-Fi &amp; Internet 4G/5G
          </span>
        </div>

        {/* Android Phone Mockup */}
        <div
          style={{
            transform: `scale(${phoneIn})`,
            width: 340,
            height: 520,
            borderRadius: 48,
            backgroundColor: COLORS.bgSlateCard,
            border: '7px solid #334155',
            padding: 26,
            display: 'flex',
            flexDirection: 'column',
            justifyContent: 'space-between',
            boxShadow: '0 28px 65px rgba(0,0,0,0.4)',
          }}
        >
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <span style={{ color: '#FFFFFF', fontSize: 24, fontWeight: 800 }}>Moremta HP</span>
            <span
              style={{
                padding: '6px 14px',
                borderRadius: 9999,
                backgroundColor: COLORS.emeraldSoft,
                color: COLORS.emerald,
                fontSize: 16,
                fontWeight: 700,
              }}
            >
              ● Online
            </span>
          </div>
          <div
            style={{
              borderRadius: 28,
              backgroundColor: COLORS.primary,
              padding: 22,
              textAlign: 'center',
            }}
          >
            <div style={{ fontSize: 16, color: 'rgba(255,255,255,0.75)' }}>ID PERANGKAT</div>
            <div style={{ fontSize: 30, fontWeight: 800, color: '#FFFFFF', fontFamily: MONO_FONT, marginTop: 6 }}>
              542 991 905
            </div>
          </div>
          <div
            style={{
              borderRadius: 24,
              backgroundColor: 'rgba(255,255,255,0.08)',
              padding: 18,
              color: '#E2E8F0',
              fontSize: 20,
              lineHeight: 1.4,
              textAlign: 'center',
            }}
          >
            Kontrol PC Penuh • Lacak GPS • Kamera &amp; Mic
          </div>
        </div>
      </div>

      {/* Vertical Color-Block Panel Wipe into Scene 4 */}
      {frame >= 134 && (
        <div
          style={{
            position: 'absolute',
            inset: 0,
            backgroundColor: COLORS.bgLight,
            transform: `translateY(${wipeY}%)`,
            zIndex: 50,
          }}
        />
      )}
    </div>
  );
};

// ============================================================================
// SCENE 4 (390-570, 6s): Fitur 1 — Remote Desktop PC dari HP (Simulated Click + Macro Zoom)
// ============================================================================
export const Scene4RemoteDesktop: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  // Cursor moves to "Sambung" button (frame 25..55), clicks at frame 60, card enlarges & switches state!
  const clicked = frame >= 62;
  const cursorX = interpolate(frame, [20, 56], [420, 170], { easing: EXPO_OUT, extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const cursorY = interpolate(frame, [20, 56], [300, 72], { easing: EXPO_OUT, extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const clickDip = frame >= 58 && frame <= 66 ? 0.92 : 1.0;

  const macroZoom = interpolate(frame, [62, 82], [1, 1.09], {
    easing: EXPO_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const liveFps = Math.round(interpolate(frame, [65, 110], [32, 60], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }));
  const cardIn = spring({ frame: frame - 6, fps, config: SPRING_TACTILE });

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        backgroundColor: COLORS.bgLight,
        fontFamily: FONT_FAMILY,
        position: 'relative',
        overflow: 'hidden',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 64,
      }}
    >
      <SubtleGridBg />

      <div
        style={{
          padding: '12px 28px',
          borderRadius: 9999,
          backgroundColor: COLORS.primarySoft,
          color: COLORS.primary,
          fontSize: 24,
          fontWeight: 700,
          letterSpacing: '0.16em',
          marginBottom: 24,
        }}
      >
        FITUR 01 • REMOTE DESKTOP
      </div>

      <div
        style={{
          fontSize: 76,
          fontWeight: 300,
          color: COLORS.inkDark,
          textAlign: 'center',
          lineHeight: 1.06,
          letterSpacing: '-0.03em',
          marginBottom: 54,
        }}
      >
        Kontrol <span style={{ fontWeight: 900, color: COLORS.primary }}>PC dari HP</span>
        <br />
        <span style={{ fontWeight: 800 }}>60 FPS+</span> Super Lancar
      </div>

      {/* Interactive 2.5D Feature Card (Enlarges & changes state on click!) */}
      <div
        style={{
          width: 920,
          borderRadius: 42,
          backgroundColor: COLORS.surfaceWhite,
          padding: 44,
          boxShadow: '0 32px 80px rgba(15, 23, 42, 0.12)',
          border: `2px solid ${clicked ? COLORS.primary : '#E2E8F0'}`,
          transform: `scale(${cardIn * macroZoom})`,
          position: 'relative',
        }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 34 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 22 }}>
            <div
              style={{
                width: 84,
                height: 84,
                borderRadius: 28,
                backgroundColor: COLORS.primary,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                color: '#FFFFFF',
                fontSize: 38,
                fontWeight: 900,
              }}
            >
              PC
            </div>
            <div>
              <div style={{ fontSize: 38, fontWeight: 800, color: COLORS.inkDark }}>LAPTOP SAYA</div>
              <div
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 10,
                  marginTop: 6,
                  padding: '6px 18px',
                  borderRadius: 9999,
                  backgroundColor: COLORS.emeraldSoft,
                  color: COLORS.emerald,
                  fontSize: 22,
                  fontWeight: 700,
                }}
              >
                ● {clicked ? 'Terhubung Langsung' : 'Online'}
              </div>
            </div>
          </div>

          {/* Clickable CTA Pill with REAL state change */}
          <div
            style={{
              padding: '20px 44px',
              borderRadius: 9999,
              backgroundColor: clicked ? COLORS.emerald : COLORS.primary,
              color: '#FFFFFF',
              fontSize: 28,
              fontWeight: 800,
              transform: `scale(${clickDip})`,
            }}
          >
            {clicked ? 'Terhubung ✓' : 'Sambung'}
          </div>
        </div>

        {/* Live Desktop Control Strip (revealed after click!) */}
        <div
          style={{
            borderRadius: 32,
            backgroundColor: COLORS.bgSlate,
            padding: 34,
            opacity: clicked ? 1 : 0.35,
            transform: `translateY(${clicked ? 0 : 16}px)`,
          }}
        >
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 26 }}>
            <span style={{ color: '#FFFFFF', fontSize: 26, fontWeight: 700 }}>
              Layar Windows • Mode Kontrol Penuh
            </span>
            <span
              style={{
                padding: '8px 20px',
                borderRadius: 9999,
                backgroundColor: 'rgba(16, 185, 129, 0.2)',
                color: '#34D399',
                fontFamily: MONO_FONT,
                fontSize: 24,
                fontWeight: 800,
              }}
            >
              {liveFps} FPS • 14 ms
            </span>
          </div>

          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 16 }}>
            {['Trackpad Presisi', 'L-Klik & R-Klik', 'Keyboard PC', 'Gelapkan Layar PC', 'Kirim File'].map((pill) => (
              <div
                key={pill}
                style={{
                  padding: '14px 26px',
                  borderRadius: 9999,
                  backgroundColor: 'rgba(255,255,255,0.1)',
                  border: '1.5px solid rgba(255,255,255,0.16)',
                  color: '#F8FAFC',
                  fontSize: 24,
                  fontWeight: 600,
                }}
              >
                {pill}
              </div>
            ))}
          </div>
        </div>

        {/* Vector Cursor (disappears cleanly after click!) */}
        {frame >= 18 && frame <= 72 && (
          <svg
            width="64"
            height="64"
            viewBox="0 0 32 32"
            style={{
              position: 'absolute',
              right: cursorX,
              top: cursorY,
              filter: 'drop-shadow(0 8px 14px rgba(0,0,0,0.28))',
              pointerEvents: 'none',
            }}
          >
            <path d="M4 3L4 27L11 20L16 29L20 27L15 18L24 18Z" fill={COLORS.primary} stroke="#FFFFFF" strokeWidth="2.5" />
          </svg>
        )}
      </div>
    </div>
  );
};
