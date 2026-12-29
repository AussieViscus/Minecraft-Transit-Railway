"""Driving cab ends. Continuous loft from the body to the window bead, from
the bead up to the eyebrow, and from the eyebrow over the curved roof.

U denotes distance across the front before rounding the corners, Y is height
above the nominal rail. Lamps, wipers, logos and the display share the surface.
"""

from itertools import pairwise
from math import atan, cos, degrees, pi, sin

import numpy as np
from hcmt.art import bitmap, ramp
from hcmt.mesh import Tile, X, Y, add, cross, lerp, scale, sub, unit
from PIL import ImageDraw

from .body import depth
from .geometry import circle
from .materials import pt_mark
from .roof import arch

# Setback from the point of the nose, in elevation.
PROFILES = {
    "siemens": (
        (0.31, 0.148),
        (0.41, 0.111),
        (0.662, 0.057),
        (0.976, 0.025),
        (1.137, 0.009),
        (1.285, 0.002),
        (1.411, 0),
        (1.811, 0.005),
        (1.92, 0.009),
        (3.478, 0.068),
        (3.583, 0.111),
        (3.668, 0.173),
        (3.798, 0.341),
        (3.88, 0.523),
    ),
    "comeng": (
        (0.85, 0.077),
        (0.956, 0.043),
        (1.12, 0.019),
        (1.513, 0),
        (1.847, 0.002),
        (3.148, 0.108),
        (3.363, 0.135),
        (3.559, 0.153),
        (3.627, 0.177),
        (3.709, 0.228),
        (3.793, 0.292),
    ),
    "xtrapolis": (
        (0.963, 0.054),
        (1.070, 0.021),
        (1.128, 0.005),
        (1.249, 0),
        (1.392, 0.008),
        (1.56, 0.043),
        (1.815, 0.112),
        (1.894, 0.139),
        (3.575, 0.531),
        (3.705, 0.572),
        (3.81, 0.627),
        (3.84, 0.663),
    ),
}

# Fraction rolling back to the shoulder at each end. The Siemens has a
# bowed curtain, the Comeng a nearly flat two-piece screen, the X'Trapolis
# a steeply raked screen with substantial yellow pillars either side.
SECTIONS = {
    "siemens": (
        (0, 0),
        (0.384, 0.003),
        (0.742, 0.018),
        (1.016, 0.061),
        (1.214, 0.133),
        (1.29, 0.179),
        (1.345, 0.242),
        (1.39, 0.335),
        (1.432, 0.470),
        (1.462, 0.681),
        (1.475, 1),
    ),
    "comeng": (
        (0, 0),
        (0.25, 0.004),
        (1.196, 0.047),
        (1.344, 0.061),
        (1.406, 0.084),
        (1.451, 0.127),
        (1.483, 0.208),
        (1.504, 0.352),
        (1.521, 0.642),
        (1.525, 1),
    ),
    "xtrapolis": (
        (0, 0),
        (0.826, 0.007),
        (1.183, 0.024),
        (1.267, 0.042),
        (1.331, 0.076),
        (1.407, 0.147),
        (1.463, 0.280),
        (1.501, 0.467),
        (1.519, 0.753),
        (1.523, 1),
    ),
}


def face_uv(u, y):
    return (0.5 + u / 3.24, (y - 0.2) / 3.8)


