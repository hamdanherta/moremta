"""
Upbeat Electronic / Future-Pop Soundtrack (128.57 BPM exact -> 14 frames/beat @ 30fps)
+ Frame-Accurate Transition & Interaction SFX for Moremta Motion Graphic Intro.
Total duration: 1456 frames = 48.5333s (104 beats = 26 bars).
Output: public/soundtrack.wav (Stereo 44.1kHz 16-bit PCM).
"""
import math
import os
import struct
import wave

SR = 44100
FPS = 30.0
TOTAL_FRAMES = 1456
DURATION = TOTAL_FRAMES / FPS
NUM_SAMPLES = int(round(SR * DURATION))
FRAMES_PER_BEAT = 14.0
BEAT_SEC = FRAMES_PER_BEAT / FPS  # 0.4666667s -> 128.5714 BPM

left = [0.0] * NUM_SAMPLES
right = [0.0] * NUM_SAMPLES


def f2s(frame: float) -> float:
    return frame / FPS


def add_mono(start_s: float, samples, gain_l: float = 1.0, gain_r: float = 1.0):
    idx0 = int(round(start_s * SR))
    n = len(samples)
    for i in range(n):
        pos = idx0 + i
        if 0 <= pos < NUM_SAMPLES:
            v = samples[i]
            left[pos] += v * gain_l
            right[pos] += v * gain_r


def synth_kick(dur=0.20, punch=1.0):
    n = int(SR * dur)
    out = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / SR
        freq = 46.0 + 145.0 * math.exp(-t * 40.0)
        phase += 2.0 * math.pi * freq / SR
        env = math.exp(-t * 15.0) * (1.0 - math.exp(-t * 900.0))
        click = math.sin(2.0 * math.pi * 2100.0 * t) * math.exp(-t * 200.0) * 0.28
        out[i] = (math.sin(phase) * env + click) * 0.56 * punch
    return out


def synth_snare_clap(dur=0.14):
    n = int(SR * dur)
    out = [0.0] * n
    seed = 2345671
    for i in range(n):
        t = i / SR
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        noise = (seed / 0x3FFFFFFF) - 1.0
        env = math.exp(-t * 29.0)
        if t < 0.022:
            env *= 0.55 + 0.45 * abs(math.sin(t * 290.0))
        body = math.sin(2.0 * math.pi * 210.0 * t) * math.exp(-t * 38.0) * 0.16
        snap = math.sin(2.0 * math.pi * 1250.0 * t) * math.exp(-t * 70.0) * 0.12
        out[i] = noise * env * 0.28 + body + snap
    return out


def synth_hat(open_hat=False):
    d = 0.13 if open_hat else 0.048
    n = int(SR * d)
    out = [0.0] * n
    seed = 9182736
    prev = 0.0
    decay = 18.0 if open_hat else 74.0
    for i in range(n):
        t = i / SR
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        noise = (seed / 0x3FFFFFFF) - 1.0
        hp = noise - prev * 0.88
        prev = noise
        out[i] = hp * math.exp(-t * decay) * (0.14 if open_hat else 0.105)
    return out


def synth_pluck(freq: float, dur: float = 0.22, vol: float = 0.15):
    n = int(SR * dur)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        env = math.exp(-t * 11.5) * (1.0 - math.exp(-t * 380.0))
        v = (
            math.sin(2.0 * math.pi * freq * t) * 0.64
            + math.sin(2.0 * math.pi * freq * 2.0 * t) * 0.24 * math.exp(-t * 16.0)
            + math.sin(2.0 * math.pi * freq * 3.0 * t) * 0.12 * math.exp(-t * 26.0)
        )
        out[i] = v * env * vol
    return out


def synth_bass(freq: float, dur: float = 0.42, vol: float = 0.25):
    n = int(SR * dur)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        duck = min(1.0, t / 0.055)
        env = duck * math.exp(-t * 3.4) * (1.0 - math.exp(-(dur - t) * 90.0))
        v = (
            math.sin(2.0 * math.pi * freq * t) * 0.72
            + math.sin(2.0 * math.pi * freq * 2.0 * t) * 0.20
            + math.sin(2.0 * math.pi * freq * 3.0 * t) * 0.08 * math.exp(-t * 10.0)
        )
        out[i] = v * env * vol
    return out


