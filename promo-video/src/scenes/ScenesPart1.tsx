import React from 'react';
import { interpolate, spring, useCurrentFrame } from 'remotion';
import {
  BEAT_FRAMES,
  beatPulse,
  ClayPrimitive,
  COLORS,
  EXPO_OUT,
  FONT_FAMILY,
  KineticText,
  MONO_FONT,
  MoremtaLogoSvg,
  OpticalScene,
  SPRING_SNAPPY,
  SPRING_TACTILE,
  StudioCanvas,
  StudioPhone,
  tapPressScale,
  VectorCursor,
  WHIP_EASE,
} from '../design';

// ============================================================================
// SCENE 1 (0–112, 3.73s) — Archetype A: Open-Canvas Kinetic Typography
// Hook: Perangkatmu hilang? Bukan sekadar remote biasa.
// ============================================================================
export const Scene1Hook: React.FC = () => {
  const frame = useCurrentFrame();
  const phase2 = frame >= 56;

  // Beat 1 exits smoothly before Beat 2 enters at frame 56 (exact bar 1)
  const beat1Out = interpolate(frame, [46, 55], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: WHIP_EASE,
  });
  const beat1Blur = (1 - beat1Out) * 14;

  // Motion-design Bezier curve motif sweeping cleanly in Beat 2
  const bezierDraw = interpolate(frame, [58, 96], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  return (
    <OpticalScene durationInFrames={140} transitionIn="optical" transitionOut="whip-left">
      <StudioCanvas glowPosition="diagonal">
        {/* Peripheral Glossy 3D Clay Primitives (varied Z-depth DoF blur) */}
        <ClayPrimitive kind="cube" x={76} y={240} size={136} depthBlur={3.5} phase={0.4} tint="light" rotateBase={-14} />
        <ClayPrimitive kind="torus" x={845} y={320} size={156} depthBlur={1.5} phase={1.7} tint="cobalt" rotateBase={18} />
        <ClayPrimitive kind="star" x={110} y={1420} size={124} depthBlur={1} phase={2.5} tint="cobalt" rotateBase={12} />
        <ClayPrimitive kind="diamond" x={840} y={1460} size={142} depthBlur={4} phase={3.8} tint="light" rotateBase={-10} />

        {/* Beat 1: Problem Statement */}
        {!phase2 && (
          <div
            style={{
              position: 'absolute',
              inset: 0,
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              justifyContent: 'center',
              padding: '0 84px',
              opacity: beat1Out,
              filter: beat1Blur > 0.2 ? `blur(${beat1Blur.toFixed(1)}px)` : undefined,
              transform: `scale(${interpolate(beat1Out, [0, 1], [1.06, 1])})`,
            }}
          >
            <KineticText
              words={[
                { text: 'Bagaimana', lineBreakAfter: false },
                { text: 'jika', lineBreakAfter: true },
                { text: 'perangkatmu', lineBreakAfter: false },
                { text: 'hilang?', danger: true },
              ]}
              startFrame={4}
              stagger={5}
              fontSize={94}
              lineHeight={1.08}
            />
          </div>
        )}

        {/* Beat 2: Positioning Contrast */}
        {phase2 && (
          <div
            style={{
              position: 'absolute',
              inset: 0,
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              justifyContent: 'center',
              padding: '0 80px',
            }}
          >
            <KineticText
              words={[
                { text: 'Bukan', lineBreakAfter: false },
                { text: 'sekadar', lineBreakAfter: true },
                { text: 'remote', accent: true },
                { text: 'biasa.', accent: true },
              ]}
              startFrame={58}
              stagger={5}
              fontSize={96}
              lineHeight={1.06}
            />

            {/* Signature Motion-Design Bezier Curve + Diamond Keyframe Nodes */}
            <svg
              width="720"
              height="120"
              viewBox="0 0 720 120"
              fill="none"
              style={{ marginTop: 44 }}
            >
              <path
                d="M40 86 C 210 86, 260 28, 360 54 C 460 80, 520 24, 680 32"
                stroke={COLORS.accent}
                strokeWidth="5"
                strokeLinecap="round"
                strokeDasharray="760"
                strokeDashoffset={760 * (1 - bezierDraw)}
              />
              {bezierDraw > 0.45 && (
                <>
                  <line
                    x1="280"
                    y1="34"
                    x2="440"
                    y2="74"
                    stroke={COLORS.accentLight}
                    strokeWidth="2.5"
                    strokeDasharray="6 6"
                    opacity={0.7}
                  />
                  <rect
                    x="350"
                    y="44"
                    width="20"
                    height="20"
                    rx="4"
                    transform="rotate(45 360 54)"
                    fill={COLORS.accent}
                    stroke="#FFFFFF"
                    strokeWidth="3"
                  />
                </>
              )}
            </svg>
          </div>
        )}
      </StudioCanvas>
    </OpticalScene>
  );
};

