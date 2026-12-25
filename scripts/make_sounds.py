#!/usr/bin/env python3
"""Synthesises the 14 sounds in app/src/main/res/raw. Original work: no recordings are used.

Needs numpy, scipy and ffmpeg. Run from the repository root: python3 scripts/make_sounds.py
"""
import pathlib
import subprocess

import numpy as np
from scipy.signal import butter, sosfilt

SR = 44100
OUT = pathlib.Path("app/src/main/res/raw")

# seconds, pitch curve (Hz), flutter depth, flutter rate, breath noise, wetness, brightness
SOUNDS = [
    (0.45, [150, 190, 170], .15, 18, .10, 0, 1.0),       # short and cheeky
    (1.30, [95, 80, 110, 70], .55, 13, .20, .8, .7),      # wet
    (3.20, [70, 85, 65, 90, 60, 50], .35, 9, .15, .1, .8),  # endless
    (0.80, [240, 300, 420], .10, 25, .12, 0, 1.3),        # squeaker going up
    (0.55, [75, 60], .20, 11, .10, 0, .6),                # bass drop
    (1.60, [120, 118, 122, 90], .80, 8, .12, .1, 1.0),    # machine gun
    (0.25, [130, 100], .05, 20, .15, 0, 1.0),             # blink and you miss it
    (1.80, [60, 90, 140, 210, 330], .25, 16, .14, 0, 1.0),  # lift off
    (1.10, [180, 175, 185, 180], .06, 6, .05, 0, 1.4),    # trumpet
    (1.70, [110, 80, 60], .30, 21, 1.4, .2, .8),          # mostly air
    (2.20, [80, 130, 75, 140, 70], .30, 10, .30, .1, .9),  # winding
    (2.40, [130, 164, 196, 164, 260, 196, 130], .10, 14, .08, 0, 1.2),  # musical
    (1.90, [90, 70, 100, 65], .65, 6, .15, .5, .8),       # false endings
    (2.80, [55, 65, 50, 75, 160, 45], .45, 12, .22, .4, .7),  # the grand finale
]


def smooth_noise(rng, n, hz):
    points = max(4, int(n / SR * hz) + 3)
    return np.interp(np.linspace(0, points - 1, n), np.arange(points), rng.uniform(-1, 1, points))


def fart(index, seconds, pitch, flutter, rate, breath, wet, bright):
    rng = np.random.default_rng(100 + index)
    n = int(seconds * SR)
    t = np.arange(n) / SR
    f0 = np.interp(np.linspace(0, 1, n), np.linspace(0, 1, len(pitch)), pitch)
    f0 = f0 * (1 + .10 * smooth_noise(rng, n, 30) + .05 * smooth_noise(rng, n, 120))
    phase = np.cumsum(f0) / SR
    cycle, frac = phase.astype(int), phase % 1
    # Every flap of the "lips" has its own strength and opening time.
    strength = rng.uniform(.55, 1, cycle[-1] + 2)[cycle]
    opening = rng.uniform(.15, .38, cycle[-1] + 2)[cycle]
    flap = np.where(frac < opening, np.sin(np.pi * frac / opening) ** 2, 0) * strength
    noise = rng.normal(0, 1, n)
    source = np.diff(flap, prepend=0) * 25 + flap * noise * (.35 + breath) + noise * breath * .12
    # Body and cheek resonances, opened slightly by the pitch.
    out = np.zeros(n)
    for low, high, gain in ((90, 260, .8), (300, 700, 1.2), (850, 1700, 1.0 * bright), (2200, 4800, .7 * bright)):
        out += gain * sosfilt(butter(2, [low, high], "bandpass", fs=SR, output="sos"), source)
    gate = .5 + .5 * np.sin(2 * np.pi * rate * t + 3 * smooth_noise(rng, n, 5))
    out *= 1 - flutter * gate ** 2
    for _ in range(int(wet * seconds * 22)):  # bubbles
        start = rng.integers(0, max(1, n - 2500))
        length = rng.integers(700, 2200)
        b = np.arange(length) / SR
        blip = np.sin(2 * np.pi * (rng.uniform(250, 600) * b + rng.uniform(2000, 6000) * b * b)) * np.exp(-b * 90)
        out[start:start + length] += .6 * np.std(out) * 3 * blip[:max(0, n - start)]
    attack, release = int(.008 * SR), int(min(.18, seconds * .3) * SR)
    envelope = np.ones(n)
    envelope[:attack] = np.linspace(0, 1, attack)
    envelope[-release:] = np.linspace(1, 0, release) ** 1.5
    out *= envelope * (.85 + .15 * smooth_noise(rng, n, 6))
    out = np.tanh(out / (np.percentile(np.abs(out), 99) + 1e-9) * 1.4)
    return out / np.max(np.abs(out)) * .89


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for index, spec in enumerate(SOUNDS, 1):
        pcm = (np.concatenate([fart(index, *spec), np.zeros(1000)]) * 32767).astype("<i2").tobytes()
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-",
                        "-c:a", "libvorbis", "-q:a", "4", str(OUT / f"fart{index}.ogg")], input=pcm, check=True)


if __name__ == "__main__":
    main()
