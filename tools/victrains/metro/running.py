"""Running gear on the same rail-head centres as the VicTrains HCMT.

The two bogies rotate independently in MTR. Geometry here is relative to
the bogie centre, not the body, except for the underslung equipment and couplers.
"""

from itertools import pairwise
from math import cos, sin, tau

from hcmt.mesh import Mesh, X, Y, Z, scale

from .geometry import circle, lathe

FLANGE = 0.67827047
FLANGE_EDGE = 0.696625727
HEEL = 0.68526295
OUTER = 0.806757273
TREAD_Y = 0.0055


def coil(m, c, x, z, lo, hi, r, turns, thick):
    m.pipe(c["under"], [(x, lo, z), (x, hi, z)], r * 0.673, 8)
    n = turns * 7
    m.pipe(
        c["shock"],
        [(x + r * cos(tau * j / 7), lo + (hi - lo) * j / n, z + r * sin(tau * j / 7)) for j in range(n + 1)],
        thick,
        5,
        False,
    )


def wheel(m, c, v, s, z, motor):
    r = v.tyre
    y = r + TREAD_Y
    axle = scale(X, s)
    core = (0, y, z)
    # The flange lies inside the rail head. The tyre shares the HCMT running
    # band and gives the same nominal contact line on both default rails.
    # Model the conical tread separately from the flange. Its exact HCMT
    # edges are 0.011 m apart vertically, with their midpoint on the rail.
    lathe(
        m,
        c["running"],
        core,
        [
            (FLANGE, r - 0.073),
            (FLANGE, r + 0.0205),
            (FLANGE_EDGE, r + 0.0205),
            (FLANGE_EDGE, r + 0.005337),
            (HEEL, r + 0.0055),
            (OUTER, r - 0.0055),
            (OUTER, r - 0.066),
        ],
        axle,
    )
    lathe(
        m,
        c["beam"],
        core,
        [(OUTER, r - 0.066), (0.769, r - 0.072), (0.746, 0.188), (0.843, 0.142), (0.844, 0.084)],
        axle,
    )
    lathe(m, c["under"], core, [(0.70, 0.086), (0.70, r - 0.075), (FLANGE, r - 0.073)], axle, sides=16)
    if not motor or v.c:
        lathe(m, c["axle"], core, [(0.501, 0.105), (0.501, 0.295), (0.56, 0.295), (0.56, 0.105)], axle, sides=14)
        m.box(c["under"], (s * 0.513, y - 0.032, z - 0.258), (0.183, 0.238, 0.14), 0.045)
    m.pipe(c["under"], [(s * 0.831, y, z), (s * 1.114, y, z)], 0.165, 12)
    m.pipe(c["shock" if not v.c else "beam"], [(s * 1.095, y, z), (s * 1.138, y, z)], 0.131, 12)
    right = scale(Z, -s)
    circle(m, c["box"], (s * 1.14, y, z), 0.097, right, n=12)
    for k in range(4):
        a = tau * (k + 0.5) / 4
        circle(m, c["axle"], (s * 1.1415, y + 0.099 * cos(a), z + 0.099 * sin(a)), 0.017, right, n=6)
    if motor:
        m.pipe(c["box"], [(s * 0.213, y, z), (s * 0.346, y, z)], 0.212, 10)


