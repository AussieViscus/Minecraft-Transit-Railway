"""Ribbed roof, cab and saloon HVAC, grids, jumper cables and raised collectors."""

from itertools import pairwise

from hcmt.mesh import Mesh, X, Y, Z, scale
from metro.geometry import circle
from metro.roof import pan

from .nose import SHOULDER
from .stock import CROWN as R
from .stock import EQUIPMENT as H
from .stock import STOCK

TOP = scale(Z, -1)
HALF = [(x, y) for y, x in SHOULDER if y >= 3.547]
PROFILE = [(-x, y) for x, y in HALF] + HALF[::-1]


def section(m, c, car):
    m.group = "shell"
    a, b = car.rear, car.front
    for (x, y), (x2, y2) in pairwise(PROFILE):
        verts = [(x, y, a), (x, y, b), (x2, y2, b), (x2, y2, a)]
        colour = "roof_ribs" if x < 0 < x2 else "bluecap" if min(y, y2) < 3.61 else "polish"
        m.face(c[colour], verts, [(0.5 + u / 3, (w - a) / (b - a)) for u, v, w in verts])
    for s in (-1, 1):
        x = 1.271 * s
        m.box(c["top"], (x, R + 0.036, (a + b) / 2), (0.063, 0.135, b - a))
        m.box(c["bar"], (x, R + 0.102, (a + b) / 2), (0.195, 0.017, b - a))
        m.pipe(c["under"], [(s * 1.131, R + 0.016, a), (s * 1.131, R + 0.016, b)], 0.021, 5)
        for z in range(-10, 11, 2):
            m.box(c["strut"], (s * 1.131, R + 0.025, z), (0.095, 0.058, 0.038))
    for i in range(-9, 10):
        x = i * 0.112
        for lo, hi in ((a + 2.12, car.doors[1] - 2.754), (car.doors[1] + 2.754, b - (1.856 if car.cab else 2.12))):
            m.box(c["bar"], (x, R + 0.004, (lo + hi) / 2), (0.027, 0.018, hi - lo))
    for sign, group in car.links.items():
        end_fittings(m, c, car, sign, group)


def end_fittings(m, c, car, s, group):
    """Clamped hose, covered intake and cable glands above each gangway."""
    z = s * car.length / 2

    def pos(x, y, t):
        return x, R + y, z - t * s

    m.group = "shell"
    m.box(c["steel"], pos(0, 0.007, 1.221), (2.36, 0.038, 1.829))
    m.box(c["bar"], pos(0, 0.066, 0.343), (2.513, 0.133, 0.072))
    m.box(c["axle"], pos(0, 0.018, 0.302), (2.47, 0.058, 0.024))
    for j in range(-13, 14):
        m.box(c["strut"], pos(0.091 * j, 0.131, 0.344), (0.024, 0.018, 0.026))
    m.box(c["strut"], pos(0, 0.067, 1.707), (0.501, 0.12, 0.243))
    m.box(c["bar"], pos(0, 0.136, 1.707), (0.545, 0.049, 0.326))
    m.box(c["steel_leaf"], pos(0, 0.189, 1.707), (0.478, 0.081, 0.286), 0.039)
    m.box(c["polish"], pos(0, 0.17, 1.707), (0.522, 0.013, 0.348))
    m.panel(c["grate"], pos(0, 0.083, 1.573), 0.479, 0.072, scale(X, s))
    for t in (-1, 1):
        m.box(c["steel_leaf"], pos(0.896 * t, 0.055, 0.61), (0.244, 0.059, 0.268))
        for k in (-1, 1):
            m.box(c["strut"], pos(0.896 * t + 0.082 * k, 0.088, 0.536), (0.023, 0.015, 0.023))
        if s > 0 or car.code == "m":
            m.box(c["bar"], pos(0.896 * t, 0.142, 0.638), (0.194, 0.198, 0.219), 0.017)
            m.box(c["polish"], pos(0.896 * t, 0.245, 0.638), (0.215, 0.016, 0.247))
            m.pipe(c["carbon"], [pos(0.896 * t, 0.252, 0.638), pos(0.896 * t, 0.277, 0.638)], 0.047, 9)
            m.pipe(
                c["under"],
                [
                    pos(0.911 * t, 0.124, 0.7),
                    pos(0.997 * t, 0.15, 0.794),
                    pos(1.092 * t, 0.052, 0.949),
                    pos(1.131 * t, 0.031, 1.003),
                ],
                0.015,
                6,
            )
        m.pipe(
            c["blacksteel"],
            [
                pos(1.131 * t, 0.026, 0.551),
                pos(1.119 * t, 0.116, 0.405),
                pos(1.074 * t, 0.151, 0.326),
                pos(1.037 * t, 0.149, 0.294),
                pos(1.014 * t, 0.097, 0.25),
                pos(0.994 * t, -0.177, 0.239),
            ],
            0.023,
            7,
        )
        m.box(c["graphite"], pos(1.131 * t, 0.111, 0.422), (0.114, 0.082, 0.133), 0.012)
        m.pipe(c["lemon"], [pos(1.131 * t, 0.043, 0.538), pos(1.128 * t, 0.062, 0.504)], 0.024, 7)
        # Junction-box harness to the centre clamp.
        m.pipe(
            c["carbon"],
            [
                pos(0.052 * t, 0.166, 0.353),
                pos(0.094 * t, 0.127, 0.418),
                pos(0.209 * t, 0.057, 0.564),
                pos(0.614 * t, 0.052, 0.589),
                pos(0.853 * t, 0.08, 0.623),
            ],
            0.011,
            6,
        )
        m.box(c["strut"], pos(0.612 * t, 0.051, 0.59), (0.047, 0.063, 0.063))
    # Each half follows the same articulated reference as the drawbar
    # below. The clamp extends inboard over the gland for lateral movement.
    m.box(c["strut"], pos(0, 0.119, 0.429), (0.357, 0.132, 0.212), 0.019)
    m.group = group
    m.box(c["rail_edge"], pos(0, 0.152, 0.329), (0.13, 0.059, 0.258), 0.015)
    m.box(c["polish"], pos(0, 0.184, 0.324), (0.154, 0.017, 0.279))
    for j in (-1, 1):
        for i in range(5):
            m.pipe(
                c["strut"],
                [pos(j * 0.053, 0.192, 0.218 + 0.053 * i), pos(j * 0.053, 0.213, 0.218 + 0.053 * i)],
                0.012,
                6,
            )
    m.pipe(
        c["graphite"],
        [
            pos(0, 0.154, 0.332),
            pos(0, 0.153, 0.195),
            pos(0, 0.115, 0.144),
            pos(0, -0.043, 0.083),
            pos(0, -0.085, 0.049),
            pos(0, -0.096, 0.019),
            pos(0, -0.096, 0),
        ],
        0.019,
        8,
        False,
    )
    m.pipe(c["lemon"], [pos(0, 0.143, 0.177), pos(0, 0.121, 0.149)], 0.021, 8)
    m.group = "shell"


