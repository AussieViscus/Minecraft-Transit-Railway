"""Traction timbres for the four electric fleets and the diesel hydraulic."""

import numpy as np

from .synthesis import Voice, periodic, unit


def diesel(key):
    """Six cylinders, four strokes. Three firings per crank revolution."""
    v = Voice("vlocity_" + key, 4.8)
    firing, load = {"idle_diesel": (38.75, 0.28), "converter": (74, 0.91),
                    "diesel": (97.5, 1.0), "overrun": (63.75, 0.47)}[key]
    # The complete firing cycle is two revolutions. Give each cylinder its
    # own pulse weight and ignition jitter. All six share the shaft speed.
    cycle = v.phase(firing / 6)
    cycle += 0.017 * v.band(1.1, 0.92) + 0.0036 * v.band(9, 7.3)
    pulses = np.zeros_like(cycle)
    for i in range(6):
        a = (cycle - np.pi * i / 3 - v.rng.uniform(-0.026, 0.026)) % (2 * np.pi)
        pulse = np.exp(-a * (6.1 + 2.7 * load)) * (1 - np.exp(-a * 74))
        pulses += v.rng.uniform(0.79, 1.23) * pulse
    pulses = unit(pulses - pulses.mean())
    # The exhaust and casing suppress the very low idle fundamental.
    # The 2nd and 4th firing orders and cooling fan carry through the floor.
    idle = key == "idle_diesel"
    exhaust = (0.29 if idle else 0.81) * np.sin(6 * cycle) + (1.11 - load * 0.34) * np.sin(12 * cycle + 0.81)
    exhaust += 0.57 * np.sin(18 * cycle - 0.19) + (0.89 if idle else 0.24) * np.sin(24 * cycle - 0.76)
    exhaust += 0.14 * np.sin(3 * cycle + 0.47) + 0.18 * np.cos(9 * cycle)
    block = v.noise((firing, 7, 0.5 if idle else 0.84), (2 * firing, 12, 0.94), (262, 78, 0.88),
                    (475, 200, 0.49), (935, 376, 0.22))
    clatter = v.noise((557, 380, 1), (1146, 763, 0.69), (3170, 1370, 0.38))
    out = 0.91 * unit(exhaust) + load * 0.32 * pulses + 0.53 * block
    out += clatter * (0.29 + (0.095 + 0.039 * load) * pulses)
    out += 0.123 * v.noise((1700, 480, 1), (3020, 940, 0.54)) * v.breath(3.2, 0.13)
    out += 0.174 * v.shaft(firing / 3, [(4, 0.48), (8, 1), (13, 0.25), (19, 0.13)])
    return periodic(v, out * v.breath(0.69, 0.13))


