"""
Generator soundtrack elektronik upbeat (120 BPM, 44 detik = 88 beats) + frame-accurate SFX
untuk video motion graphic Moremta (30 FPS, 15 frame = 1 beat = 0.5 detik).
Output: public/soundtrack.wav (Stereo 44.1kHz 16-bit PCM).
"""
import math
import os
import struct
import wave

SR = 44100
DURATION = 44.0
NUM_SAMPLES = int(SR * DURATION)
BPM = 120.0
BEAT_SEC = 60.0 / BPM  # 0.5s exact -> 15 frames @ 30fps

left = [0.0] * NUM_SAMPLES
right = [0.0] * NUM_SAMPLES


def add_mono(start_s: float, samples, gain_l: float = 1.0, gain_r: float = 1.0):
    idx0 = int(start_s * SR)
    n = len(samples)
    for i in range(n):
        pos = idx0 + i
        if 0 <= pos < NUM_SAMPLES:
            v = samples[i]
            left[pos] += v * gain_l
            right[pos] += v * gain_r


def synth_kick(dur=0.22):
    n = int(SR * dur)
    out = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / SR
        freq = 48.0 + 130.0 * math.exp(-t * 36.0)
        phase += 2.0 * math.pi * freq / SR
        env = math.exp(-t * 14.0) * (1.0 - math.exp(-t * 800.0))
        click = math.sin(2.0 * math.pi * 1800.0 * t) * math.exp(-t * 180.0) * 0.25
        out[i] = (math.sin(phase) * env + click) * 0.55
    return out


def synth_clap(dur=0.14):
    n = int(SR * dur)
    out = [0.0] * n
    seed = 1234567
    for i in range(n):
        t = i / SR
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        noise = (seed / 0x3FFFFFFF) - 1.0
        # 3 micro bursts + decay tail
        env = math.exp(-t * 28.0)
        if t < 0.025:
            env *= 0.6 + 0.4 * abs(math.sin(t * 260.0))
        tone = math.sin(2.0 * math.pi * 1100.0 * t) * math.exp(-t * 60.0) * 0.15
        out[i] = (noise * env * 0.30 + tone)
    return out


def synth_hat(dur=0.055, open_hat=False):
    d = 0.14 if open_hat else dur
    n = int(SR * d)
    out = [0.0] * n
    seed = 9876543
    prev = 0.0
    decay = 16.0 if open_hat else 65.0
    for i in range(n):
        t = i / SR
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        noise = (seed / 0x3FFFFFFF) - 1.0
        hp = noise - prev * 0.85
        prev = noise
        out[i] = hp * math.exp(-t * decay) * (0.14 if open_hat else 0.11)
    return out


def synth_pluck(freq: float, dur: float = 0.24, vol: float = 0.16):
    n = int(SR * dur)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        env = math.exp(-t * 10.5) * (1.0 - math.exp(-t * 320.0))
        # bright warm synth pluck (fundamental + 2nd + 3rd harmonic)
        v = (
            math.sin(2.0 * math.pi * freq * t) * 0.68
            + math.sin(2.0 * math.pi * freq * 2.0 * t) * 0.22 * math.exp(-t * 18.0)
            + math.sin(2.0 * math.pi * freq * 3.0 * t) * 0.10 * math.exp(-t * 25.0)
        )
        out[i] = v * env * vol
    return out


def synth_bass(freq: float, dur: float = 0.46, vol: float = 0.24):
    n = int(SR * dur)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        # Sidechain ducking feel at start of beat
        duck = min(1.0, t / 0.065)
        env = duck * math.exp(-t * 3.2) * (1.0 - math.exp(-(dur - t) * 80.0))
        v = math.sin(2.0 * math.pi * freq * t) * 0.78 + math.sin(2.0 * math.pi * freq * 2.0 * t) * 0.22
        out[i] = v * env * vol
    return out


def synth_pad(freqs, dur: float = 2.0, vol: float = 0.055):
    n = int(SR * dur)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        env = min(1.0, t / 0.18) * min(1.0, (dur - t) / 0.25)
        s = 0.0
        for f in freqs:
            s += math.sin(2.0 * math.pi * f * t)
        out[i] = (s / len(freqs)) * env * vol
    return out


# === Signature SFX ===
def sfx_pop(freq=580.0, dur=0.075, vol=0.22):
    n = int(SR * dur)
    out = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / SR
        f = freq * (1.0 + 0.65 * math.exp(-t * 55.0))
        phase += 2.0 * math.pi * f / SR
        env = math.exp(-t * 48.0) * (1.0 - math.exp(-t * 600.0))
        out[i] = math.sin(phase) * env * vol
    return out


def sfx_click(vol=0.24):
    dur = 0.035
    n = int(SR * dur)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        env = math.exp(-t * 140.0)
        out[i] = (math.sin(2.0 * math.pi * 2400.0 * t) * 0.6 + math.sin(2.0 * math.pi * 950.0 * t) * 0.4) * env * vol
    return out


def sfx_whoosh(dur=0.34, vol=0.22, rising=True):
    n = int(SR * dur)
    out = [0.0] * n
    seed = 54321
    lp = 0.0
    for i in range(n):
        t = i / SR
        u = t / dur
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        noise = (seed / 0x3FFFFFFF) - 1.0
        cutoff = (0.04 + 0.35 * u) if rising else (0.38 - 0.32 * u)
        lp += cutoff * (noise - lp)
        env = math.sin(math.pi * u) ** 1.4
        out[i] = lp * env * vol
    return out


