"""
Generator Soundtrack Upbeat (128.57 BPM exact -> 14 frames/beat @ 30fps)
+ Personal Cloned Indonesian Narrator Voice (voice-clone-narrator: Edge-TTS + OpenVoice V2)
+ Sidechain Ducking + Frame-Accurate SFX untuk Moremta Motion Graphic Intro.
Total duration: 1694 frames = 56.47s (121 beats @ 128.57 BPM).
Output: public/soundtrack.wav (Stereo 44.1kHz 16-bit PCM).
"""
import os
import subprocess
import sys
import wave
import numpy as np

NO_VO = "--no-vo" in sys.argv

SR = 44100
FPS = 30.0
TOTAL_FRAMES = 1694
DURATION = TOTAL_FRAMES / FPS
NUM_SAMPLES = int(round(SR * DURATION))
FRAMES_PER_BEAT = 14.0
BEAT_SEC = FRAMES_PER_BEAT / FPS  # 0.4666667s -> 128.5714 BPM

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
TMP_DIR = os.path.join(BASE_DIR, "_tmp", "vo_clone")
os.makedirs(TMP_DIR, exist_ok=True)

CLONE_PYTHON = r"C:\Users\ASUS\.gemini\config\skills\voice-clone-narrator\.venv\Scripts\python.exe"
CLONE_SCRIPT = r"C:\Users\ASUS\.gemini\config\skills\voice-clone-narrator\scripts\clone_voice.py"
FFMPEG_EXE = os.path.join(
    BASE_DIR,
    "node_modules",
    "@remotion",
    "compositor-win32-x64-msvc",
    "ffmpeg.exe",
)

# === 10-Scene Cloned Voiceover Script (Punchy 2-6 Word Rhythmic Clauses, Synced to Visuals) ===
# Format: (clip_id, start_frame, max_duration_frames, rate, text)
VO_LINES = [
    (
        "c01",
        3,
        130,
        "+12%",
        "Bagaimana jika perangkatmu hilang? Moremta, bukan sekadar remote biasa.",
    ),
    (
        "c02",
        144,
        132,
        "+10%",
        "Dibuat khusus untuk dilacak, dan disadap. Lindungi perangkatmu, meski berpindah tangan.",
    ),
    (
        "c03",
        286,
        128,
        "+8%",
        "Kenalkan, Moremta! Kendali penuh di tanganmu, kapan pun darurat.",
    ),
    (
        "c04",
        424,
        160,
        "+10%",
        "Pantau layar target secara langsung. Kunci layar privasi, blokir sentuhan, dan rekam buktinya.",
    ),
    (
        "c05",
        592,
        160,
        "+10%",
        "Buka kamera depan dan belakang secara live, sadap audio sekitar, hingga nyalakan senter jarak jauh.",
    ),
    (
        "c06",
        760,
        160,
        "+12%",
        "Lacak lokasi GPS secara real-time. Lengkap dengan rute gerak, dan sisa baterai, aktif dua puluh empat jam.",
    ),
    (
        "c07",
        928,
        160,
        "+10%",
        "Tersedia dalam dua versi platform, Android dan Windows, saling terhubung mulus lintas jaringan.",
    ),
    (
        "c08",
        1096,
        186,
        "+10%",
        "Bagaimana keamanannya? Tenang! ID perangkatmu dikunci PIN pilihanmu sendiri. Cukup jaga kerahasiaan ID perangkatmu.",
    ),
    (
        "c09",
        1292,
        188,
        "+10%",
        "Dilengkapi enkripsi TLS, verifikasi SAS enam digit, dan proteksi anti tebak sandi. Hanya kamu yang akses.",
    ),
    (
        "c10",
        1490,
        196,
        "+10%",
        "Amankan perangkatmu sekarang juga. Dikembangkan oleh Herta Devlabs. Hubungi Hamdani, untuk pengunduhan dan penginstalan.",
    ),
]


