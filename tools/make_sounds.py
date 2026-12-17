"""Generates the built-in alarm sounds (pure synthesis, no third-party audio).
Usage: python3 tools/make_sounds.py app/src/main/res/raw"""
import math, struct, sys, wave, os

RATE = 22050

def write(path, samples):
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, s)) * 30000)) for s in samples))

def siren(seconds=2.0):
    # Rising-falling wail between 650 and 1500 Hz, slightly square for loudness.
    out, phase = [], 0.0
    n = int(RATE * seconds)
    for i in range(n):
        t = i / n
        f = 650 + 850 * (0.5 - 0.5 * math.cos(2 * math.pi * t))
        phase += 2 * math.pi * f / RATE
        s = math.sin(phase)
        s = math.copysign(abs(s) ** 0.6, s)
        out.append(s * 0.95)
    return out

def beeps():
    # Three fast high beeps then a short gap (like an urgent pager).
    out = []
    def tone(f, dur):
        for i in range(int(RATE * dur)):
            env = min(1, i / 200, (RATE * dur - i) / 200)
            out.append(math.sin(2 * math.pi * f * i / RATE) * env * 0.95)
    def gap(dur): out.extend([0.0] * int(RATE * dur))
    for _ in range(3):
        tone(2100, 0.12); gap(0.08)
    gap(0.45)
    return out

def tone_seq(parts):
    """parts: list of (freq or None, seconds). Square-ish beeps with soft edges."""
    out = []
    for f, dur in parts:
        n = int(RATE * dur)
        if f is None:
            out.extend([0.0] * n); continue
        for i in range(n):
            env = min(1, i / 150, (n - i) / 300)
            ph = 2 * math.pi * f * i / RATE
            s = math.sin(ph) + 0.3 * math.sin(3 * ph)   # a little edge so it cuts through
            out.append(s / 1.3 * env * 0.95)
    return out

def chime():
    # Three rising bell-like notes (C6, E6, G6) with a gentle decay.
    out = [0.0] * int(RATE * 1.3)
    for k, f in enumerate([1047, 1319, 1568]):
        start = int(RATE * 0.16 * k)
        for i in range(int(RATE * 0.9)):
            env = math.exp(-i / (RATE * 0.22)) * min(1, i / 80)
            s = math.sin(2 * math.pi * f * i / RATE) + 0.25 * math.sin(4 * math.pi * f * i / RATE)
            if start + i < len(out):
                out[start + i] += s * env * 0.42
    return out

d = sys.argv[1]
# Short sounds (version 1.1): played once or a few times, like a pager.
write(os.path.join(d, "double_beep.wav"), tone_seq([(1900, .13), (None, .09), (1900, .13), (None, .25)]))
write(os.path.join(d, "triple_beep.wav"), tone_seq([(2100, .11), (None, .07)] * 3 + [(None, .25)]))
write(os.path.join(d, "pager.wav"), tone_seq(([(2400, .07), (None, .05)] * 4 + [(None, .22)]) * 2))
write(os.path.join(d, "chime.wav"), chime())
write(os.path.join(d, "siren.wav"), siren())
write(os.path.join(d, "beeps.wav"), beeps())
