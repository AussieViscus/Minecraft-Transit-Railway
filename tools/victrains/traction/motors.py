"""Traction timbres for the four electric fleets and the diesel hydraulic."""

import numpy as np

from .synthesis import Voice, electric_loop, periodic, unit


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


def hcmt_inverter(key):
    """Independent playback clocks for the swells either side of 952.5 Hz.

    Use a common electrical order within each running mode, with a quieter
    second axle and a diffuse motor-case component. These are oscillators,
    synthesized without samples from reference recordings.
    """
    v = Voice("hcmt." + key, 5.6)
    if key in ("async", "async_up", "async_down"):
        centre = key == "async"
        # The first strong acoustic peak is the second switching harmonic.
        # Keeping the low carrier faint avoids a synthetic two-octave whistle.
        f = 952.5
        phi = v.phase(f) + .163 * v.band(1.4, 1.07) + .032 * v.band(4.8, 2.2)
        body = np.sin(phi) * v.breath(.88, .102)
        body += .119 * np.sin(v.phase(f + (1.5 if centre else -1.25)) + .18 * v.band(2, 1))
        body += .068 * np.sin(v.phase(f - 3.4) + .3 * v.band(3, 2))
        body += .072 * np.sin(2 * phi + .42) + .122 * np.sin(v.phase(f / 2))
        # Keep a small amount of axle movement close to the main tone.
        # Most of the audible spread is supplied by the two speed curves.
        halo = v.noise((f, 3.3, 1), (f, 11, .18), (2 * f, 10, .06), (f / 2, 8, .24))
        shell = v.noise((292, 66, .95), (423, 89, .71), (630, 111, .43),
                        (1290, 188, .14), (2230, 335, .075))
        resonance = unit(body) + (.189 if centre else .48) * halo * v.breath(1.4, .13)
        # A quiet return from the windings follows the carrier. It
        # supplies upper detail without an octave-wide layer of hiss.
        winding = v.noise((2 * f, 56, .86), (2.5 * f, 84, .62), (3 * f, 107, .31))
        return electric_loop(v, resonance + .159 * shell + .043 * winding)

    if key in ("scramble", "sideband"):
        # Let the moving peaks carry this band, with a soft resonance
        # around the centre and only a little sound from the casing.
        f, width = (1510, 33) if key == "scramble" else (819, 19)
        x = np.zeros(v.n)
        for offset, gain in ((0, 1), (-.37, .82), (.56, .7), (-.86, .49), (1.37, .39)):
            phi = v.phase(f + offset * width) + .84 * v.band(5.7, 4.4) + .255 * v.band(13, 7)
            x += gain * np.sin(phi) * v.breath(2.5, .21)
        skirt = v.noise((f, width, 1), (f, width * 2.1, .59), (f * .75, 54, .31))
        case = v.noise((260, 63, .71), (405, 107, .89), (681, 142, .49),
                       (1080, 222, .41), (2140, 465, .3), (3875, 940, .15))
        upper = v.noise((1.54 * f, 2.3 * width, .82), (2 * f, 2.8 * width, 1),
                        (2.5 * f, 4.7 * width, .54))
        sweep = (unit(x) + 1.15 * skirt) * v.breath(1.45, .14)
        return electric_loop(v, sweep + .664 * case + .216 * upper)

    if key == "hold":
        # Inside the carriage the powerful electrical lines couple to the
        # floor. The audible response has a much softer top end than the
        # magnetic pickup. Keep a narrow centre framed by two nearby motors.
        f = 540
        phi = v.phase(f) + .18 * v.band(1.1, .73) + .08 * v.band(4, 3)
        tone = np.sin(phi) * v.breath(.85, .21)
        tone += .235 * np.sin(v.phase(f + 1.25) + .19 * v.band(1.4, .86))
        tone += .142 * np.sin(v.phase(f - 2.1) + .29 * v.band(2.4, 1.47))
        tone += .056 * np.sin(2 * phi + .34) + .078 * np.sin(v.phase(1.5 * f))
        motion = v.noise((f, 5, 1), (f, 14, .40), (f - 22, 4, .15), (f + 21, 4, .13))
        motor = v.shaft(f / 6, [(1, .81), (2, .67), (3, .54), (4, .39), (5, .31),
                               (7, .12), (8, .07), (9, .065)], .0018, .005)
        floor = v.noise((78, 32, .97), (157, 62, 1), (260, 93, .89), (408, 105, .35))
        pickup = unit(tone) + .204 * motion + .76 * motor + .886 * floor * v.breath(1.27, .14)
        return electric_loop(v, pickup, db=-16.35)

    if key == "fast":
        # The strongest airborne order halves after the 5-to-3 pulse
        # transition. Follow the common shaft rate during drive and regen.
        phase = v.phase(90) + .09 * v.band(1.6, .89) + .023 * v.band(7, 4)
        order = np.sin(6 * phase) + .092 * np.sin(12 * phase)
        order += .32 * np.sin(v.phase(537.5) + .53 * v.band(2, 1.5))
        case = v.noise((93, 33, .84), (210, 93, .94), (423, 112, .49),
                       (540, 10, .63), (854, 217, .2), (1327, 530, .17))
        shaft = v.shaft(90, [(1, 1), (2, .43), (4, .26), (5, .33), (7, .24),
                             (9, .08), (11, .12), (13, .12), (17, .11)], .0021, .009)
        return electric_loop(v, 1.16 * unit(order) * v.breath(1.7, .14) + .97 * shaft + .946 * case)

    f, partials = {
        "sync": (34, [(5, .24), (7, .13), (11, 1), (12, .34), (13, .71),
                      (17, .54), (18, .21), (19, .45), (23, .16), (25, .18)]),
        "pulse9": (52, [(5, .29), (6, .47), (7, .26), (11, .54), (12, .47), (13, .26),
                        (17, .66), (18, 1), (19, .52), (24, .33), (29, .18)]),
        "pulse5": (64, [(5, .55), (6, .8), (7, .41), (11, .27), (12, 1), (13, .47),
                        (17, .28), (18, .38), (19, .19), (24, .25)])
    }[key]
    first = v.shaft(f, partials, .0022, .006)
    second = v.shaft(f * .991, partials, .0033, .009)
    case = v.noise(*[(f * k, f * k * .024, gain) for k, gain in partials])
    frame = v.noise((220, 68, .86), (543, 158, .74), (1210, 305, .38),
                    (2511, 426, .38), (3840, 638, .2))
    # The case also responds at higher multiples of the motor orders.
    # Spread the resonances a little so the top end follows the sweep.
    upper = v.noise(*[(3 * f * k, f * k * .038, gain) for k, gain in partials if k >= 11])
    return electric_loop(v, first + .48 * second + .85 * case + .53 * frame + .138 * upper)


