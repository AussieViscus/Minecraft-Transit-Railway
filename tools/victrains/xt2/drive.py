"""Interpolated X'Trapolis 2.0 traction tables. Speeds in km/h, frequency in Hz.

The short transitions follow the changes of pulse ratio in the induction
and platform recordings. These are simulated parameters, not Alstom data.
"""

from traction.curves import Layer, curve

# The harmonics of motor electrical frequency that are audible in each
# synchronous section. The base is chosen for OpenAL's 0.5–2 playback range.
ORDERS = {
    "pulse21": (32, ((19, 0.82), (23, 0.91), (41, 0.69), (43, 0.54), (17, 0.23), (25, 0.19), (6, 0.22), (12, 0.18))),
    "pulse15": (48, ((13, 0.91), (17, 1), (29, 0.55), (31, 0.63), (11, 0.23), (23, 0.11), (6, 0.26))),
    "pulse9": (60, ((7, 0.44), (11, 1), (17, 0.83), (19, 0.73), (23, 0.28), (35, 0.15), (6, 0.22))),
    "pulse7": (78, ((5, 0.46), (7, 0.53), (11, 0.88), (13, 0.74), (17, 0.47), (19, 0.18), (6, 0.17))),
    "pulse3": (113, ((5, 1), (7, 0.84), (11, 0.37), (13, 0.28), (17, 0.18), (19, 0.14), (6, 0.13))),
}


def layers(trailer=False):
    result = []

    def add(key, power, coast=None, brake=None, pitch=1, regen=None):
        result.append(
            Layer(
                key,
                (power, power if coast is None else coast, power if brake is None else brake),
                (pitch, pitch, pitch if regen is None else regen),
            )
        )

    idle = curve(0, 0.269 if trailer else 0.29, 12, 0.138, 40, 0.085, 95, 0.061, 130, 0.057)
    add("idle", idle)
    add(
        "track",
        curve(0, 0, 2, 0.037, 12, 0.119, 36, 0.213, 57, 0.294, 88, 0.337, 130, 0.39, 160, 0.438),
        pitch=curve(0, 0.5, 16, 0.5, 32, 0.665, 59, 1, 90, 1.332, 135, 1.661, 160, 1.745),
    )
    add(
        "wind",
        curve(0, 0, 15, 0, 44, 0.075, 80, 0.142, 123, 0.239, 160, 0.32),
        pitch=curve(0, 0.79, 75, 0.99, 160, 1.22),
    )
    add(
        "shoe",
        0,
        0,
        curve(0, 0, 0.5, 0.064, 2, 0.141, 5, 0.151, 9, 0.089, 17, 0.041, 31, 0),
        pitch=curve(0, 0.983, 4, 1.005, 11, 1.046, 26, 1.073),
    )
    if trailer:
        return result

    add(
        "gear",
        curve(0, 0, 6, 0.085, 18, 0.147, 36, 0.198, 58, 0.212, 84, 0.181, 129, 0.16),
        curve(0, 0, 12, 0.045, 45, 0.119, 80, 0.157, 128, 0.173),
        curve(0, 0, 5, 0.057, 19, 0.143, 43, 0.184, 85, 0.158, 130, 0.134),
        curve(0, 0.5, 16, 0.5, 37, 0.924, 55, 1.28, 86, 1.70, 116, 1.96, 160, 2),
    )

    # A strong 300 Hz line on departure, then the pair about 800 Hz.
    # Regeneration uses the latter down to walking pace. Avoid three
    # equally loud sources beating against each other at very low speed.
    add("launch", curve(0, 0.139, 0.4, 0.181, 3, 0.224, 7.5, 0.283, 8.72, 0.301, 9.03, 0.183, 9.32, 0), 0, 0)
    for sign, suffix in ((1, "up"), (-1, "down")):

        def offset(f, slip, sign=sign):
            return curve(
                0, 1 + sign * max(0.5, slip) / f, 2, 1 + sign * (2.3 + slip) / f, 25, 1 + sign * (28.75 + slip) / f
            )

        factor = 1 if sign > 0 else 0.66
        add(
            "launch_" + suffix,
            curve(0, 0.008, 2, 0.025 * factor, 5, 0.056 * factor, 8.8, 0.084 * factor, 9.32, 0),
            0,
            0,
            offset(300, 1.36),
        )
        add(
            "async_" + suffix,
            curve(
                0,
                0,
                8.64,
                0,
                9.05,
                0.163 * factor,
                9.39,
                0.238 * factor,
                13,
                0.216 * factor,
                19.54,
                0.197 * factor,
                20.12,
                0.129 * factor,
                20.55,
                0,
            ),
            0,
            curve(
                0,
                0.015 * factor,
                0.9,
                0.078 * factor,
                3.2,
                0.138 * factor,
                7.2,
                0.196 * factor,
                16,
                0.219 * factor,
                21.9,
                0.21 * factor,
                22.47,
                0.138 * factor,
                22.99,
                0,
            ),
            offset(800, 1.36),
            offset(800, -1.12),
        )

    add(
        "async_body",
        curve(0, 0, 8.74, 0, 9.32, 0.052, 17, 0.069, 19.94, 0.065, 20.48, 0),
        0,
        curve(0, 0, 1.4, 0.03, 11, 0.064, 22, 0.05, 22.91, 0),
    )

    sections = {
        "pulse21": (
            curve(0, 0, 19.52, 0, 20.08, 0.166, 20.59, 0.221, 26, 0.249, 32, 0.209, 34.03, 0.195, 34.87, 0),
            curve(0, 0, 21.95, 0, 22.59, 0.183, 23, 0.235, 30, 0.207, 36.1, 0.218, 37, 0),
        ),
        "pulse15": (
            curve(0, 0, 33.93, 0, 34.59, 0.187, 35, 0.213, 39, 0.192, 45.4, 0.214, 46.42, 0),
            curve(0, 0, 36, 0, 36.62, 0.169, 37.04, 0.225, 41, 0.212, 47.2, 0.195, 48.54, 0),
        ),
        "pulse9": (
            curve(0, 0, 45.28, 0, 46, 0.179, 46.51, 0.208, 51, 0.171, 58, 0.189, 61.39, 0.204, 63.3, 0),
            curve(0, 0, 47.1, 0, 48, 0.171, 48.62, 0.208, 58, 0.217, 63.82, 0.198, 65.64, 0),
        ),
        "pulse7": (
            curve(0, 0, 61.2, 0, 62.6, 0.181, 63.39, 0.202, 70, 0.177, 74, 0.18, 76.5, 0),
            curve(0, 0, 63.59, 0, 65.48, 0.194, 69, 0.217, 75.91, 0.17, 78.54, 0),
        ),
        "pulse3": (
            curve(0, 0, 73.97, 0, 75.77, 0.15, 76.68, 0.189, 93, 0.166, 119, 0.14, 160, 0.112),
            curve(0, 0, 75.75, 0, 77.64, 0.15, 78.81, 0.195, 105, 0.196, 140, 0.172),
        ),
    }
    for key, (power, brake) in sections.items():
        base, _ = ORDERS[key]

        def rate(slip, base=base):
            return curve((0.5 * base - slip) / 1.15, 0.5, (2 * base - slip) / 1.15, 2)

        add(key, power, 0, brake, rate(1.36), rate(-1.12))
    return result
