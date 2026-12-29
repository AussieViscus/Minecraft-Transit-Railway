"""Original, periodic mechanical sound design. All inputs are parameters.
Frequencies are Hz, durations seconds, and amplitudes linear unless marked dB.
There are no samples from recordings or other sound packs in these routines.
"""

from hashlib import sha256

import numpy as np

RATE = 48000
TAU = 2 * np.pi


def rms(x):
    return np.sqrt(np.mean(x * x))


def unit(x):
    return x / max(1e-12, rms(x))


def level(x, db=-17.5):
    # Leave headroom for interpolation, spatial mixing and the Vorbis decoder.
    x = x - np.mean(x)
    return x * min(0.77 / max(1e-12, np.max(abs(x))), 10 ** (db / 20) / max(1e-12, rms(x)))


class Voice:
    """A sound source with a private seed and a circular time base."""

    def __init__(self, key, duration):
        self.rng = np.random.default_rng(int.from_bytes(sha256(key.encode()).digest()[:8], "little"))
        self.n = round(duration * RATE)
        self.t = np.arange(self.n) / RATE
        self.f = np.fft.rfftfreq(self.n, 1 / RATE)
        self.period = duration

    def phase(self, frequency, random=True):
        # Integer cycles guarantee continuous phase across the loop point.
        return TAU * (round(self.period * frequency) * self.t / self.period +
                      (self.rng.random() if random else 0))

    def band(self, centre, width):
        """Resonant noise from a circular Gaussian spectrum."""
        z = self.rng.normal(size=len(self.f)) + 1j * self.rng.normal(size=len(self.f))
        z *= np.exp(-0.5 * np.square((self.f - centre) / width))
        if width > 5:
            z *= 1 - np.exp(-np.square(self.f / min(36, 0.5 * centre)))
        z[0] = 0
        return unit(np.fft.irfft(z, self.n))

    def noise(self, *bands):
        return unit(sum(amplitude * self.band(frequency, width) for frequency, width, amplitude in bands))

    def breath(self, speed=0.75, depth=0.12):
        return 1 + depth * np.tanh(self.band(speed, max(0.25, speed * 0.67)))

    def shaft(self, f, partials, drift=0.003, rough=0.01):
        # Phase jitter is common to the shaft orders. Each order has its
        # own independent amplitude envelope and small resonant skirt.
        phase = self.phase(f) + drift * f / 2 * self.band(0.7, 0.51) + rough * self.band(17, 10)
        out = np.zeros(self.n)
        for order, gain in partials:
            out += gain * np.sin(phase * order + self.rng.random() * TAU) * self.breath(1.7, 0.16)
        return unit(out)

    def carrier(self, f, width, edge=0.25, modulation=0.0, modulation_hz=13):
        """Asynchronous switching carrier plus two independently beating motors."""
        drift = 0.055 * width * self.band(2.1, 1.76)
        flutter = 0.021 * width * self.band(6, 4.5)
        pwm = self.phase(f) + drift + flutter + modulation * np.sin(self.phase(modulation_hz))
        v = np.sin(pwm) + 0.36 * np.sin(self.phase(f + 1.75) - 0.76 * drift + flutter)
        v += 0.17 * np.sin(pwm * 2 + 0.55) + 0.078 * np.sin(pwm * 3 - 0.9)
        # The switching sound couples to the motor casing, not a perfect oscillator.
        return unit((unit(v) + edge * self.band(f, width) +
                     0.28 * edge * self.band(2 * f, width * 2.5)) * self.breath(1.8, 0.17))

    def tap(self, at, pitch=1, length=0.14, clank=0.5):
        """A metal stop exciting a modal panel with a rubber bumper."""
        t = np.maximum(0, self.t - at)
        env = (1 - np.exp(-t * 2300)) * np.exp(-t * 4.8 / length)
        body = sum(g * np.sin(TAU * f * pitch * t) * np.exp(-t * rate) for f, g, rate in (
            (82, 0.63, 5), (131, 1, 7), (221, 0.74, 8), (462, clank, 11),
            (845, clank * 0.74, 19), (1497, clank * 0.37, 26)))
        click = self.rng.standard_normal(self.n)
        click = (click + np.roll(click, 1) + np.roll(click, -1)) / 1.73
        return env * (body + click * clank * np.exp(-t * 94))

    def window(self, start, stop, attack=0.01, release=0.03):
        a = np.clip((self.t - start) / attack, 0, 1)
        b = np.clip((stop - self.t) / release, 0, 1)
        return np.sin(np.pi / 2 * a) ** 2 * np.sin(np.pi / 2 * b) ** 2

    def reflections(self, x, strength=1):
        # Short reflections from a metal saloon or a partly enclosed bogie.
        y = x.copy()
        for seconds, gain in [(0.0037, -0.14), (0.0062, 0.18), (0.0127, 0.13),
                              (0.0186, -0.11), (0.0284, 0.073), (0.044, 0.042), (0.061, -0.026)]:
            y += np.roll(x, round(RATE * seconds)) * gain * strength
        return y


def periodic(v, x, db=-17.5, *, reflections=.75, drive=.38):
    """Choose a naturally quiet loop boundary to minimise codec join noise."""
    x = v.reflections(x, reflections)
    x = np.tanh(drive * unit(x))
    # Prefer low local energy and slow slew. The whole period is retained.
    step = 480
    power = np.mean(np.square(x.reshape(-1, step)), axis=1)
    index = int(np.argmin(power))
    start = index * step
    local = x[start:start + step]
    pivot = int(np.argmin(np.abs(local) + 3 * np.abs(np.gradient(local))))
    return level(np.roll(x, -start - pivot), db)


def electric_loop(v, x, db=-17.5):
    # The inverter and gearbox already have their own harmonics. Give
    # these more headroom in the waveshaper so adjacent tones do not
    # generate a second set of sum and difference frequencies.
    return periodic(v, x, db, reflections=.48, drive=.12)


def transient(v, x, db=-23, tail=0.105, *, room=1):
    # Diffuse late reflections from the saloon after the first distinct
    # echoes. Do a linear convolution so an impact cannot wrap around.
    taps = np.arange(round(RATE * tail * 3.6)) / RATE
    ir = v.rng.normal(size=len(taps)) * np.exp(-taps / tail)
    ir *= np.clip((taps - 0.012) / 0.024, 0, 1)
    ir = ir + 0.68 * np.roll(ir, 1) + 0.33 * np.roll(ir, 2)
    ir /= np.linalg.norm(ir)
    n = 1 << (len(x) + len(ir) - 2).bit_length()
    diffuse = np.fft.irfft(np.fft.rfft(ir, n) * np.fft.rfft(x, n), n)[:v.n]
    sound = v.reflections(x, .74 * room) + diffuse * (.415 * room)
    return level(sound * v.window(0, v.period, .006, .073), db)