def paint(folder, v):
    """Elevation paint includes the return of the skirt, daylight roll-off, seams
    and transit chevrons. All apertures, lamps and running numbers are geometry."""
    w, h = 1296, 1520
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    x = (x + 0.5) / 400 - 1.62
    y = 4 - (y + 0.5) / 400
    u = np.abs(x)
    colors = ramp(
        y,
        [
            (0.623, "cc8211"),
            (1, "e19b09"),
            (1.321, "ffbf0f"),
            (1.67, "ffbd05"),
            (2.04, "ffc506"),
            (3.385, "ffca0b"),
            (3.552, "ffd229"),
            (3.817, "ffdf52"),
            (4, "ffd223"),
        ],
    )
    blue = (
        ramp(y, [(0.987, "1d60aa"), (1.44, "2878c7"), (1.692, "3582cc"), (1.94, "398ad0")])
        if v.c
        else ramp(y, [(1.083, "2776c7"), (1.524, "3588d7"), (1.94, "4b98e0")])
    )
    if v.s:
        boundary = 1.143 + 0.481 * (1 - np.exp(-((u / 0.967) ** 2.33)))
        top = 1.899 + 0.012 * u
        transition = (u < 1.332) & (y >= boundary) & (y < top)
        colors[transition] = blue[transition]
        edge = boundary - 0.069
        lower = (y < edge) | (y < 1.083)
        white = ramp(y, [(0.32, "acaaa4"), (0.51, "d8d6cf"), (0.84, "eeeae3"), (1.136, "f4f4ef"), (1.65, "e4e3df")])
        colors[lower] = white[lower]
        colors[np.abs(y - edge) < 0.006] = [101, 94, 83]
        for t, yy in ((0.689, 0.983), (0.977, 0.994), (1.371, 1.076)):
            colors[(abs(u - t) < 0.003) & (y < yy)] = [114, 111, 109]
        colors[(u < 0.823) & (y < 0.489)] = [111, 112, 113]
        colors[(u > 1.47) & (y > 1.229)] *= 0.84
    elif v.c:
        # A large downward-pointing chevron splits into three blue panels.
        q = (y - 1.06) / 0.795
        vinyl = ((u < 0.514 * q) | ((u > 0.44 + 0.468 * q) & (u < 0.971 + 0.511 * q))) & (q > 0) & (q < 1)
        colors[vinyl] = blue[vinyl]
        colors[(y < 0.965)] = [63, 65, 70]
        colors[(u > 1.512)] *= 0.92
    else:
        bottom = 1.217 + 0.027 * (u / 1.2) ** 2
        panel = (
            (y >= bottom)
            & (y < 1.846)
            & (u < 1.288)
            & ((u < 0.84) | (y > 1.587) | (((u - 1.087) / 0.248) ** 2 + ((y - 1.359) / 0.228) ** 2 > 1) & (y > 1.371))
        )
        colors[panel] = blue[panel]
        colors[(u > 1.27) & (u < 1.277) & (y > 1.805) & (y < 3.627)] = [232, 165, 26]
        colors[(u < 1.021) & (y < 1.119)] = [53, 58, 69]
    # Brake dust and the faint pooling of dirt near the bottom seam.
    rng = np.random.default_rng(68)
    residue = np.exp(-np.maximum(0, y - (0.334 if v.s else 0.921)) * 6.63)
    noise = rng.normal(0, 1.73, y.shape) - residue * (rng.random(y.shape) ** 9 * 53 + rng.random((1, w)) * 8)
    shine = 7.1 * np.exp(-(((x + 0.81) / 0.48) ** 2)) - 15.1 * (u / 1.6) ** 3 + noise
    im = bitmap(colors + shine[:, :, None])
    d = ImageDraw.Draw(im)
    height = 1.582 if v.c else 1.624 if v.s else 1.524
    cy = (4 - height) * 400
    px = w / 2
    pt_mark(d, (px, cy), 194 if v.s else 204 if v.c else 216, "#f6f7fa", "#f6f7fa")
    im.save(folder / "front.png", compress_level=7)
    return Tile("front")


def setback(v, u):
    return lerp(abs(u), SECTIONS[v.key])


def pane(v):
    return 1.306 if v.s else 1.404 if v.c else 1.264


def face(v, u, y, d=0):
    x = abs(u)
    side = -1 if u < 0 else 1
    t = setback(v, x)
    z = v.nose - lerp(y, PROFILES[v.key])
    z = z + (v.shoulder - z) * t
    if v.s:
        slope = 0.021
        taper = lerp(y, [(0.32, 0.084), (0.57, 0.038), (0.846, 0.008), (1.146, 0)])
    elif v.c:
        slope = 0.061
        taper = lerp(y, [(0.97, 0.129), (1.161, 0.068), (1.477, 0)])
    else:
        slope = 0.049
        taper = lerp(y, [(0.99, 0.082), (1.177, 0.027), (1.435, 0)])
    angle = lerp(
        x,
        [
            (0, 0),
            (1.12, 0.067),
            (pane(v), 0.19 if v.c else 0.289),
            (v.half_width - 0.037, 1.016),
            (v.half_width, pi / 2),
        ],
    )
    taper += slope * min(1.992, max(0, y - 1.904))
    new_x = x - taper * min(1, x / pane(v)) * (1 - t)
    new_x -= lerp(y, [(v.floor - 0.183, 0.098), (v.floor - 0.152, 0.022), (v.floor - 0.088, 0)]) * t
    return side * (new_x + d * sin(angle)), y, z + d * cos(angle)


