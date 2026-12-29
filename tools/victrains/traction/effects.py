"""Saloon doors, pneumatically operated gear, bogies and auxiliaries."""

import numpy as np

from .synthesis import RATE, TAU, Voice, periodic, transient, unit

# Closing sounder centre, cadence, duty, number of short warnings, actuator
# frequency, plug travel, panel resonance and relative valve pressure.
DOORS = {
    "comeng": (1941, 0.250, 0.147, 12, 157, 0, 0.92, 1.0),
    "xtrap100": (2048, 1.043, 0.565, 3, 318, 0, 1.19, 0.62),
    "siemens": (1785, 0.242, 0.137, 13, 223, 0.16, 0.84, 0.49),
    "hcmt": (1897, 0.212, 0.116, 15, 368, 0.28, 1.08, 0.32),
    "vlocity": (1784, 0.503, 0.283, 6, 187, 0.30, 0.77, 0.82),
}


def door(family, opening):
    """Open in 1.6 s. Close warning starts at the top of MTR's 3.2 s cycle."""
    v = Voice(family + ("_open" if opening else "_close"), 2.18 if opening else 3.62)
    t = v.t
    f, cadence, on, count, motor, plug, pitch, air = DOORS[family]
    message = np.zeros_like(t)
    if opening:
        # Continuous opening tone. The slower plug drives release their seals first.
        bands = {"comeng": (0.07, 1.59), "xtrap100": (0.035, 1.57),
                 "siemens": (0.05, 1.66), "hcmt": (0.10, 1.51), "vlocity": (0.07, 1.42)}
        a, b = bands[family]
        message = v.window(a, b, 0.012, 0.04)
    else:
        for n in range(count):
            a = 0.04 + cadence * n
            message += v.window(a, a + on, 0.006, 0.018)
    buzzer = v.carrier(f, 3.1 if family == "comeng" else 1.7, 0.092)
    if family == "comeng":
        # Nearby sounders on the older stock beat slightly out of tune.
        buzzer += 0.33 * v.carrier(1866, 3, 0.1)
    buzzer += 0.092 * v.band(f + 15, 32)
    buzzer += 0.19 * v.carrier(f - (11 if family == "hcmt" else 18), 2.1, 0.18)
    buzzer *= v.breath(3.7, 0.21)
    gain = dict(comeng=0.38, siemens=0.24, xtrap100=0.35, hcmt=0.30, vlocity=0.31)[family]
    out = message * buzzer * gain * (0.58 if opening else 0.72)
    release = 0.045 if opening else 1.45
    start = 0.10 + plug if opening else 1.57
    stop = 1.585 if opening else 3.14 - plug
    if not opening and family in ("hcmt", "vlocity"):
        start = 0.31
    valve = v.noise((620, 330, 0.55), (1750, 850, 0.85), (4560, 2700, 0.56))
    vent = v.window(release, release + 0.61, 0.029, 0.34) * np.exp(-np.maximum(t - release, 0) * 3.8)
    out += valve * vent * air * 0.23
    out += 0.36 * v.tap(release + 0.026, 1.55 * pitch, 0.135, 0.77)
    if plug:
        pos = 0.21 if opening else 3.115
        out += 0.54 * v.tap(pos, 0.89 * pitch, 0.215)
        out += valve * v.window(pos - 0.12, pos + 0.127, 0.03, 0.063) * air * 0.21
    # Roller rumble changes texture as the leaves start to run and settle.
    running = v.window(start - 0.04, stop + 0.055, 0.187, 0.228)
    speed = (0.37 + 0.63 * running) * (1 + 0.034 * np.sin(32 * t) + 0.014 * v.band(8, 7))
    phase = np.cumsum(TAU / RATE * motor * speed)
    actuator = (np.sin(phase) + 0.46 * np.sin(2 * phase) + 0.16 * np.sin(5 * phase))
    roller = v.noise((134, 49, 1), (352, 129, 0.75), (835, 394, 0.36), (1973, 670, 0.18))
    roller *= (1 + 0.13 * np.sin(phase / 11)) * v.breath(3.5, 0.26)
    out += running * (roller * 0.30 + actuator * (0.083 if plug else 0.047))
    if not opening and family in ("hcmt", "vlocity"):
        out *= 1 - 0.24 * v.window(1.59, 2.34, 0.11, 0.09)
    out += 0.35 * v.tap(start + 0.047, 1.11 * pitch, 0.18)
    out += (0.89 if opening else 1.18) * v.tap(stop, 0.87 * pitch, 0.295, 0.46)
    body = v.noise((79, 16, 0.85), (161, 52, 1), (420, 165, 0.45), (740, 201, 0.18))
    out += body * 0.37 * v.window(stop, stop + 0.19, 0.013, 0.148)
    out += 0.47 * v.tap(stop + 0.052, 1.35 * pitch, 0.192, 1.12)
    if not opening:
        out += 0.38 * v.tap(3.188, 1.82 * pitch, 0.113, 1.18)
        out += 0.17 * air * valve * v.window(3.03, 3.42, 0.047, 0.235)
    return transient(v, out, -25.2 if opening else -26.7, tail=0.132)


