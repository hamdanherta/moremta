import React from 'react';
import { Easing } from 'remotion';

// Warna 100% mengikuti Moremta App (ZERO pitch-black #000000!)
export const COLORS = {
  bgLight: '#F4F4F6',
  bgSoftBlue: '#EAF2FF',
  bgSlate: '#141C2E',
  bgSlateCard: '#1E2942',
  surfaceWhite: '#FFFFFF',
  primary: '#0B57D0',
  primaryBright: '#3B82F6',
  primarySoft: '#E3EEFF',
  inkDark: '#111827',
  inkMuted: '#64748B',
  inkLight: '#F8FAFC',
  inkLightMuted: 'rgba(248, 250, 252, 0.72)',
  emerald: '#10B981',
  emeraldSoft: 'rgba(16, 185, 129, 0.16)',
  amber: '#F59E0B',
  red: '#EF4444',
  glassBg: 'rgba(255, 255, 255, 0.14)',
  glassBorder: 'rgba(255, 255, 255, 0.28)',
};

export const FONT_FAMILY =
  "'Plus Jakarta Sans', 'Inter', 'Segoe UI', system-ui, -apple-system, sans-serif";

export const MONO_FONT = "'JetBrains Mono', 'Cascadia Code', Consolas, monospace";

export const EXPO_OUT = Easing.bezier(0.16, 1, 0.3, 1);
export const QUART_IN_OUT = Easing.bezier(0.76, 0, 0.24, 1);

export const SPRING_TACTILE = {
  mass: 0.85,
  stiffness: 220,
  damping: 20,
};

// Beat pulse helper (120 BPM @ 30fps -> 15 frames = 1 beat)
export function beatPulse(frame: number): number {
  const pos = (frame % 15) / 15;
  return Math.exp(-pos * 6.5);
}

export const MoremtaLogoSvg: React.FC<{
  size?: number;
  strokeProgress?: number;
  inverted?: boolean;
}> = ({ size = 140, strokeProgress = 1, inverted = false }) => {
  const bg = inverted ? '#FFFFFF' : COLORS.primary;
  const fg = inverted ? COLORS.primary : '#FFFFFF';
  const phoneFill = inverted ? '#E3EEFF' : '#1665DC';
  const dashTotal = 180;
  const offset = dashTotal * (1 - Math.max(0, Math.min(1, strokeProgress)));

  return (
    <svg width={size} height={size} viewBox="0 0 64 64" fill="none">
      <rect width="64" height="64" rx="16" fill={bg} />
      <rect
        x="11"
        y="15"
        width="29"
        height="21"
        rx="4"
        stroke={fg}
        strokeWidth="3.6"
        strokeDasharray={dashTotal}
        strokeDashoffset={offset}
      />
      <line
        x1="19"
        y1="43"
        x2="32"
        y2="43"
        stroke={fg}
        strokeWidth="3.6"
        strokeLinecap="round"
        strokeDasharray={30}
        strokeDashoffset={30 * (1 - strokeProgress)}
      />
      <rect
        x="34"
        y="23"
        width="18"
        height="26"
        rx="4.5"
        fill={phoneFill}
        stroke={fg}
        strokeWidth="3.6"
        strokeDasharray={dashTotal}
        strokeDashoffset={offset}
      />
      <circle cx="43" cy="43.5" r="2" fill={fg} opacity={strokeProgress > 0.7 ? 1 : 0} />
    </svg>
  );
};

export const SubtleGridBg: React.FC<{ dark?: boolean }> = ({ dark = false }) => (
  <div
    style={{
      position: 'absolute',
      inset: 0,
      backgroundImage: dark
        ? 'radial-gradient(rgba(148, 163, 184, 0.14) 1.5px, transparent 1.5px)'
        : 'radial-gradient(rgba(11, 87, 208, 0.11) 1.5px, transparent 1.5px)',
      backgroundSize: '44px 44px',
      pointerEvents: 'none',
    }}
  />
);
