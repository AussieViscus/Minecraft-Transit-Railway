"""Original 48 kHz X'Trapolis 2.0 sound design. No captured audio is used."""

import json
import shutil
from pathlib import Path
from tempfile import TemporaryDirectory

import build_sounds as bve
import numpy as np
from build_overhead import encode
from traction.curves import STATES
from traction.synthesis import (
    RATE,
    TAU,
    Voice,
    electric_loop,
    level,
    periodic,
    rms,
    transient,
)

from .drive import ORDERS, layers
from .stock import BASE

# The whole loop, including reed jitter and jet noise, stays periodic from
# the first possible key-up until release. The two blasts start at the
# calibrated static pitch after a short overpressure chirp.
LOOPS = {"low": "11189:14304", "high": "35064:38304"}


def horn(tone):
    high = tone == "high"
    duration = 0.90 if high else 0.40
    start, end = map(int, LOOPS[tone].split(":"))
    block = Voice("xt2_steady_" + tone, (end - start) / RATE)
    v = Voice("xt2_valve_" + tone, duration + 0.42)
    t = v.t
    f = (45 if high else 25) / block.period
    shapes = (
        [0.84, 1, 0.392, 0.248, 0.284, 0.201, 0.091, 0.052, 0.048]
        if high
        else [1, 0.659, 0.318, 0.386, 0.479, 0.251, 0.204, 0.128, 0.081, 0.094, 0.07, 0.044]
    )

    def repeat(x):
        return np.resize(x, v.n)

    # Air valve opens, diaphragm locks, pitch falls as the pressure bleeds.
    release = np.maximum(t - duration, 0)
    settle = np.maximum(0.124 - t, 0) / 0.124
    phase = TAU * f * (t - (0.00119 if high else 0.00150) * settle**3 - 0.236 * release**2)
    jitter = repeat(0.021 * block.band(27, 15) + 0.0045 * block.band(154, 122))
    unstable = settle**2 + 0.84 * np.clip(release / 0.05, 0, 1)
    phase += jitter + unstable * (0.127 * v.band(51, 29) + 0.013 * v.band(327, 163))
    out = np.zeros_like(t)
    for order, amplitude in enumerate(shapes, 1):
        body = np.sin(order * phase + block.rng.uniform(-np.pi, np.pi))
        body += repeat((0.032 + 0.012 * order) * block.band(order * f, 26 + 7 * order))
        gain = 1 + 0.063 * repeat(block.band(15, 11)) + 0.31 * unstable * v.band(16, 14)
        attack = 0.018 + 0.002 * order
        out += (
            body
            * gain
            * amplitude
            * v.window(0.012, duration + 0.167, attack, 0.098)
            * np.exp(-release * (19 + order * 3))
        )
    # The start and the end have open bandwidth. In the sustain the horn
    # bell colours the air and the pressure valve remains fully open.
    air = repeat(block.noise((790, 330, 0.45), (2070, 950, 1), (3560, 870, 0.84), (5790, 2150, 0.47)))
    rush = v.noise((610, 356, 0.58), (1650, 823, 1), (4210, 1806, 0.67))
    out += 0.064 * air * v.window(0.009, duration + 0.08, 0.019, 0.069)
    out += (
        0.175
        * rush
        * (v.window(0.001, 0.097, 0.011, 0.082) + 0.53 * v.window(duration, duration + 0.183, 0.038, 0.138))
    )
    out += 0.067 * v.tap(0.005, 1.24, 0.079, 0.87) + 0.049 * v.tap(duration + 0.036, 1.15, 0.094, 0.95)
    out = np.tanh(0.62 * out)
    for delay, gain in ((0.0051, 0.098), (0.01025, -0.083), (0.02526, 0.068), (0.0392, 0.055), (0.0565, -0.044)):
        shift = round(delay * RATE)
        out[shift:] += gain * out[:-shift].copy()
    # Late reflections are audible as the valve snaps shut. Key-up can
    # seek across the earlier sustain, so keep the long echo off that part.
    tail = np.zeros_like(t)
    for delay in v.rng.uniform(0.048, 0.335, 43):
        n = round(delay * RATE)
        tail[n:] += out[:-n] * v.rng.normal(0, 0.059) * np.exp(-10 * delay)
    out += tail * v.window(duration - 0.065, v.period, 0.043, 0.11)
    # Remove the offset of the saturated reed only while the valve is
    # open. A constant bias in the silence would click on release.
    out *= v.window(0, v.period, 0.005, 0.086)
    envelope = v.window(0.009, duration + 0.127, 0.035, 0.109)
    out -= out.sum() / envelope.sum() * envelope
    return level(out, 20 * np.log10((0.164 if high else 0.149) * rms(out) / rms(out[t < duration])))