def chassis(m, c, v, s):
    # Longitudinal dropped side frame with up-swept ends over the axle boxes.
    half = v.wheelbase / 2
    tip = half + 0.381
    sx = v.x
    heights = [
        (0, 0.402 if sx else 0.5),
        (0.43, 0.409 if sx else 0.516),
        (0.654 if sx else 0.78, 0.751),
        (half, 0.741),
        (tip, 0.736),
    ]
    for d in (-1, 1):
        for (a, h), (b, k) in pairwise(heights):
            for dx, out in ((0.884, False), (1.094, True)):
                p = [(s * dx, y, d * z) for z, y in [(a, h - 0.177), (b, k - 0.177), (b, k), (a, h)]]
                m.face(c["beam" if v.c else "box"], p, reverse=(s * d > 0) == out)
            for offset in (-0.177, 0):
                p = [
                    (s * dx, y + offset, d * z)
                    for dx, z, y in [(0.884, a, h), (0.884, b, k), (1.094, b, k), (1.094, a, h)]
                ]
                m.face(c["shock" if offset == 0 else "under"], p, reverse=(s * d < 0) == (offset == 0))
            if a > 0.1:
                m.pipe(c["strut"], [(s * 1.093, h - 0.014, d * a), (s * 1.093, k - 0.014, d * b)], 0.011, 4, False)
        m.box(c["under"], (s * 0.989, 0.635, d * tip), (0.205, 0.181, 0.042))
        z = half * d
        if sx:
            for sz in (-1, 1):
                u = z + sz * 0.302
                m.box(c["under"], (s * 0.986, 0.242, u), (0.226, 0.083, 0.263))
                coil(m, c, s * 0.987, u, 0.279, 0.554, 0.084, 3, 0.021)
            m.box(c["beam"], (s * 0.99, 0.24, z), (0.191, 0.069, 0.71))
        else:
            m.box(c["under"], (s * 0.954, 0.526, z), (0.192, 0.277, 0.402), 0.046)
            coil(m, c, s * 0.966, z, 0.663, 0.893, 0.141 if v.c else 0.113, 3, 0.021)
            m.box(c["beam"], (s * 0.93, 0.913, z), (0.348, 0.054, 0.291))
            m.pipe(
                c["box"],
                [
                    (s * 0.939, 0.365, z),
                    (s * 0.938, 0.285, z - d * 0.123),
                    (s * 0.936, 0.365, z - d * 0.488),
                    (s * 0.949, 0.564, z - d * 0.714),
                ],
                0.064,
                7,
            )
            m.box(c["under"], (s * 0.977, 0.457, z - d * 0.628), (0.202, 0.207, 0.245), 0.031)
        # Brake piping, damper and suspension attachment studs.
        a = d * (half - 0.452)
        m.pipe(
            c["under"],
            [(s * 1.088, 0.424, z), (s * 1.116, 0.44, z - d * 0.157), (s * 1.116, 0.689, a), (s * 0.976, 0.76, a)],
            0.015,
            5,
        )
        m.pipe(c["axle"], [(s * 1.097, 0.373, d * 0.402), (s * 1.097, 0.705, a)], 0.029, 7)
        m.pipe(c["carbon"], [(s * 1.097, 0.373, d * 0.402), (s * 1.097, 0.531, (a + d * 0.402) * 0.5)], 0.047, 7)
        for u, h in [(0.32, 0.389 if sx else 0.446), (half + 0.297, 0.697), (half - 0.216, 0.682)]:
            circle(m, c["axle"], (s * 1.098, h, d * u), 0.024, scale(Z, -s), n=6)
    if sx:
        coil(m, c, s * 0.834, 0, 0.446, 0.909, 0.221, 4, 0.044)
    else:
        m.pipe(c["under"], [(s * 0.775, 0.514, 0), (s * 0.775, 0.944, 0)], 0.315, 12)
        for h, r in [(0.566, 0.337), (0.844, 0.339), (0.925, 0.319)]:
            m.pipe(c["carbon" if h < 0.9 else "box"], [(s * 0.775, h - 0.023, 0), (s * 0.775, h + 0.023, 0)], r, 12)
        m.pipe(c["beam"], [(s * 1.10, 0.292, 0.361), (s * 1.10, 0.615, -0.523)], 0.047, 7)
        m.pipe(c["axle"], [(s * 1.10, 0.615, -0.523), (s * 1.10, 0.684, -0.694)], 0.028, 6)
    m.box(c["under"], (s * 0.819, 0.947, 0), (0.605, 0.051, 0.64))
    m.panel(c["builder"], (s * 1.099, 0.318 if sx else 0.424, 0), 0.206, 0.081, right=scale(Z, -s))


