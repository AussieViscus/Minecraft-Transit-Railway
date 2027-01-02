"""Victoria sound profiles. Gain and playback-rate curves against km/h.
Speed breakpoints are estimates for simulation, not manufacturer tables.
"""

from dataclasses import dataclass

import numpy as np

FLEETS = ("xtrap100", "siemens", "comeng", "hcmt", "vlocity")
STATES = ("power", "coast", "brake")
FADE = dict(comeng=0.13, siemens=0.145, xtrap100=0.105, hcmt=0.12, vlocity=0.22, xt2=0.11)


def curve(*pairs):
    return tuple(zip(pairs[0::2], pairs[1::2]))


def scalar(v):
    return ((0, v),) if np.isscalar(v) else v


def at(points, speed):
    x, y = zip(*scalar(points))
    return np.interp(speed, x, y)


@dataclass
class Layer:
    key: str
    volume: tuple
    pitch: tuple

    def values(self, state, speed):
        index = STATES.index(state)
        return at(self.volume[index], speed), at(self.pitch[index], speed)


def layers(family):
    result = []

    def use(key, power, coast=None, brake=None, pitch=1, coast_pitch=None, brake_pitch=None):
        result.append(Layer(key, (power, power if coast is None else coast, power if brake is None else brake),
                            (pitch, pitch if coast_pitch is None else coast_pitch, pitch if brake_pitch is None else brake_pitch)))

    # Match one car at rest to its 55 km/h powered motor mix. Fade back to
    # the existing auxiliary level by 12 km/h as traction takes over.
    rest, running = dict(xtrap100=(0.400, 0.137), hcmt=(0.363, 0.138), siemens=(0.399, 0.159),
                         comeng=(0.513, 0.232), vlocity=(0.330, 0.206))[family]
    idle = curve(0, rest, 12, running * 0.91, 43, running * 0.56, 105, running * 0.37)
    # The HCMT blends out of coast into a distinct low-speed whine. Keep
    # its existing balance under power and braking, including the first tick.
    loaded = ((0, running), *idle[1:]) if family == "hcmt" else idle
    use("idle", loaded, idle, loaded)
    use("track", curve(0, 0, 1, 0.022, 9, 0.112, 22, 0.186, 45, 0.279, 75, 0.372, 115, 0.421, 160, 0.442),
        pitch=curve(0, 0.50, 22, 0.55, 58, 0.968, 101, 1.35, 161, 1.67))
    use("wind", curve(0, 0, 13, 0, 34, 0.061, 68, 0.14, 108, 0.237, 160, 0.33),
        pitch=curve(0, 0.74, 75, 0.98, 160, 1.22))
    shoe = dict(xtrap100=0.17, hcmt=0.048, siemens=0.185, comeng=0.245, vlocity=0.19)[family]
    use("shoe", 0, 0, curve(0, 0, 0.9, shoe * 0.79, 2, shoe, 8, shoe * 0.82, 17, shoe * 0.43, 32, 0),
        pitch=curve(0, 1.16, 4, 1.03, 13, 0.96, 32, 0.91))
    if family != "vlocity":
        drive = curve(0, 0, 4, 0.146, 13, 0.237, 36, 0.318, 65, 0.30, 115, 0.222)
        if family == "hcmt":
            # Let the gear case come in under the whine on the first
            # application of power. Neither coast nor brake uses this gain.
            drive = curve(0, .072, 1, .129, 4, .181, 9, .223, 13, .258, 18, .282,
                          22, .287, 36, .318, 65, .30, 115, .222)
        use("gear", drive,
            curve(0, 0, 14, 0.063, 53, 0.146, 115, 0.18), curve(0, 0, 7, 0.13, 22, 0.23, 45, 0.29, 110, 0.207),
            curve(0, 0.50, 11, 0.55, 39, 1.03, 71, 1.58, 116, 1.94))
    if family == "comeng":
        # The growl builds over the constant auxiliary motor. Less traction
        # on run-down, with the shoes progressively taking over near rest.
        use("traction_dc", curve(0, 0, 3, 0.077, 11, 0.205, 20, 0.297, 34, 0.351, 52, 0.332, 73, 0.224, 92, 0.086, 110, 0),
            0, 0, curve(0, 0.5, 17, 0.52, 40, 1.0, 62, 1.49, 85, 1.92, 100, 1.98))
        use("brake_dc", 0, 0, curve(0, 0, 4, 0, 12, 0.124, 27, 0.255, 52, 0.279, 89, 0.116, 115, 0.072),
            pitch=curve(0, 0.5, 16, 0.51, 40, 0.94, 87, 1.87, 115, 1.98))
        use("field", curve(0, 0, 24, 0, 43, 0.137, 66, 0.23, 102, 0.266),
            curve(0, 0, 26, 0, 64, 0.048, 115, 0.108), curve(0, 0, 38, 0, 68, 0.137, 115, 0.161),
            curve(0, 0.5, 36, 0.52, 69, 1, 115, 1.61))
    elif family == "xtrap100":
        # ONIX. Initial steady band, rising pair, then lower synchronous
        # pulse ratios. Crossfades occur at different loads on deceleration.
        use("async", curve(0, 0.045, 1, 0.146, 6.6, 0.151, 8.2, 0.105, 10.4, 0),
            0, curve(0, 0, 0.8, 0.042, 3, 0.107, 7, 0.10, 9.5, 0),
            curve(0, 0.986, 6.8, 1.001, 10.4, 1.47))
        use("rise", curve(0, 0, 6.7, 0, 8.1, 0.096, 12, 0.131, 18, 0.156, 24.5, 0.116, 26, 0.011, 27.4, 0),
            0, curve(0, 0, 5, 0, 7, 0.089, 12, 0.153, 20, 0.164, 25, 0.113, 26, 0),
            curve(0, 0.50, 7.4, 0.5, 12, 0.792, 19, 1.226, 26, 1.676),
            brake_pitch=curve(0, 0.50, 6.9, 0.50, 12, 0.847, 25, 1.66))
        use("sync", curve(0, 0, 19, 0, 25.1, 0.043, 26.5, 0.171, 32.8, 0.142, 36, 0.117, 43, 0.028, 46, 0),
            0, curve(0, 0, 18, 0, 24, 0.059, 26, 0.186, 32, 0.151, 41, 0.044, 46, 0),
            curve(0, 0.50, 18, 0.634, 31, 1.016, 36, 1.174, 46, 1.53))
        use("fast", curve(0, 0, 30, 0, 34, 0.10, 40, 0.216, 67, 0.223, 115, 0.165), 0,
            curve(0, 0, 28, 0, 36, 0.09, 42, 0.182, 80, 0.196, 115, 0.165),
            curve(0, 0.50, 32, 0.51, 60, 0.992, 114, 1.82))
    elif family == "siemens":
        # Nearly static high switching tone with a rising mechanical bed.
        use("async", curve(0, 0.023, 0.9, 0.068, 4.4, 0.084, 9, 0.081, 16, 0.059, 25, 0.042, 32, 0.026, 43, 0),
            0, curve(0, 0, 0.95, 0.044, 3, 0.082, 10, 0.104, 22, 0.079, 30, 0.056, 39, 0.013, 42, 0),
            curve(0, 1.001, 13, 0.997, 27, 0.992, 47, 0.978),
            brake_pitch=curve(0, 0.998, 15, 1.003, 27, 1.017, 33, 1.06, 43, 1.37))
        use("sync", curve(0, 0, 5, 0.054, 14, 0.138, 27, 0.20, 40, 0.248, 51, 0.184, 66, 0),
            0, curve(0, 0, 9, 0.075, 19, 0.147, 33, 0.202, 48, 0.19, 68, 0),
            curve(0, 0.50, 13, 0.52, 35, 1.03, 67, 1.879))
        use("fast", curve(0, 0, 36, 0, 50, 0.111, 69, 0.237, 115, 0.174), 0,
            curve(0, 0, 34, 0, 53, 0.12, 74, 0.19, 115, 0.15), curve(0, 0.52, 67, 1, 115, 1.68))
    elif family == "hcmt":
        # The station recordings have a strong line at twice the switching
        # frequency. Two more lines move away from it with electrical speed.
        # Keep the loop rate fixed for the centre and detune only the sides.
        carrier = 952.5
        # Start clearly above idle, then make room for the rising motor
        # orders before switching modes. The final tone only returns below
        # 12 km/h on brake. TractionMix fades it out when the car stops.
        launch = curve(0, .166, .75, .18, 2, .191, 4, .217, 7, .249, 10, .284,
                       13, .311, 16, .341, 18.1, .362, 18.85, .33, 19.42, .174, 19.76, 0)
        finish = curve(0, .17, 1.2, .202, 4, .226, 7, .249, 9.5, .266, 10.95, .27,
                       11.42, .244, 11.8, .136, 12, 0)
        use("async", launch, 0, finish)

        # Direct torque control. A brief jump through 1.23 kHz into a much
        # broader band, drifting lower even as the motor orders rise. Under
        # braking the final dip happens before the return to fixed switching.
        def hz(base, *pairs):
            return tuple((v, f / base) for v, f in curve(*pairs))

        use("scramble",
            curve(0, 0, 18.6, 0, 19.2, .044, 19.68, .079, 20.16, .053, 20.38, .033, 20.91, .091,
                  23.5, .097, 27, .085, 32, .075, 37, .055, 42, .036, 44.75, .026, 45.55, 0),
            0, curve(0, 0, 11.1, 0, 11.7, .054, 12, .072, 18.85, .079, 21, .086, 26, .094,
                     30, .084, 34, .076, 40, .068, 44, .057, 46.1, .044, 46.9, 0),
            hz(1510, 19.2, 1210, 20.04, 1240, 20.44, 1558, 20.95, 1610, 23.7, 1584,
               26.4, 1592, 29.8, 1548, 35, 1483, 42, 1363, 45.6, 1302),
            brake_pitch=hz(1510, 11.2, 1018, 15, 1054, 18.3, 1086, 20.1, 1116, 21.7, 1220, 24.4, 1412,
                           27.8, 1518, 30.0, 1443, 30.8, 1396, 32, 1526, 37, 1499,
                           42.6, 1422, 45.8, 1410, 46.9, 1570))
        use("sideband", curve(0, 0, 18.3, 0, 19.55, .051, 20.4, .059, 25, .061, 34, .041, 45.5, 0),
            0, curve(0, 0, 11.1, 0, 11.75, .051, 12.2, .061, 18.94, .068, 23, .064, 31, .04, 46.9, 0),
            hz(819, 19, 859, 24, 848, 33, 785, 39, 757, 46, 729),
            brake_pitch=hz(819, 11.1, 882, 18, 858, 24, 841, 32, 796, 42, 748, 47, 739))

        # Electrical frequency is estimated from the changing orders at the
        # switch points. Allow a small slip in opposite directions under load.
        def motor_rate(base, slip):
            return curve((.5 * base - slip) / 1.11, .5, (2 * base - slip) / 1.11, 2)

        # Let the lower motor orders build gradually under power. On
        # approach, taper pitch towards the minimum rate over the last
        # part of the sweep so it keeps descending down to the handoff.
        use("sync", curve(0, 0, 2, .036, 7, .069, 13, .099, 17, .122, 19.62, .142, 21, .151, 26, .135, 32, .115,
                          40, .12, 44.45, .128, 45.18, .09, 45.68, 0),
            0, curve(0, 0, 10.94, 0, 11.77, .074, 12.17, .093, 18.95, .097, 22, .121, 32, .109, 43.2, .107,
                     46.02, .098, 46.81, 0),
            motor_rate(34, 1.15),
            brake_pitch=curve(11.1, .5, 19, (1.11 * 19 - 1.24) / 34, (68 + 1.24) / 1.11, 2))
        use("fast", curve(0, 0, 55, 0, 59, .039, 62.2, .078, 64.8, .145,
                          67, .155, 75, .132, 86, .175, 130, .148),
            0, curve(0, 0, 54, 0, 59, .064, 64, .15, 67, .19453846153846, 91, .197, 130, .181),
            motor_rate(90, 1.15), brake_pitch=motor_rate(90, -1.24))

        # Index 10 is still gated by the train's ATO clock. The central
        # line changes register at the pulse transitions. The abrupt
        # drops are safe here as a change of target cancels a pickup.
        use("hold", curve(0, .122, 20, .184, 43, .209, 57, .241, 63.9, .262,
                          64, .43, 80, .462, 90, .473, 120, .414),
            0, 0, hz(540, 0, 952.5, 19.45, 952.5, 19.5, 858, 44.9, 732,
                     45, 907, 49.45, 996, 49.5, 666, 63.9, 857, 64, 429, 80, 536, 160, 1069))

        for key, sign in (("async_up", 1), ("async_down", -1)):
            def split(table, gains):
                return tuple((v, g * k) for (v, g), k in zip(table, gains, strict=True))

            up = sign > 0
            # Keep the pair soft where the three lines almost coincide.
            # Strong unison voices cause deep cancellations at low speed.
            use(key, split(launch, (.03, .056, .093, .145, .24, .31, .36, .42, .465, .48, .48, 0) if up else
                           (.02, .04, .07, .105, .16, .22, .27, .315, .36, .37, .37, 0)),
                0, split(finish, (.03, .055, .12, .18, .244, .276, .285, .285, 0) if up else
                         (.02, .04, .08, .138, .183, .207, .215, .215, 0)),
                hz(carrier, 0, carrier + sign * 1.35, 19.72, carrier + sign * 22.4),
                brake_pitch=hz(carrier, 0, carrier + sign * .45, 5, carrier + sign * 4.86,
                               18.91, carrier + sign * 19.1))

        use("pulse9", curve(0, 0, 44.4, 0, 45.1, .111, 45.68, .16, 49, .165,
                            52.4, .149, 53.35, .116, 54.02, 0),
            0, curve(0, 0, 45.9, 0, 46.8, .147, 51, .151, 56.7, .137, 57.9, 0),
            motor_rate(52, 1.15), brake_pitch=motor_rate(52, -1.24))
        use("pulse5", curve(0, 0, 52.7, 0, 53.42, .105, 54.06, .13, 58, .129,
                            61.92, .115, 63.6, .052, 66.2, 0),
            0, curve(0, 0, 56.66, 0, 57.92, .128, 61.82, .124, 64.78, .091, 67, 0),
            motor_rate(64, 1.15), brake_pitch=motor_rate(64, -1.24))

    elif family == "vlocity":
        # Rolling off the hydraulic converter into two coupling ranges.
        # A separate unloaded bank lets the engine fall back as power eases.
        use("idle_diesel", curve(0, 0.548, 1.4, 0.398, 4, 0.08, 8, 0),
            curve(0, 0.548, 9, 0.297, 25, 0.141, 48, 0.044, 86, 0),
            curve(0, 0.548, 9, 0.305, 22, 0.11, 42, 0.041, 61, 0),
            curve(0, 1, 3, 1.41, 9, 1.63),
            coast_pitch=curve(0, 1, 13, 1.112, 44, 1.26), brake_pitch=curve(0, 1, 15, 1.075, 52, 1.214))
        use("converter", curve(0, 0.054, 1.7, 0.298, 4, 0.43, 9, 0.482, 15, 0.433, 20, 0.335, 24, 0.132, 32, 0),
            0, 0, curve(0, 0.543, 1, 0.673, 4, 0.931, 8, 0.999, 14, 1.084, 21, 1.16, 26, 1.372, 32, 1.416))
        use("diesel", curve(0, 0, 11, 0, 20, 0.232, 25, 0.426, 32, 0.51, 56, 0.534, 61.5, 0.473,
                            64, 0.273, 67, 0.482, 99, 0.525, 104, 0.30, 108, 0.462, 153, 0.487, 160, 0.427),
            0, 0, curve(0, 0.708, 13, 0.82, 20, 0.886, 26, 1.033, 31, 1.074, 52, 1.076, 61, 1.077,
                        62.2, 1.058, 64.5, 0.755, 66, 0.748, 96, 1.033, 102, 1.076,
                        103.1, 1.045, 105.8, 0.772, 109, 0.783, 152, 1.031, 160, 1.077))
        use("overrun", 0, curve(0, 0, 4, 0.016, 15, 0.098, 34, 0.248, 70, 0.297, 160, 0.263),
            curve(0, 0, 10, 0.051, 27, 0.201, 50, 0.247, 140, 0.19),
            curve(0, 0.668, 19, 0.81, 47, 0.98, 90, 1.113, 160, 1.233))
        use("turbo", curve(0, 0, 4, 0.04, 12, 0.136, 31, 0.218, 54, 0.217, 64, 0.129, 95, 0.223, 106, 0.14, 150, 0.248),
            0, 0, curve(0, 0.51, 12, 0.731, 32, 1.033, 61, 1.085, 65, 0.88, 101, 1.123, 106, 0.891, 160, 1.152))
        use("retarder", 0, 0, curve(0, 0, 7, 0.037, 29, 0.184, 61, 0.229, 128, 0.231),
            curve(0, 0.50, 59, 0.957, 101, 1.38, 160, 1.88))
    else:
        raise KeyError(family)
    return result