def motor(key):
    v = Voice("xt2_" + key, 5.6)
    if key in ORDERS:
        base, partials = ORDERS[key]
        # Common speed ripple for the orders in one inverter. A quieter
        # second bogie follows independently, very slightly out of step.
        out = v.shaft(base, partials, drift=0.00036, rough=0.0018)
        out += 0.255 * v.shaft(base, partials, drift=0.0013, rough=0.006)
        out += 0.168 * v.noise(*[(base * n, base * n * 0.019, gain) for n, gain in partials])
        return electric_loop(v, out * v.breath(0.72, 0.146))
    if key == "launch":
        out = v.shaft(300, [(1, 1), (2, 0.161), (3, 0.203), (4, 0.152), (5, 0.054)], 0.00053, 0.026)
        out += 0.118 * v.noise((302, 6, 1), (601, 16, 0.46), (908, 42, 0.38), (1201, 30, 0.35))
        return electric_loop(v, out * v.breath(0.8, 0.145))
    if key.startswith(("launch_", "async_")) and key != "async_body":
        low = key.startswith("launch_")
        f = 300 if low else 800
        out = np.sin(v.phase(f) + 0.11 * v.band(2, 1.5) + 0.034 * v.band(9, 4))
        out += 0.151 * np.sin(v.phase(f + 1.2) + 0.29 * v.band(2, 1))
        out += 0.16 * np.sin(v.phase(f * 2)) + 0.129 * v.band(f, 6)
        if low:
            out += 0.26 * np.sin(v.phase(900)) + 0.14 * v.band(1200, 17)
        return electric_loop(v, out * v.breath(1.58, 0.132))
    if key == "async_body":
        out = v.noise((400, 28, 0.65), (782, 23, 0.83), (815, 22, 1), (1200, 67, 0.54), (1597, 39, 0.47))
        return electric_loop(v, out + 0.26 * v.carrier(400, 5, 0.23) + 0.168 * v.carrier(1600, 8, 0.31))
    if key == "gear":
        mesh = v.shaft(17.5, [(4, 0.43), (8, 0.29), (23, 0.67), (24, 0.38), (25, 0.48), (46, 0.23)], 0.003, 0.013)
        rumble = v.noise((86, 23, 0.69), (141, 48, 0.94), (333, 93, 0.85), (542, 111, 0.56), (860, 109, 0.28))
        return electric_loop(v, (0.48 * mesh + rumble) * v.breath(1.51, 0.13))
    raise KeyError(key)