def front_bottom(v, u):
    if v.s:
        return lerp(
            abs(u),
            [
                (0, 1.017),
                (0.509, 1.016),
                (0.616, 1.006),
                (0.68, 0.98),
                (0.739, 0.917),
                (0.781, 0.82),
                (0.819, 0.67),
                (0.836, 0.565),
                (0.844, 0.352),
                (1.456, 0.352),
                (1.475, 0.367),
            ],
        )
    if v.c:
        return lerp(abs(u), [(0, 1.042), (0.481, 1.042), (0.649, 0.967)])
    return lerp(abs(u), [(0, 1.131), (0.882, 1.131), (0.94, 1.117), (1.02, 1.069), (1.054, 1.002)])


def bounds(v, u):
    x = abs(u)
    half = pane(v)
    r = 0.126 if v.s else 0.141 if v.c else 0.117
    corner = r - (max(0, r * r - max(0, x - (half - r)) ** 2)) ** 0.5
    if v.s:
        low = 1.929 + 0.022 * (x / half) ** 3
        high = 3.407 - 0.13 * (x / half) ** 2
    elif v.c:
        low = 1.904
        high = 2.967 - 0.013 * (x / half) ** 1.7
    else:
        low = 1.893 + 0.034 * (x / half) ** 3
        high = 3.581 - 0.047 * (x / half) ** 2
    return low + corner, high - corner


def top(v, u):
    rise = lerp(abs(u), arch(v))
    return rise - (0.068 if v.s else 0.057 if v.c else 0.047) * (1 - setback(v, u))


def columns(v):
    end = v.half_width
    half = pane(v)
    values = [
        0.122,
        0.244,
        0.361,
        0.472,
        0.509,
        0.616,
        0.68,
        0.739,
        0.781,
        0.819,
        0.836,
        0.844,
        0.882,
        0.94,
        1.02,
        1.054,
        1.113,
        half - 0.123,
        half - 0.066,
        half - 0.031,
        half - 0.009,
        half,
    ]
    values.extend(x for x, t in SECTIONS[v.key])
    values.extend(x for x, t in arch(v) if x > 0)
    xs = sorted({u for u in values if 0 < u <= end})
    return [-u for u in xs[::-1]] + [0] + xs