def synth_pad(freqs, dur: float = 1.86, vol: float = 0.05):
    n = int(SR * dur)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        env = min(1.0, t / 0.16) * min(1.0, (dur - t) / 0.22)
        s = 0.0
        for f in freqs:
            s += math.sin(2.0 * math.pi * f * t)
        out[i] = (s / len(freqs)) * env * vol
    return out


# === Frame-Accurate SFX Synthesizers ===
def synth_whoosh(dur=0.28, pitch_up=True, vol=0.22):
    n = int(SR * dur)
    out = [0.0] * n
    seed = 551199
    lp = 0.0
    for i in range(n):
        t = i / SR
        p = t / dur
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        noise = (seed / 0x3FFFFFFF) - 1.0
        alpha = (0.04 + 0.34 * p) if pitch_up else (0.38 - 0.32 * p)
        lp = lp + alpha * (noise - lp)
        env = math.sin(math.pi * p) ** 1.4
        air = math.sin(2.0 * math.pi * ((240 + 620 * p) if pitch_up else (760 - 520 * p)) * t) * 0.18
        out[i] = (lp * 0.82 + air) * env * vol
    return out


def synth_riser(dur=0.90, vol=0.18):
    n = int(SR * dur)
    out = [0.0] * n
    phase = 0.0
    seed = 773311
    lp = 0.0
    for i in range(n):
        t = i / SR
        p = t / dur
        freq = 220.0 + 880.0 * (p ** 2.1)
        phase += 2.0 * math.pi * freq / SR
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        noise = (seed / 0x3FFFFFFF) - 1.0
        lp = lp + (0.05 + 0.35 * p) * (noise - lp)
        env = (p ** 1.8) * (1.0 - max(0.0, (p - 0.94) / 0.06))
        out[i] = (math.sin(phase) * 0.45 + lp * 0.55) * env * vol
    return out


def synth_impact(dur=0.45, vol=0.42):
    n = int(SR * dur)
    out = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / SR
        freq = 42.0 + 98.0 * math.exp(-t * 14.0)
        phase += 2.0 * math.pi * freq / SR
        env = math.exp(-t * 6.5) * (1.0 - math.exp(-t * 600.0))
        out[i] = math.sin(phase) * env * vol
    return out


def synth_click(vol=0.28):
    n = int(SR * 0.045)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        v = (
            math.sin(2.0 * math.pi * 1650.0 * t) * math.exp(-t * 120.0) * 0.65
            + math.sin(2.0 * math.pi * 3200.0 * t) * math.exp(-t * 190.0) * 0.35
        )
        out[i] = v * vol
    return out


def synth_chime(base_freq=880.0, vol=0.20):
    n = int(SR * 0.36)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        env = math.exp(-t * 8.5) * (1.0 - math.exp(-t * 400.0))
        v = (
            math.sin(2.0 * math.pi * base_freq * t) * 0.60
            + math.sin(2.0 * math.pi * base_freq * 1.5 * t) * 0.28 * math.exp(-t * 6.0)
            + math.sin(2.0 * math.pi * base_freq * 2.0 * t) * 0.12 * math.exp(-t * 12.0)
        )
        out[i] = v * env * vol
    return out


def synth_tick(vol=0.14):
    n = int(SR * 0.024)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        out[i] = math.sin(2.0 * math.pi * 2400.0 * t) * math.exp(-t * 210.0) * vol
    return out


# Pre-render reusable percussive samples
KICK = synth_kick()
KICK_SOFT = synth_kick(punch=0.72)
CLAP = synth_snare_clap()
HAT_C = synth_hat(False)
HAT_O = synth_hat(True)
CLICK = synth_click()
TICK = synth_tick()