def bogie(c, car):
    m = Mesh("bogie")
    v = car.stock
    for d in (-1, 1):
        z = d * v.wheelbase / 2
        m.pipe(c["beam"], [(-1.07, v.tyre + TREAD_Y, z), (1.07, v.tyre + TREAD_Y, z)], 0.103, 12)
        for s in (-1, 1):
            wheel(m, c, v, s, z, car.cab)
        if car.cab:
            m.pipe(c["under"], [(-0.546, 0.461, z - d * 0.303), (0.546, 0.461, z - d * 0.303)], 0.259, 10)
            m.box(c["beam"], (d * 0.42, 0.436, z - d * 0.124), (0.262, 0.348, 0.585), 0.065)
            for j in range(3):
                x = d * (0.35 - 0.057 * j)
                m.pipe(c["box"], [(x - 0.014, 0.461, z - d * 0.303), (x + 0.014, 0.461, z - d * 0.303)], 0.277, 10)
        m.box(c["under"], (0, 0.597, z + d * 0.481), (1.728, 0.149, 0.14))
        chassis(m, c, v, d)
    m.box(c["under"], (0, 0.435, 0), (1.914, 0.228, 0.587), 0.038)
    m.pipe(c["beam"], [(0, 0.532, 0), (0, v.floor - 0.142, 0)], 0.306, 10)
    return m


def equipment(m, c, car, s):
    v = car.stock
    f = v.floor - 0.18
    right = scale(Z, -s)
    # Compressor, traction inverter, batteries, reservoir and cabling, distinct
    # wells to keep space for both pivoting bolsters on curves.
    motor = [
        (-5.04, 1.922, 0.562),
        (-2.626, 2.47, 0.574),
        (0.013, 2.44, 0.626),
        (2.49, 2.228, 0.538),
        (4.92, 2.028, 0.59),
    ]
    trailer = [(-4.80, 1.946, 0.477), (-2.41, 2.273, 0.49), (0.762, 2.906, 0.518), (4.293, 2.409, 0.454)]
    for j, (z0, w, h) in enumerate(motor if car.cab else trailer):
        z = z0 * s
        if (j == (3 if car.cab else 1) and s < 0) or (not car.cab and j == 0):
            for k in range(2):
                xr = s * (0.939 - k * 0.576)
                m.pipe(
                    c["box" if k else "beam"],
                    [(xr, f - h * 0.58, z - w / 2 + 0.089), (xr, f - h * 0.58, z + w / 2 - 0.089)],
                    0.231,
                    12,
                )
                for q in (-1, 1):
                    t = z + w * 0.27 * q
                    m.pipe(c["under"], [(xr, f - h * 0.58, t - 0.032), (xr, f - h * 0.58, t + 0.032)], 0.243, 12)
                    m.box(c["under"], (xr, f - 0.061, t), (0.102, 0.224, 0.072))
            continue
        x = (1.24 if v.s else 1.163 if v.c else 1.194) - 0.057 * ((j + (s < 0)) % 3)
        colour = "box" if v.s else ("beam" if j % 2 else "under")
        m.box(c["under"], (s * (x - 0.532), f - 0.026 - h / 2, z), (1.032, h, w))
        m.box(c[colour], (s * (x - 0.046), f - 0.026 - h / 2, z), (0.116, h - 0.018, w - 0.018))
        for a in (-1, 1):
            for k in (0.5, -0.5):
                m.box(
                    c["shock"],
                    (s * (x + 0.014), f - 0.026 - h / 2 + k * (h - 0.046), z + a * (w / 4)),
                    (0.022, 0.026, w / 2 - 0.023),
                )
            mid = z + a * w * 0.25
            m.panel(
                c["intake" if (j + a + int(car.cab)) % 3 == 1 else "trunk"],
                (s * (x + 0.016), f - 0.023 - h / 2, mid),
                w / 2 - 0.064,
                h - 0.086,
                right,
            )
            for k in (-1, 1):
                m.box(
                    c["under"],
                    (s * (x + 0.028), f - 0.056 - h / 2, mid + k * (w * 0.25 - 0.057)),
                    (0.033, 0.12, 0.043),
                )
            if j % 2:
                m.panel(c["cover"], (s * (x + 0.019), f - 0.171, mid + 0.143), 0.124, 0.112, right)
            m.box(c["carbon"], (s * (x - 0.525), f - 0.021, z + a * w * 0.37), (1.209, 0.079, 0.073))
        m.box(c["blacksteel"], (s * (x + 0.012), f - h / 2 - 0.026, z), (0.025, h - 0.013, 0.037))
    for z in (-10.818, 10.804):
        m.box(c["under"], (s * 0.831, f - 0.173, z), (0.782, 0.355, 1.346))
        m.panel(c["trunk"], (s * 1.224, f - 0.175, z), 1.214, 0.312, right)
        for k in (-1, 1):
            m.box(c["beam"], (s * 1.235, f - 0.112, z + k * 0.411), (0.046, 0.279, 0.047))
    for q in (-1, 1):
        x = s * (1.224 + q * 0.04)
        m.pipe(c["beam" if q > 0 else "under"], [(x, f - 0.105, z) for z in (-6.111, 6.111)], 0.035, 7)
        m.pipe(c["under"], [(s * 0.12, f - 0.132 + q * 0.042, t) for t in (car.rear, car.front)], 0.051, 6)
    for z in (-car.pivot, car.pivot):
        for d in (-1, 1):
            for o in (0.689, 1.855):
                t = z + d * o
                m.box(c["bar" if v.x else "box"], (s * (v.half_width - 0.124), f + 0.014, t), (0.17, 0.069, 0.265))
                m.box(
                    c["polish" if v.x else "strut"],
                    (s * (v.half_width - 0.126), f - 0.047, t),
                    (0.083, 0.089, 0.136),
                    0.025,
                )
                circle(m, c["under"], (s * (v.half_width - 0.082), f - 0.056, t), 0.022, right, n=8)