def loft(m, c, v, skin):
    xs = columns(v)
    dep = depth(v)

    def shell(points):
        m.group = "shell"
        m.face(
            skin,
            [face(v, u, y) for u, y in points],
            [face_uv(u, y) for u, y in points],
            normals=[normal(v, u, y) for u, y in points],
        )
        m.group = "lining"
        m.face(c["console" if points[0][1] < 2 else "film"], [face(v, u, y, -dep) for u, y in points], reverse=True)

    def strip(a, b, low, high, intervals):
        rows = []
        for u in (a, b):
            bottom = low(u)
            height = high(u) - bottom
            rows.append([(u, bottom + t * height) for t in intervals])
        for (p, q), (r, s) in pairwise(zip(*rows)):
            # Cut along the shorter diagonal at the steep sides of the Siemens
            # coupler opening. The other diagonal folds back through the skirt.
            shell([q, s, r, p] if v.s and b <= 0 and p[1] < q[1] and p[1] < 1.02 else [p, q, s, r])

    def lo(u):
        return bounds(v, u)[0]

    def hi(u):
        return bounds(v, u)[1]

    def reveal(edge):
        for a, b in pairwise(edge):
            m.group = "shell"
            m.face(c["doorseal"], [face(v, *a), face(v, *b), face(v, *b, -0.022), face(v, *a, -0.022)], reverse=True)
            m.group = "lining"
            m.face(
                c["carbon"],
                [face(v, *a, -0.022), face(v, *b, -0.022), face(v, *b, -dep), face(v, *a, -dep)],
                reverse=True,
            )
        m.group = "shell"
        m.pipe(c["windowrubber"], [face(v, *p, 0.001) for p in edge], 0.022 if v.c else 0.024, 8, False)
        m.group = "lining"
        m.pipe(c["doorseal"], [face(v, *p, -dep) for p in edge], 0.028, 6, False)

    rows = [0, 0.058, 0.169, 0.376, 0.588, 0.72, 0.826, 0.945, 1]
    for a, b in pairwise(xs):
        strip(
            a,
            b,
            lambda u: front_bottom(v, u),
            lo,
            [0, 0.056, 0.141, 0.214, 0.344, 0.47, 0.591, 0.735, 0.836, 0.932, 1],
        )
        strip(a, b, hi, lambda u: top(v, u), [0, 0.165, 0.325, 0.571, 0.727, 0.898, 1])
        glazed = max(abs(a), abs(b)) <= pane(v)
        mullion = v.c and -0.244 <= a and b <= 0.244
        if not glazed:
            strip(a, b, lo, hi, rows)
        else:
            for j, k in pairwise(rows):
                panel = [(u, lo(u) + t * (hi(u) - lo(u))) for u, t in ((a, j), (b, j), (b, k), (a, k))]
                verts = [face(v, u, y, -0.022) for u, y in panel]
                uv = [(0.5 + u / (2 * pane(v)), (y - 1.88) / 1.73) for u, y in panel]
                border = k <= 0.058 or (not v.c and j >= 0.826) or (v.c and j > 0.93)
                if mullion or border:
                    m.group = "shell"
                    m.face(c["tint" if mullion else "windowrubber"], verts, uv)
                    m.group = "lining"
                    m.face(c["rubber"], verts, uv, reverse=True)
                else:
                    m.group = "glass"
                    m.face(c["glass_screen"], verts, uv)
                    m.face(c["glass_pilot_inside"], verts, uv, reverse=True)

        # The roof seam runs the entire width of the car, at the shoulder.
        # Including every arch vertex in xs keeps the join watertight.
        def cap(u, t):
            x, y, z = face(v, u, top(v, u))
            return x + t * (u - x), y + (lerp(u, arch(v)) - y) * (1 - (1 - t) ** 2), z + t * (v.shoulder - z)

        for t1, t2 in pairwise([0, 0.21, 0.52, 0.801, 1]):
            pp = [cap(a, t1), cap(b, t1), cap(b, t2), cap(a, t2)]
            m.group = "shell"
            m.face(skin, pp, [face_uv(x, y) for x, y, z in pp])
            m.group = "lining"
            m.face(c["charcoal"], pp, reverse=True)

        m.group = "shell"
        p = [face(v, u, front_bottom(v, u)) for u in (a, b)]
        m.face(c["under"], [p[0], (p[0][0], p[0][1], v.shoulder), (p[1][0], p[1][1], v.shoulder), p[1]])
        if v.s:
            m.face(
                c["charcoal"],
                [
                    (p[0][0], p[0][1], v.shoulder),
                    (p[1][0], p[1][1], v.shoulder),
                    (p[1][0], v.floor - 0.183, v.shoulder),
                    (p[0][0], v.floor - 0.183, v.shoulder),
                ],
                reverse=True,
            )

    glass = [u for u in xs if -pane(v) <= u <= pane(v)]
    reveal([(u, lo(u)) for u in glass[::-1]])
    reveal([(u, hi(u)) for u in glass])
    for side in (-1, 1):
        u = side * pane(v)
        reveal([(u, lo(u) + t * (hi(u) - lo(u))) for t in (rows if side < 0 else rows[::-1])])
    if v.c:
        m.group = "shell"
        for side in (-1, 1):
            m.pipe(c["doorseal"], [face(v, 0.236 * side, y) for y in (1.91, 2.963)], 0.024, 7)
        m.group = "lining"
        m.box(c["charcoal"], (0, 2.423, v.nose - 0.148), (0.459, 1.071, 0.115), 0.022, up=unit((0, 1, -0.081)))
    m.group = "lining"
    for a, b in pairwise(xs):
        start, end = (face(v, u, v.floor, -dep) for u in (a, b))
        m.face(c["carpet"], [(start[0], v.floor, v.shoulder), start, end, (end[0], v.floor, v.shoulder)])


