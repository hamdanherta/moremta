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
// SCENE 5 (570-720, 5s): Fitur 2 — Pantau Kamera & Mikrofon HP (Rack-Focus Isolation)
// ============================================================================
export const Scene5CameraMic: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const focused = frame >= 36;
  const torchOn = frame >= 66;
  const blurBg = interpolate(frame, [24, 44], [0, 8], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const cardScale = spring({ frame: frame - 10, fps, config: SPRING_TACTILE });
  const spotlightScale = interpolate(frame, [26, 46], [0.96, 1.06], {
    easing: EXPO_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  // Layered Card Sweep Transition at frames 132..150
  const sweepX = interpolate(frame, [132, 150], [115, 0], {
    easing: QUART_IN_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        backgroundColor: COLORS.bgSoftBlue,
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
          backgroundColor: COLORS.surfaceWhite,
          color: COLORS.primary,
          fontSize: 24,
          fontWeight: 700,
          letterSpacing: '0.16em',
          marginBottom: 22,
          boxShadow: '0 8px 24px rgba(11,87,208,0.1)',
        }}
      >
        FITUR 02 • PANTAU KAMERA &amp; AUDIO
      </div>

      <div
        style={{
          fontSize: 74,
          fontWeight: 300,
          color: COLORS.inkDark,
          textAlign: 'center',
          lineHeight: 1.08,
          letterSpacing: '-0.03em',
          marginBottom: 50,
        }}
      >
        Pantau <span style={{ fontWeight: 900, color: COLORS.primary }}>Kamera &amp; Mic HP</span>
        <br />
        Langsung Tanpa Ribet
      </div>

      {/* Background sibling cards blurred (Rack-Focus Depth of Field!) */}
      <div
        style={{
          display: 'flex',
          gap: 24,
          width: 920,
          marginBottom: 28,
          filter: `blur(${blurBg}px)`,
          opacity: focused ? 0.55 : 0.9,
          transform: `scale(${focused ? 0.94 : 1})`,
        }}
      >
        {['Transfer File Cepat', 'Aktif Latar Belakang'].map((label) => (
          <div
            key={label}
            style={{
              flex: 1,
              borderRadius: 34,
              backgroundColor: COLORS.surfaceWhite,
              padding: '26px 32px',
              fontSize: 26,
              fontWeight: 700,
              color: COLORS.inkMuted,
            }}
          >
            {label}
          </div>
        ))}
      </div>

      {/* Spotlight Focal Card */}
      <div
        style={{
          width: 920,
          borderRadius: 42,
          backgroundColor: COLORS.surfaceWhite,
          padding: 44,
          boxShadow: '0 34px 90px rgba(11, 87, 208, 0.2)',
          border: `3px solid ${COLORS.primary}`,
          transform: `scale(${cardScale * spotlightScale})`,
        }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 32 }}>
          <div>
            <div style={{ fontSize: 38, fontWeight: 900, color: COLORS.inkDark }}>Kamera &amp; Mikrofon Live</div>
            <div style={{ fontSize: 24, color: COLORS.inkMuted, marginTop: 6 }}>
              Ganti kamera depan/belakang &amp; nyalakan senter seketika
            </div>
          </div>
          <div
            style={{
              padding: '12px 26px',
              borderRadius: 9999,
              backgroundColor: COLORS.red,
              color: '#FFFFFF',
              fontSize: 22,
              fontWeight: 800,
            }}
          >
            ● LIVE
          </div>
        </div>

        {/* Controls row with real state change */}
        <div style={{ display: 'flex', gap: 18, marginBottom: 34 }}>
          <div
            style={{
              flex: 1,
              borderRadius: 30,
              backgroundColor: COLORS.primary,
              color: '#FFFFFF',
              padding: '24px 28px',
              fontSize: 26,
              fontWeight: 800,
              textAlign: 'center',
            }}
          >
            Kamera {torchOn ? 'Belakang' : 'Depan'}
          </div>
          <div
            style={{
              flex: 1,
              borderRadius: 30,
              backgroundColor: torchOn ? COLORS.amber : COLORS.bgLight,
              color: torchOn ? '#FFFFFF' : COLORS.inkDark,
              padding: '24px 28px',
              fontSize: 26,
              fontWeight: 800,
              textAlign: 'center',
            }}
          >
            Senter {torchOn ? 'ON' : 'OFF'}
          </div>
        </div>

        {/* Live Animated Audio Waveform */}
        <div
          style={{
            borderRadius: 30,
            backgroundColor: COLORS.bgSlate,
            padding: '28px 34px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
          }}
        >
          <span style={{ color: '#FFFFFF', fontSize: 26, fontWeight: 700 }}>Mikrofon Aktif</span>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, height: 64 }}>
            {Array.from({ length: 14 }).map((_, i) => {
              const h = 16 + Math.abs(Math.sin(frame * 0.25 + i * 0.7)) * 46;
              return (
                <div
                  key={i}
                  style={{
                    width: 10,
                    height: h,
                    borderRadius: 9999,
                    backgroundColor: i % 2 === 0 ? COLORS.primaryBright : COLORS.emerald,
                  }}
                />
              );
            })}
          </div>
        </div>
      </div>

      {/* Layered Translucent Card Sweep into Scene 6 */}
      {frame >= 132 && (
        <div
          style={{
            position: 'absolute',
            inset: 0,
            backgroundColor: COLORS.bgSlate,
            transform: `translateX(${sweepX}%)`,
            zIndex: 50,
          }}
        />
      )}
    </div>
  );
};

