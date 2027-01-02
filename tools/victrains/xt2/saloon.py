"""Passenger fittings. Work in metres above the tread until the OBJ and BB export."""

from itertools import pairwise
from math import atan, degrees

from hcmt.mesh import Mesh, X, Y, Z, add, cross, scale, unit
from metro.geometry import circle, handrail

from . import seats
from .plant import PROFILE, TOP
from .stock import DOOR, GANGWAY, LINING, PARTITION, PITCH, STOCK
from .stock import FLOOR as F

CEIL = STOCK.ceiling
PASSAGE = 2.029
BACK = scale(X, -1)


def floor(m, c, car):
    m.group = "saloon"
    a = car.rear
    while a < car.salon:
        b = min(a + 2.712, car.salon)
        m.panel(c["floor"], (0, F, (a + b) / 2), 2.716, b - a, up=TOP)
        a = b
    cut = [car.rear] + [z + d * (DOOR / 2 + 0.026) for z in car.doors for d in (-1, 1)] + [car.salon]
    for s in (-1, 1):
        for a, b in zip(cut[::2], cut[1::2]):
            for y, w, h, mat in (
                (0.059, 0.055, 0.118, "walltrim"),
                (0.157, 0.051, 0.018, "lip"),
                (0.271, 0.041, 0.019, "lip"),
                (0.74, 0.013, 0.012, "walltrim"),
            ):
                m.box(c[mat], (s * (LINING - w / 2 + 0.002), F + y, (a + b) / 2), (w, h, b - a))
        for z in car.doors:
            m.panel(c["flooredge"], (s * 1.341, F + 0.002, z), 1.794, 0.241, scale(Z, s), scale(X, s))
            m.box(c["yellow"], (s * 1.419, F + 0.005, z), (0.028, 0.006, DOOR))
        for i in range(car.accessible):
            z = seats.bay_start(car) + (i + 0.5) * 1.344
            m.panel(c["floor_access"], (s * 0.736, F + 0.002, z), 1.344, 0.793, scale(Z, s), scale(X, s))


def gangway(m, c, car, e):
    panel = Mesh()
    a = GANGWAY / 2
    h = F + PASSAGE
    panel.face(c["matter"], [(x, y, 0) for x, y in PROFILE], reverse=True)
    panel.box(c["lip"], (0, F - 0.093, -0.01), (2.663, 0.185, 0.048))
    panel.box(c["matter"], (0, (3.547 + h) / 2, -0.066), (a * 2, 3.547 - h, 0.132))
    for s in (-1, 1):
        panel.group = "shell"
        # Close the chamfered end right out to the actual side/roof profiles.
        for (y, x), (k, u) in pairwise(
            ((0.989, 1.329), (1.093, 1.424), (F, 1.431), (3.226, 1.431), (3.238, 1.499), (3.547, 1.499))
        ):
            panel.face(c["steel"], [(a * s, y, 0), (x * s, y, 0), (u * s, k, 0), (a * s, k, 0)], reverse=s < 0)
        for t in (0.704, 1.294):
            panel.box(c["strut"], (s * t, 2.227, 0.006), (0.038, 2.387, 0.032))
        panel.box(c["rubber"], (s * (a + 0.048), F + PASSAGE / 2, 0.035), (0.103, PASSAGE, 0.086))
        panel.panel(c["cover"], (s * 1.076, F + 0.495, 0.004), 0.215, 0.132)
        panel.group = "saloon"
        panel.box(c["warmwall"], (s * (LINING + a) / 2, (CEIL + F) / 2, -0.073), (LINING - a, CEIL - F, 0.136))
        panel.box(c["lip"], (s * (LINING + a) / 2, F + 0.061, -0.146), (LINING - a, 0.122, 0.017))
        # Folding fire-door pocket, shadow lines and the change of width at the hips.
        outline = [
            (a - 0.099, F),
            (a - 0.099, F + 0.557),
            (a - 0.087, F + 0.612),
            (a - 0.012, F + 0.763),
            (a, F + 0.811),
            (a, h - 0.122),
            (a - 0.021, h - 0.056),
            (a - 0.092, h),
        ]
        for (x, y), (u, k) in pairwise(outline):
            panel.face(
                c["warmwall"],
                [(s * x, y, -0.169), (s * 0.722, y, -0.169), (s * 0.722, k, -0.169), (s * u, k, -0.169)],
                reverse=s > 0,
            )
            panel.face(
                c["steel_leaf"], [(s * x, y, -0.169), (s * u, k, -0.169), (s * u, k, 0), (s * x, y, 0)], reverse=s > 0
            )
        for y in (F + 0.454, F + 1.428):
            panel.panel(c["lip"], (s * 1.021, y, -0.148), 0.581, 0.801, BACK)
            panel.panel(c["warmwall"], (s * 1.021, y, -0.15), 0.57, 0.789, BACK)
            circle(panel, c["joint"], (s * 0.792, y + 0.329, -0.153), 0.015, BACK, n=8)
        panel.panel(c["fire_notice"], (s * 0.917, F + 1.618, -0.154), 0.214, 0.161, BACK)
        handrail(
            panel,
            c["grab"],
            [
                (s * x, F + y, -0.089)
                for x, y in (
                    (0.598, 1.083),
                    (0.528, 1.083),
                    (0.504, 1.109),
                    (0.504, 1.685),
                    (0.529, 1.71),
                    (0.597, 1.71),
                )
            ],
            0.016,
            7,
        )
    panel.box(c["warmwall"], (0, h + 0.168, -0.122), (1.447, 0.341, 0.142))
    panel.box(c["rubber"], (0, h - 0.011, -0.084), (2 * a, 0.037, 0.143))
    panel.box(c["lip"], (0, F + 0.004, -0.122), (2 * a, 0.012, 0.233))
    panel.panel(c["hazard"], (0, F + 0.012, -0.063), 1.107, 0.062, up=TOP)
    panel.group = "illuminated"
    panel.box(c["warm"], (0, h - 0.027, -0.101), (0.78, 0.017, 0.054))
    for n in car.numbers:
        panel.group = "carriage_" + n
        panel.panel(c["id" + n], (-0.386, 3.322, -0.196), 0.464, 0.116, BACK)
    m.place(panel, (0, 0, e * (car.length / 2 - 0.302)), scale(X, e), Y, scale(Z, e))