def sfx_chime(dur=1.9, vol=0.20):
    freqs = [523.25, 659.25, 783.99, 1046.50, 1318.51]  # C5 major9 crystalline chord
    n = int(SR * dur)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        s = 0.0
        for idx, f in enumerate(freqs):
            delay = idx * 0.045
            if t >= delay:
                dt = t - delay
                env = math.exp(-dt * 2.2) * (1.0 - math.exp(-dt * 200.0))
                s += math.sin(2.0 * math.pi * f * dt) * env
        out[i] = (s / len(freqs)) * vol
    return out


# === Build 44s Upbeat Track (120 BPM = 88 beats, 22 bars) ===
# Energetic chord progression (4-bar loop): Fmaj7 -> G6 -> Em7 -> Am7
chords = [
    ([174.61, 220.00, 261.63, 329.63], 87.31, [349.23, 440.00, 523.25, 659.25]),  # Fmaj7
    ([196.00, 246.94, 293.66, 329.63], 98.00, [392.00, 493.88, 587.33, 659.25]),  # G6
    ([164.81, 196.00, 246.94, 293.66], 82.41, [329.63, 392.00, 493.88, 587.33]),  # Em7
    ([220.00, 261.63, 329.63, 392.00], 110.00, [440.00, 523.25, 659.25, 783.99]),  # Am7
]

kick = synth_kick()
clap = synth_clap()
hat_c = synth_hat(open_hat=False)
hat_o = synth_hat(open_hat=True)

for bar in range(22):
    bar_t = bar * 2.0
    pad_freqs, bass_f, arp_notes = chords[bar % 4]

    # Soft outro fade on last 2 bars (40s-44s)
    energy = 1.0
    if bar == 0:
        energy = 0.78  # punchy intro build
    elif bar == 18:
        energy = 0.92
    elif bar >= 19:
        energy = max(0.25, 1.0 - (bar - 18) * 0.25)

    # Warm pad
    add_mono(bar_t, synth_pad(pad_freqs, 2.0, vol=0.065 * energy), 0.9, 1.0)

    # Beats 0..3 inside the bar
    for b in range(4):
        bt = bar_t + b * BEAT_SEC
        if bar < 20:
            # 4-on-the-floor kick
            add_mono(bt, kick, energy, energy)
            # Snare/clap on 2 & 4
            if b in (1, 3):
                add_mono(bt, clap, energy * 0.95, energy * 1.0)
            # Offbeat crisp hi-hats
            add_mono(bt + BEAT_SEC * 0.5, hat_o if b == 3 else hat_c, energy * 0.85, energy * 1.0)
            add_mono(bt + BEAT_SEC * 0.25, hat_c, energy * 0.45, energy * 0.55)
            # Punchy sidechained bass
            add_mono(bt, synth_bass(bass_f, 0.46, vol=0.22 * energy), 1.0, 1.0)

        # Upbeat 8th-note synth arpeggio
        if bar >= 1 and bar < 20:
            n1 = arp_notes[(b * 2) % 4]
            n2 = arp_notes[(b * 2 + 1) % 4]
            add_mono(bt, synth_pluck(n1, 0.22, vol=0.14 * energy), 0.78, 1.0)
            add_mono(bt + BEAT_SEC * 0.5, synth_pluck(n2, 0.22, vol=0.12 * energy), 1.0, 0.78)

# === Frame-Accurate SFX Synced to Storyboard Transitions (30 FPS) ===
# Scene transitions at seconds: 4.0, 8.0, 13.0, 19.0, 24.0, 30.0, 36.0
transition_times = [3.85, 7.85, 12.85, 18.85, 23.85, 29.85, 35.85]
for idx, tt in enumerate(transition_times):
    add_mono(tt, sfx_whoosh(0.32, vol=0.24, rising=(idx % 2 == 0)), 0.9, 1.0)
    add_mono(tt + 0.15, synth_kick(0.24), 0.75, 0.75)

# Word pops in Scene 1 (0.15s, 1.15s, 2.2s, 2.75s)
for pt, fq in [(0.15, 520), (1.15, 600), (2.20, 680), (2.75, 780)]:
    add_mono(pt, sfx_pop(fq, 0.08, 0.20), 0.95, 0.95)

# Simulated clicks in Scene 4 (15.1s), Scene 5 (21.2s), Scene 6 (26.8s, 28.4s)
for ct in [15.1, 21.2, 26.8, 28.4]:
    add_mono(ct, sfx_click(0.26), 1.0, 1.0)
    add_mono(ct + 0.04, sfx_pop(840, 0.07, 0.18), 0.9, 1.0)

# PIN keypad ticks in Scene 7 (31.4s..32.8s)
for k in range(8):
    add_mono(31.4 + k * 0.16, sfx_pop(620 + k * 45, 0.05, 0.15), 0.95, 0.95)

# Outro Logo Crystalline Chime at 36.4s
add_mono(36.4, sfx_chime(2.4, vol=0.26), 1.0, 1.0)

# Soft limiter & write stereo WAV
os.makedirs(os.path.join(os.path.dirname(__file__), "public"), exist_ok=True)
out_path = os.path.join(os.path.dirname(__file__), "public", "soundtrack.wav")
with wave.open(out_path, "wb") as wf:
    wf.setnchannels(2)
    wf.setsampwidth(2)
    wf.setframerate(SR)
    buf = bytearray()
    for i in range(NUM_SAMPLES):
        l = math.tanh(left[i] * 0.95)
        r = math.tanh(right[i] * 0.95)
        buf.extend(struct.pack("<hh", int(l * 32767), int(r * 32767)))
    wf.writeframes(buf)

print(f"Soundtrack generated: {out_path} ({os.path.getsize(out_path)} bytes)")