def motor(family, key):
    if key in ("idle_diesel", "converter", "diesel", "overrun"):
        return diesel(key)
    v = Voice(family + key, 4.8)
    if key == "turbo":
        flow = v.noise((324, 167, 1), (993, 385, 0.74), (2280, 1331, 0.54), (6021, 2100, 0.22))
        return periodic(v, (flow + 0.24 * v.band(811, 23) + 0.142 * v.carrier(1639, 33, 0.79)) * v.breath())
    if key == "retarder":
        rumble = v.noise((106, 44, 1), (252, 105, 0.74), (646, 195, 0.37))
        return periodic(v, rumble + 0.42 * v.shaft(41, [(4, 1), (8, 0.53), (12, 0.28), (21, 0.12)]))
    if key == "gear":
        # Meshing gears, case vibration and an octave-wide band of rail hum.
        f = dict(hcmt=32.75, comeng=31.5, xtrap100=35.25, siemens=29.25)[family]
        whine = v.shaft(f, [(2, 0.53), (3, 0.61), (6, 0.78), (11, 0.69), (17, 0.24), (22, 0.10)])
        rumble = v.noise((f * 2, 24, 1), (172, 81, 0.97), (330, 95, 0.64), (575, 151, 0.36))
        return periodic(v, rumble + (0.245 if family == 'hcmt' else 0.48) * whine)
    if key in ("traction_dc", "brake_dc"):
        # DC motor and gearbox orders. No PWM carrier on a Comeng.
        h = [(1, 0.36), (3, 0.31), (5, 0.81), (10, 1), (11, 0.27), (15, 0.18), (20, 0.09)]
        a = v.shaft(49.8, h, drift=0.003, rough=0.015)
        b = v.shaft(50.5, h, drift=0.004, rough=0.019)
        field = v.noise((86, 53, 0.92), (238, 89, 0.65), (459, 105, 0.57), (665, 226, 0.41))
        if key == "brake_dc":
            a += 0.72 * v.band(553, 36)
        return periodic(v, 0.95 * a + 0.53 * b + 0.65 * field)
    if key == "field":
        return periodic(v, 0.6 * v.shaft(75, [(3, 0.91), (7, 0.65), (14, 1), (17, 0.31), (21, 0.32)]) +
                        v.noise((242, 82, 1), (530, 93, 0.86), (1072, 123, 0.72)))
    if key == "async":
        if family == "siemens":
            # Narrow 1.51 kHz plateau and the much softer lower sideband.
            x = v.carrier(1510, 7.5, 0.34, 0.24, 18)
            x += 0.31 * v.carrier(755, 14, 0.56, 0.43, 26)
            x += 0.17 * v.band(2265, 19) + 0.25 * v.band(1500, 97)
        elif family == "hcmt":
            x = v.carrier(952, 6, 0.21, 0.32, 18)
            x += 0.26 * v.carrier(1907, 11, 0.42, 0.26, 22)
            x += 0.18 * v.band(478, 15)
        else:
            x = v.carrier(302, 4.6, 0.24, 0.24, 9)
            x += 0.35 * v.carrier(606, 16, 0.66, 0.38, 17) + 0.12 * v.band(921, 24)
        return periodic(v, x + 0.23 * v.band(256, 85))
    if key == "scramble":
        # Spread-spectrum section of the HCMT run-up / regenerative run-down.
        x = v.band(1510, 53) + 0.52 * v.band(1574, 107) + 0.31 * v.band(772, 41)
        x += 0.45 * v.carrier(1524, 33, 1.49, 1.45, 27)
        return periodic(v, x * v.breath(8, 0.21) + 0.38 * v.band(381, 136))
    if key == "sideband":
        return periodic(v, 0.79 * v.carrier(819, 11, 0.42, 0.51, 17) +
                        0.44 * v.band(829, 83) + 0.31 * v.band(304, 122))
    if key == "rise":
        # X'Trapolis has a prominent pair of rising bands at low speed.
        x = v.carrier(666, 8, 0.34, 0.27, 21) + 0.35 * v.carrier(711, 11, 0.39, 0.28, 23)
        return periodic(v, x + 0.48 * v.band(327, 11) + 0.44 * v.band(172, 81))
    if key == "sync":
        f, h = {
            "siemens": (53.5, [(1, 1), (5, 0.40), (7, 0.54), (11, 0.29), (17, 0.25), (29, 0.17)]),
            "xtrap100": (43.25, [(1, 0.41), (5, 0.47), (7, 0.29), (11, 0.62), (13, 0.33), (17, 1), (19, 0.32)]),
            "hcmt": (54.5, [(1, 0.27), (5, 0.39), (7, 0.34), (11, 0.72), (13, 0.42), (17, 1), (19, 0.38), (25, 0.27)])
        }[family]
        return periodic(v, v.shaft(f, h) + 0.44 * v.shaft(f - 0.67, h, 0.005) + 0.55 * v.band(213, 107))
    if key == "hold" and family == "hcmt":
        # Narrow, gently beating correction heard above the wheel noise.
        # Playback pitch follows the current speed and the pickup envelope.
        tone = v.carrier(545, 4.6, 0.148, 0.11, 8.4) + 0.151 * v.carrier(273, 6, 0.4)
        skirt = v.noise((545, 8, 1), (273, 15, 0.58), (230, 64, 0.64))
        return periodic(v, tone * v.breath(1.3, 0.145) + 0.27 * skirt)
    if key == "fast":
        h = [(1, 1), (2, 0.33), (5, 0.78), (7, 0.41), (11, 0.27), (13, 0.16)]
        if family == "hcmt":
            h += [(13, 0.59), (17, 0.33)]
        return periodic(v, v.shaft(85, h, 0.0034, 0.017) + 0.42 * v.shaft(86.25, h) +
                        0.61 * v.noise((112, 45, 0.82), (248, 91, 1), (486, 176, 0.79)))
    raise KeyError(key)
