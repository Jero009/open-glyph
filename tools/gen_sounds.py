#!/usr/bin/env python3
"""Generates the 7 pomodoro end sounds: distinct simple tones, 0.4 s, 22050 Hz, mono, 16-bit WAV.

Output: app/src/main/res/raw/sound1..7.wav. Self-made, CC0.
Run from the repo root: python3 tools/gen_sounds.py
"""
import math
import struct
import wave
from pathlib import Path

RATE = 22050
SECONDS = 0.4
N = int(RATE * SECONDS)
OUT = Path(__file__).resolve().parent.parent / "app/src/main/res/raw"
AMP = 0.55


def env(i):
    """5 ms fade in/out so the tones do not click."""
    fade = int(0.005 * RATE)
    if i < fade:
        return i / fade
    if i > N - fade:
        return (N - i) / fade
    return 1.0


def tone(freq_fn):
    return [AMP * env(i) * math.sin(2 * math.pi * freq_fn(i / RATE) * i / RATE) for i in range(N)]


def beeps(freq, count, duty=0.45):
    out = []
    period = N / count
    for i in range(N):
        on = (i % period) / period < duty
        out.append(AMP * env(i) * math.sin(2 * math.pi * freq * i / RATE) if on else 0.0)
    return out


def sweep(f0, f1):
    phase, out = 0.0, []
    for i in range(N):
        f = f0 + (f1 - f0) * i / N
        phase += 2 * math.pi * f / RATE
        out.append(AMP * env(i) * math.sin(phase))
    return out


def arpeggio(notes, steps=3):
    out, step = [], N / steps
    for i in range(N):
        f = notes[min(int(i / step), steps - 1)]
        out.append(AMP * env(i) * math.sin(2 * math.pi * f * i / RATE))
    return out


SOUNDS = [
    tone(lambda _: 880.0),        # 1 plain high beep
    tone(lambda _: 1320.0),       # 2 higher beep
    sweep(660.0, 990.0),          # 3 upward two-tone
    arpeggio([1046.5, 1318.5, 1568.0]),  # 4 little C6 E6 G6 arpeggio
    sweep(1200.0, 600.0),         # 5 falling sweep
    sweep(500.0, 1500.0),         # 6 rising sweep
    beeps(990.0, 2),              # 7 double beep
]

OUT.mkdir(parents=True, exist_ok=True)
for idx, samples in enumerate(SOUNDS, start=1):
    path = OUT / f"sound{idx}.wav"
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(s * 32767)) for s in samples))
    print(f"{path.name}: {path.stat().st_size} bytes")