def coupling_head(m, c, front, y):
    # The socket is hollow. In a coupled pair the opposite cone enters it and
    # the two machined contact plates meet at the stock's existing padding.
    m.box(c["axle"], (-0.133, y, front - 0.062), (0.266, 0.326, 0.123), 0.007)

    # Square receiver casting surrounding the tapered socket.
    def ring(i, outer, z):
        a = i * tau / 24
        x, h = cos(a), sin(a)
        if outer:
            scale = max(abs(x), abs(h))
            return 0.133 + 0.133 * x / scale, y + 0.163 * h / scale, front + z
        return 0.133 + 0.112 * x, y + 0.112 * h, front + z

    for i in range(24):
        a, b = [ring(j, True, -0.0005) for j in (i, i + 1)]
        m.face(c["axle"], [a, b, ring(i + 1, False, -0.0005), ring(i, False, -0.0005)])
        if not 9 <= i < 15:
            m.face(c["box"], [b, a, ring(i, True, -0.119), ring(i + 1, True, -0.119)])
    lathe(m, c["beam"], (0.133, y, front), [(-0.0005, 0.112), (-0.009, 0.109), (-0.045, 0.104), (-0.109, 0.087)], Z, Y)
    circle(m, c["black"], (0.133, y, front - 0.106), 0.091, n=24)
    m.pipe(c["under"], [(0.058, y, front - 0.089), (0.193, y, front - 0.089)], 0.016)
    m.box(c["axle"], (0.176, y, front - 0.085), (0.031, 0.058, 0.025), 0.006)
    # Guide cone, hook recess and the vertical locking pin.
    lathe(
        m,
        c["strut"],
        (-0.133, y, front),
        [(-0.003, 0.103), (0.021, 0.099), (0.052, 0.087), (0.073, 0.067), (0.077, 0.056)],
        Z,
        Y,
        20,
    )
    circle(m, c["axle"], (-0.133, y, front + 0.077), 0.056, n=20)
    m.panel(c["black"], (-0.12, y, front + 0.078), 0.079, 0.079, r=0.009)
    m.pipe(c["strut"], [(-0.134, y - 0.046, front + 0.076), (-0.134, y + 0.046, front + 0.076)], 0.012, 8)
    for s in (-1, 1):
        cy = y + 0.122 * s
        for offset, radius, tile in ((0, 0.031, "beam"), (0.0009, 0.024, "strut"), (0.0016, 0.014, "carbon")):
            circle(m, c[tile], (0, cy, front - 0.0004 + offset), radius, n=12)
        for d in (-1, 1):
            circle(m, c["carbon"], (0.246 * d, y + 0.142 * s, front - 0.0002), 0.007, n=6)