def normal(v, u, y):
    e = 0.003
    a = face(v, min(v.half_width, u + e), y)
    b = face(v, max(-v.half_width, u - e), y)
    c = face(v, u, y + e)
    d = face(v, u, y - e)
    return unit(cross(sub(a, b), sub(c, d)))


def patch(m, tile, v, centre, w, h, d=0, span=9):
    cx, cy = centre
    for j in range(span):
        uv = [(j / span, 0), ((j + 1) / span, 0), ((j + 1) / span, 1), (j / span, 1)]
        m.face(tile, [face(v, cx + w * (u - 0.5), cy + h * (t - 0.5), d) for u, t in uv], uv)


def sign(v):
    """Optical plane, in physical coordinates. Sizes are whole Blockbench pixels."""
    x, y, w, h = (-0.794, 2.099, 15, 3) if v.c else (0, 3.196, 21, 3) if v.s else (0, 3.306, 19, 3)
    dz = face(v, x, y + 0.036)[2] - face(v, x, y - 0.036)[2]
    pitch = atan(-dz / 0.072)
    return (x, y, face(v, x, y, 0.012)[2]), w, h, degrees(pitch)


def indicator(m, c, v):
    m.group = "shell"
    (x, y, z), w, h, angle = sign(v)
    up = (0, cos(angle * pi / 180), -sin(angle * pi / 180))
    front = cross(X, up)
    frame = (x, y, z)
    m.box(c["carbon"], add(frame, scale(front, -0.063)), (w / 16 + 0.092, h / 16 + 0.073, 0.112), 0.022, up=up)
    m.panel(c["matrix"], add(frame, scale(front, -0.004)), w / 16 + 0.019, h / 16 + 0.018, up=up, r=0.005)
    if v.c:
        m.group = "lining"
        m.box(c["seal"], add(frame, scale(front, -0.144)), (w / 16 + 0.033, h / 16 + 0.047, 0.083), 0.019, up=up)
        m.panel(c["intake"], (x, y, z - 0.197), 0.591, 0.09, right=scale(X, -1), up=up)
    else:
        m.group = "lining"
        m.box(c["blacksteel"], add(frame, scale(front, -0.142)), (w / 16 + 0.204, h / 16 + 0.104, 0.114), 0.047, up=up)
    # Anti-glare roller and partially lowered blind on the non-driving pane.
    m.group = "lining"
    if v.c:
        panel = [(-0.793, 2.741, 1.02, 0.377), (0.796, 2.908, 0.987, 0.077)]
    elif v.x:
        panel = [(0, 3.025, 2.253, 0.185)]
    else:
        panel = [(-0.526, 2.963, 1.116, 0.137), (0.584, 3.011, 1.018, 0.073)]
    for xx, yy, ww, hh in panel:
        zz = min(face(v, xx + q * ww / 2, yy + hh / 2)[2] for q in (-1, 1)) - 0.083
        m.box(c["blind"], (xx, yy, zz), (ww - 0.012, hh, 0.023))
        m.pipe(c["anodised"], [(xx - ww / 2, yy - hh / 2, zz), (xx + ww / 2, yy - hh / 2, zz)], 0.013, 6)
        m.pipe(c["blacksteel"], [(xx - ww / 2, yy + hh / 2, zz), (xx + ww / 2, yy + hh / 2, zz)], 0.034, 7)


