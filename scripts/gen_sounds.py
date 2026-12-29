"""Synthesises our own sounds (no samples): the missile's launch, engine and hit, and reactive armour going off."""
import numpy as np
import soundfile as sf
from pathlib import Path

RATE = 44100
OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/modernarsenal/sounds"
rng = np.random.default_rng(7)


def band(x, low, high):
    """Keeps [low, high] Hz, with soft edges; circular, so a loop stays seamless."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    gain = 1 / np.sqrt(1 + (low / np.maximum(f, 1e-3)) ** 4) / np.sqrt(1 + (f / high) ** 4)
    return np.fft.irfft(np.fft.rfft(x) * gain, len(x))


def noise(n, low, high):
    x = band(rng.standard_normal(n), low, high)
    return x / np.std(x)


def save(name, x, peak):
    x = np.tanh(x / np.max(np.abs(x)) * 1.8)
    sf.write(OUT / f"{name}.ogg", (x / np.max(np.abs(x)) * peak).astype(np.float32), RATE, format="OGG", subtype="VORBIS")


def launch():
    n = int(RATE * 2.4)
    t = np.arange(n) / RATE
    crack = noise(n, 900, 9000) * np.exp(-t / 0.025) * 2.2
    thump = np.sin(2 * np.pi * np.cumsum(40 + 90 * np.exp(-t / 0.08)) / RATE) * np.exp(-t / 0.22) * 4
    blast = noise(n, 60, 700) * np.exp(-t / 0.18) * 2
    # the engine catching and pulling away: a hiss that swells, then fades and darkens
    swell = np.minimum(t / 0.12, 1) * np.exp(-np.maximum(t - 0.25, 0) / 0.6)
    hiss = noise(n, 1500, 7000) * np.exp(-t / 0.5) + noise(n, 200, 1600) * 1.3
    x = crack + thump + blast + hiss * swell * 0.9
    x[-RATE // 5:] *= np.linspace(1, 0, RATE // 5)
    save("atgm_launch", x, 0.98)


def motor():
    n = RATE * 2
    t = np.arange(n) / RATE
    # crackle: slow random swells of the roar, periodic over the loop
    rough = 1 + 0.35 * np.clip(noise(n, 12, 45), -2, 2)
    x = noise(n, 90, 900) * rough + 0.45 * noise(n, 1800, 6500) + 0.25 * np.sin(2 * np.pi * 110 * t) * rough
    save("atgm_motor", x, 0.8)


def hit():
    n = int(RATE * 3.2)
    t = np.arange(n) / RATE
    crack = noise(n, 1200, 11000) * np.exp(-t / 0.018) * 3
    # the jet: a short tearing hiss
    jet = noise(n, 2500, 9000) * np.exp(-t / 0.09) * 1.4
    thump = np.sin(2 * np.pi * np.cumsum(28 + 80 * np.exp(-t / 0.1)) / RATE) * np.exp(-t / 0.4) * 4.5
    boom = noise(n, 35, 450) * np.exp(-t / 0.45) * 2.2
    tail = noise(n, 60, 1100) * np.minimum(t / 0.3, 1) * np.exp(-t / 0.9) * 0.6
    x = crack + jet + thump + boom + tail
    x[-RATE // 3:] *= np.linspace(1, 0, RATE // 3)
    save("atgm_hit", x, 0.98)


def era():
    n = int(RATE * 1.8)
    t = np.arange(n) / RATE
    crack = noise(n, 1500, 12000) * np.exp(-t / 0.012) * 3.5
    thud = np.sin(2 * np.pi * np.cumsum(45 + 130 * np.exp(-t / 0.05)) / RATE) * np.exp(-t / 0.16) * 3.5
    body = noise(n, 80, 1400) * np.exp(-t / 0.13) * 2
    x = crack + thud + body
    # steel plates ringing, then falling pieces
    for hz, amp in ((523, 0.5), (1187, 0.35), (2210, 0.2), (3360, 0.12)):
        x += amp * np.sin(2 * np.pi * hz * t) * np.exp(-t / 0.22)
    for start in rng.uniform(0.25, 1.3, 14):
        i = int(start * RATE)
        k = np.arange(n - i) / RATE
        x[i:] += rng.uniform(0.08, 0.25) * np.sin(2 * np.pi * rng.uniform(1500, 5200) * k) * np.exp(-k / 0.015)
    x[-RATE // 5:] *= np.linspace(1, 0, RATE // 5)
    save("era_blast", x, 0.98)


launch()
motor()
hit()
era()