def coupling(m, c, v):
    front = 12.3 if v.s else 13.0
    y = 0.826 if v.s else 0.783
    m.box(c["under"], (0, y, front - 0.843), (0.329, 0.302, 1.173), 0.088)
    m.box(c["beam"], (0, y, front - 0.338), (0.466, 0.345, 0.332), 0.065)
    m.box(c["box"], (0, y, front - 0.222), (0.534, 0.325, 0.229), 0.025)
    coupling_head(m, c, front, y)
    for s in (-1, 1):
        if v.s:
            m.box(c["blacksteel"], (s * 0.141, y + 0.249, front - 0.182), (0.28, 0.152, 0.315), 0.013)
            m.panel(c["builder" if s < 0 else "pinch"], (s * 0.061, y + 0.249, front - 0.023), 0.092, 0.042)
            m.pipe(
                c["seal"],
                [
                    (s * 0.259, y + 0.227, front - 0.148),
                    (s * 0.346, y + 0.141, front - 0.212),
                    (s * 0.352, y - 0.073, front - 0.257),
                    (s * 0.222, y - 0.089, front - 0.234),
                ],
                0.022,
            )
            m.box(c["axle"], (s * 0.316, y - 0.123, front - 0.185), (0.106, 0.031, 0.276))
            continue
        m.box(c["beam"], (s * 0.343, y + 0.035, front - 0.213), (0.145, 0.278, 0.32), 0.018)
        m.box(c["axle"], (s * 0.333, y + 0.027, front - 0.054), (0.134, 0.259, 0.021), 0.013)
        for k in (-1, 1):
            for j in (-1, 1):
                circle(m, c["under"], (s * 0.337 + j * 0.049, y + 0.027 + k * 0.111, front - 0.041), 0.009, n=6)
        # Flexible jumper hoses below the self-centring draft gear.
        for k in (0, 1):
            target = 1.05
            m.pipe(
                c["rim" if v.c and k == 1 and s > 0 else "rubber"],
                [
                    (s * (0.783 + k * 0.096), 0.946, front - target - 0.164),
                    (s * (0.736 + k * 0.066), 0.59, front - target),
                    (s * (0.663 + k * 0.064), 0.412 - k * 0.076, front - target + 0.048),
                    (s * (0.456 + k * 0.03), 0.299 - k * 0.056, front - 0.573),
                    (s * (0.307 + k * 0.025), 0.353, front - 0.38),
                    (s * (0.238 + k * 0.053), y - 0.181, front - 0.285),
                    (s * 0.233, y - 0.126, front - 0.268),
                ],
                0.034 if not k else 0.027,
                7,
            )
    m.pipe(c["beam"], [(0, y - 0.139, front - 0.052), (0, y - 0.188, front - 0.052)], 0.045, 9)
    m.pipe(
        c["strut"],
        [(0, y - 0.184, front - 0.047), (0.03, y - 0.204, front - 0.044), (0.283, y - 0.387, front - 0.028)],
        0.018,
        8,
    )
    m.pipe(c["axle"], [(0.247, y - 0.361, front - 0.03), (0.295, y - 0.396, front - 0.028)], 0.02, 7)


def underbody(m, c, car):
    v = car.stock
    m.group = "shell"
    f = v.floor - 0.183
    start, end = car.rear, car.front
    m.box(c["under"], (0, f + 0.076, (start + end) / 2), (2 * v.half_width - 0.196, 0.152, end - start))
    for s in (-1, 1):
        equipment(m, c, car, s)
        if s > 0 and car.cab:
            continue
        m.box(c["beam"], (0, 0.762, s * (car.length / 2 - 0.281)), (0.306, 0.239, 0.559), 0.053)
        m.box(c["under"], (0, 0.752, s * (car.length / 2 - 0.079)), (0.393, 0.331, 0.153), 0.05)
        for d in (-1, 1):
            m.pipe(
                c["rubber"],
                [
                    (0.693 * d, 0.972, s * (car.length / 2 - 0.513)),
                    (0.586 * d, 0.491, s * (car.length / 2 - 0.314)),
                    (0.405 * d, 0.413, s * (car.length / 2 - 0.125)),
                    (0.336 * d, 0.402, s * car.length / 2),
                ],
                0.041,
                7,
            )
    if car.cab:
        coupling(m, c, v)