def light(m, c, v, x, y, r, *, marker=False, driving=True, projection=0.039, array=False):
    """Optical assembly with a passive lens and separately switched running lights."""
    front = normal(v, x, y)
    right = unit(cross(Y, front))
    up = cross(front, right)

    def loc(d):
        return add(face(v, x, y), scale(front, d + projection))

    m.group = "shell"
    rim = 0.009 if array else 0.021
    m.pipe(c["doorseal"], [loc(-0.059), loc(-0.008)], r + rim, 20)
    m.pipe(c["axle" if v.c else "steel"], [loc(-0.011), loc(0.001)], r + rim * 0.49, 20)
    idle = ("grey_led" if driving else "park_led") if array else ("dull" if marker else "unlit")
    circle(m, c[idle], loc(0.003), r, right, up, n=20)
    if driving:
        m.group = "head_lights"
        circle(m, c["day_led" if array else "lamp_on"], loc(0.005), r, right, up, n=20)
    if marker:
        m.group = "tail_lights"
        circle(m, c["red_led" if array else "tail_on"], loc(0.005), r, right, up, n=20)
    m.group = "shell"


def headlights(m, c, v, s):
    m.group = "shell"
    if v.s:
        # Each side of the shield follows the bowed skirt. One flat triangle
        # would sink through the skin halfway across the housing.
        outline = [
            (0.756, 1.224, 1.242),
            (0.788, 1.165, 1.254),
            (0.822, 1.126, 1.267),
            (0.865, 1.094, 1.283),
            (0.928, 1.079, 1.308),
            (1.016, 1.079, 1.34),
            (1.113, 1.08, 1.381),
            (1.214, 1.082, 1.42),
            (1.29, 1.084, 1.448),
            (1.345, 1.085, 1.465),
            (1.358, 1.094, 1.459),
        ]
        for offset, material, amount in [
            (0.009, "doorseal", 1.022),
            (0.014, "lip", 1),
            (0.019, "windowrubber", 0.966),
            (0.024, "headlamp_bowl", 0.891),
        ]:
            for (a, lo, hi), (b, low, high) in pairwise(outline):
                coords = [
                    (1.089 + (u - 1.089) * amount, 1.225 + (y - 1.225) * amount)
                    for u, y in ((a, lo), (b, low), (b, high), (a, hi))
                ]
                m.face(
                    c[material],
                    [face(v, s * u, y, offset) for u, y in coords],
                    [((u - 0.729) / 0.658, (y - 1.041) / 0.471) for u, y in coords],
                    reverse=s < 0,
                )
        light(m, c, v, 1.208 * s, 1.246, 0.09, projection=0.042)
        light(m, c, v, 0.987 * s, 1.203, 0.08, driving=False, projection=0.038)
        for bx, by in ((0.806, 1.229), (1.328, 1.417), (1.328, 1.124), (0.948, 1.103)):
            circle(m, c["steel"], face(v, s * bx, by, 0.031), 0.008, unit(cross(Y, normal(v, bx * s, by))), n=6)
        light(m, c, v, 0.911 * s, 3.16, 0.092, marker=True, projection=0.006, array=True)
        # Roof horns with hood, black foot and silver cap.
        x = 0.984 * s
        a = face(v, x, top(v, x) - 0.063)
        b = add(a, (0.016 * s, 0.058, -0.011))
        m.pipe(c["ochre"], [add(a, (0, -0.034, -0.021)), add(a, (0, 0.012, 0.007))], 0.114, 14)
        m.pipe(c["yellow"], [add(a, (0, -0.035, -0.033)), b], 0.089, 14)
        m.pipe(c["lip"], [b, add(b, (0, 0.016, 0.003))], 0.092, 14)
        m.pipe(c["under"], [add(b, (0, 0.017, 0.004)), add(b, (0, 0.021, 0.004))], 0.077, 14)
    elif v.c:
        for x, y, w, h, d, t in [
            (1.041, 3.186, 0.371, 0.207, 0.009, "beam"),
            (1.041, 3.184, 0.352, 0.186, 0.017, "ochre"),
            (1.041, 3.181, 0.313, 0.163, 0.019, "yellow"),
        ]:
            m.box(c[t], face(v, x * s, y, d - 0.041), (w, h, 0.082), h * 0.475, 4)
        light(m, c, v, 1.052 * s, 3.179, 0.076, marker=True, projection=0.029, array=True)
        for x, y, r in ((1.195, 1.106, 0.095), (0.837, 1.111, 0.092)):
            m.box(c["under"], face(v, x * s, y, -0.047), (0.318, 0.287, 0.195), 0.096, 3)
            m.panel(c["axle"], face(v, x * s, y, 0.054), 0.298, 0.266, r=0.092, steps=4)
            m.panel(c["beam"], face(v, x * s, y, 0.057), 0.273, 0.237, r=0.089, steps=4)
            light(m, c, v, x * s, y, r, driving=x > 1, projection=0.071)
    else:
        # On the 100 the red LED is inboard, alongside a separate white marker.
        x = 1.005 * s
        axis = normal(v, x, 3.348)
        right = unit(cross(Y, axis))
        up = cross(axis, right)
        centre = face(v, x, 3.348)
        m.box(c["windowrubber"], add(centre, scale(axis, -0.022)), (0.358, 0.197, 0.057), 0.017, right=right, up=up)
        m.panel(c["lip"], add(centre, scale(axis, 0.007)), 0.334, 0.17, right=right, up=up, r=0.012)
        light(m, c, v, 0.923 * s, 3.35, 0.064, marker=True, driving=False, projection=0.019, array=True)
        light(m, c, v, 1.087 * s, 3.35, 0.064, projection=0.019, array=True)
        for x, r in ((1.207, 0.088), (0.988, 0.078)):
            p = face(v, x * s, 1.411)
            axis = normal(v, x * s, 1.411)
            m.pipe(c["yellow"], [add(p, scale(axis, -0.112)), add(p, scale(axis, 0.023))], 0.137, 18)
            m.pipe(c["dirt"], [add(p, scale(axis, 0.021)), add(p, scale(axis, 0.029))], 0.115, 18)
            light(m, c, v, x * s, 1.411, r, driving=x > 1, projection=0.043)