// ============================================================================
// SCENE 2 (112–252, 4.67s) — Archetype B: Asymmetric 2-Column Split (45/55)
// Purpose: Dibuat untuk dilacak & disadap saat perangkat hilang.
// ============================================================================
export const Scene2PurposeSplit: React.FC = () => {
  const frame = useCurrentFrame();

  const phoneSpring = spring({
    frame: Math.max(0, frame - 8),
    fps: 30,
    config: SPRING_TACTILE,
  });
  const phoneX = interpolate(phoneSpring, [0, 1], [180, 0]);
  const subOpacity = interpolate(frame, [30, 44], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  // Alert state switches cleanly on beat (frame 56) from Normal -> Standby Protected
  const protectedActive = frame >= 56;
  const switchScale = tapPressScale(frame, 56);

  return (
    <OpticalScene durationInFrames={140} transitionIn="whip-left" transitionOut="optical">
      <StudioCanvas glowPosition="top-right">
        <ClayPrimitive kind="diamond" x={66} y={1480} size={116} depthBlur={3} phase={1.2} tint="light" rotateBase={16} />

        {/* Left 45% Column: Direct Open-Canvas Two-Tone Headline (NO pill badges) */}
        <div
          style={{
            position: 'absolute',
            left: 64,
            top: 520,
            width: 470,
          }}
        >
          <KineticText
            words={[
              { text: 'Dibuat', lineBreakAfter: false },
              { text: 'untuk', lineBreakAfter: true },
              { text: 'dilacak', accent: true, lineBreakAfter: false },
              { text: '&', lineBreakAfter: true },
              { text: 'disadap.', accent: true },
            ]}
            startFrame={6}
            stagger={5}
            fontSize={74}
            align="left"
            lineHeight={1.08}
          />
          <div
            style={{
              marginTop: 36,
              fontSize: 32,
              fontWeight: 500,
              lineHeight: 1.42,
              color: COLORS.inkSecondary,
              opacity: subOpacity,
              transform: `translateY(${(1 - subOpacity) * 14}px)`,
            }}
          >
            Cegah kehilangan permanen. Pantau perangkatmu meski sudah berpindah tangan.
          </div>
        </div>

        {/* Right 55% Column: Sleek Tilted Frameless Smartphone */}
        <div
          style={{
            position: 'absolute',
            right: -36,
            top: 390,
            transform: `translateX(${phoneX}px)`,
          }}
        >
          <StudioPhone width={500} height={1020} rotateDeg={-5}>
            <div
              style={{
                padding: '28px 26px',
                height: '100%',
                display: 'flex',
                flexDirection: 'column',
                background: COLORS.bgSurface,
              }}
            >
              {/* Clean App Header */}
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                  <MoremtaLogoSvg size={42} />
                  <div>
                    <div style={{ fontSize: 20, fontWeight: 700, color: COLORS.inkPrimary }}>
                      Moremta
                    </div>
                    <div style={{ fontSize: 13, color: COLORS.inkSecondary }}>
                      Mode Proteksi Host
                    </div>
                  </div>
                </div>
                <div
                  style={{
                    width: 12,
                    height: 12,
                    borderRadius: '50%',
                    background: protectedActive ? COLORS.success : COLORS.danger,
                  }}
                />
              </div>

              {/* Main Status Surface (Authentic App UI) */}
              <div
                style={{
                  marginTop: 28,
                  padding: '28px 24px',
                  borderRadius: 24,
                  background: '#FFFFFF',
                  border: `1px solid ${COLORS.hairline}`,
                  boxShadow: COLORS.shadowSoft,
                  transform: `scale(${switchScale})`,
                }}
              >
                <div
                  style={{
                    fontSize: 14,
                    fontWeight: 600,
                    letterSpacing: '0.06em',
                    textTransform: 'uppercase',
                    color: protectedActive ? COLORS.success : COLORS.danger,
                  }}
                >
                  {protectedActive ? 'SIAGA 24/7 AKTIF' : 'PERANGKAT RAWAN HILANG'}
                </div>
                <div
                  style={{
                    marginTop: 10,
                    fontSize: 34,
                    fontWeight: 700,
                    letterSpacing: '-0.03em',
                    color: COLORS.inkPrimary,
                    lineHeight: 1.15,
                  }}
                >
                  {protectedActive ? 'Siap Dilacak Kapan Saja' : 'Belum Terlindungi'}
                </div>

                <div
                  style={{
                    marginTop: 24,
                    paddingTop: 18,
                    borderTop: `1px solid ${COLORS.hairline}`,
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                  }}
                >
                  <span style={{ fontSize: 15, color: COLORS.inkSecondary }}>ID Perangkat</span>
                  <span
                    style={{
                      fontFamily: MONO_FONT,
                      fontSize: 22,
                      fontWeight: 700,
                      color: COLORS.accent,
                      fontVariantNumeric: 'tabular-nums',
                    }}
                  >
                    842 910 374
                  </span>
                </div>
              </div>

              {/* Clean Feature Status Rows (NO bullet-dot pills!) */}
              <div style={{ marginTop: 24, display: 'flex', flexDirection: 'column', gap: 16 }}>
                {[
                  { label: 'Layanan Latar Belakang', value: 'Aktif' },
                  { label: 'Akses Kamera & Mikrofon', value: 'Siap' },
                  { label: 'Pelacakan Lokasi GPS', value: 'Real-Time' },
                  { label: 'Kunci Layar Jarak Jauh', value: 'Tersedia' },
                ].map((row, idx) => {
                  const rowP = interpolate(frame, [26 + idx * 8, 38 + idx * 8], [0, 1], {
                    extrapolateLeft: 'clamp',
                    extrapolateRight: 'clamp',
                    easing: EXPO_OUT,
                  });
                  return (
                    <div
                      key={row.label}
                      style={{
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                        padding: '16px 20px',
                        borderRadius: 16,
                        background: '#FFFFFF',
                        border: `1px solid ${COLORS.hairline}`,
                        opacity: rowP,
                        transform: `translateY(${(1 - rowP) * 14}px)`,
                      }}
                    >
                      <span style={{ fontSize: 17, fontWeight: 600, color: COLORS.inkPrimary }}>
                        {row.label}
                      </span>
                      <span
                        style={{
                          fontSize: 15,
                          fontWeight: 700,
                          color: protectedActive ? COLORS.accent : COLORS.inkMuted,
                        }}
                      >
                        {row.value}
                      </span>
                    </div>
                  );
                })}
              </div>
            </div>
          </StudioPhone>
        </div>
      </StudioCanvas>
    </OpticalScene>
  );
};

// ============================================================================
// SCENE 3 (252–392, 4.67s) — Hero Brand Reveal + 3D Orbiting Primitives -> Dive
// ============================================================================
export const Scene3HeroReveal: React.FC = () => {
  const frame = useCurrentFrame();

  const strokeP = interpolate(frame, [4, 42], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  const logoPop = spring({
    frame: Math.max(0, frame - 2),
    fps: 30,
    config: SPRING_TACTILE,
  });

  const wordmarkP = interpolate(frame, [34, 52], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  const orbitAngle = frame * 0.036;
  const orbitItems: Array<{ kind: 'cube' | 'torus' | 'star' | 'shield-tile'; offset: number; tint: 'cobalt' | 'light' }> = [
    { kind: 'shield-tile', offset: 0, tint: 'cobalt' },
    { kind: 'torus', offset: Math.PI * 0.5, tint: 'light' },
    { kind: 'star', offset: Math.PI, tint: 'cobalt' },
    { kind: 'cube', offset: Math.PI * 1.5, tint: 'light' },
  ];

  return (
    <OpticalScene durationInFrames={140} transitionIn="optical" transitionOut="dive">
      <StudioCanvas glowPosition="center-soft">
        {/* Orbiting Glossy 3D Primitives in Z-Space */}
        {orbitItems.map((item, i) => {
          const a = orbitAngle + item.offset;
          const ox = 540 + Math.cos(a) * 370 - 60;
          const oy = 740 + Math.sin(a) * 145 - 60;
          const depth = (Math.sin(a) + 1) / 2; // 0 = rear, 1 = front
          const scale = 0.72 + depth * 0.42;
          const blur = (1 - depth) * 4.5;
          return (
            <div
              key={i}
              style={{
                position: 'absolute',
                left: 0,
                top: 0,
                zIndex: depth > 0.5 ? 20 : 2,
                transform: `scale(${scale})`,
                transformOrigin: `${ox + 60}px ${oy + 60}px`,
              }}
            >
              <ClayPrimitive
                kind={item.kind}
                x={ox}
                y={oy}
                size={120}
                depthBlur={blur}
                phase={i * 1.4}
                tint={item.tint}
              />
            </div>
          );
        })}

        {/* Center Brand Mark & Wide-Tracked Wordmark */}
        <div
          style={{
            position: 'absolute',
            inset: 0,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'center',
            zIndex: 10,
            padding: '0 72px',
          }}
        >
          <div
            style={{
              transform: `scale(${interpolate(logoPop, [0, 1], [0.7, 1]) + beatPulse(frame) * 0.025})`,
            }}
          >
            <MoremtaLogoSvg size={220} strokeProgress={strokeP} />
          </div>

          <div
            style={{
              marginTop: 52,
              fontSize: 66,
              fontWeight: 700,
              letterSpacing: '0.36em',
              paddingLeft: '0.36em',
              color: COLORS.inkPrimary,
              opacity: wordmarkP,
              transform: `translateY(${(1 - wordmarkP) * 18}px)`,
              filter: wordmarkP < 0.98 ? `blur(${((1 - wordmarkP) * 8).toFixed(1)}px)` : undefined,
            }}
          >
            MOREMTA
          </div>

          <div style={{ marginTop: 28 }}>
            <KineticText
              words={[
                { text: 'Kendali', lineBreakAfter: false },
                { text: 'penuh,', accent: true, lineBreakAfter: false },
                { text: 'kapan', lineBreakAfter: false },
                { text: 'pun', lineBreakAfter: false },
                { text: 'darurat.', accent: true },
              ]}
              startFrame={52}
              stagger={4}
              fontSize={44}
              fontWeight={600}
              lineHeight={1.22}
            />
          </div>
        </div>
      </StudioCanvas>
    </OpticalScene>
  );
};

// ============================================================================
// SCENE 4 (392–560, 5.60s) — Archetype C: Full-Bleed Camera Push-In (Frameless UI)
// 100% Pixel-Locked Cursor clicking "Kunci Layar" (f56 -> global 448)
// and "Rekam Bukti" (f112 -> global 504).
// ============================================================================
export const Scene4FullBleedControl: React.FC = () => {
  const frame = useCurrentFrame();

  // Exact button centers in 1080x1920 viewport
  // Button 1 ("Kunci Layar"): left=80, top=1572, width=440, height=120 -> center (300, 1632)
  // Button 2 ("Rekam Bukti"): left=560, top=1572, width=440, height=120 -> center (780, 1632)
  const locked = frame >= 56;
  const recording = frame >= 112;

  // Smooth cursor path mathematically locked to exact button centers on hit frames
  const seg1 = interpolate(frame, [16, 54], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });
  const seg2 = interpolate(frame, [74, 110], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  const cursorX =
    frame < 74
      ? interpolate(seg1, [0, 1], [860, 300])
      : interpolate(seg2, [0, 1], [300, 780]);
  const cursorY =
    frame < 74
      ? interpolate(seg1, [0, 1], [1160, 1632])
      : interpolate(seg2, [0, 1], [1632, 1632]) - Math.sin(seg2 * Math.PI) * 54;

  const isClicking = (frame >= 54 && frame <= 60) || (frame >= 110 && frame <= 116);
  const btn1Scale = tapPressScale(frame, 56);
  const btn2Scale = tapPressScale(frame, 112);

  // Subtle dynamic camera push-in following cursor action
  const camScale = interpolate(frame, [0, 24, 140, 168], [1.06, 1.0, 1.02, 1.04], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EXPO_OUT,
  });

  const recSeconds = recording ? Math.floor((frame - 112) / 30) + 1 : 0;

  return (
    <OpticalScene durationInFrames={168} transitionIn="dive" transitionOut="optical">
      <div
        style={{
          position: 'absolute',
          inset: 0,
          background: COLORS.bgSurface,
          fontFamily: FONT_FAMILY,
          transform: `scale(${camScale})`,
          transformOrigin: '50% 60%',
        }}
      >
        {/* Full-Bleed Authentic Moremta Controller Top Bar */}
        <div
          style={{
            height: 168,
            padding: '54px 56px 24px',
            background: '#FFFFFF',
            borderBottom: `1px solid ${COLORS.hairline}`,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 18 }}>
            <MoremtaLogoSvg size={56} />
            <div>
              <div style={{ fontSize: 30, fontWeight: 700, color: COLORS.inkPrimary, letterSpacing: '-0.02em' }}>
                Kontrol Langsung
              </div>
              <div style={{ fontSize: 20, color: COLORS.inkSecondary, marginTop: 2 }}>
                Target: HP Pribadi · Terhubung Aman
              </div>
            </div>
          </div>

          <div style={{ textAlign: 'right', fontVariantNumeric: 'tabular-nums' }}>
            <div style={{ fontSize: 24, fontWeight: 700, color: COLORS.accent }}>12 ms · 60 FPS</div>
            <div style={{ fontSize: 17, fontWeight: 600, color: COLORS.success, marginTop: 2 }}>
              Enkripsi TLS Aktif
            </div>
          </div>
        </div>

        {/* Full-Bleed Live Target Screen Viewport */}
        <div
          style={{
            position: 'absolute',
            top: 204,
            left: 80,
            right: 80,
            height: 1320,
            borderRadius: 42,
            background: locked ? '#0F172A' : '#FFFFFF',
            border: `1px solid ${COLORS.hairline}`,
            boxShadow: COLORS.shadowTinted,
            overflow: 'hidden',
            display: 'flex',
            flexDirection: 'column',
            transition: 'background-color 180ms ease',
          }}
        >
          {/* Mirrored Device Status Header */}
          <div
            style={{
              height: 82,
              padding: '0 36px',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              borderBottom: locked
                ? '1px solid rgba(255,255,255,0.08)'
                : `1px solid ${COLORS.hairline}`,
              color: locked ? '#F8FAFC' : COLORS.inkPrimary,
            }}
          >
            <span style={{ fontSize: 22, fontWeight: 600, fontVariantNumeric: 'tabular-nums' }}>
              Layar Perangkat Target
            </span>
            {recording ? (
              <div style={{ display: 'flex', alignItems: 'center', gap: 10, color: COLORS.dangerLight }}>
                <div
                  style={{
                    width: 14,
                    height: 14,
                    borderRadius: '50%',
                    background: COLORS.dangerLight,
                    opacity: Math.sin(frame * 0.4) > 0 ? 1 : 0.35,
                  }}
                />
                <span style={{ fontSize: 22, fontWeight: 700, fontFamily: MONO_FONT }}>
                  REC 00:0{recSeconds}
                </span>
              </div>
            ) : (
              <span style={{ fontSize: 20, fontWeight: 600, color: COLORS.inkSecondary }}>
                Baterai 84%
              </span>
            )}
          </div>

          {/* Live Screen Content: Switches Instantly on Frame 56 when Cursor Clicks Kunci Layar */}
          <div
            style={{
              flex: 1,
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              justifyContent: 'center',
              padding: 64,
              position: 'relative',
            }}
          >
            {!locked ? (
              <div style={{ width: '100%' }}>
                <div style={{ fontSize: 46, fontWeight: 700, color: COLORS.inkPrimary, letterSpacing: '-0.03em' }}>
                  Aktivitas Layar Terpantau
                </div>
                <div style={{ fontSize: 26, color: COLORS.inkSecondary, marginTop: 14, lineHeight: 1.4 }}>
                  Kendalikan sentuhan, tombol navigasi, hingga kunci perangkat langsung dari jarak jauh.
                </div>
                {/* Authentic Clean Mobile UI Preview Rows inside mirrored screen */}
                <div style={{ marginTop: 48, display: 'flex', flexDirection: 'column', gap: 22 }}>
                  {[
                    { title: 'Pesan Masuk Terakhir', sub: 'Terlihat secara real-time di layar', time: 'Baru saja' },
                    { title: 'Riwayat Lokasi Aktif', sub: 'Koordinat terkirim otomatis', time: '1 mnt lalu' },
                    { title: 'Akses Sistem Terjaga', sub: 'Input dapat diblokir seketika', time: 'Siaga' },
                  ].map((item) => (
                    <div
                      key={item.title}
                      style={{
                        padding: '28px 30px',
                        borderRadius: 24,
                        background: COLORS.bgSurface,
                        border: `1px solid ${COLORS.hairline}`,
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                      }}
                    >
                      <div>
                        <div style={{ fontSize: 25, fontWeight: 700, color: COLORS.inkPrimary }}>
                          {item.title}
                        </div>
                        <div style={{ fontSize: 20, color: COLORS.inkSecondary, marginTop: 6 }}>
                          {item.sub}
                        </div>
                      </div>
                      <div style={{ fontSize: 18, fontWeight: 600, color: COLORS.accent }}>
                        {item.time}
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            ) : (
              <div
                style={{
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  textAlign: 'center',
                }}
              >
                <div
                  style={{
                    width: 144,
                    height: 144,
                    borderRadius: 38,
                    background: COLORS.accentGradient,
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    boxShadow: '0 24px 50px rgba(11, 87, 208, 0.45)',
                  }}
                >
                  <svg width="70" height="70" viewBox="0 0 24 24" fill="none">
                    <rect x="5" y="11" width="14" height="10" rx="2.5" stroke="#FFFFFF" strokeWidth="2.2" />
                    <path d="M8 11V7a4 4 0 0 1 8 0v4" stroke="#FFFFFF" strokeWidth="2.2" strokeLinecap="round" />
                  </svg>
                </div>
                <div style={{ marginTop: 40, fontSize: 52, fontWeight: 700, color: '#FFFFFF', letterSpacing: '-0.03em' }}>
                  Layar Privasi & Kunci Aktif
                </div>
                <div style={{ marginTop: 18, fontSize: 26, color: 'rgba(248,250,252,0.72)', maxWidth: 640, lineHeight: 1.45 }}>
                  Sentuhan pencuri diblokir total. Kamu tetap bisa memantau & merekam bukti secara diam-diam.
                </div>
              </div>
            )}
          </div>
        </div>

        {/* Exact-Coordinate Interactive Bottom Action Buttons */}
        <div
          style={{
            position: 'absolute',
            left: 80,
            top: 1572,
            width: 440,
            height: 120,
            borderRadius: 28,
            background: locked ? COLORS.accentGradient : '#FFFFFF',
            color: locked ? '#FFFFFF' : COLORS.inkPrimary,
            border: locked ? 'none' : `1.5px solid ${COLORS.hairline}`,
            boxShadow: locked ? COLORS.shadowTinted : COLORS.shadowSoft,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 16,
            fontSize: 28,
            fontWeight: 700,
            transform: `scale(${btn1Scale})`,
          }}
        >
          <svg width="30" height="30" viewBox="0 0 24 24" fill="none">
            <rect x="5" y="11" width="14" height="10" rx="2.5" stroke="currentColor" strokeWidth="2.2" />
            <path d="M8 11V7a4 4 0 0 1 8 0v4" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" />
          </svg>
          {locked ? 'Layar Terkunci' : 'Kunci Layar'}
        </div>

        <div
          style={{
            position: 'absolute',
            left: 560,
            top: 1572,
            width: 440,
            height: 120,
            borderRadius: 28,
            background: recording ? COLORS.danger : '#FFFFFF',
            color: recording ? '#FFFFFF' : COLORS.inkPrimary,
            border: recording ? 'none' : `1.5px solid ${COLORS.hairline}`,
            boxShadow: recording ? '0 22px 48px rgba(220,38,38,0.28)' : COLORS.shadowSoft,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 16,
            fontSize: 28,
            fontWeight: 700,
            transform: `scale(${btn2Scale})`,
          }}
        >
          <svg width="30" height="30" viewBox="0 0 24 24" fill="none">
            <circle cx="12" cy="12" r="8" stroke="currentColor" strokeWidth="2.2" />
            <circle cx="12" cy="12" r="3.5" fill="currentColor" />
          </svg>
          {recording ? 'Merekam Bukti' : 'Rekam Bukti'}
        </div>

        {/* Pixel-Locked Minimalist Pointer Cursor */}
        <VectorCursor
          x={cursorX}
          y={cursorY}
          clicking={isClicking}
          opacity={interpolate(frame, [10, 18], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' })}
        />
      </div>
    </OpticalScene>
  );
};

// ============================================================================
// SCENE 5 (560–728, 5.60s) — Archetype D: Device + Vertical Kinetic Scroll Wheel
// Synced Switch: Kamera Live (f0-56) -> Sadap Mikrofon (f56-112) -> Senter & Privasi (f112-168)
// ============================================================================
export const Scene5FeatureWheel: React.FC = () => {
  const frame = useCurrentFrame();

  // Smooth continuous wheel index locking sharply on beats 56 (global 616) and 112 (global 672)
  const step1 = spring({ frame: Math.max(0, frame - 56), fps: 30, config: SPRING_SNAPPY });
  const step2 = spring({ frame: Math.max(0, frame - 112), fps: 30, config: SPRING_SNAPPY });
  const activeFloat = step1 + step2; // 0 -> 1 -> 2
  const activeIdx = frame < 56 ? 0 : frame < 112 ? 1 : 2;

  const features = [
    { title: 'Kamera Live', sub: 'Pantau depan & belakang langsung.' },
    { title: 'Sadap Audio', sub: 'Dengar suara sekitar secara real-time.' },
    { title: 'Senter & Kunci', sub: 'Nyalakan senter & blokir layar seketika.' },
  ];

  return (
    <OpticalScene durationInFrames={168} transitionIn="optical" transitionOut="whip-left">
      <StudioCanvas glowPosition="diagonal">
        <ClayPrimitive kind="torus" x={890} y={240} size={130} depthBlur={3} phase={0.8} tint="light" rotateBase={-12} />

        {/* Left Anchored Sleek Smartphone Showing Live Synced Feature UI */}
        <div style={{ position: 'absolute', left: 56, top: 460 }}>
          <StudioPhone width={450} height={920} darkScreen={activeIdx !== 2}>
            {activeIdx === 0 && (
              <div
                style={{
                  height: '100%',
                  background: 'linear-gradient(160deg, #1E293B 0%, #0F172A 100%)',
                  padding: 26,
                  display: 'flex',
                  flexDirection: 'column',
                  justifyContent: 'space-between',
                }}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <span style={{ fontSize: 16, fontWeight: 700, color: '#FFFFFF' }}>KAMERA DEPAN</span>
                  <span style={{ fontSize: 15, fontWeight: 700, color: COLORS.dangerLight }}>LIVE</span>
                </div>

                {/* Crisp Viewfinder Corner Brackets */}
                <div
                  style={{
                    flex: 1,
                    margin: '28px 0',
                    position: 'relative',
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  <svg width="260" height="260" viewBox="0 0 260 260" fill="none">
                    <path d="M12 52 V12 H52" stroke="#3B82F6" strokeWidth="5" strokeLinecap="round" />
                    <path d="M208 12 H248 V52" stroke="#3B82F6" strokeWidth="5" strokeLinecap="round" />
                    <path d="M12 208 V248 H52" stroke="#3B82F6" strokeWidth="5" strokeLinecap="round" />
                    <path d="M208 248 H248 V208" stroke="#3B82F6" strokeWidth="5" strokeLinecap="round" />
                    {/* Silhouette Subject Focus */}
                    <circle cx="130" cy="108" r="34" stroke="rgba(255,255,255,0.65)" strokeWidth="4" />
                    <path
                      d="M74 206 C74 170 100 154 130 154 C160 154 186 170 186 206"
                      stroke="rgba(255,255,255,0.65)"
                      strokeWidth="4"
                      strokeLinecap="round"
                    />
                  </svg>
                  <div style={{ marginTop: 18, fontSize: 17, color: 'rgba(255,255,255,0.75)' }}>
                    Identifikasi wajah & lokasi sekitar
                  </div>
                </div>

                <div
                  style={{
                    display: 'flex',
                    justifyContent: 'space-around',
                    padding: '16px 0',
                    borderTop: '1px solid rgba(255,255,255,0.1)',
                    color: '#FFFFFF',
                    fontSize: 15,
                    fontWeight: 600,
                  }}
                >
                  <span style={{ color: '#60A5FA' }}>Depan</span>
                  <span>Belakang</span>
                  <span>Rekam</span>
                </div>
              </div>
            )}

            {activeIdx === 1 && (
              <div
                style={{
                  height: '100%',
                  background: 'linear-gradient(165deg, #0F1D3A 0%, #0B3A8C 100%)',
                  padding: 28,
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                <div style={{ fontSize: 16, fontWeight: 700, color: '#93C5FD', letterSpacing: '0.1em' }}>
                  MIKROFON AKTIF
                </div>
                {/* Beat-Synced Live Audio Waveform Bars */}
                <div
                  style={{
                    marginTop: 48,
                    height: 220,
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                  }}
                >
                  {Array.from({ length: 11 }).map((_, idx) => {
                    const wave =
                      0.35 +
                      0.65 *
                        Math.abs(
                          Math.sin((frame - 56) * 0.28 + idx * 0.72) * (0.7 + beatPulse(frame) * 0.4)
                        );
                    return (
                      <div
                        key={idx}
                        style={{
                          width: 14,
                          height: Math.round(32 + wave * 170),
                          borderRadius: 8,
                          background: idx % 2 === 0 ? '#FFFFFF' : '#60A5FA',
                        }}
                      />
                    );
                  })}
                </div>
                <div
                  style={{
                    marginTop: 44,
                    fontSize: 22,
                    fontWeight: 700,
                    color: '#FFFFFF',
                    textAlign: 'center',
                  }}
                >
                  Dengar Suara Sekitar
                </div>
                <div
                  style={{
                    marginTop: 10,
                    fontSize: 16,
                    color: 'rgba(255,255,255,0.72)',
                    textAlign: 'center',
                  }}
                >
                  Audio jernih real-time untuk pelacakan cepat
                </div>
              </div>
            )}

            {activeIdx === 2 && (
              <div
                style={{
                  height: '100%',
                  background: '#FFFFFF',
                  padding: 28,
                  display: 'flex',
                  flexDirection: 'column',
                  justifyContent: 'center',
                  alignItems: 'center',
                  textAlign: 'center',
                }}
              >
                <div
                  style={{
                    width: 132,
                    height: 132,
                    borderRadius: 36,
                    background: COLORS.accentGradient,
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    boxShadow: COLORS.shadowTinted,
                  }}
                >
                  <svg width="64" height="64" viewBox="0 0 24 24" fill="none">
                    <path
                      d="M13 2L4 14h7l-1 8 9-12h-7l1-8z"
                      stroke="#FFFFFF"
                      strokeWidth="2.2"
                      strokeLinejoin="round"
                    />
                  </svg>
                </div>
                <div style={{ marginTop: 34, fontSize: 32, fontWeight: 700, color: COLORS.inkPrimary }}>
                  Senter & Kunci Jarak Jauh
                </div>
                <div style={{ marginTop: 14, fontSize: 18, color: COLORS.inkSecondary, lineHeight: 1.45 }}>
                  Nyalakan flash untuk menemukan posisi HP atau kunci total layar secara instan.
                </div>
              </div>
            )}
          </StudioPhone>
        </div>

        {/* Right Side: Synchronized Vertical Kinetic Scroll Wheel */}
        <div
          style={{
            position: 'absolute',
            left: 556,
            top: 460,
            width: 472,
            height: 920,
            display: 'flex',
            flexDirection: 'column',
            justifyContent: 'center',
          }}
        >
          {features.map((feat, i) => {
            const delta = i - activeFloat; // 0 when centered & active
            const absD = Math.abs(delta);
            const yOffset = delta * 235;
            const scale = interpolate(absD, [0, 1, 2], [1.0, 0.82, 0.72], {
              extrapolateRight: 'clamp',
            });
            const opacity = interpolate(absD, [0, 1, 2], [1, 0.30, 0.14], {
              extrapolateRight: 'clamp',
            });
            const blur = interpolate(absD, [0, 1, 2], [0, 2.5, 5], {
              extrapolateRight: 'clamp',
            });

            return (
              <div
                key={feat.title}
                style={{
                  position: 'absolute',
                  left: 0,
                  right: 0,
                  top: '50%',
                  transform: `translate3d(0, calc(-50% + ${yOffset}px), 0) scale(${scale})`,
                  transformOrigin: 'left center',
                  opacity,
                  filter: blur > 0.2 ? `blur(${blur.toFixed(1)}px)` : undefined,
                }}
              >
                <div
                  style={{
                    fontSize: 56,
                    fontWeight: 700,
                    letterSpacing: '-0.035em',
                    lineHeight: 1.08,
                    color: absD < 0.35 ? COLORS.accent : COLORS.inkPrimary,
                  }}
                >
                  {feat.title}
                </div>
                <div
                  style={{
                    marginTop: 14,
                    fontSize: 26,
                    fontWeight: 500,
                    lineHeight: 1.38,
                    color: COLORS.inkSecondary,
                  }}
                >
                  {feat.sub}
                </div>
              </div>
            );
          })}
        </div>
      </StudioCanvas>
    </OpticalScene>
  );
};