// ============================================================================
// SCENE 6 (720-900, 6s): Fitur 3 — Lacak GPS Akurat, Baterai & Kunci Jarak Jauh
// ============================================================================
export const Scene6GpsBatteryLock: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const batCount = Math.round(
    interpolate(frame, [8, 48], [12, 84], { easing: EXPO_OUT, extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }),
  );
  const copied = frame >= 84;
  const locked = frame >= 130;

  const card1 = spring({ frame: frame - 4, fps, config: SPRING_TACTILE });
  const card2 = spring({ frame: frame - 16, fps, config: SPRING_TACTILE });
  const card3 = spring({ frame: frame - 28, fps, config: SPRING_TACTILE });

  const wipeY = interpolate(frame, [164, 180], [-100, 0], {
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
        gap: 30,
      }}
    >
      <SubtleGridBg dark />

      <div
        style={{
          padding: '12px 28px',
          borderRadius: 9999,
          backgroundColor: 'rgba(16, 185, 129, 0.16)',
          color: '#34D399',
          fontSize: 24,
          fontWeight: 700,
          letterSpacing: '0.16em',
        }}
      >
        FITUR 03 • ANTI-HILANG &amp; PELACAKAN
      </div>

      <div
        style={{
          fontSize: 72,
          fontWeight: 300,
          color: COLORS.inkLight,
          textAlign: 'center',
          lineHeight: 1.08,
          letterSpacing: '-0.03em',
          marginBottom: 14,
        }}
      >
        Lacak <span style={{ fontWeight: 900, color: '#34D399' }}>GPS Akurat</span> &amp;
        <br />
        <span style={{ fontWeight: 900, color: '#FBBF24' }}>Kunci Seketika</span>
      </div>

      {/* Card 1: Rolling Battery Counter */}
      <div
        style={{
          width: 920,
          borderRadius: 38,
          backgroundColor: COLORS.bgSlateCard,
          border: '2px solid #2D3B59',
          padding: '32px 40px',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          transform: `scale(${card1})`,
        }}
      >
        <div>
          <div style={{ fontSize: 22, color: COLORS.inkLightMuted, fontWeight: 500 }}>STATUS BATERAI REAL-TIME</div>
          <div style={{ fontSize: 64, fontWeight: 900, color: COLORS.emerald, fontFamily: MONO_FONT, marginTop: 4 }}>
            {batCount}%
          </div>
        </div>
        <div
          style={{
            width: 340,
            height: 28,
            borderRadius: 9999,
            backgroundColor: 'rgba(255,255,255,0.1)',
            overflow: 'hidden',
          }}
        >
          <div
            style={{
              width: `${batCount}%`,
              height: '100%',
              borderRadius: 9999,
              backgroundColor: COLORS.emerald,
            }}
          />
        </div>
      </div>

      {/* Card 2: GPS Coordinates + Copy State Change */}
      <div
        style={{
          width: 920,
          borderRadius: 38,
          backgroundColor: COLORS.bgSlateCard,
          border: `2px solid ${copied ? COLORS.primaryBright : '#2D3B59'}`,
          padding: '34px 40px',
          transform: `scale(${card2})`,
        }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 22 }}>
          <span style={{ fontSize: 24, fontWeight: 700, color: '#93C5FD' }}>KOORDINAT GPS SATELIT</span>
          <span style={{ fontSize: 20, color: COLORS.emerald, fontWeight: 700 }}>Akurasi ±10m</span>
        </div>
        <div style={{ display: 'flex', gap: 20, marginBottom: 24 }}>
          {[
            { k: 'LATITUDE', v: '-0.812139' },
            { k: 'LONGITUDE', v: '103.470226' },
          ].map((c) => (
            <div
              key={c.k}
              style={{
                flex: 1,
                borderRadius: 26,
                backgroundColor: 'rgba(15, 23, 42, 0.7)',
                padding: '20px 26px',
              }}
            >
              <div style={{ fontSize: 18, color: COLORS.inkLightMuted }}>{c.k}</div>
              <div style={{ fontSize: 36, fontWeight: 800, color: '#FFFFFF', fontFamily: MONO_FONT, marginTop: 6 }}>
                {c.v}
              </div>
            </div>
          ))}
        </div>
        <div
          style={{
            borderRadius: 9999,
            backgroundColor: copied ? COLORS.emerald : COLORS.primary,
            color: '#FFFFFF',
            padding: '18px 32px',
            fontSize: 26,
            fontWeight: 800,
            textAlign: 'center',
          }}
        >
          {copied ? 'Koordinat Tersalin ✓ • Siap Buka Google Maps' : 'Salin Koordinat & Buka Google Maps'}
        </div>
      </div>

      {/* Card 3: Remote Lock Device */}
      <div
        style={{
          width: 920,
          borderRadius: 38,
          backgroundColor: locked ? 'rgba(245, 158, 11, 0.2)' : COLORS.bgSlateCard,
          border: `2px solid ${locked ? COLORS.amber : '#2D3B59'}`,
          padding: '30px 40px',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          transform: `scale(${card3})`,
        }}
      >
        <div>
          <div style={{ fontSize: 32, fontWeight: 800, color: '#FFFFFF' }}>Kunci Layar Jarak Jauh</div>
          <div style={{ fontSize: 22, color: COLORS.inkLightMuted, marginTop: 4 }}>
            Amankan HP atau Laptop Anda dengan satu ketukan
          </div>
        </div>
        <div
          style={{
            padding: '16px 34px',
            borderRadius: 9999,
            backgroundColor: locked ? COLORS.amber : 'rgba(255,255,255,0.12)',
            color: '#FFFFFF',
            fontSize: 24,
            fontWeight: 800,
          }}
        >
          {locked ? 'Terkunci 🔒' : 'Kunci Layar'}
        </div>
      </div>

      {/* Vertical Wipe into Scene 7 */}
      {frame >= 164 && (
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
// SCENE 7 (900-1080, 6s): Keamanan Berlapis (PIN ID 8 Angka + Biometrik)
// ============================================================================
export const Scene7Security: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const cardIn = spring({ frame: frame - 6, fps, config: SPRING_TACTILE });
  // 8-digit PIN dots fill in from frame 40..88
  const digitsEntered = Math.min(8, Math.max(0, Math.floor((frame - 38) / 5)));

  // CTA Button Collapse -> Radial Expansion into Scene 8 (frames 150..180)
  const collapseW = interpolate(frame, [148, 162], [580, 110], {
    easing: QUART_IN_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const expandScale = interpolate(frame, [162, 180], [1, 26], {
    easing: QUART_IN_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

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
        gap: 36,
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
        }}
      >
        KEAMANAN &amp; PRIVASI PENUH
      </div>

      <div
        style={{
          fontSize: 74,
          fontWeight: 300,
          color: COLORS.inkDark,
          textAlign: 'center',
          lineHeight: 1.08,
          letterSpacing: '-0.03em',
        }}
      >
        Dilindungi <span style={{ fontWeight: 900, color: COLORS.primary }}>PIN ID 8 Angka</span>
        <br />
        &amp; Biometrik Perangkat
      </div>

      {/* Z-Depth Security Card */}
      <div
        style={{
          width: 920,
          borderRadius: 42,
          backgroundColor: COLORS.surfaceWhite,
          padding: 46,
          boxShadow: '0 32px 84px rgba(15, 23, 42, 0.12)',
          border: '2px solid #E2E8F0',
          transform: `scale(${cardIn})`,
          display: 'flex',
          flexDirection: 'column',
          gap: 30,
        }}
      >
        <div
          style={{
            borderRadius: 32,
            backgroundColor: COLORS.primary,
            padding: '32px 36px',
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
          }}
        >
          <div>
            <div style={{ fontSize: 20, color: 'rgba(255,255,255,0.78)', fontWeight: 600 }}>ID PERANGKAT TERKUNCI</div>
            <div style={{ fontSize: 52, fontWeight: 900, color: '#FFFFFF', fontFamily: MONO_FONT, marginTop: 6 }}>
              ••• ••• •••
            </div>
          </div>
          <div
            style={{
              padding: '12px 26px',
              borderRadius: 9999,
              backgroundColor: 'rgba(255,255,255,0.2)',
              color: '#FFFFFF',
              fontSize: 22,
              fontWeight: 700,
            }}
          >
            Terkunci PIN
          </div>
        </div>

        {/* 8-Digit PIN Dots Animation */}
        <div style={{ display: 'flex', justifyContent: 'center', gap: 18 }}>
          {Array.from({ length: 8 }).map((_, i) => {
            const filled = i < digitsEntered;
            return (
              <div
                key={i}
                style={{
                  width: 58,
                  height: 68,
                  borderRadius: 20,
                  backgroundColor: filled ? COLORS.primarySoft : COLORS.bgLight,
                  border: `2.5px solid ${filled ? COLORS.primary : '#CBD5E1'}`,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                {filled && (
                  <div
                    style={{
                      width: 20,
                      height: 20,
                      borderRadius: '50%',
                      backgroundColor: COLORS.primary,
                    }}
                  />
                )}
              </div>
            );
          })}
        </div>

        {/* 3 Security Pillars */}
        <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
          {[
            '✓ Verifikasi Sidik Jari HP & Windows Hello untuk ubah PIN',
            '✓ Ganti ID kapan saja — akses ID lama langsung terputus',
            '✓ Aktif otomatis di latar belakang & tersembunyi dari Recent Apps',
          ].map((item) => (
            <div
              key={item}
              style={{
                borderRadius: 24,
                backgroundColor: COLORS.bgLight,
                padding: '18px 26px',
                fontSize: 24,
                fontWeight: 600,
                color: COLORS.inkDark,
              }}
            >
              {item}
            </div>
          ))}
        </div>
      </div>

      {/* Collapsing Pill -> Full-Frame Radial Expansion */}
      <div
        style={{
          marginTop: 12,
          width: collapseW,
          height: 96,
          borderRadius: 9999,
          backgroundColor: COLORS.primary,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          color: '#FFFFFF',
          fontSize: 28,
          fontWeight: 800,
          overflow: 'hidden',
          whiteSpace: 'nowrap',
          transform: `scale(${expandScale})`,
          zIndex: frame >= 158 ? 50 : 5,
        }}
      >
        {frame < 155 ? 'Siap Mencoba Moremta?' : ''}
      </div>
    </div>
  );
};

// ============================================================================
// SCENE 8 (1080-1320, 8s): Signature Logo Outro + Herta Devlabs + CTA Hamdani
// ============================================================================
export const Scene8Outro: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const strokeProg = interpolate(frame, [4, 34], [0, 1], {
    easing: EXPO_OUT,
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const logoSpring = spring({ frame: frame - 2, fps, config: SPRING_TACTILE });
  const titleY = interpolate(frame, [26, 44], [80, 0], { easing: EXPO_OUT, extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const titleOp = interpolate(frame, [26, 40], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const devOp = interpolate(frame, [44, 62], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const ctaScale = spring({ frame: frame - 58, fps, config: SPRING_TACTILE });
  const pulse = beatPulse(frame);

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
        padding: 72,
      }}
    >
      {/* Diffused specular bloom */}
      <div
        style={{
          position: 'absolute',
          width: 820,
          height: 820,
          borderRadius: '50%',
          background: 'radial-gradient(circle, rgba(147,197,253,0.34) 0%, rgba(11,87,208,0) 72%)',
          filter: 'blur(42px)',
          transform: `scale(${1 + pulse * 0.05})`,
        }}
      />

      {/* Signature SVG Stroke-Draw Logo Animation */}
      <div
        style={{
          transform: `scale(${logoSpring})`,
          boxShadow: '0 32px 90px rgba(10, 30, 80, 0.35)',
          borderRadius: 48,
        }}
      >
        <MoremtaLogoSvg size={220} strokeProgress={strokeProg} inverted />
      </div>

      <div style={{ overflow: 'hidden', marginTop: 48 }}>
        <div
          style={{
            fontSize: 122,
            fontWeight: 900,
            color: '#FFFFFF',
            letterSpacing: '-0.04em',
            lineHeight: 0.98,
            opacity: titleOp,
            transform: `translateY(${titleY}%)`,
          }}
        >
          MOREMTA
        </div>
      </div>

      <div
        style={{
          marginTop: 22,
          fontSize: 34,
          fontWeight: 400,
          color: 'rgba(255,255,255,0.88)',
          letterSpacing: '0.02em',
          opacity: devOp,
        }}
      >
        Android &amp; Windows • Kendali Tanpa Batas
      </div>

      {/* Developer Credit */}
      <div
        style={{
          marginTop: 64,
          padding: '18px 40px',
          borderRadius: 9999,
          backgroundColor: COLORS.glassBg,
          border: `2px solid ${COLORS.glassBorder}`,
          color: '#FFFFFF',
          fontSize: 30,
          fontWeight: 600,
          opacity: devOp,
        }}
      >
        Dikembangkan oleh <span style={{ fontWeight: 900 }}>Herta Devlabs</span>
      </div>

      {/* Primary Contact CTA Card */}
      <div
        style={{
          marginTop: 46,
          width: 900,
          borderRadius: 40,
          backgroundColor: '#FFFFFF',
          padding: '38px 44px',
          textAlign: 'center',
          boxShadow: '0 28px 70px rgba(10, 30, 80, 0.35)',
          transform: `scale(${ctaScale})`,
        }}
      >
        <div style={{ fontSize: 24, fontWeight: 700, color: COLORS.primary, letterSpacing: '0.14em', marginBottom: 12 }}>
          INGIN MENGGUNAKAN MOREMTA?
        </div>
        <div style={{ fontSize: 40, fontWeight: 900, color: COLORS.inkDark, lineHeight: 1.25 }}>
          Hubungi <span style={{ color: COLORS.primary }}>Hamdani</span> untuk
          <br />
          Pengunduhan dan Penginstalan
        </div>
      </div>
    </div>
  );
};