def fittings(m, c, v, s):
    m.group = "shell"
    if v.x:
        # Anti-climbers of four horizontal blades.
        m.box(c["under"], (s * 1.229, 0.941, v.nose - 0.185), (0.343, 0.354, 0.397), 0.028)
        for y in (0.798, 0.884, 0.97, 1.056):
            m.box(c["strut"], (s * 1.227, y, v.nose - 0.095), (0.391, 0.043, 0.359), 0.009, 1)
            m.panel(c["polish"], (s * 1.227, y + 0.003, v.nose + 0.086), 0.387, 0.028)
        m.box(c["carbon"], (0.509 * s, 1.034, v.nose - 0.137), (1.019, 0.199, 0.212))
        m.panel(c["strut"], (s * 0.485, 1.011, v.nose - 0.029), 0.971, 0.112)
    elif v.c:
        m.box(c["beam"], (0.694 * s, 0.972, v.nose - 0.692), (1.295, 0.129, 1.113), 0.047)
        m.box(c["box"], (s * 0.918, 0.796, v.nose - 0.236), (0.384, 0.315, 0.309), 0.041)
        m.box(c["under"], (s * 0.918, 0.622, v.nose - 0.051), (0.422, 0.458, 0.071), 0.044, up=unit((0, 1, -0.839)))
        m.panel(c["mesh"], (s * 0.918, 0.792, v.nose - 0.077), 0.332, 0.078)
        m.pipe(c["axle"], [(s * 0.831, 0.836, v.nose - 0.122), (s * 0.952, 0.698, v.nose - 0.354)], 0.026, 6)
        m.pipe(c["doorseal"], [(s * 0.901, 1.526, v.shoulder - 0.042), (s * 1.233, 1.684, v.shoulder - 0.021)], 0.037)
        for y in (1.133, 1.446, 1.733, 2.144, 2.659, 3.044):
            circle(m, c["joint"], face(v, s * 1.481, y, 0.008), 0.011, unit(cross(Y, normal(v, s * 1.481, y))), n=6)
    elif s > 0:
        m.box(c["fender"], face(v, 0.99, 0.675, -0.021), (0.224, 0.463, 0.064), 0.098, 3)
        m.panel(c["mesh"], face(v, 0.991, 0.682, 0.021), 0.187, 0.404, r=0.092)
        for k in range(5):
            y = 0.533 + k * 0.064
            m.pipe(c["joint"], [face(v, u, y, 0.026) for u in (0.919, 1.059)], 0.009, 5)
    # Vision aids. Ball mounts, asymmetric arm, lower convex mirror and casing.
    x = v.half_width
    if v.c:
        z = v.shoulder - 0.178
        m.box(c["carbon"], (s * (x + 0.034), 2.541, z), (0.145, 0.498, 0.147), 0.042)
        m.box(c["black"], (s * (x + 0.107), 2.549, z - 0.042), (0.098, 0.425, 0.139), 0.02)
        m.panel(c["bluegrey"], (s * (x + 0.105), 2.549, z - 0.113), 0.078, 0.389, scale(X, -1), r=0.024)
        return
    z = v.shoulder - (0.277 if v.s else 0.485)
    for t in (-1, 1):
        y = 2.348 + t * 0.345
        m.pipe(
            c["black"],
            [
                (s * (x + 0.014), y, z),
                (s * (x + 0.155), y, z + 0.066),
                (s * (x + 0.193), y - t * 0.075, z + 0.115),
                (s * (x + 0.192), 2.348 + t * 0.162, z + 0.108),
            ],
            0.021,
            6,
        )
    pos = (s * (x + 0.196), 2.37, z + 0.102)
    a = unit((-1, 0, -s * 0.37))
    m.box(c["black"], pos, (0.182, 0.41, 0.087), 0.043, right=a)
    m.panel(c["bluegrey"], add(pos, scale(cross(a, Y), 0.045)), 0.143, 0.351, right=a, r=0.035)
    m.box(c["under"], add(pos, (0, 0.289, 0.018)), (0.131, 0.127, 0.072), 0.028, right=a)
    m.panel(c["steel"], add(pos, (s * 0.016, 0.289, -0.022)), 0.095, 0.084, right=a, r=0.025)