def synthesize_cloned_clip(clip_id: str, rate: str, text: str) -> str:
    out_wav = os.path.join(TMP_DIR, f"{clip_id}_raw.wav")
    if os.path.exists(out_wav) and os.path.getsize(out_wav) > 4000:
        return out_wav
    print(f"  Cloning {clip_id}: {text}")
    subprocess.run(
        [
            CLONE_PYTHON,
            CLONE_SCRIPT,
            "--text",
            text,
            "--output",
            out_wav,
            "--voice",
            "id-ID-GadisNeural",
            "--rate",
            rate,
            "--pitch",
            "+2Hz",
            "--tau",
            "0.32",
        ],
        check=True,
    )
    return out_wav


def load_and_fit_vo(clip_id: str, raw_wav: str, max_sec: float) -> np.ndarray:
    conv_wav = os.path.join(TMP_DIR, f"{clip_id}_44k.wav")
    subprocess.run(
        [FFMPEG_EXE, "-y", "-i", raw_wav, "-ac", "1", "-ar", str(SR), conv_wav],
        check=True,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    with wave.open(conv_wav, "rb") as wf:
        raw = wf.readframes(wf.getnframes())
    arr = np.frombuffer(raw, dtype=np.int16).astype(np.float64) / 32768.0

    # Trim leading & trailing silence cleanly
    active = np.where(np.abs(arr) > 0.012)[0]
    if len(active) > 0:
        pad = int(SR * 0.025)
        arr = arr[max(0, int(active[0]) - pad) : min(len(arr), int(active[-1]) + pad)]

    dur = len(arr) / SR

    # If clip slightly exceeds scene slot, use pitch-preserving ffmpeg atempo
    if dur > max_sec:
        ratio = min(1.32, (dur / max_sec) * 1.02)
        fit_wav = os.path.join(TMP_DIR, f"{clip_id}_fit.wav")
        subprocess.run(
            [
                FFMPEG_EXE,
                "-y",
                "-i",
                conv_wav,
                "-filter:a",
                f"atempo={ratio:.3f}",
                "-ac",
                "1",
                "-ar",
                str(SR),
                fit_wav,
            ],
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        with wave.open(fit_wav, "rb") as wf:
            raw = wf.readframes(wf.getnframes())
        arr = np.frombuffer(raw, dtype=np.int16).astype(np.float64) / 32768.0
        active = np.where(np.abs(arr) > 0.012)[0]
        if len(active) > 0:
            pad = int(SR * 0.02)
            arr = arr[max(0, int(active[0]) - pad) : min(len(arr), int(active[-1]) + pad)]
        dur = len(arr) / SR

    # Hard zero-overlap guard
    max_samples = int(round(max_sec * SR))
    if len(arr) > max_samples:
        arr = np.interp(np.linspace(0, len(arr) - 1, max_samples), np.arange(len(arr)), arr)
        dur = len(arr) / SR

    # Gentle studio vocal presence & normalize
    pk = float(np.max(np.abs(arr))) if len(arr) else 1.0
    if pk > 1e-6:
        arr = np.tanh((arr / pk) * 1.28) * 0.92

    fade = min(int(SR * 0.01), len(arr) // 4)
    if fade > 0:
        arr[:fade] *= np.linspace(0.0, 1.0, fade)
        arr[-fade:] *= np.linspace(1.0, 0.0, fade)

    print(f"  VO {clip_id}: {dur:.2f}s (slot {max_sec:.2f}s)")
    return arr


vo_track = np.zeros(NUM_SAMPLES, dtype=np.float64)
vo_env = np.zeros(NUM_SAMPLES, dtype=np.float64)

if not NO_VO:
    print("Synthesizing 10-scene cloned Indonesian narrator voice (voice-clone-narrator)...")
    for clip_id, start_f, max_f, rate, text in VO_LINES:
        raw_wav = synthesize_cloned_clip(clip_id, rate, text)
        arr = load_and_fit_vo(clip_id, raw_wav, max_f / FPS)
        idx0 = int(round((start_f / FPS) * SR))
        end = min(NUM_SAMPLES, idx0 + len(arr))
        n = end - idx0
        if n > 0:
            vo_track[idx0:end] += arr[:n]
            vo_env[idx0:end] = np.maximum(vo_env[idx0:end], np.abs(arr[:n]))
else:
    print("Generating music + SFX only soundtrack (--no-vo)...")

# Smooth sidechain ducking envelope (-16 to -18 dB under voice, 1.0x when no VO)
win = int(SR * 0.14)
smooth_env = np.convolve(vo_env, np.ones(win, dtype=np.float64) / win, mode="same")
duck_curve = 1.0 - np.clip(smooth_env * 7.0, 0.0, 1.0) * 0.68

# === Synthesize Upbeat 128.57 BPM BGM + Frame-Accurate SFX ===
bgm_l = np.zeros(NUM_SAMPLES, dtype=np.float64)
bgm_r = np.zeros(NUM_SAMPLES, dtype=np.float64)
sfx_l = np.zeros(NUM_SAMPLES, dtype=np.float64)
sfx_r = np.zeros(NUM_SAMPLES, dtype=np.float64)


def f2s(frame: float) -> float:
    return frame / FPS


def add_buf(buf_l, buf_r, start_s: float, samples: np.ndarray, gl: float = 1.0, gr: float = 1.0):
    idx0 = int(round(start_s * SR))
    if idx0 >= NUM_SAMPLES:
        return
    src0 = 0
    if idx0 < 0:
        src0 = -idx0
        idx0 = 0
    n = min(len(samples) - src0, NUM_SAMPLES - idx0)
    if n > 0:
        seg = samples[src0 : src0 + n]
        buf_l[idx0 : idx0 + n] += seg * gl
        buf_r[idx0 : idx0 + n] += seg * gr


def synth_kick(dur=0.20, punch=1.0):
    t = np.arange(int(SR * dur)) / SR
    freq = 46.0 + 145.0 * np.exp(-t * 40.0)
    phase = np.cumsum(2.0 * np.pi * freq / SR)
    env = np.exp(-t * 15.0) * (1.0 - np.exp(-t * 900.0))
    click = np.sin(2.0 * np.pi * 2100.0 * t) * np.exp(-t * 200.0) * 0.28
    return (np.sin(phase) * env + click) * 0.56 * punch


def synth_clap(dur=0.14):
    t = np.arange(int(SR * dur)) / SR
    rng = np.random.default_rng(234567)
    noise = rng.uniform(-1.0, 1.0, len(t))
    env = np.exp(-t * 29.0)
    env = np.where(t < 0.022, env * (0.55 + 0.45 * np.abs(np.sin(t * 290.0))), env)
    body = np.sin(2.0 * np.pi * 210.0 * t) * np.exp(-t * 38.0) * 0.16
    snap = np.sin(2.0 * np.pi * 1250.0 * t) * np.exp(-t * 70.0) * 0.12
    return noise * env * 0.28 + body + snap


def synth_hat(open_hat=False):
    d = 0.13 if open_hat else 0.048
    t = np.arange(int(SR * d)) / SR
    rng = np.random.default_rng(918273 if open_hat else 441122)
    noise = rng.uniform(-1.0, 1.0, len(t))
    hp = np.diff(noise, prepend=0.0)
    decay = 18.0 if open_hat else 74.0
    return hp * np.exp(-t * decay) * (0.12 if open_hat else 0.095)


def synth_pluck(freq: float, dur: float = 0.22, vol: float = 0.15):
    t = np.arange(int(SR * dur)) / SR
    env = np.exp(-t * 11.5) * (1.0 - np.exp(-t * 380.0))
    v = (
        np.sin(2.0 * np.pi * freq * t) * 0.64
        + np.sin(2.0 * np.pi * freq * 2.0 * t) * 0.24 * np.exp(-t * 16.0)
        + np.sin(2.0 * np.pi * freq * 3.0 * t) * 0.12 * np.exp(-t * 26.0)
    )
    return v * env * vol


def synth_bass(freq: float, dur: float = 0.42, vol: float = 0.24):
    t = np.arange(int(SR * dur)) / SR
    duck = np.minimum(1.0, t / 0.055)
    env = duck * np.exp(-t * 3.4) * (1.0 - np.exp(-(dur - t) * 90.0))
    v = (
        np.sin(2.0 * np.pi * freq * t) * 0.72
        + np.sin(2.0 * np.pi * freq * 2.0 * t) * 0.20
        + np.sin(2.0 * np.pi * freq * 3.0 * t) * 0.08 * np.exp(-t * 10.0)
    )
    return v * env * vol


def synth_pad(freqs, dur: float = 1.86, vol: float = 0.048):
    t = np.arange(int(SR * dur)) / SR
    env = np.minimum(1.0, t / 0.16) * np.minimum(1.0, (dur - t) / 0.22)
    s = np.zeros_like(t)
    for f in freqs:
        s += np.sin(2.0 * np.pi * f * t)
    return (s / len(freqs)) * env * vol


def synth_whoosh(dur=0.26, pitch_up=True, vol=0.20):
    t = np.arange(int(SR * dur)) / SR
    p = t / dur
    rng = np.random.default_rng(551199)
    noise = rng.uniform(-1.0, 1.0, len(t))
    smooth = np.convolve(noise, np.ones(12) / 12, mode="same")
    env = np.sin(np.pi * p) ** 1.4
    freq = (240 + 620 * p) if pitch_up else (760 - 520 * p)
    air = np.sin(np.cumsum(2.0 * np.pi * freq / SR)) * 0.18
    return (smooth * 0.82 + air) * env * vol


def synth_riser(dur=0.90, vol=0.17):
    t = np.arange(int(SR * dur)) / SR
    p = t / dur
    freq = 220.0 + 880.0 * (p ** 2.1)
    phase = np.cumsum(2.0 * np.pi * freq / SR)
    rng = np.random.default_rng(773311)
    noise = np.convolve(rng.uniform(-1.0, 1.0, len(t)), np.ones(10) / 10, mode="same")
    env = (p ** 1.8) * (1.0 - np.maximum(0.0, (p - 0.94) / 0.06))
    return (np.sin(phase) * 0.45 + noise * 0.55) * env * vol


def synth_impact(dur=0.45, vol=0.38):
    t = np.arange(int(SR * dur)) / SR
    freq = 42.0 + 98.0 * np.exp(-t * 14.0)
    phase = np.cumsum(2.0 * np.pi * freq / SR)
    env = np.exp(-t * 6.5) * (1.0 - np.exp(-t * 600.0))
    return np.sin(phase) * env * vol


def synth_click(vol=0.26):
    t = np.arange(int(SR * 0.045)) / SR
    v = (
        np.sin(2.0 * np.pi * 1650.0 * t) * np.exp(-t * 120.0) * 0.65
        + np.sin(2.0 * np.pi * 3200.0 * t) * np.exp(-t * 190.0) * 0.35
    )
    return v * vol


def synth_chime(base_freq=880.0, vol=0.18):
    t = np.arange(int(SR * 0.36)) / SR
    env = np.exp(-t * 8.5) * (1.0 - np.exp(-t * 400.0))
    v = (
        np.sin(2.0 * np.pi * base_freq * t) * 0.60
        + np.sin(2.0 * np.pi * base_freq * 1.5 * t) * 0.28 * np.exp(-t * 6.0)
        + np.sin(2.0 * np.pi * base_freq * 2.0 * t) * 0.12 * np.exp(-t * 12.0)
    )
    return v * env * vol


def synth_tick(freq=2400.0, vol=0.14):
    t = np.arange(int(SR * 0.024)) / SR
    return np.sin(2.0 * np.pi * freq * t) * np.exp(-t * 210.0) * vol


KICK = synth_kick()
KICK_SOFT = synth_kick(punch=0.72)
CLAP = synth_clap()
HAT_C = synth_hat(False)
HAT_O = synth_hat(True)
CLICK = synth_click()
TICK = synth_tick()

CHORDS = [
    ([246.94, 293.66, 369.99, 440.00], 61.74),   # Bm7
    ([196.00, 246.94, 293.66, 369.99], 49.00),   # Gmaj7
    ([293.66, 369.99, 440.00, 554.37], 73.42),   # Dmaj7
    ([220.00, 277.18, 329.63, 493.88], 55.00),   # Aadd9
]
ARP_STEPS = [0, 3, 6, 8, 11, 14]
ARP_INDICES = [0, 2, 3, 1, 3, 2]

TOTAL_BEATS = int(TOTAL_FRAMES // FRAMES_PER_BEAT)  # 121 beats

for beat in range(TOTAL_BEATS):
    t_beat = beat * BEAT_SEC
    bar = beat // 4
    beat_in_bar = beat % 4
    chord_freqs, bass_f = CHORDS[bar % 4]

    is_intro = beat < 20
    is_outro = beat >= 106
    is_final_resolve = beat >= 117

    if beat_in_bar == 0 and beat < 117:
        add_buf(bgm_l, bgm_r, t_beat, synth_pad(chord_freqs, dur=BEAT_SEC * 4.0, vol=0.058 if is_outro else 0.046), 0.9, 1.0)

    if not is_final_resolve:
        if is_intro:
            if beat_in_bar in (0, 2):
                add_buf(bgm_l, bgm_r, t_beat, synth_bass(bass_f * 2.0, dur=BEAT_SEC * 1.4, vol=0.19))
        elif is_outro:
            if beat_in_bar == 0:
                add_buf(bgm_l, bgm_r, t_beat, synth_bass(bass_f * 2.0, dur=BEAT_SEC * 2.5, vol=0.18))
        else:
            add_buf(bgm_l, bgm_r, t_beat, synth_bass(bass_f * 2.0, dur=BEAT_SEC * 0.85, vol=0.23))
            if beat_in_bar in (1, 3):
                add_buf(bgm_l, bgm_r, t_beat + BEAT_SEC * 0.5, synth_bass(bass_f * 4.0, dur=BEAT_SEC * 0.45, vol=0.14))

    if not is_final_resolve:
        if is_outro:
            if beat_in_bar in (0, 2) and beat < 114:
                add_buf(bgm_l, bgm_r, t_beat, KICK_SOFT)
        else:
            add_buf(bgm_l, bgm_r, t_beat, KICK)
            if beat_in_bar in (1, 3) and beat >= 8:
                add_buf(bgm_l, bgm_r, t_beat, CLAP, 0.95, 1.0)

    if not is_outro:
        add_buf(bgm_l, bgm_r, t_beat + BEAT_SEC * 0.5, HAT_O if beat_in_bar == 3 else HAT_C, 0.85, 1.0)
        if not is_intro:
            add_buf(bgm_l, bgm_r, t_beat + BEAT_SEC * 0.25, HAT_C, 0.7, 0.5)
            add_buf(bgm_l, bgm_r, t_beat + BEAT_SEC * 0.75, HAT_C, 0.5, 0.75)

    if beat_in_bar == 0 and beat < 117:
        step_sec = BEAT_SEC / 4.0
        for idx, step in enumerate(ARP_STEPS):
            note_f = chord_freqs[ARP_INDICES[idx]] * (2.0 if idx % 2 == 1 else 1.0)
            add_buf(
                bgm_l,
                bgm_r,
                t_beat + step * step_sec,
                synth_pluck(note_f, dur=0.22, vol=0.11 if is_outro else 0.145),
                0.75 if idx % 2 == 0 else 1.0,
                1.0 if idx % 2 == 0 else 0.75,
            )

# Final warm chime chord on beat 117 (frame 1638)
add_buf(sfx_l, sfx_r, f2s(1638), synth_chime(587.33, vol=0.20), 1.0, 0.9)
add_buf(sfx_l, sfx_r, f2s(1638), synth_chime(880.00, vol=0.15), 0.9, 1.0)

# === SCENE TRANSITION SFX (EXACT BEAT FRAMES) ===
SCENE_CUTS = [140, 280, 420, 588, 756, 924, 1092, 1288, 1484]
for i, cut_f in enumerate(SCENE_CUTS):
    add_buf(sfx_l, sfx_r, f2s(cut_f - 7), synth_whoosh(dur=0.26, pitch_up=(i % 2 == 0), vol=0.20), 0.95, 1.0)
    if cut_f in (280, 1092, 1484):
        add_buf(sfx_l, sfx_r, f2s(cut_f - 28), synth_riser(dur=0.90, vol=0.16), 0.95, 0.95)
        add_buf(sfx_l, sfx_r, f2s(cut_f), synth_impact(dur=0.45, vol=0.35), 1.0, 1.0)

# === FRAME-LOCKED UI INTERACTION SFX ===
# Scene 4 (from=420): Cursor Clicks at local 56 & 112 -> global 476 & 532
add_buf(sfx_l, sfx_r, f2s(476), CLICK)
add_buf(sfx_l, sfx_r, f2s(477), synth_chime(784.0, vol=0.14), 0.9, 1.0)
add_buf(sfx_l, sfx_r, f2s(532), CLICK)
add_buf(sfx_l, sfx_r, f2s(533), synth_chime(987.77, vol=0.14), 1.0, 0.9)

# Scene 5 (from=588): Scroll Wheel Locks at local 56 & 112 -> global 644 & 700
for scroll_f in (644, 700):
    for k in range(4):
        add_buf(sfx_l, sfx_r, f2s(scroll_f - 8 + k * 2), TICK, 0.85, 0.95)
    add_buf(sfx_l, sfx_r, f2s(scroll_f), synth_chime(659.25, vol=0.13))

# Scene 6 (from=756): Odometer Roll Ticks at local 24..64 -> global 780..820
for f_tick in range(780, 822, 3):
    add_buf(sfx_l, sfx_r, f2s(f_tick), TICK, 0.9, 0.9)
add_buf(sfx_l, sfx_r, f2s(824), synth_chime(880.0, vol=0.14))

# Scene 8 (from=1092): 6-Digit PIN Lock Keypad Ticks at local 56..86 -> global 1148..1178 + Chime 1184
for idx, pin_f in enumerate([1148, 1154, 1160, 1166, 1172, 1178]):
    add_buf(sfx_l, sfx_r, f2s(pin_f), synth_tick(freq=1800.0 + idx * 140.0, vol=0.18))
add_buf(sfx_l, sfx_r, f2s(1184), synth_chime(1046.5, vol=0.20))

# Scene 9 (from=1288): Finger Tap on "Verifikasi Aman" at local 154 -> global 1442
add_buf(sfx_l, sfx_r, f2s(1442), CLICK)
add_buf(sfx_l, sfx_r, f2s(1443), synth_chime(1046.5, vol=0.20))

# === Final Studio Mix ===
if NO_VO:
    mix_l = bgm_l * 0.92 + sfx_l * 0.85
    mix_r = bgm_r * 0.92 + sfx_r * 0.85
else:
    mix_l = bgm_l * duck_curve * 0.72 + sfx_l * 0.70 + vo_track * 1.05
    mix_r = bgm_r * duck_curve * 0.72 + sfx_r * 0.70 + vo_track * 1.05

peak = float(max(np.max(np.abs(mix_l)), np.max(np.abs(mix_r)), 1e-6))
scale = 0.92 / peak
mix_l = np.tanh(mix_l * scale * 1.12)
mix_r = np.tanh(mix_r * scale * 1.12)

out_dir = os.path.join(BASE_DIR, "public")
os.makedirs(out_dir, exist_ok=True)
out_name = "soundtrack_novoice.wav" if NO_VO else "soundtrack.wav"
out_path = os.path.join(out_dir, out_name)

interleaved = np.empty(NUM_SAMPLES * 2, dtype=np.int16)
interleaved[0::2] = np.clip(mix_l * 32767.0, -32768, 32767).astype(np.int16)
interleaved[1::2] = np.clip(mix_r * 32767.0, -32768, 32767).astype(np.int16)

with wave.open(out_path, "wb") as wf:
    wf.setnchannels(2)
    wf.setsampwidth(2)
    wf.setframerate(SR)
    wf.writeframes(interleaved.tobytes())

print(f"Generated {out_path} ({DURATION:.2f}s, {TOTAL_FRAMES} frames @ {FPS}fps, 128.57 BPM + Cloned VO)")