def valve(family, key):
    """Air release on departure, brake application, or final stop."""
    duration, pressure, attack = {"start": (1.64, 3.26, 0.052), "apply": (0.93, 6.23, 0.032),
                                  "stop": (1.39, 3.86, 0.081)}[key]
    v = Voice(family + key, duration)
    t = v.t
    pitch = DOORS[family][6]
    amount = DOORS[family][-1]
    if key == "start" and family == "hcmt":
        amount, pressure, attack = 1.15, 1.38, 0.10
    if key == "stop" and family == "siemens":
        pressure, amount = 2.71, 0.88
    valve = v.noise((241 * pitch, 101, 0.59), (567 * pitch, 371, 1),
                    (1466 * pitch, 721, 0.72), (4001, 1880, 0.41), (7620, 2930, 0.164))
    env = v.window(0.032, duration, attack, 0.32) * np.exp(-pressure * t)
    valve *= env * v.breath(8, 0.26)
    whistle = TAU * pitch * (t * 570 + 86 * (1 - np.exp(-3 * t))) + 0.86 * v.band(21, 15)
    valve += 0.096 * np.sin(whistle) * env
    if family in ("xtrap100", "vlocity", "siemens") and key != "apply":
        valve += 0.61 * np.roll(valve, round(0.238 * RATE)) * v.window(0.23, duration, 0.03, 0.25)
    if key == "stop":
        valve += 0.31 * v.tap(0.093, 0.65, 0.34, 0.31) + 0.14 * v.tap(0.215, 0.71, 0.19)
    if family == "comeng":
        # Contactor bank closing, followed by two weaker underfloor knocks.
        valve += 0.55 * v.tap(0.083, 0.89, 0.23, 1.06) + 0.24 * v.tap(0.19, 1.22)
        if key == "start":
            valve += 0.28 * v.tap(0.46, 0.95) + 0.16 * v.tap(1.12, 1.16)
    level = {"apply": -36.6, "start": -32.5, "stop": -32.0}[key]
    if key == "start" and family == "vlocity":
        level -= 3.5
    return transient(v, valve, level + 4.7 * (amount - 0.6))


def running(family, key):
    v = Voice(family + key, 6.4 if key == "idle" else 5.6)
    pitch = dict(comeng=0.89, siemens=1.09, xtrap100=1.04, hcmt=0.94, vlocity=0.81)[family]
    if key == "idle":
        fans = {
            "comeng": (38.25, [(1, 0.35), (3, 0.28), (5, 1), (10, 0.5), (15, 0.10)]),
            "xtrap100": (49.75, [(1, 0.46), (2, 0.82), (3, 0.35), (6, 0.39), (9, 0.15)]),
            "siemens": (50.25, [(1, 1), (2, 0.48), (3, 0.51), (6, 0.22), (9, 0.12)]),
            "hcmt": (43.25, [(1, 0.45), (2, 0.61), (3, 1), (6, 0.25), (9, 0.21)]),
            "vlocity": (25.5, [(1, 0.26), (2, 0.18), (3, 1), (5, 0.48), (6, 0.63), (9, 0.24)])
        }
        frequency, harmonics = fans[family]
        flow = v.noise((86, 39, 1), (236, 110, 0.93), (470, 175, 0.53),
                       (1390, 605, 0.21), (4070, 1380, 0.064))
        core = v.shaft(frequency, harmonics, drift=0.005)
        if family == "comeng":
            core += 0.16 * v.carrier(1226, 7, 0.44)
        elif family == "siemens":
            core += 0.091 * v.carrier(754, 6, 0.51)
        return periodic(v, (0.48 * flow + (0.68 if family == "comeng" else 0.41) * core) * v.breath(0.4, 0.1))
    if key == "shoe":
        modes = {"comeng": [567, 1190, 2011], "siemens": [425, 1527, 3570],
                 "xtrap100": [646, 978, 2990], "hcmt": [306, 921, 2477], "vlocity": [347, 1126, 4570]}
        low, mid, high = modes[family]
        squeal = v.band(low, 8.1) + 0.59 * v.band(mid, 14) + 0.186 * v.band(high, 35)
        squeal *= np.clip(0.64 + 0.8 * v.band(2.8, 2.29), 0, 1) * v.breath(8.5, 0.18)
        scrape = v.noise((180, 92, 0.82), (654, 362, 1), (1943, 860, 0.57), (4661, 2070, 0.35))
        return periodic(v, scrape + (0.52 if family == "comeng" else 0.29) * squeal)
    # Rail roar contains short paired impacts from the two axles. Pitch
    # follows train speed, so their time separation follows it as well.
    if key == "track":
        quiet = family == "hcmt"
        hf = 0.43 if quiet else 0.84
        roll = v.noise((56, 30, 0.91), (124 * pitch, 66, 1), (260 * pitch, 105, 0.79),
                       (590, 253, 0.51 * hf), (1530, 680, 0.32 * hf), (4240, 1625, 0.126 * hf))
        roll *= v.breath(1.39, 0.23) * (1 + 0.077 * np.sin(v.phase(6.13 * pitch)))
        for at in [0.39, 1.94, 3.52, 5.02]:
            gain = v.rng.uniform(0.21, 0.56) * (0.53 if quiet else 1)
            roll += gain * (v.tap(at, 0.75 * pitch, 0.14) + 0.81 * v.tap(at + 0.145, pitch, 0.118))
        return periodic(v, roll)
    if key == "wind":
        hf = 0.43 if family == "hcmt" else 0.88
        wind = v.noise((105, 65, 1), (236, 115, 0.97), (429, 280, 0.74),
                       (992, 540, 0.52 * hf), (3262, 1787, 0.36 * hf), (6484, 2380, 0.112 * hf))
        return periodic(v, wind * v.breath(0.54, 0.196) * v.breath(3.2, 0.083))
    raise KeyError(key)
