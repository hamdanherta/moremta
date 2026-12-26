import React from 'react';
import { interpolate, spring, useCurrentFrame } from 'remotion';
import {
  beatPulse,
  ClayPrimitive,
  COLORS,
  EXPO_OUT,
  FONT_FAMILY,
  KineticText,
  MONO_FONT,
  MoremtaLogoSvg,
  OdometerMetric,
  OpticalScene,
  SPRING_TACTILE,
  StudioCanvas,
  StudioPhone,
  tapPressScale,
} from '../design';

// ============================================================================
// SCENE 6 (728–896, 5.60s) — Archetype E: Center-Flanked 3-Zone Composition
// GPS Real-Time Tracking + Rolling Odometer (ZERO circular radar/sonar waves!)
// ============================================================================
export const Scene6GpsCenterFlank: React.FC = () => {
  const frame = useCurrentFrame();

  const routeProgress = interpolate(frame, [14, 88], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  const pinSpring = spring({
    frame: Math.max(0, frame - 52),
    fps: 30,
    config: SPRING_TACTILE,
  });

  const flankIn = interpolate(frame, [10, 26], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  return (
    <OpticalScene durationInFrames={168} transitionIn="whip-left" transitionOut="optical">
      <StudioCanvas glowPosition="center-soft">
        {/* Top Clean 1-Line Two-Tone Caption */}
        <div style={{ position: 'absolute', top: 180, left: 64, right: 64 }}>
          <KineticText
            words={[
              { text: 'Lacak', lineBreakAfter: false },
              { text: 'lokasi', accent: true, lineBreakAfter: false },
              { text: 'real-time.', accent: true },
            ]}
            startFrame={4}
            stagger={5}
            fontSize={72}
          />
        </div>

        {/* LEFT FLANK: Giant Rolling Odometer Metrics (Starts frame 24 = global 752) */}
        <div
          style={{
            position: 'absolute',
            left: 44,
            top: 560,
            width: 266,
            opacity: flankIn,
            transform: `translateX(${(1 - flankIn) * -32}px)`,
          }}
        >
          <OdometerMetric
            value={3.2}
            suffix="m"
            decimals={1}
            startFrame={24}
            durationFrames={40}
            fontSize={86}
            color={COLORS.accent}
          />
          <div style={{ marginTop: 12, fontSize: 24, fontWeight: 600, color: COLORS.inkPrimary, lineHeight: 1.3 }}>
            Akurasi titik GPS langsung
          </div>

          <div style={{ marginTop: 96 }}>
            <OdometerMetric
              value={84}
              suffix="%"
              decimals={0}
              startFrame={32}
              durationFrames={38}
              fontSize={84}
              color={COLORS.inkPrimary}
            />
            <div style={{ marginTop: 12, fontSize: 24, fontWeight: 600, color: COLORS.inkSecondary, lineHeight: 1.3 }}>
              Pantau sisa daya baterai
            </div>
          </div>
        </div>

        {/* CENTER HERO: Sleek Tall Smartphone with Crisp Vector Street Map & Bezier Path */}
        <div style={{ position: 'absolute', left: 332, top: 420 }}>
          <StudioPhone width={416} height={860}>
            <div style={{ position: 'relative', width: '100%', height: '100%', background: '#F1F5FA' }}>
              {/* Crisp Architectural Street-Grid Map (NO Circular Radar Waves!) */}
              <svg width="392" height="814" viewBox="0 0 392 814" fill="none">
                {/* Soft Urban Blocks */}
                <rect x="24" y="42" width="118" height="128" rx="16" fill="#E6EEF9" />
                <rect x="166" y="42" width="198" height="96" rx="16" fill="#E6EEF9" />
                <rect x="24" y="196" width="142" height="152" rx="16" fill="#E6EEF9" />
                <rect x="192" y="164" width="172" height="184" rx="16" fill="#E6EEF9" />
                <rect x="24" y="376" width="192" height="164" rx="16" fill="#E6EEF9" />
                <rect x="240" y="376" width="124" height="218" rx="16" fill="#E6EEF9" />
                <rect x="24" y="566" width="192" height="186" rx="16" fill="#E6EEF9" />
                <rect x="240" y="618" width="124" height="134" rx="16" fill="#E6EEF9" />

                {/* Clean Vector Roadways */}
                <path
                  d="M154 0 V814 M0 182 H392 M0 362 H392 M228 362 V814 M0 552 H228"
                  stroke="#FFFFFF"
                  strokeWidth="12"
                />

                {/* Smooth Animated Tracking Route Path */}
                <path
                  d="M72 680 L154 552 L154 362 L228 362 L228 182 L278 182"
                  stroke={COLORS.accent}
                  strokeWidth="8"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  strokeDasharray="760"
                  strokeDashoffset={760 * (1 - routeProgress)}
                />

                {/* Start Point Marker */}
                <circle cx="72" cy="680" r="10" fill="#FFFFFF" stroke={COLORS.accent} strokeWidth="5" />

                {/* Crisp Location Pin Drop (NO Expanding Sonar Rings!) */}
                <g
                  transform={`translate(278, ${182 - (1 - pinSpring) * 48}) scale(${pinSpring})`}
                >
                  <ellipse cx="0" cy="4" rx="18" ry="6" fill="rgba(11, 87, 208, 0.24)" />
                  <path
                    d="M0 0 C-18 -18 -26 -30 -26 -44 C-26 -58.4 -14.4 -70 0 -70 C14.4 -70 26 -58.4 26 -44 C26 -30 18 -18 0 0 Z"
                    fill={COLORS.accent}
                  />
                  <circle cx="0" cy="-44" r="10" fill="#FFFFFF" />
                </g>
              </svg>

              {/* Authentic Bottom Map Telemetry Overlay */}
              <div
                style={{
                  position: 'absolute',
                  left: 18,
                  right: 18,
                  bottom: 22,
                  padding: '20px 22px',
                  borderRadius: 22,
                  background: '#FFFFFF',
                  border: `1px solid ${COLORS.hairline}`,
                  boxShadow: COLORS.shadowSoft,
                }}
              >
                <div style={{ fontSize: 14, fontWeight: 700, color: COLORS.success }}>
                  POSISI TERDETEKSI
                </div>
                <div style={{ marginTop: 4, fontSize: 22, fontWeight: 700, color: COLORS.inkPrimary }}>
                  Bergerak · 24 km/j
                </div>
                <div
                  style={{
                    marginTop: 6,
                    fontFamily: MONO_FONT,
                    fontSize: 14,
                    color: COLORS.inkSecondary,
                    fontVariantNumeric: 'tabular-nums',
                  }}
                >
                  -6.2088° S, 106.8456° E
                </div>
              </div>
            </div>
          </StudioPhone>
        </div>

        {/* RIGHT FLANK: Concise Callout + Telemetry Readout */}
        <div
          style={{
            position: 'absolute',
            right: 40,
            top: 620,
            width: 266,
            opacity: flankIn,
            transform: `translateX(${(1 - flankIn) * 32}px)`,
          }}
        >
          <div style={{ fontSize: 34, fontWeight: 700, color: COLORS.inkPrimary, letterSpacing: '-0.025em', lineHeight: 1.18 }}>
            Jejak rute langsung terlihat.
          </div>
          <div style={{ marginTop: 20, fontSize: 23, color: COLORS.inkSecondary, lineHeight: 1.42 }}>
            Tetap aktif di latar belakang meski perangkat berpindah jaringan.
          </div>

          <div
            style={{
              marginTop: 48,
              paddingTop: 24,
              borderTop: `2px solid ${COLORS.hairline}`,
            }}
          >
            <div style={{ fontSize: 16, fontWeight: 700, color: COLORS.accent, letterSpacing: '0.06em' }}>
              MODE SIAGA
            </div>
            <div style={{ marginTop: 8, fontSize: 26, fontWeight: 700, color: COLORS.inkPrimary }}>
              Aktif 24/7
            </div>
          </div>
        </div>
      </StudioCanvas>
    </OpticalScene>
  );
};

// ============================================================================
// SCENE 7 (896–1064, 5.60s) — Archetype G: Landscape Device Hero (2 Versi Platform)
// Explicitly showcases 2 platform versions: Android (Moremta.apk) & Windows (Moremta.exe)
// ============================================================================
export const Scene7DualPlatform: React.FC = () => {
  const frame = useCurrentFrame();

  const monitorPop = spring({ frame: Math.max(0, frame - 8), fps: 30, config: SPRING_TACTILE });
  // Smooth 90-degree phone rotation into crisp landscape hero
  const phoneRotate = interpolate(frame, [26, 62], [0, -90], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });
  const linkDraw = interpolate(frame, [44, 92], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  return (
    <OpticalScene durationInFrames={168} transitionIn="optical" transitionOut="optical">
      <StudioCanvas glowPosition="top-right">
        <ClayPrimitive kind="cube" x={82} y={1460} size={120} depthBlur={3} phase={0.5} tint="light" rotateBase={14} />
        <ClayPrimitive kind="star" x={880} y={1420} size={112} depthBlur={2} phase={2.1} tint="cobalt" rotateBase={-10} />

        {/* Single Concise Top Caption */}
        <div style={{ position: 'absolute', top: 190, left: 72, right: 72 }}>
          <KineticText
            words={[
              { text: 'Tersedia', lineBreakAfter: false },
              { text: 'dalam', lineBreakAfter: true },
              { text: '2', accent: true, lineBreakAfter: false },
              { text: 'versi', accent: true, lineBreakAfter: false },
              { text: 'platform.', accent: true },
            ]}
            startFrame={4}
            stagger={5}
            fontSize={74}
          />
          <div
            style={{
              marginTop: 22,
              textAlign: 'center',
              fontSize: 30,
              fontWeight: 500,
              color: COLORS.inkSecondary,
            }}
          >
            Android & Windows — saling pantau lintas jaringan.
          </div>
        </div>

        {/* Studio Desktop Monitor (Windows Version) */}
        <div
          style={{
            position: 'absolute',
            left: '50%',
            top: 520,
            transform: `translateX(-50%) scale(${interpolate(monitorPop, [0, 1], [0.86, 1])})`,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
          }}
        >
          <div
            style={{
              width: 780,
              height: 460,
              borderRadius: 32,
              background: '#0F172A',
              padding: 14,
              boxShadow: COLORS.shadowTinted,
            }}
          >
            <div
              style={{
                width: '100%',
                height: '100%',
                borderRadius: 20,
                background: '#FFFFFF',
                padding: '28px 34px',
                display: 'flex',
                flexDirection: 'column',
                justifyContent: 'space-between',
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                  <MoremtaLogoSvg size={44} />
                  <div>
                    <div style={{ fontSize: 26, fontWeight: 700, color: COLORS.inkPrimary }}>
                      Versi Windows
                    </div>
                    <div style={{ fontSize: 16, color: COLORS.inkSecondary }}>
                      Controller & Host Desktop
                    </div>
                  </div>
                </div>
                <div style={{ fontSize: 18, fontWeight: 700, color: COLORS.accent }}>
                  Moremta Desktop
                </div>
              </div>

              <div style={{ display: 'flex', gap: 20, marginTop: 18, flex: 1 }}>
                <div
                  style={{
                    flex: 1.2,
                    borderRadius: 18,
                    background: COLORS.bgSurface,
                    border: `1px solid ${COLORS.hairline}`,
                    padding: 22,
                    display: 'flex',
                    flexDirection: 'column',
                    justifyContent: 'space-between',
                  }}
                >
                  <div style={{ fontSize: 15, fontWeight: 700, color: COLORS.accent }}>
                    PANTAU DARI LAPTOP / PC
                  </div>
                  <div style={{ fontSize: 28, fontWeight: 700, color: COLORS.inkPrimary, lineHeight: 1.2 }}>
                    Layar lebar untuk kontrol, lacak GPS & rekam bukti.
                  </div>
                </div>
                <div
                  style={{
                    flex: 0.8,
                    borderRadius: 18,
                    background: COLORS.accentGradient,
                    padding: 22,
                    color: '#FFFFFF',
                    display: 'flex',
                    flexDirection: 'column',
                    justifyContent: 'space-between',
                  }}
                >
                  <div style={{ fontSize: 15, fontWeight: 600, opacity: 0.85 }}>STATUS KONEKSI</div>
                  <div style={{ fontSize: 32, fontWeight: 700, lineHeight: 1.15 }}>
                    HP ↔ PC
                    <br />
                    Terhubung
                  </div>
                </div>
              </div>
            </div>
          </div>
          {/* Minimalist Monitor Stand */}
          <div style={{ width: 120, height: 34, background: '#CBD5E1' }} />
          <div style={{ width: 250, height: 12, borderRadius: 8, background: '#94A3B8' }} />
        </div>

        {/* Continuous Bezier Connection Path with Keyframe Diamond */}
        <svg
          width="1080"
          height="200"
          viewBox="0 0 1080 200"
          fill="none"
          style={{ position: 'absolute', top: 1020, left: 0 }}
        >
          <path
            d="M540 12 C540 74, 540 126, 540 188"
            stroke={COLORS.accent}
            strokeWidth="5"
            strokeLinecap="round"
            strokeDasharray="180"
            strokeDashoffset={180 * (1 - linkDraw)}
          />
          {linkDraw > 0.5 && (
            <rect
              x="528"
              y="88"
              width="24"
              height="24"
              rx="5"
              transform="rotate(45 540 100)"
              fill={COLORS.accent}
              stroke="#FFFFFF"
              strokeWidth="4"
            />
          )}
        </svg>

        {/* Landscape Rotated Smartphone (Android Version) */}
        <div
          style={{
            position: 'absolute',
            left: '50%',
            top: 1220,
            transform: `translateX(-50%)`,
          }}
        >
          <StudioPhone width={320} height={620} rotateDeg={phoneRotate}>
            <div
              style={{
                width: '100%',
                height: '100%',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                background: '#FFFFFF',
              }}
            >
              {/* Counter-rotated Landscape UI Content */}
              <div
                style={{
                  transform: `rotate(${-phoneRotate}deg)`,
                  width: 520,
                  padding: '24px 36px',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                }}
              >
                <div>
                  <div style={{ fontSize: 16, fontWeight: 700, color: COLORS.accent }}>
                    VERSI ANDROID
                  </div>
                  <div style={{ fontSize: 34, fontWeight: 700, color: COLORS.inkPrimary, marginTop: 4 }}>
                    HP ↔ HP & PC
                  </div>
                  <div style={{ fontSize: 18, color: COLORS.inkSecondary, marginTop: 6 }}>
                    Bisa jadi Host yang dijaga atau Controller.
                  </div>
                </div>
                <MoremtaLogoSvg size={72} />
              </div>
            </div>
          </StudioPhone>
        </div>
      </StudioCanvas>
    </OpticalScene>
  );
};

// ============================================================================
// SCENE 8 (1064–1232, 5.60s) — Mirrored Asymmetric Split (Phone Left, Copy Right)
// "Bagaimana keamanannya? Tenang! ID dikunci PIN buatanmu sendiri."
// ============================================================================
export const Scene8PinSecurity: React.FC = () => {
  const frame = useCurrentFrame();
  const phase2 = frame >= 38;

  // Beat 1 ("Bagaimana keamanannya?") exits smoothly right as "Tenang!" starts
  const qOut = interpolate(frame, [30, 38], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  const phoneSpring = spring({
    frame: Math.max(0, frame - 38),
    fps: 30,
    config: SPRING_TACTILE,
  });
  const phoneX = interpolate(phoneSpring, [0, 1], [-180, 0]);

  // 6 PIN dots filled on exact SFX frames: 56, 62, 68, 74, 80, 86 -> Lock chime at 92
  const pinFrames = [56, 62, 68, 74, 80, 86];
  const pinLocked = frame >= 92;
  const lockScale = tapPressScale(frame, 92);

  const subOpacity = interpolate(frame, [62, 78], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  return (
    <OpticalScene durationInFrames={196} transitionIn="optical" transitionOut="optical">
      <StudioCanvas glowPosition="diagonal">
        <ClayPrimitive kind="shield-tile" x={860} y={220} size={132} depthBlur={2} phase={0.6} tint="cobalt" rotateBase={12} />
        <ClayPrimitive kind="diamond" x={880} y={1480} size={118} depthBlur={3.5} phase={2.2} tint="light" rotateBase={-14} />

        {/* Beat 1: Question Hook */}
        {!phase2 && (
          <div
            style={{
              position: 'absolute',
              inset: 0,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              padding: '0 84px',
              opacity: qOut,
              filter: qOut < 0.98 ? `blur(${((1 - qOut) * 14).toFixed(1)}px)` : undefined,
              transform: `scale(${interpolate(qOut, [0, 1], [1.06, 1])})`,
            }}
          >
            <KineticText
              words={[
                { text: 'Bagaimana', lineBreakAfter: true },
                { text: 'keamanannya?', accent: true },
              ]}
              startFrame={4}
              stagger={6}
              fontSize={92}
              lineHeight={1.08}
            />
          </div>
        )}

        {/* Beat 2: Mirrored Split — Phone Left (55%), Copy Right (45%) */}
        {phase2 && (
          <>
            <div
              style={{
                position: 'absolute',
                left: -34,
                top: 400,
                transform: `translateX(${phoneX}px)`,
              }}
            >
              <StudioPhone width={500} height={1020} rotateDeg={4}>
                <div
                  style={{
                    padding: '28px 26px',
                    height: '100%',
                    display: 'flex',
                    flexDirection: 'column',
                    background: COLORS.bgSurface,
                  }}
                >
                  {/* App Header */}
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                      <MoremtaLogoSvg size={42} />
                      <div>
                        <div style={{ fontSize: 20, fontWeight: 700, color: COLORS.inkPrimary }}>
                          Kunci PIN ID
                        </div>
                        <div style={{ fontSize: 13, color: COLORS.inkSecondary }}>
                          Proteksi Akses Host
                        </div>
                      </div>
                    </div>
                  </div>

                  {/* Secret Device ID Surface */}
                  <div
                    style={{
                      marginTop: 28,
                      padding: '24px 22px',
                      borderRadius: 24,
                      background: '#FFFFFF',
                      border: `1px solid ${COLORS.hairline}`,
                      boxShadow: COLORS.shadowSoft,
                    }}
                  >
                    <div style={{ fontSize: 13, fontWeight: 700, letterSpacing: '0.08em', color: COLORS.accent }}>
                      ID PERANGKAT PRIBADI
                    </div>
                    <div
                      style={{
                        marginTop: 10,
                        fontFamily: MONO_FONT,
                        fontSize: 34,
                        fontWeight: 700,
                        letterSpacing: '0.06em',
                        color: COLORS.inkPrimary,
                        fontVariantNumeric: 'tabular-nums',
                      }}
                    >
                      842 910 374
                    </div>
                    <div style={{ marginTop: 10, fontSize: 15, color: COLORS.inkSecondary }}>
                      Jaga kerahasiaan ID ini seperti kode rahasia.
                    </div>
                  </div>

                  {/* Live 6-Digit PIN Lock Box */}
                  <div
                    style={{
                      marginTop: 24,
                      padding: '28px 22px',
                      borderRadius: 26,
                      background: pinLocked
                        ? 'linear-gradient(135deg, #059669 0%, #10B981 100%)'
                        : '#FFFFFF',
                      border: pinLocked ? 'none' : `1.5px solid rgba(11, 87, 208, 0.22)`,
                      boxShadow: pinLocked
                        ? '0 22px 48px rgba(5, 150, 105, 0.28)'
                        : COLORS.shadowTinted,
                      textAlign: 'center',
                      transform: `scale(${lockScale})`,
                    }}
                  >
                    <div
                      style={{
                        fontSize: 15,
                        fontWeight: 700,
                        letterSpacing: '0.06em',
                        color: pinLocked ? 'rgba(255,255,255,0.9)' : COLORS.inkSecondary,
                      }}
                    >
                      {pinLocked ? 'PROTEKSI AKTIF' : 'MASUKKAN PIN BUATANMU'}
                    </div>

                    {/* 6 Animated PIN Dots Synced to Exact Frame Ticks */}
                    <div
                      style={{
                        marginTop: 24,
                        display: 'flex',
                        justifyContent: 'center',
                        gap: 16,
                      }}
                    >
                      {pinFrames.map((pf, idx) => {
                        const filled = frame >= pf;
                        const pop = filled
                          ? spring({ frame: frame - pf, fps: 30, config: SPRING_TACTILE })
                          : 0;
                        return (
                          <div
                            key={idx}
                            style={{
                              width: 44,
                              height: 52,
                              borderRadius: 14,
                              background: pinLocked
                                ? 'rgba(255,255,255,0.22)'
                                : filled
                                ? COLORS.accentSoft
                                : COLORS.bgSurface,
                              border: pinLocked
                                ? '1.5px solid rgba(255,255,255,0.45)'
                                : `1.5px solid ${filled ? COLORS.accent : COLORS.hairline}`,
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                            }}
                          >
                            {filled && (
                              <div
                                style={{
                                  width: 14,
                                  height: 14,
                                  borderRadius: '50%',
                                  background: pinLocked ? '#FFFFFF' : COLORS.accent,
                                  transform: `scale(${pop})`,
                                }}
                              />
                            )}
                          </div>
                        );
                      })}
                    </div>

                    <div
                      style={{
                        marginTop: 24,
                        fontSize: 22,
                        fontWeight: 700,
                        color: pinLocked ? '#FFFFFF' : COLORS.inkPrimary,
                      }}
                    >
                      {pinLocked ? 'ID Terkunci PIN Pribadi' : 'Mengunci Akses...'}
                    </div>
                  </div>
                </div>
              </StudioPhone>
            </div>

            {/* Right Column: Clean Two-Tone Copy */}
            <div
              style={{
                position: 'absolute',
                left: 530,
                top: 480,
                width: 486,
              }}
            >
              <KineticText
                words={[
                  { text: 'Tenang.', accent: true, lineBreakAfter: true },
                  { text: 'ID', lineBreakAfter: false },
                  { text: 'dikunci', lineBreakAfter: true },
                  { text: 'PIN', accent: true, lineBreakAfter: false },
                  { text: 'pilihanmu.', accent: true },
                ]}
                startFrame={42}
                stagger={4}
                fontSize={70}
                align="left"
                lineHeight={1.08}
              />

              <div
                style={{
                  marginTop: 36,
                  fontSize: 31,
                  fontWeight: 500,
                  lineHeight: 1.44,
                  color: COLORS.inkSecondary,
                  opacity: subOpacity,
                  transform: `translateY(${(1 - subOpacity) * 14}px)`,
                }}
              >
                Cukup jaga kerahasiaan ID perangkatmu. Tanpa PIN yang kamu buat sendiri, tidak ada yang bisa masuk.
              </div>
            </div>
          </>
        )}
      </StudioCanvas>
    </OpticalScene>
  );
};

// ============================================================================
// SCENE 9 (1232–1428, 6.53s) — Archetype F: 3D Elliptical Orbit Ring + Finger Tap
// Zero-Trust Security + Realistic Studio Finger Tap on frame 154 (= global 1386)
// ============================================================================
export const Scene8SecurityOrbit: React.FC = () => {
  const frame = useCurrentFrame();

  const cards = [
    { title: 'TLS ECDSA P-256', sub: 'Enkripsi ujung-ke-ujung' },
    { title: 'SAS 6-Digit', sub: 'Verifikasi anti penyadapan' },
    { title: 'ID 9-Digit + Sandi', sub: 'Kunci berlapis PBKDF2' },
    { title: 'Rate Limit Ganda', sub: 'Blokir tebak sandi paksa' },
  ];

  const baseAngle = frame * 0.028;

  // Interactive Finger Tap on "Verifikasi Aman" CTA at exact frame 154 (global 1218)
  const verified = frame >= 154;
  const ctaScale = tapPressScale(frame, 154);

  const fingerUp = interpolate(frame, [126, 152], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });
  const fingerRetract = interpolate(frame, [160, 184], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });
  const fingerY = 1940 - fingerUp * 340 + fingerRetract * 360;

  return (
    <OpticalScene durationInFrames={196} transitionIn="optical" transitionOut="optical">
      <StudioCanvas glowPosition="diagonal">
        {/* Center Headline (Uncluttered Focal Plane) */}
        <div
          style={{
            position: 'absolute',
            top: 230,
            left: 72,
            right: 72,
            zIndex: 12,
          }}
        >
          <KineticText
            words={[
              { text: 'Keamanan', lineBreakAfter: false },
              { text: 'ketat.', accent: true, lineBreakAfter: true },
              { text: 'Hanya', lineBreakAfter: false },
              { text: 'kamu', accent: true, lineBreakAfter: false },
              { text: 'yang', lineBreakAfter: false },
              { text: 'akses.', lineBreakAfter: false },
            ]}
            startFrame={4}
            stagger={4}
            fontSize={72}
            lineHeight={1.1}
          />
        </div>

        {/* 3D Elliptical Orbit Ring of 4 Security Layers (Sharp front, DoF-blurred rear) */}
        {cards.map((card, i) => {
          const angle = baseAngle + (i * Math.PI) / 2;
          const cx = 540 + Math.cos(angle) * 340;
          const cy = 940 + Math.sin(angle) * 195;
          const depth = (Math.sin(angle) + 1) / 2; // 0 rear -> 1 front
          const scale = 0.72 + depth * 0.34;
          const blur = (1 - depth) * 4.2;
          const opacity = 0.48 + depth * 0.52;

          return (
            <div
              key={card.title}
              style={{
                position: 'absolute',
                left: cx - 195,
                top: cy - 86,
                width: 390,
                padding: '28px 30px',
                borderRadius: 28,
                background: '#FFFFFF',
                border: `1.5px solid ${depth > 0.65 ? 'rgba(11, 87, 208, 0.28)' : COLORS.hairline}`,
                boxShadow: depth > 0.6 ? COLORS.shadowTinted : COLORS.shadowSoft,
                transform: `scale(${scale})`,
                opacity,
                filter: blur > 0.2 ? `blur(${blur.toFixed(1)}px)` : undefined,
                zIndex: Math.round(depth * 20),
              }}
            >
              <div style={{ fontSize: 30, fontWeight: 700, color: COLORS.inkPrimary, letterSpacing: '-0.02em' }}>
                {card.title}
              </div>
              <div style={{ marginTop: 8, fontSize: 22, color: COLORS.inkSecondary }}>
                {card.sub}
              </div>
            </div>
          );
        })}

        {/* Clean Verification Card + Interactive CTA Tapped on Frame 154 */}
        <div
          style={{
            position: 'absolute',
            left: 160,
            right: 160,
            top: 1360,
            padding: '34px 36px',
            borderRadius: 34,
            background: '#FFFFFF',
            border: `1px solid ${COLORS.hairline}`,
            boxShadow: COLORS.shadowTinted,
            textAlign: 'center',
            zIndex: 25,
          }}
        >
          <div style={{ fontSize: 20, fontWeight: 600, color: COLORS.inkSecondary }}>
            Kode Verifikasi SAS 6-Digit
          </div>
          <div
            style={{
              marginTop: 8,
              fontFamily: MONO_FONT,
              fontSize: 52,
              fontWeight: 700,
              letterSpacing: '0.18em',
              color: COLORS.inkPrimary,
              fontVariantNumeric: 'tabular-nums',
            }}
          >
            482 917
          </div>

          <div
            style={{
              marginTop: 26,
              height: 96,
              borderRadius: 24,
              background: verified
                ? 'linear-gradient(135deg, #059669 0%, #10B981 100%)'
                : COLORS.accentGradient,
              color: '#FFFFFF',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              gap: 14,
              fontSize: 30,
              fontWeight: 700,
              transform: `scale(${ctaScale})`,
              boxShadow: verified
                ? '0 18px 40px rgba(5, 150, 105, 0.30)'
                : '0 18px 40px rgba(11, 87, 208, 0.28)',
            }}
          >
            {verified ? (
              <>
                <svg width="34" height="34" viewBox="0 0 24 24" fill="none">
                  <path
                    d="M5 13l4 4L19 7"
                    stroke="#FFFFFF"
                    strokeWidth="3"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                  />
                </svg>
                Akses Terverifikasi
              </>
            ) : (
              'Verifikasi Aman'
            )}
          </div>
        </div>

        {/* Clean Studio Index Finger Sweeping Up to Exact Button Center (x=540, y=1560) */}
        <div
          style={{
            position: 'absolute',
            left: 540 - 44,
            top: fingerY,
            zIndex: 40,
            pointerEvents: 'none',
            filter: 'drop-shadow(0 18px 28px rgba(15, 29, 58, 0.24))',
          }}
        >
          <svg width="110" height="240" viewBox="0 0 110 240" fill="none">
            <defs>
              <linearGradient id="finger-skin" x1="0%" y1="0%" x2="100%" y2="0%">
                <stop offset="0%" stopColor="#F3CBB0" />
                <stop offset="55%" stopColor="#E6B292" />
                <stop offset="100%" stopColor="#D39976" />
              </linearGradient>
            </defs>
            <rect x="20" y="6" width="52" height="234" rx="26" fill="url(#finger-skin)" />
            {/* Clean Studio Fingernail Highlight */}
            <rect x="30" y="16" width="32" height="34" rx="14" fill="rgba(255,255,255,0.45)" />
          </svg>
        </div>
      </StudioCanvas>
    </OpticalScene>
  );
};

// ============================================================================
// SCENE 9 (1260–1456, 6.53s) — Outro Brand Lockup + Herta Devlabs & Hamdani CTA
// ============================================================================
export const Scene9Outro: React.FC = () => {
  const frame = useCurrentFrame();

  const strokeP = interpolate(frame, [4, 42], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  const wordmarkP = interpolate(frame, [30, 50], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  const creditsP = interpolate(frame, [72, 96], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  const contactP = interpolate(frame, [96, 120], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  return (
    <OpticalScene durationInFrames={210} transitionIn="optical" transitionOut="none">
      <StudioCanvas glowPosition="bottom-mist">
        {/* Gently Bobbing Glossy 3D Primitives */}
        <ClayPrimitive kind="shield-tile" x={82} y={240} size={126} depthBlur={2} phase={0.3} tint="cobalt" rotateBase={-12} />
        <ClayPrimitive kind="torus" x={860} y={280} size={138} depthBlur={3.5} phase={1.8} tint="light" rotateBase={16} />
        <ClayPrimitive kind="star" x={96} y={1460} size={114} depthBlur={1.5} phase={2.9} tint="cobalt" rotateBase={8} />
        <ClayPrimitive kind="cube" x={852} y={1480} size={124} depthBlur={3} phase={4.1} tint="light" rotateBase={-14} />

        <div
          style={{
            position: 'absolute',
            inset: 0,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'center',
            padding: '0 84px',
            textAlign: 'center',
          }}
        >
          {/* Continuous-Stroke Logo Draw-On */}
          <div style={{ transform: `scale(${1 + beatPulse(frame) * 0.02})` }}>
            <MoremtaLogoSvg size={210} strokeProgress={strokeP} />
          </div>

          {/* Wide-Tracked Uppercase Wordmark */}
          <div
            style={{
              marginTop: 48,
              fontSize: 64,
              fontWeight: 700,
              letterSpacing: '0.40em',
              paddingLeft: '0.40em',
              color: COLORS.inkPrimary,
              opacity: wordmarkP,
              transform: `translateY(${(1 - wordmarkP) * 16}px)`,
            }}
          >
            MOREMTA
          </div>

          {/* Two-Tone Final Statement */}
          <div style={{ marginTop: 44 }}>
            <KineticText
              words={[
                { text: 'Amankan', lineBreakAfter: false },
                { text: 'perangkatmu', accent: true, lineBreakAfter: true },
                { text: 'sekarang', lineBreakAfter: false },
                { text: 'juga.', accent: true },
              ]}
              startFrame={46}
              stagger={5}
              fontSize={68}
              lineHeight={1.12}
            />
          </div>

          {/* Hairline Divider */}
          <div
            style={{
              marginTop: 72,
              width: 140,
              height: 3,
              borderRadius: 2,
              background: COLORS.accentGradient,
              opacity: creditsP,
            }}
          />

          {/* Developer Credit (Clean Open-Canvas Typography, NO Pills) */}
          <div
            style={{
              marginTop: 44,
              opacity: creditsP,
              transform: `translateY(${(1 - creditsP) * 16}px)`,
            }}
          >
            <div style={{ fontSize: 24, fontWeight: 500, color: COLORS.inkSecondary }}>
              Dikembangkan oleh
            </div>
            <div
              style={{
                marginTop: 6,
                fontSize: 40,
                fontWeight: 700,
                letterSpacing: '-0.02em',
                color: COLORS.inkPrimary,
              }}
            >
              Herta Devlabs
            </div>
          </div>

          {/* Contact / Download CTA */}
          <div
            style={{
              marginTop: 44,
              opacity: contactP,
              transform: `translateY(${(1 - contactP) * 16}px)`,
            }}
          >
            <div
              style={{
                fontSize: 32,
                fontWeight: 700,
                letterSpacing: '-0.02em',
                color: COLORS.accent,
                lineHeight: 1.32,
              }}
            >
              Hubungi Hamdani
            </div>
            <div
              style={{
                marginTop: 6,
                fontSize: 26,
                fontWeight: 500,
                color: COLORS.inkSecondary,
              }}
            >
              untuk Pengunduhan dan Penginstalan
            </div>
          </div>
        </div>
      </StudioCanvas>
    </OpticalScene>
  );
};