def hvac(m, c, z):
    # Thin folded aluminium outer skin, dark side intakes and a pair of top fans.
    m.group = "shell"
    top = H - 0.042
    m.box(c["under"], (0, R + 0.028, z), (1.791, 0.137, 5.713))
    m.box(c["strut"], (0, (R + top) / 2, z), (1.972, top - R, 5.855), 0.061)
    m.box(c["unit_lid"], (0, top - 0.003, z), (1.923, 0.016, 5.814))
    for s in (-1, 1):
        right = scale(Z, -s)
        m.panel(c["intake"], (s * 0.991, R + 0.207, z), 2.651, 0.342, right)
        m.box(c["axle"], (0, R + 0.214, z + s * 1.378), (2.009, 0.432, 0.052), 0.033)
        for k in (-1, 1):
            u = z + k * 1.378
            m.panel(c["ac_vent"], (s * 0.99, R + 0.21, u + 0.583 * k), 1.071, 0.331, right)
            for q in (0.265, 0.651):
                m.box(c["lip"], (q * s, top + 0.009, z + 2.165 * k), (0.032, 0.017, 1.454))
            m.box(c["steel"], (s * 0.956, R + 0.204, z + 2.819 * k), (0.076, 0.37, 0.072))
        for i in range(-5, 6):
            m.box(c["blacksteel"], (s * 0.995, R + 0.204, z + 0.236 * i), (0.015, 0.326, 0.013))
        m.pipe(
            c["carbon"],
            [
                (s * 0.717, R - 0.014, z - 3.11),
                (s * 0.717, R + 0.17, z - 3.11),
                (s * 0.717, R + 0.22, z - 3.059),
                (s * 0.717, R + 0.22, z - 2.912),
            ],
            0.047,
            7,
        )
    m.box(c["lip"], (0, top + 0.008, z), (1.091, 0.026, 2.15))
    for s in (-1, 1):
        x = z + 0.469 * s
        m.pipe(c["strut"], [(0, top + 0.017, x), (0, H - 0.003, x)], 0.431, 24)
        circle(m, c["condenser"], (0, H, x), 0.408, up=TOP, n=24)