def running(key):
    v = Voice("xt2_" + key, 6.4)
    if key == "idle":
        # The prominent 49.5, 148.5 and 248 Hz fan orders persist on
        # 8605 after the last electrical whine has dropped out.
        fans = v.shaft(49.5, [(1, 0.89), (2, 0.26), (3, 1), (4, 0.17), (5, 0.49), (8, 0.103)], 0.0021, 0.009)
        other = v.shaft(49.9, [(1, 0.39), (2, 0.16), (3, 0.55), (5, 0.84)], 0.002, 0.023)
        air = v.noise(
            (74, 29, 1), (170, 64, 0.9), (323, 153, 0.63), (716, 278, 0.39), (1580, 682, 0.127), (3420, 1623, 0.049)
        )
        return periodic(v, (0.77 * fans + 0.22 * other + air) * v.breath(0.39, 0.089), drive=0.17)
    if key == "wind":
        out = v.noise(
            (61, 38, 0.76),
            (132, 61, 1),
            (251, 132, 0.94),
            (496, 283, 0.45),
            (985, 344, 0.18),
            (2238, 1031, 0.11),
            (4600, 1360, 0.069),
        )
        return periodic(v, out * v.breath(0.71, 0.15) * v.breath(3.17, 0.08))
    if key == "track":
        out = v.noise(
            (62, 29, 1),
            (114, 41, 0.91),
            (182, 69, 0.84),
            (269, 72, 0.62),
            (474, 205, 0.49),
            (1070, 409, 0.149),
            (2090, 798, 0.11),
            (4109, 1300, 0.059),
        )
        out *= v.breath(1.34, 0.22) * (1 + 0.068 * np.sin(v.phase(6.12)))
        out += 0.104 * v.band(478, 19) * v.breath(2.56, 0.38)
        # 2.35 m axle centres at the nominal playback rate (59 km/h).
        for at in (0.43, 1.74, 3.15, 4.69, 5.83):
            out += v.rng.uniform(0.225, 0.515) * (
                v.tap(at, 0.84, 0.124, 0.67) + 0.84 * v.tap(at + 0.143, 0.91, 0.121, 0.5)
            )
        return electric_loop(v, out)
    if key == "shoe":
        out = v.noise((171, 61, 1), (375, 166, 0.78), (727, 209, 0.48), (1585, 310, 0.21), (3517, 716, 0.13))
        modes = v.noise((397, 6, 1), (596, 13, 0.54), (2154, 22, 0.49), (2732, 29, 0.63), (3134, 67, 0.31))
        pinch = np.clip(v.band(1.9, 1.61) * 0.85 + 0.55, 0, 1) * v.breath(8.64, 0.24)
        return electric_loop(v, out * v.breath(2.24, 0.13) + 0.56 * modes * pinch, -20.5)
    raise KeyError(key)


def doors(opening):
    """Match MTR's 1.6 s opening and warning plus 1.6 s closing animation."""
    v = Voice("xt2_opn" if opening else "xt2_cls", 2.16 if opening else 3.62)
    t = v.t
    if opening:
        warning = v.window(0.036, 1.535, 0.026, 0.053)
        buzzer = v.carrier(1881, 2.45, 0.075) + 0.15 * v.carrier(1795, 3.6, 0.119)
    else:
        # Door 4 in the on-board footage has a rapid ~6.1 Hz envelope and
        # a much slower beat. The nearby sounders sit just either side of it.
        warning = np.zeros(v.n)
        for n in range(20):
            a = 0.021 + n * 0.162
            warning += v.window(a, a + 0.123, 0.007, 0.039)
        warning *= 0.82 + 0.16 * np.sin(TAU * 1.037 * t + 0.73)
        buzzer = (
            v.carrier(1906.5, 1.6, 0.074) + 0.35 * v.carrier(1921, 1.82, 0.13) + 0.242 * v.carrier(1938, 2.28, 0.11)
        )
    out = (0.137 if opening else 0.211) * buzzer * warning
    start, stop = (0.139, 1.574) if opening else (1.577, 3.138)
    speed = v.window(start, stop, 0.205, 0.273)
    rotor = np.cumsum(TAU * 343 / RATE * (0.28 + 0.72 * speed) * (1 + 0.023 * v.band(4, 2)))
    slide = v.noise((136, 42, 1), (255, 96, 0.8), (642, 274, 0.38), (1234, 413, 0.21), (2670, 879, 0.11))
    motor = np.sin(rotor) + 0.384 * np.sin(2 * rotor) + 0.091 * np.sin(5 * rotor)
    out += speed * (0.189 * slide * v.breath(3.4, 0.17) + 0.057 * motor)
    vent = v.noise((662, 326, 0.88), (1650, 740, 1), (3621, 1618, 0.57))
    out += 0.083 * vent * v.window(start - 0.118, start + 0.34, 0.037, 0.28)
    out += 0.392 * v.tap(start - 0.067, 1.48, 0.115, 0.87) + 0.317 * v.tap(start + 0.062, 1.07, 0.189, 0.52)
    out += (0.78 if opening else 1.03) * v.tap(stop, 0.801, 0.262, 0.4)
    out += 0.496 * v.tap(stop + 0.041, 1.44, 0.148, 0.92)
    if not opening:
        out += 0.41 * v.tap(stop + 0.082, 1.84, 0.136, 1.22) + 0.102 * vent * v.window(3.086, 3.331, 0.048, 0.17)
    return transient(v, out, -25.87 if opening else -26.48, tail=0.119, room=0.79)