def bulkhead(m, c, car):
    m.group = "saloon"
    z = PARTITION
    m.box(c["warmwall"], (0, (CEIL + F) / 2, z), (2.716, CEIL - F, 0.115))
    m.box(c["steel_leaf"], (0, F + 0.053, z - 0.053), (2.704, 0.106, 0.026))
    m.box(c["joint"], (0, F + 1.005, z - 0.06), (0.795, 2.01, 0.009))
    m.box(c["warmwall"], (0, F + 1, z - 0.068), (0.78, 2, 0.012))
    m.box(c["bar"], (0, F + 0.05, z - 0.074), (0.77, 0.1, 0.017))
    m.panel(c["attention"], (0, F + 1.649, z - 0.076), 0.326, 0.173, BACK)
    m.panel(c["control"], (0, F + 2.058, z - 0.06), 0.236, 0.08, BACK)
    m.box(c["anodised"], (-0.291, F + 0.996, z - 0.083), (0.142, 0.093, 0.025), 0.011)
    m.box(c["blacksteel"], (-0.29, F + 0.996, z - 0.099), (0.098, 0.027, 0.019))
    m.box(c["shell"], (-0.582, F + 1.053, z - 0.097), (0.226, 0.482, 0.112), 0.036)
    m.box(c["charcoal"], (-0.582, F + 1.134, z - 0.156), (0.092, 0.163, 0.014), 0.014)
    for n in car.numbers:
        m.group = "carriage_" + n
        m.panel(c["id" + n], (-0.633, 3.266, z - 0.061), 0.459, 0.114, BACK)