# Bright energetic chord progression in D Major / B Minor (uplifting tech-product vibe)
# Bars cycle: Bm7 -> Gmaj7 -> Dmaj7 -> Aadd9
CHORDS = [
    ([246.94, 293.66, 369.99, 440.00], 61.74),   # Bm7, bass B1
    ([196.00, 246.94, 293.66, 369.99], 49.00),   # Gmaj7, bass G1
    ([293.66, 369.99, 440.00, 554.37], 73.42),   # Dmaj7, bass D2
    ([220.00, 277.18, 329.63, 493.88], 55.00),   # Aadd9, bass A1
]

# Catchy syncopated 16th-note arpeggio melody offsets (in 16th steps per bar)
ARP_STEPS = [0, 3, 6, 8, 11, 14]
ARP_INDICES = [0, 2, 3, 1, 3, 2]

TOTAL_BEATS = int(TOTAL_FRAMES // FRAMES_PER_BEAT)  # 104 beats (26 bars)

for beat in range(TOTAL_BEATS):
    t_beat = beat * BEAT_SEC
    bar = beat // 4
    beat_in_bar = beat % 4
    chord_freqs, bass_f = CHORDS[bar % 4]

    # Dynamic energy sections synced to our 9 scenes:
    # Beats 0-17 (Scene 1-2): Energetic intro groove (kick + hats + pluck)
    # Beats 18-89 (Scene 3-8): Full driving groove (4-on-the-floor kick, clap on 2&4, driving bass, bright plucks)
    # Beats 90-103 (Scene 9 Outro): Uplifting clean resolve (warm pad + gentle plucks + soft kick fade)
    is_intro = beat < 18
    is_outro = beat >= 90
    is_final_resolve = beat >= 100

    # 1. Pad on beat 0 of every bar
    if beat_in_bar == 0 and beat < 100:
        pad_vol = 0.065 if is_outro else 0.048
        add_mono(t_beat, synth_pad(chord_freqs, dur=BEAT_SEC * 4.0, vol=pad_vol), 0.9, 1.0)

    # 2. Driving Bass
    if not is_final_resolve:
        if is_intro:
            if beat_in_bar in (0, 2):
                add_mono(t_beat, synth_bass(bass_f * 2.0, dur=BEAT_SEC * 1.4, vol=0.19), 1.0, 1.0)
        elif is_outro:
            if beat_in_bar == 0:
                add_mono(t_beat, synth_bass(bass_f * 2.0, dur=BEAT_SEC * 2.5, vol=0.18), 1.0, 1.0)
        else:
            # Punchy off-beat & on-beat octave bounce
            add_mono(t_beat, synth_bass(bass_f * 2.0, dur=BEAT_SEC * 0.85, vol=0.24), 1.0, 1.0)
            if beat_in_bar in (1, 3):
                add_mono(t_beat + BEAT_SEC * 0.5, synth_bass(bass_f * 4.0, dur=BEAT_SEC * 0.45, vol=0.15), 1.0, 1.0)

    # 3. Four-on-the-floor Kick & Clap
    if not is_final_resolve:
        if is_outro:
            if beat_in_bar in (0, 2) and beat < 98:
                add_mono(t_beat, KICK_SOFT, 1.0, 1.0)
        else:
            add_mono(t_beat, KICK, 1.0, 1.0)
            if beat_in_bar in (1, 3) and beat >= 8:
                add_mono(t_beat, CLAP, 0.95, 1.0)

    # 4. Crisp 8th / 16th Hi-Hats
    if not is_outro:
        add_mono(t_beat + BEAT_SEC * 0.5, HAT_O if beat_in_bar == 3 else HAT_C, 0.85, 1.0)
        if not is_intro:
            add_mono(t_beat + BEAT_SEC * 0.25, HAT_C, 0.7, 0.5)
            add_mono(t_beat + BEAT_SEC * 0.75, HAT_C, 0.5, 0.75)

    # 5. Bright Syncopated Synth Plucks (per bar)
    if beat_in_bar == 0 and beat < 100:
        step_sec = BEAT_SEC / 4.0
        for idx, step in enumerate(ARP_STEPS):
            note_f = chord_freqs[ARP_INDICES[idx]] * (2.0 if idx % 2 == 1 else 1.0)
            pan_l = 0.75 if idx % 2 == 0 else 1.0
            pan_r = 1.0 if idx % 2 == 0 else 0.75
            vol = 0.12 if is_outro else 0.155
            add_mono(t_beat + step * step_sec, synth_pluck(note_f, dur=0.22, vol=vol), pan_l, pan_r)

# Final warm chime chord on frame 1400 (beat 100)
add_mono(f2s(1400), synth_chime(587.33, vol=0.22), 1.0, 0.9)
add_mono(f2s(1400), synth_chime(880.00, vol=0.16), 0.9, 1.0)

# === SCENE TRANSITION SFX (EXACT BEAT FRAMES) ===
# Scene boundaries: 112, 252, 392, 560, 728, 896, 1064, 1260
SCENE_CUTS = [112, 252, 392, 560, 728, 896, 1064, 1260]
for i, cut_f in enumerate(SCENE_CUTS):
    # Pre-cut whoosh leading directly into the cut frame
    add_mono(f2s(cut_f - 7), synth_whoosh(dur=0.26, pitch_up=(i % 2 == 0), vol=0.22), 0.95, 1.0)
    # Riser before Hero Reveal (252), Dual Platform (896), and Outro (1260)
    if cut_f in (252, 896, 1260):
        add_mono(f2s(cut_f - 28), synth_riser(dur=0.92, vol=0.19), 0.95, 0.95)
        add_mono(f2s(cut_f), synth_impact(dur=0.45, vol=0.40), 1.0, 1.0)

# === FRAME-LOCKED UI INTERACTION SFX ===
# Scene 4 (Full-Bleed Cursor Clicks): frame 448 (Kunci Layar) & frame 504 (Rekam Bukti)
add_mono(f2s(448), CLICK, 1.0, 1.0)
add_mono(f2s(449), synth_chime(784.0, vol=0.16), 0.9, 1.0)
add_mono(f2s(504), CLICK, 1.0, 1.0)
add_mono(f2s(505), synth_chime(987.77, vol=0.16), 1.0, 0.9)

# Scene 5 (Scroll Wheel Locks): frames 616 & 672
for scroll_f in (616, 672):
    for k in range(4):
        add_mono(f2s(scroll_f - 8 + k * 2), TICK, 0.85, 0.95)
    add_mono(f2s(scroll_f), synth_chime(659.25, vol=0.14), 0.95, 0.95)

# Scene 6 (Odometer Roll Ticks): frames 752..792
for f_tick in range(752, 794, 3):
    add_mono(f2s(f_tick), TICK, 0.9, 0.9)
add_mono(f2s(796), synth_chime(880.0, vol=0.15), 1.0, 1.0)

# Scene 8 (Finger Tap on "Verifikasi Aman" CTA): exact impact frame 1218
add_mono(f2s(1218), CLICK, 1.0, 1.0)
add_mono(f2s(1219), synth_chime(1046.5, vol=0.22), 1.0, 1.0)

# Soft limiter & normalize
peak = max(max(abs(v) for v in left), max(abs(v) for v in right), 1e-6)
scale = 0.90 / peak

out_dir = os.path.join(os.path.dirname(os.path.abspath(__file__)), "public")
os.makedirs(out_dir, exist_ok=True)
out_path = os.path.join(out_dir, "soundtrack.wav")

with wave.open(out_path, "wb") as wf:
    wf.setnchannels(2)
    wf.setsampwidth(2)
    wf.setframerate(SR)
    frames = bytearray()
    for i in range(NUM_SAMPLES):
        lv = max(-1.0, min(1.0, math.tanh(left[i] * scale * 1.15)))
        rv = max(-1.0, min(1.0, math.tanh(right[i] * scale * 1.15)))
        frames += struct.pack("<hh", int(lv * 32767), int(rv * 32767))
    wf.writeframes(frames)

print(f"Generated {out_path} ({DURATION:.2f}s, {TOTAL_FRAMES} frames @ {FPS}fps, 128.57 BPM)")
