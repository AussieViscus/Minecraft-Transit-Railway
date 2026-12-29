"""Saloon doors, pneumatically operated gear, bogies and auxiliaries."""

import numpy as np

from .synthesis import RATE, TAU, Voice, electric_loop, periodic, transient

EARLIER_ELECTRICS = ("comeng", "siemens", "xtrap100")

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
    buzzer += (.092 if family == "vlocity" else .053) * v.band(f + 15, 32)
    neighbour = .19 if family == "vlocity" else .124
    buzzer += neighbour * v.carrier(f - (11 if family == "hcmt" else 18), 2.1, .18)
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
    latch = .73 if family in EARLIER_ELECTRICS else 1
    out += .36 * latch * v.tap(release + .026, 1.55 * pitch, .135, .77)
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
    out += latch * (.89 if opening else 1.18) * v.tap(stop, .87 * pitch, .295, .46)
    body = v.noise((79, 16, 0.85), (161, 52, 1), (420, 165, 0.45), (740, 201, 0.18))
    out += body * 0.37 * v.window(stop, stop + 0.19, 0.013, 0.148)
    out += .47 * latch * v.tap(stop + .052, 1.35 * pitch, .192, 1.12)
    if not opening:
        out += 0.38 * v.tap(3.188, 1.82 * pitch, 0.113, 1.18)
        out += 0.17 * air * valve * v.window(3.03, 3.42, 0.047, 0.235)
    return transient(v, out, -25.2 if opening else -26.7, tail=.132,
                     room=1 if family == "vlocity" else .64)


def pneumatic_release(v, family, key):
    """A short valve movement followed by the air escaping through the pipe."""
    pitch, amount = DOORS[family][6:]
    t = v.t
    apply = key == "apply"
    stop = key == "stop"
    # The rush broadens, then the pipe and the lower return linger after
    # the jet has lost pressure. Keep the air separate from metal impacts.
    attack = .056 if apply else .102
    decay = 5.82 if apply else (2.82 if stop else 2.5)
    if family == "siemens" and stop:
        decay, amount = 2.29, .88
    env = v.window(.022, v.period, attack, .29) * np.exp(-decay * np.maximum(0, t - attack))
    body = v.noise((366 * pitch, 117, .38), (640 * pitch, 196, .71),
                   (1035 * pitch, 216, .47), (1500, 375, .3))
    jet = v.noise((1830, 456, .82), (3140, 727, 1), (4930, 1270, .6), (7100, 1570, .26))
    air = body * v.breath(3.29, .13) + (.21 + .71 * np.exp(-4.16 * t)) * jet
    air *= env
    if family in ("xtrap100", "siemens") and not apply:
        # A second, more distant cylinder bleeds down in the same car.
        later = .213 if family == "xtrap100" else .252
        flow = v.noise((378, 129, .56), (711, 243, 1), (1754, 530, .52), (3602, 904, .29))
        air += .4 * flow * v.window(later, v.period, .116, .32) * np.exp(-3.65 * np.maximum(0, t - later))
    if stop:
        air += .224 * v.tap(.08, .65, .31, .27) + .084 * v.tap(.215, .71, .182, .37)
    if family == "comeng":
        # The contactor bank closes before the main exhaust settles.
        air += .34 * v.tap(.067, .89, .195, .68) + .15 * v.tap(.197, 1.22, .18, .39)
        if key == "start":
            air += .21 * v.tap(.45, .95) + .12 * v.tap(1.12, 1.16)
    level = {"apply": -39.4, "start": -37.6, "stop": -37.35}[key]
    return transient(v, air, level + 4.7 * (amount - .6), tail=.093, room=.57)


def valve(family, key):
    """Air release on departure, brake application, or final stop."""
    duration, pressure, attack = {"start": (1.64, 3.26, 0.052), "apply": (0.93, 6.23, 0.032),
                                  "stop": (1.39, 3.86, 0.081)}[key]
    v = Voice(family + key, duration)
    if family in EARLIER_ELECTRICS:
        return pneumatic_release(v, family, key)
    t = v.t
    pitch = DOORS[family][6]
    amount = DOORS[family][-1]
    if key == "start" and family == "hcmt":
        amount, pressure, attack = .64, 2.43, .069
    valve = v.noise((241 * pitch, 101, 0.59), (567 * pitch, 371, 1),
                    (1466 * pitch, 721, 0.72), (4001, 1880, 0.41), (7620, 2930, 0.164))
    if family == "hcmt" and key in ("start", "stop"):
        # A brief, muffled release under the motor. Leave space around
        # 952.5 Hz and attenuate the sharp high-pressure hiss.
        valve = v.noise((273, 103, .67), (531, 170, .74), (1490, 278, .44),
                        (2290, 486, .31), (3970, 1010, .22), (6610, 1420, .059))
    env = v.window(0.032, duration, attack, 0.32) * np.exp(-pressure * t)
    valve *= env * v.breath(8, 0.26)
    whistle = TAU * pitch * (t * 570 + 86 * (1 - np.exp(-3 * t))) + 0.86 * v.band(21, 15)
    if family != "hcmt" or key == "apply":
        valve += (.096 if family == "vlocity" else .063) * np.sin(whistle) * env
    if family == "vlocity" and key != "apply":
        valve += 0.61 * np.roll(valve, round(0.238 * RATE)) * v.window(0.23, duration, 0.03, 0.25)
    if key == "stop":
        valve += 0.31 * v.tap(0.093, 0.65, 0.34, 0.31) + 0.14 * v.tap(0.215, 0.71, 0.19)
    level = {"apply": -36.6, "start": -32.5, "stop": -32.0}[key]
    if family == "hcmt":
        if key == "start":
            level -= 11.25
            valve += .33 * v.tap(.22, .69, .32, .21)
        elif key == "stop":
            level -= 12.4
    if key == "start" and family == "vlocity":
        level -= 3.5
    release = transient(v, valve, level + 4.7 * (amount - .6))
    if family == "hcmt" and key == "stop":
        # The final two sidebands converge as the clamped carrier dies
        # away. The stop cue is only fired once the train is at rest.
        phase = v.phase(952.5) + .05 * v.band(2, 1.3)
        tail = np.sin(phase) + .068 * np.sin(2 * phase + .16) + .06 * v.band(952.5, 3)
        release = np.roll(release, round(.092 * RATE)) * v.window(.092, duration, .082, .17)
        release += .024 * tail * v.window(0, .7, .083, .49)
    return release