def bay(m, c, car):
    m.group = "saloon"
    for s in (-1, 1):
        right = scale(Z, s)
        if car.accessible:
            a = seats.bay_start(car)
            b = a + car.accessible * 1.344
            for i in range(car.accessible):
                p = a + 1.344 * (i + 0.5)
                handrail(
                    m,
                    c["grab"],
                    [
                        (s * x, F + y, p + u)
                        for u, x, y in (
                            (-0.566, 1.337, 0.834),
                            (-0.53, 1.315, 0.896),
                            (-0.493, 1.31, 0.908),
                            (0.493, 1.31, 0.908),
                            (0.53, 1.315, 0.896),
                            (0.566, 1.337, 0.834),
                        )
                    ],
                    0.014,
                    7,
                )
            m.box(c["warmwall"], (s * 1.306, F + 0.457, (a + b) / 2), (0.101, 0.914, b - a))
            m.box(c["lip"], (s * 1.267, F + 0.191, (a + b) / 2), (0.112, 0.121, b - a))
            for z in (car.doors[1] + 2.955, car.doors[1] + 4.665):
                m.panel(c["call"], (s * 1.352, 2.137, z - 0.039 * s), 0.123, 0.181, right)
                m.box(c["anodised"], (s * 1.34, 2.133, z + 0.075 * s), (0.035, 0.228, 0.09))
                for x, key, r in ((1.318, "yellow", 0.044), (1.315, "ptblue", 0.029)):
                    circle(m, c[key], (s * x, 2.095, z + 0.075 * s), r, right, n=13)
            z = (b + car.doors[-1] - 1.059) / 2
            length = car.doors[-1] - 1.056 - b
            # Enclosed ramp, grey shroud and the short horizontal handrail.
            m.box(c["leafin"], (s * 1.247, 2.138, z), (0.22, 1.921, length), 0.031)
            m.box(c["leafin"], (s * 1.181, F + 0.283, z), (0.342, 0.549, length + 0.007), 0.059)
            m.panel(c["map" if car.cab else "assisted"], (s * 1.132, 2.56, z), length - 0.04, 0.461, right)
            handrail(
                m,
                c["grab"],
                [
                    (s * x, 2.143, z + t * length)
                    for x, t in ((1.152, -0.41), (1.064, -0.38), (1.064, 0.38), (1.152, 0.41))
                ],
            )
            m.panel(c["mobility"], (s * 1.19, 3.173, z), 0.14, 0.136, right)
            if car.pantograph:
                x = 0.593 * s
                handrail(
                    m,
                    c["pole"],
                    [
                        (s * 1.282, F + 0.242, a),
                        (x + 0.196 * s, F + 0.242, a),
                        (x + 0.126 * s, F + 0.27, a),
                        (x, F + 0.629, a),
                        (x, F + 0.838, a),
                        (x, 3.32, a),
                    ],
                    0.017,
                    7,
                )
                handrail(m, c["pole"], [(x, F + 0.848, a), (s * 1.358, F + 0.848, a)], 0.017, 7)
                handrail(m, c["pole"], [(s * 0.991, F + 0.242, a), (s * 0.991, F + 0.85, a)], 0.014, 6)
        if car.cab:
            continue
        for e in (-1, 1):
            if e > 0 and car.pantograph:
                continue
            z = e * (PITCH + 2.286)
            if s == -e:
                m.panel(c["bike"], (s * 1.196, 3.162, z), 0.45, 0.137, right)
                handrail(
                    m,
                    c["grab"],
                    [
                        (s * x, F + y, z + t)
                        for x, y, t in (
                            (1.358, 0.864, -0.699),
                            (1.304, 0.911, -0.659),
                            (1.304, 0.911, 0.659),
                            (1.358, 0.864, 0.699),
                        )
                    ],
                )
                m.box(c["walltrim"], (s * 1.27, F + 0.161, z), (0.137, 0.28, 2.455))
            else:
                m.box(c["warmwall"], (s * 1.158, F + 0.159, z), (0.382, 0.312, 0.692))
                handrail(
                    m,
                    c["pole"],
                    [
                        (s * x, F + y, z - 0.229 * e)
                        for x, y in ((1.041, 0.349), (0.856, 0.42), (0.758, 0.605), (0.752, 2.136), (0.691, 2.281))
                    ],
                )


def screens(car):
    """Plane, pixel count, yaw and downhill pitch of each LCD."""
    for s in (-1, 1):
        for i, z in enumerate(car.doors):
            yield "ceiling", s, i, (0, 3.348, z + s * 0.225), 14, 4, 0 if s > 0 else 180, -degrees(atan(0.295))
        for i, z in enumerate(car.doors[:2]):
            yield "strip", s, i, (s * 1.016, 3.306, z + PITCH / 2), 28, 3, -90 * s, -degrees(atan(0.933))


def strap(m, c, x, z):
    m.box(c["ebony"], (x, 3.26, z), (0.044, 0.064, 0.038), 0.009)
    handrail(
        m,
        c["ochre"],
        [
            (x, y, z + a)
            for a, y in (
                (0, 3.252),
                (-0.066, 3.103),
                (-0.059, 3.051),
                (-0.027, 3.029),
                (0.027, 3.029),
                (0.059, 3.051),
                (0.066, 3.103),
                (0, 3.252),
            )
        ],
        0.009,
        5,
    )