def motor(family, key):
    if family == "hcmt" and key in ("async", "async_up", "async_down", "scramble", "sideband", "sync", "pulse9", "pulse5", "fast", "hold"):
        return hcmt_inverter(key)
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
        if family == "hcmt":
            rumble = v.noise((f * 2, 25, 1), (136, 59, .86), (296, 97, .36), (532, 166, .2))
            return periodic(v, rumble + .205 * whine)
        # Resolve the meshing gears above the bogie rumble. A small
        # ripple at shaft speed gives the teeth a shared pulse.
        rumble = v.noise((f * 2, 22, 1), (172, 70, .96), (330, 78, .61), (575, 113, .26))
        teeth = v.shaft(f, [(20, .43), (21, .85), (22, .41), (42, .18)], .0016, .003)
        return electric_loop(v, rumble + .54 * whine + .071 * teeth)
    if key in ("traction_dc", "brake_dc"):
        # DC motor and gearbox orders. No PWM carrier on a Comeng.
        h = [(1, 0.36), (3, 0.31), (5, 0.81), (10, 1), (11, 0.27), (15, 0.18), (20, 0.09)]
        a = v.shaft(49.8, h, drift=.0023, rough=.008)
        b = v.shaft(50.5, h, drift=.0032, rough=.009)
        field = v.noise((86, 32, .92), (238, 71, .65), (459, 91, .57), (665, 166, .41))
        # The commutator adds a softer, higher order to the DC growl.
        brush = v.shaft(49.8, [(21, .29), (22, .67), (23, .27), (44, .11)], .0018, .004)
        if key == "brake_dc":
            a += .56 * v.band(553, 25)
        return electric_loop(v, .95 * a + .49 * b + .51 * field + .098 * brush)
    if key == "field":
        return electric_loop(v, .64 * v.shaft(75, [(3, .91), (7, .65), (14, 1), (17, .31), (21, .32)],
                                               drift=.0024, rough=.005) +
                             v.noise((242, 64, 1), (530, 74, .81), (1072, 100, .62)))
    if key == "async":
        if family == "siemens":
            # Keep the Nexas plateau and its lower companion distinct.
            x = v.carrier(1510, 4.5, .185, .16, 18)
            x += .32 * v.carrier(755, 7, .29, .25, 26)
            x += .107 * v.band(2265, 12) + .162 * v.band(1500, 57)
        else:
            x = v.carrier(302, 3.1, .154, .18, 9)
            x += .34 * v.carrier(606, 8, .31, .26, 17) + .094 * v.band(921, 16)
        return electric_loop(v, x + .172 * v.band(256, 62))
    if key == "rise":
        # X'Trapolis has a prominent pair of rising bands at low speed.
        x = v.carrier(666, 4.7, .219, .2, 21) + .35 * v.carrier(711, 6, .247, .18, 23)
        return electric_loop(v, x + .404 * v.band(327, 8.5) + .326 * v.band(172, 67))
    if key == "sync":
        f, h = {
            "siemens": (53.5, [(1, 1), (5, 0.40), (7, 0.54), (11, 0.29), (17, 0.25), (29, 0.17)]),
            "xtrap100": (43.25, [(1, 0.41), (5, 0.47), (7, 0.29), (11, 0.62), (13, 0.33), (17, 1), (19, 0.32)]),
        }[family]
        return electric_loop(v, v.shaft(f, h, .0021, .004) + .364 * v.shaft(f - .67, h, .0033, .007)
                             + .458 * v.band(213, 85))
    if key == "fast":
        h = [(1, 1), (2, 0.33), (5, 0.78), (7, 0.41), (11, 0.27), (13, 0.16)]
        return electric_loop(v, v.shaft(85, h, .0026, .006) + .36 * v.shaft(86.25, h, .0024, .007) +
                             .52 * v.noise((112, 41, .82), (248, 76, 1), (486, 121, .73)))
    raise KeyError(key)