def build(m, c, car):
    section(m, c, car)
    hvac(m, c, car.doors[1])
    m.group = "shell"
    if car.cab:
        z = 9.815
        m.box(c["lip"], (0, R + 0.055, z), (1.103, 0.13, 1.165), 0.046)
        m.box(c["steel"], (0, R + 0.224, z), (1.136, 0.343, 1.237), 0.031)
        m.box(c["unit_lid"], (0, R + 0.396, z), (1.197, 0.024, 1.242))
        for s in (-1, 1):
            m.panel(c["intake"], (0.274 * s, R + 0.23, z - 0.62), 0.526, 0.306, scale(X, -1))
            m.panel(c["grate"], (s * 0.572, R + 0.219, z), 1.146, 0.259, scale(Z, -s))
        m.box(c["yellow"], (0, R + 0.018, 10.564), (2.42, 0.055, 0.167), 0.021)
        for x in (-0.986, 0.986):
            m.box(c["steel"], (x, R + 0.108, 8.976), (0.358, 0.179, 0.524), 0.028)
            m.box(c["polish"], (x, R + 0.192, 8.976), (0.381, 0.042, 0.545))
            m.panel(c["grate"], (x, R + 0.104, 8.713), 0.287, 0.094, scale(X, -1))
            m.pipe(c["under"], [(x, R + 0.057, 8.765), (x, R + 0.039, 8.547), (x * 1.143, R + 0.026, 8.387)], 0.024, 6)
        # Radio aerials and their short raceways on the exposed ribbed panel.
        for x, z, r in [(0, 7.36, 0.073), (0.564, 4.535, 0.061), (0.274, 4.535, 0.064), (-0.952, 6.391, 0.058)]:
            m.box(c["strut"], (x, R + 0.031, z), (0.265, 0.065, 0.362), 0.016)
            m.box(c["bar"], (x, R + 0.078, z), (0.291, 0.048, 0.374))
            m.pipe(c["blacksteel"], [(x, R + 0.101, z), (x, R + 0.151, z)], r, 9)
            m.pipe(c["carbon"], [(x, R + 0.139, z), (x, R + 0.174, z - 0.027)], r * 0.77, 8)
        m.box(c["polish"], (0, R + 0.097, 7.36), (0.475, 0.016, 0.471))
        m.pipe(
            c["under"],
            [(0.56, R + 0.048, 4.4), (0.451, R + 0.031, 4.23), (-0.976, R + 0.031, 4.23), (-1.131, R + 0.031, 4.5)],
            0.017,
            6,
        )
    if car.pantograph:
        # Keep the shoe width, height and spacing of the proven VR collector.
        collector = Mesh()
        pan(collector, c, STOCK)
        m.place(collector, (0, 0, 0), scale(X, -1), Y, scale(Z, -1))
        for x in (-0.605, 0.605):
            for t in (5.06, 5.677):
                m.pipe(c["insulator"], [(x, R, t), (x, R + 0.257, t)], 0.056, 8)
                for y in (0.072, 0.146, 0.22):
                    m.pipe(c["dirt"], [(x, R + y, t), (x, R + y + 0.026, t)], 0.098, 8)
            m.pipe(
                c["wire"],
                [
                    (x, R + 0.254, 5.061),
                    (x, R + 0.254, 5.678),
                    (x, R + 0.285, 6.417),
                    (x, R + 0.285, 7.126),
                    (0.461 * x / 0.605, R + 0.233, 7.235),
                ],
                0.018,
                6,
            )
            m.box(c["axle"], (0.466 * x / 0.605, R + 0.239, 7.235), (0.085, 0.08, 0.093))
        m.pipe(c["under"], [(0.612, R + 0.258, 5.061), (0.747, R + 0.234, 4.994), (0.756, R + 0.011, 4.724)], 0.035, 6)
    if car.code == "m":
        z = -8.445
        m.box(c["axle"], (0, R + 0.068, z), (1.81, 0.129, 2.157))
        m.box(c["steel"], (0, R + 0.237, z), (1.922, 0.275, 2.184), 0.043)
        for s in (-1, 1):
            m.panel(c["mesh"], (0, R + 0.211, z + s * 1.098), 1.781, 0.191, scale(X, s))
            m.panel(c["grate"], (s * 0.966, R + 0.223, z), 1.844, 0.138, scale(Z, -s))
            for j in (-1, 1):
                m.panel(c["mesh"], (s * 0.47, R + 0.378, z + 0.537 * j), 0.909, 1.04, up=TOP)
                m.box(c["lip"], (s * 0.951, R + 0.164, z + 1.076 * j), (0.068, 0.318, 0.092), 0.013)
            m.box(c["bar"], (s * 0.943, R + 0.369, z), (0.039, 0.027, 2.207))
        m.box(c["polish"], (0, R + 0.373, z), (0.024, 0.023, 2.184))
        m.box(c["polish"], (0, R + 0.373, z), (1.874, 0.024, 0.022))