def running(family, key):
    v = Voice(family + key, 6.4 if key == "idle" else 5.6)
    pitch = dict(comeng=0.89, siemens=1.09, xtrap100=1.04, hcmt=0.94, vlocity=0.81)[family]
    # Preserve the low background of an HCMT coasting at speed. The
    # other electric cars have more prominent joints and brake rub.
    suburban = family in EARLIER_ELECTRICS
    loop = electric_loop if suburban else periodic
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
        if suburban:
            flow = v.noise((86, 34, 1), (236, 91, .92), (470, 137, .425),
                           (1390, 376, .142), (4070, 1140, .039))
        return loop(v, (.48 * flow + (.68 if family == "comeng" else .41) * core) * v.breath(.4, .1))
    if key == "shoe":
        modes = {"comeng": [567, 1190, 2011], "siemens": [425, 1527, 3570],
                 "xtrap100": [646, 978, 2990], "hcmt": [306, 921, 2477], "vlocity": [347, 1126, 4570]}
        low, mid, high = modes[family]
        squeal = v.band(low, 8.1) + 0.59 * v.band(mid, 14) + 0.186 * v.band(high, 35)
        squeal *= np.clip(0.64 + 0.8 * v.band(2.8, 2.29), 0, 1) * v.breath(8.5, 0.18)
        scrape = v.noise((180, 92, 0.82), (654, 362, 1), (1943, 860, 0.57), (4661, 2070, 0.35))
        if family == "hcmt":
            # Low disc friction grows as regeneration tails off. Warm
            # rubbing replaces the spray that masked the last motor note.
            rub = v.noise((173, 74, .82), (398, 167, 1), (645, 142, .33),
                          (1495, 316, .22), (2560, 577, .156), (4090, 947, .063))
            return periodic(v, rub * v.breath(1.9, .15) + .087 * squeal)
        if suburban:
            # Keep the distinct disc and tread resonances. Reduce the
            # broadband component that previously buried the last notes.
            rub = v.noise((158, 66, .87), (350, 127, .68), (611, 213, .63),
                          (1480, 363, .3), (2470, 548, .19), (4080, 966, .108))
            rub *= v.breath(1.45, .15) * (1 + .089 * np.sin(v.phase(7.2 * pitch)))
            return electric_loop(v, rub + (.42 if family == "comeng" else .24) * squeal, -20.5)
        return periodic(v, scrape + .29 * squeal)
    # Rail roar contains short paired impacts from the two axles. Pitch
    # follows train speed, so their time separation follows it as well.
    if key == "track":
        quiet = family == "hcmt"
        hf = .26 if quiet else (.56 if suburban else .84)
        roll = v.noise((56, 30, 0.91), (124 * pitch, 66, 1), (260 * pitch, 105, 0.47 if quiet else 0.79),
                       (590, 253, 0.51 * hf), (1530, 680, 0.32 * hf), (4240, 1625, 0.126 * hf))
        roll *= v.breath(1.39, 0.23) * (1 + 0.077 * np.sin(v.phase(6.13 * pitch)))
        for at in [0.39, 1.94, 3.52, 5.02]:
            gain = v.rng.uniform(0.21, 0.56) * (0.53 if quiet else 1)
            roll += gain * (v.tap(at, 0.75 * pitch, 0.14) + 0.81 * v.tap(at + 0.145, pitch, 0.118))
        if suburban:
            # Narrow rail resonances fluctuate with the rolling sound.
            centre = {"comeng": 515, "siemens": 463, "xtrap100": 557}[family]
            ring = v.band(centre, 18) + .34 * v.band(centre * 2.17, 37)
            roll += .122 * ring * v.breath(2.37, .34)
        return loop(v, roll)
    if key == "wind":
        hf = .31 if family == "hcmt" else (.51 if suburban else .88)
        wind = v.noise((105, 65, 1), (236, 115, 0.97), (429, 280, 0.47 if family == "hcmt" else 0.74),
                       (992, 540, 0.52 * hf), (3262, 1787, 0.36 * hf), (6484, 2380, 0.112 * hf))
        return loop(v, wind * v.breath(0.54, 0.196) * v.breath(3.2, 0.083))
    raise KeyError(key)