def valve(key):
    duration, rate, db = {"start": (1.48, 2.98, -38.2), "apply": (0.94, 5.73, -39.1), "stop": (1.47, 3.91, -36.9)}[key]
    v = Voice("xt2_" + key, duration)
    env = v.window(0.022, duration, 0.062, 0.338) * np.exp(-rate * v.t)
    breath = v.noise(
        (260, 106, 0.55), (521, 193, 1), (793, 234, 0.63), (1758, 615, 0.45), (3621, 961, 0.33), (5236, 1528, 0.148)
    )
    out = breath * env * v.breath(5.7, 0.167)
    out += 0.217 * v.tap(0.062, 1.09, 0.19, 0.59)
    if key == "stop":
        out += 0.256 * v.tap(0.183, 0.725, 0.296, 0.31)
        out += 0.37 * v.noise((397, 7, 1), (596, 15, 0.61), (2152, 52, 0.37)) * v.window(0, 0.286, 0.024, 0.221)
    elif key == "start":
        out += 0.216 * v.tap(0.176, 0.82, 0.27, 0.58)
        out += 0.193 * v.tap(0.232, 1.46, 0.13, 0.66)
    return transient(v, out, db, 0.105, room=0.61)


def samples(key):
    if key.startswith("horn_"):
        return horn(key[5:])
    if key.startswith("door"):
        return doors(key == "dooropn")
    if key in bve.CUES:
        return valve(key)
    if key in ("idle", "track", "shoe", "wind"):
        return running(key)
    return motor(key)


def build(assets, ffmpeg):
    registry = assets / "sounds.json"
    events = {k: v for k, v in json.loads(registry.read_bytes()).items() if not k.startswith(BASE + "_")}
    with TemporaryDirectory() as temporary:
        for trailer in (False, True):
            base = BASE + ("_tp" if trailer else "")
            folder = Path(temporary) / base
            folder.mkdir()
            bank = layers(trailer)
            (folder / "sound.cfg").write_bytes(bve.cfg("xt2", bank))
            for state in STATES:
                for suffix in ("vol", "freq"):
                    (folder / (state + suffix + ".csv")).write_bytes(bve.table(bank, state, suffix == "vol"))
            keys = [x.key for x in bank] + list(bve.CUES)
            if not trailer:
                # Keep sounds.json identical to the Overhead -> Balance
                # build, which emits the fleet's horns together.
                keys = ["horn_" + k for k in LOOPS] + keys
            for key in keys:
                event = base + "_" + key
                radius = bve.HORNS[key[5:]] if key.startswith("horn_") else bve.audible_distance("xt2", key)
                # Both profiles share the same actual roller, fan and door
                # samples. TP cars run no gearbox or inverter loops.
                events[event] = {"sounds": [{"name": f"mtr:{BASE}/{key}", "attenuation_distance": radius}]}
                if not trailer:
                    pcm = samples(key)
                    stream = bve.vorbis(ffmpeg, pcm)
                    bve.check_ogg(stream, event, key, len(pcm))
                    (folder / (key + ".ogg")).write_bytes(stream)
        shutil.copytree(temporary, assets / "sounds", dirs_exist_ok=True)
    registry.write_bytes(encode(events))