def ceiling(m, c, car):
    m.group = "saloon"
    length, centre = car.salon - car.rear, (car.salon + car.rear) / 2
    m.box(c["warmwall"], (0, CEIL + 0.031, centre), (2.716, 0.062, length))
    for s in (-1, 1):
        m.box(c["warmwall"], (s * 1.263, 3.283, centre), (0.231, 0.345, length), 0.031)
        m.box(c["warmwall"], (s * 1.055, 3.389, centre), (0.418, 0.105, length), right=unit((1, -0.934 * s, 0)))
        m.box(c["walltrim"], (s * 0.818, 3.45, centre), (0.117, 0.128, length))
        m.group = "illuminated"
        m.box(c["warm"], (s * 0.818, 3.39, centre), (0.105, 0.017, length))
        m.group = "saloon"
        # Separate overhead rails, threaded straps only around door and accessible zones.
        x = s * 0.591
        cut = [car.rear + 0.334] + [z + t * 0.744 for z in car.doors for t in (-1, 1)] + [car.salon - 0.303]
        for j, (a, b) in enumerate(zip(cut[::2], cut[1::2])):
            if b - a < 0.49:
                continue
            handrail(
                m,
                c["pole"],
                [
                    (x, 3.497, a),
                    (x, 3.342, a),
                    (x, 3.31, a + 0.032),
                    (x, 3.306, a + 0.06),
                    (x, 3.306, b - 0.06),
                    (x, 3.31, b - 0.032),
                    (x, 3.342, b),
                    (x, 3.497, b),
                ],
                0.017,
                7,
            )
            n = round((b - a) / 1.066)
            for k in range(1, n):
                z = a + (b - a) * k / n
                handrail(m, c["grab"], [(x, 3.303, z), (x, 3.49, z)], 0.015, 6)
            if (j == 2 and car.accessible) or (not car.cab and (j == 0 or (j == 3 and car.code == "m"))):
                for k in range(max(2, n)):
                    strap(m, c, x, a + (b - a) * (k + 0.5) / max(n, 2))
            elif b - a > 1.69:
                for t in (a + 0.348, b - 0.348):
                    strap(m, c, x, t)
        for z in car.doors:
            m.panel(c["access"], (s * 1.143, 3.161, z + 1.426), 0.408, 0.137, scale(Z, s))
            m.panel(c["warning"], (s * 1.143, 3.161, z - 1.62), 0.679, 0.098, scale(Z, s))
    for i, z in enumerate(car.doors):
        m.box(c["warmwall"], (0, 3.378, z), (0.997, 0.287, 0.373), 0.034)
        if not (car.accessible and i == 2):
            for s in (-1, 1):
                handrail(
                    m,
                    c["pole"],
                    [
                        (s * x, F + y, z)
                        for x, y in (
                            (0, 0.346),
                            (0.013, 0.445),
                            (0.082, 0.622),
                            (0.092, 0.719),
                            (0.092, 1.342),
                            (0.081, 1.416),
                            (0.012, 1.616),
                            (0, 1.691),
                        )
                    ],
                    0.016,
                    7,
                )
            for a, b in ((F, F + 0.403), (F + 1.655, 3.241)):
                m.pipe(c["grab"], [(0, a, z), (0, b, z)], 0.022, 8)
            m.pipe(c["bar"], [(0, F, z), (0, F + 0.038, z)], 0.036, 9)
        for s in (-1, 1):
            pos = z + 1.103 * s
            m.panel(c["ceilingair"], (0, CEIL - 0.002, pos), 0.527, 0.758, X, Z)
            m.pipe(c["warmwall"], [(0, CEIL - 0.002, pos), (0, CEIL - 0.046, pos)], 0.062, 10)
            m.pipe(c["tint"], [(0, CEIL - 0.046, pos), (0, CEIL - 0.073, pos)], 0.029, 9)
            m.box(c["walltrim"], (0, CEIL - 0.001, pos + 0.591 * s), (1.532, 0.003, 0.008))
    for kind, s, i, o, w, h, yaw, pitch in screens(car):
        if kind == "ceiling":
            right = scale(X, s)
            up = unit((0, 1, 0.295 * s))
        else:
            right = scale(Z, s)
            up = unit((-0.933 * s, 1, 0))
        face = cross(right, up)
        m.box(
            c["graphite"],
            add(o, scale(face, -0.032)),
            (w / 16 + 0.102, h / 16 + 0.035, 0.053),
            0.016,
            right=right,
            up=up,
        )
        m.panel(c["matrix"], add(o, scale(face, -0.004)), w / 16 + 0.053, h / 16 + 0.023, right, up, 0.008)


def build(m, c, car):
    floor(m, c, car)
    gangway(m, c, car, -1)
    if car.cab:
        bulkhead(m, c, car)
    else:
        gangway(m, c, car, 1)
    bay(m, c, car)
    seats.build(m, c, car)
    ceiling(m, c, car)