def wipers(m, c, v):
    if v.s:
        arms = [
            (0.084, 1.914, -0.253, 2.103, -0.952, -0.044, 2.149),
            (0.883, 1.911, 0.632, 2.148, 0.135, 1.091, 2.205),
        ]
    elif v.x:
        arms = [
            (0.317, 1.916, 0.081, 2.003, -0.316, 0.479, 2.059),
            (-0.222, 1.936, -0.501, 2.039, -0.954, -0.058, 2.094),
        ]
    else:
        arms = [(0.794, 2.982, 0.497, 2.534, 0.473, 0.519, 2.134)]
        for s in (-1, 1):
            m.box(c["doorseal"], face(v, s * 0.794, 2.957), (0.162, 0.092, 0.066), 0.033)
    m.group = "shell"
    for x, y, mx, my, a, b, h in arms:
        m.pipe(c["under"], [face(v, x, y, -0.049), face(v, x, y, 0.059)], 0.047, 9)
        for d in (-1, 1):
            m.pipe(
                c["joint"],
                [
                    face(v, x + d * 0.019, y, 0.053),
                    face(v, mx + d * 0.012, my, 0.044),
                    face(v, (a + b) / 2, my, 0.021),
                ],
                0.009,
                6,
            )
        m.pipe(
            c["windowrubber"],
            [face(v, a + (b - a) * t, h + (2 * my - 2 * h) * t, 0.014) for t in (0, 0.21, 0.387, 0.614, 0.788, 1)],
            0.016,
            6,
        )
        m.pipe(
            c["black"],
            [
                face(v, a + (b - a) * t, h + (2 * my - 2 * h) * t, 0.032 if t == 0.5 else 0.018)
                for t in (0.188, 0.5, 0.816)
            ],
            0.011,
            5,
        )


def cab_end(m, c, v, skin):
    loft(m, c, v, skin)
    indicator(m, c, v)
    wipers(m, c, v)
    for s in (-1, 1):
        headlights(m, c, v, s)
        fittings(m, c, v, s)
    for number in v.fleet[::2]:
        m.group = "number_" + number
        centre = (-1.097, 1.78) if v.s else (-1.123, 1.757) if v.c else (-1.048, 1.734)
        patch(m, c[number], v, centre, 0.449 if not v.c else 0.391, 0.177 if v.x else 0.158, 0.009)
    m.group = "shell"
