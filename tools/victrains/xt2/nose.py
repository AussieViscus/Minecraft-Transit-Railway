"""Loft the driving end from horizontal sections. The aperture, the swept
yellow rail and the removable coupler fairing all follow the same surface.
Positive X is the seated driver's left and positive Z points out of the cab.
"""

from itertools import pairwise
from math import atan, atan2, ceil, cos, degrees, hypot, sin, tau

from hcmt.mesh import X, Z, add, cross, lerp, scale, sub, unit
from metro.geometry import circle, lathe

from .body import HEAD, SILL
from .paint import livery_uv
from .running import coupling
from .stock import CROWN, STOCK

# Height, foremost Z, black surround, outer yellow, start of cheek radius.
# The first three rows instead describe the arch under the rescue coupling.
RINGS = [
    (0.326, 12.233, 0.713, 0.852, 1.023),
    (0.492, 12.312, 0.571, 0.839, 1.093),
    (0.563, 12.356, 0.521, 0.832, 1.13),
    (0.598, 12.369, 0.467, 0.838, 1.141),
    (0.736, 12.386, 0.466, 0.823, 1.15),
    (0.927, 12.4, 0.464, 0.799, 1.156),
    (0.989, 12.393, 0.464, 0.761, 1.161),
    (1.045, 12.387, 0.464, 0.689, 1.165),
    (1.084, 12.377, 0, 0, 1.165),
    (1.093, 12.373, 0, 0.362, 1.165),
    (1.149, 12.356, 0, 0.544, 1.164),
    (SILL, 12.352, 0.235, 0.582, 1.164),
    (1.171, 12.349, 0.371, 0.612, 1.163),
    (1.221, 12.337, 0.535, 0.692, 1.162),
    (1.323, 12.299, 0.66, 0.814, 1.175),
    (1.474, 12.247, 0.788, 0.94, 1.187),
    (1.616, 12.189, 0.868, 1.019, 1.177),
    (1.741, 12.14, 0.934, 1.087, 1.198),
    (1.877, 12.086, 0.989, 1.128, 1.224),
    (2.008, 12.029, 1.018, 1.151, 1.245),
    (2.086, 11.995, 1.028, 1.16, 1.25),
    (2.123, 11.979, 1.034, 1.166, 1.252),
    (2.545, 11.796, 1.076, 1.209, 1.249),
    (3.107, 11.552, 1.134, 1.256, 1.281),
    (3.152, 11.532, 1.139, 1.262, 1.284),
    (HEAD, 11.501, 1.144, 1.266, 1.289),
    (HEAD + 0.012, 11.495, 1.145, 1.267, 1.291),
    (3.322, 11.459, 1.151, 1.268, 1.293),
    (3.409, 11.421, 1.151, 1.267, 1.288),
    (3.451, 11.403, 1.135, 1.260, 1.28),
    (3.48, 11.39, 1.098, 1.241, 1.271),
    (3.518, 11.37, 1.057, 1.226, 1.253),
    (3.547, 11.352, 1.001, 1.204, 1.228),
    (3.611, 11.31, 0.974, 1.157, 1.182),
    (3.663, 11.248, 0.936, 1.105, 1.134),
    (CROWN, 11.155, 0.869, 1.044, 1.069),
]
SHOULDER = [
    (0.326, 1.118),
    (0.492, 1.277),
    (0.989, 1.329),
    (1.093, 1.424),
    (SILL, 1.431),
    (HEAD, 1.431),
    (HEAD + 0.012, 1.499),
    (3.547, 1.499),
    (3.611, 1.469),
    (3.663, 1.396),
    (CROWN, 1.254),
]
RAKE = 0.434
UP = unit((0, 1, -RAKE))
DEPTH = [(r[0], r[1]) for r in RINGS]
JOINT = [
    (0.326, 0.852),
    (0.492, 0.849),
    (0.736, 0.848),
    (0.927, 0.907),
    (0.989, 0.918),
    (1.045, 0.902),
    (1.084, 0.871),
    (1.323, 0.814),
    (1.474, 0.788),
]


def surface(x, y, h=0):
    # Return the cheeks behind the draft face. Only the removable centre
    # panel extends to the very tip, leaving clearance at a coupled pair.
    recess = lerp(abs(x), [(0.464, 0), (0.82, 0.064), (1.017, 0.123), (1.255, 0.135)])
    return x, y, lerp(y, DEPTH) - 0.055 * x * x + h - recess * lerp(y, [(0.954, 1), (1.474, 0.474), (1.877, 0)])


def sign():
    return surface(0, 3.283, 0.016), 18, 3, degrees(atan(RAKE))


def ring(s, spec):
    y, _, a, b, end = spec
    w = lerp(y, SHOULDER)
    back = STOCK.shoulder + lerp(y, [(0.326, 0.55), (0.598, 0.29), (0.989, 0)])
    edge = min(0.1, a * 0.5)
    # From the centre of the glass to the return wrapping round the side.
    row = [surface(s * x, y) for x in (0, 0.33 * (a - edge), 0.67 * (a - edge), a - edge, a - 0.24 * edge, a, b, end)]
    z0 = row[-1][2]
    row.extend(
        (s * (end + (w - end) * u), y, z0 - (z0 - back) * v)
        for u, v in (
            (0.27, 0.026),
            (0.488, 0.068),
            (0.681, 0.137),
            (0.829, 0.244),
            (0.924, 0.401),
            (0.981, 0.628),
            (1, 1),
        )
    )
    # Crown rolled over the upper edge of the windscreen. The full-height
    # shoulder still lands exactly on the extruded side and roof profiles.
    if y > 3.32:
        row = [(x, h - min(1, (y - 3.32) * 6) * 0.037 * x * x * min(1, (z - back) * 3), z) for x, h, z in row]
    if y == 1.474:
        # The lower edge of the fixed black panel arches over the coupler.
        row[:6] = [surface(x, h - 0.036 * (x / a) ** 2) for x, h, z in row[:6]]
    return row


def cut(row, s):
    # Insert a vertex along the cover seam so the open and closed variants
    # share every edge with the fixed headlamp panels. At the upper corner
    # the seam crosses the yellow stripe and meets the windscreen mask.
    if row[0][1] == 1.474:
        return row[:6] + row[5:]
    y = row[0][1]
    return row[:7] + [surface(s * lerp(y, JOINT), y)] + row[7:]


def face_normal(p, s):
    x, y, _ = p
    dx = sub(surface(x + 0.034, y), surface(x - 0.034, y))
    dy = sub(surface(x, y + 0.034), surface(x, y - 0.034))
    return scale(unit(cross(dx, dy)), s)


def cover_strip(m, c, lower, upper, s):
    # The yellow and black fields each taper to a single point on the
    # centreline. Subdivide them on the same horizontal grid as the blue
    # moulding. Long thin triangles crossing the whole car create ridges.
    m.group = "coupler_cover"
    y = (lower[0][1] + upper[0][1]) / 2

    def field(row, index):
        height = row[0][1]
        edge = 6 if y > 1.323 else 7
        if height == 1.474:
            return row[:6] if not index else [row[5]]
        if height < 1.084:
            start = abs(row[3][0]) if y < 0.598 else 0
            bounds = [start] * 3 + [abs(row[edge][0])]
        else:
            bounds = [abs(row[i][0]) for i in (0, 5, 6, edge)]
        a, b = bounds[index : index + 2]
        grid = [i * 0.048 for i in range(1, 20) if a + 0.001 < i * 0.048 < b - 0.001]
        return [surface(s * x, height) for x in ([a, *grid, b] if b > a else [a])]

    for k, mat in enumerate(("tint", "yellow", "bluechin")):
        bottom, top = field(lower, k), field(upper, k)
        i = j = 0
        while i + 1 < len(bottom) or j + 1 < len(top):
            if j + 1 == len(top) or (i + 1 < len(bottom) and abs(bottom[i + 1][0]) < abs(top[j + 1][0])):
                tri = [bottom[i], bottom[i + 1], top[j]]
                i += 1
            else:
                tri = [bottom[i], top[j + 1], top[j]]
                j += 1
            m.face(c[mat], tri, normals=[face_normal(p, s) for p in tri], reverse=s < 0)
            m.face(c["blacksteel"], tri, reverse=s > 0)


def loft(m, c):
    for s in (-1, 1):
        rows = [ring(s, spec) for spec in RINGS]
        bowls = [[], []]
        for lower, upper in pairwise(rows):
            y = (lower[0][1] + upper[0][1]) / 2
            chin = y < 1.474
            seam = 6 if y > 1.323 else 7
            if chin:
                lower, upper = cut(lower, s), cut(upper, s)
                a, b = lower[seam], upper[seam]
                m.group = "recess"
                # Recessed blue return, mounting flange and inner black liner.
                for t, u, key in ((0, 0.037, "bluechin"), (0.037, 0.059, "steel"), (0.059, 0.763, "ebony")):
                    m.face(c[key], [add(p, (0, 0, -r)) for p, r in ((a, t), (b, t), (b, u), (a, u))], reverse=s < 0)
                m.group = "shell"
                m.pipe(c["blueedge"], [a, b], 0.005, 6, False)
                cover_strip(m, c, lower, upper, s)
            # Leave a real opening through the face. Each reflector is
            # recessed behind the painted fairing, including the lower pair
            # which sit in the shadow of the moulded horizontal crease.
            low = 0.598 < y < 0.927
            high = 1.171 < y < 1.616
            start = 6 + chin
            if low or high:
                strips = bowls[int(high)]
                if not strips:
                    strips.append(lower[start : start + 4])
                strips.append(upper[start : start + 4])
            for i in range(seam if chin else 0, len(lower) - 1):
                if (low or high) and start <= i < start + 3:
                    continue
                q = [lower[i], lower[i + 1], upper[i + 1], upper[i]]
                reverse = s < 0
                if i < 3 and 2.123 < y < 3.107:
                    uv = [(0.5 + x * 0.469, (v - 2.123) / 0.984) for x, v, z in q]
                    m.group = "glass"
                    m.face(c["glass_screen"], q, uv, reverse=reverse)
                    m.face(c["glass_pilot_inside"], q, uv, reverse=not reverse)
                    continue
                m.group = "shell"
                mat = "bluechin" if y < 1.41 else "bluecap"
                uv = None
                if i >= 10 + chin and SILL < y < HEAD:
                    mat = "mc"
                    uv = [livery_uv(z, v) for x, v, z in q]
                if i < 5 and 1.149 < y < 3.48:
                    mat = "ebony" if i == 4 else "tint" if y < 1.474 else "matrix" if y > 1.87 else "frame"
                if (i == 5 and y > 1.084) or (y > 3.48 and i < 7) or (chin and i == 6 and y > 1.323):
                    mat = "yellow"
                m.face(c[mat], q, uv, reverse=reverse)
                m.group = "lining"
                m.face(c["graphite" if y > 1.75 else "blacksteel"], q, reverse=not reverse)
            # Inner surface of the A pillar, from the wall lining round to the mask.
            if SILL < y < HEAD:
                m.group = "lining"
                _, y0, z0 = lower[-1]
                _, y1, z1 = upper[-1]
                m.face(
                    c["panel"],
                    [(s * 1.358, y0, z0), (s * 1.358, y1, z1), upper[10 + chin], lower[10 + chin]],
                    reverse=s < 0,
                )
            if y < 0.598:
                p, q = lower[3], upper[3]
                m.group = "coupler_cover"
                m.face(c["ebony"], [p, q, add(q, (0, 0, -0.296)), add(p, (0, 0, -0.296))], reverse=s < 0)
            if y < 0.989:
                m.group = "shell"
                m.face(
                    c["under"],
                    [lower[-1], upper[-1], (0, upper[0][1], upper[-1][2]), (0, lower[0][1], lower[-1][2])],
                    reverse=s < 0,
                )
        for upper, patch in enumerate(bowls):
            recessed_lamp(m, c, s, patch, upper)
        # Crown radius and individual undersides for the fixed side pods.
        m.group = "shell"
        top = rows[-1]
        for a, b in pairwise(top):
            m.face(c["yellow"], [(0, top[0][1], top[-1][2]), a, b], reverse=s < 0)
        foot = cut(rows[0], s)
        base = (foot[7][0], foot[0][1], foot[-1][2])
        for i in range(3, len(foot) - 1):
            m.group = "coupler_cover" if i < 7 else "shell"
            m.face(c["under"], [base, foot[i], foot[i + 1]], reverse=s > 0)
        mask = next(row for row in rows if row[0][1] == 1.474)
        m.group = "recess"
        for a, b in pairwise(mask[:6]):
            m.face(c["black"], [a, b, add(b, (0, 0, -0.831)), add(a, (0, 0, -0.831))], reverse=s > 0)
        m.group = "shell"
        m.pipe(c["black"], [add(p, (0, 0, 0.003)) for p in mask[:6]], 0.008, 6, False)
        # The roof sheet meets the cab shell on the last section.
        m.group = "lining"
        m.panel(
            c["panel"], (s * 0.627, CROWN - 0.005, (STOCK.shoulder + 11.047) / 2), 1.254, 11.047 - STOCK.shoulder, X, Z
        )
        m.group = "shell"
        hand = [add(row[5], (0, 0, 0.004)) for row in rows if 1.474 <= row[0][1] <= 3.48]
        m.pipe(c["rubber"], hand, 0.011, 6, False)
        top = next(row for row in rows if row[0][1] == 3.48)
        m.pipe(c["windowrubber"], [add(p, (0, 0, 0.004)) for p in top[:6]], 0.013, 7, False)
        m.pipe(c["ochre"], [row[5] for row in rows if row[0][1] >= 3.48], 0.005, 5)
        split = cut(next(row for row in rows if row[0][1] == 1.093), s)
        m.pipe(
            c["windowrubber"],
            split[7:11] + [rows[k][j] for k, j in ((8, 10), (7, 11), (6, 12), (6, 13), (6, 14))],
            0.006,
            6,
        )
        for y, half in ((1.871, 0.993), (2.013, 1.018)):
            m.pipe(
                c["charcoal"],
                [surface(s * x * half, y - 0.036 * x * x, 0.007) for x in (0, 0.25, 0.5, 0.75, 1)],
                0.004,
                5,
                False,
            )
    m.group = "coupler_cover"
    m.box(c["ebony"], (0, 0.642, 12.12), (0.935, 0.092, 0.382), 0.032)
    m.box(c["under"], (0, 0.544, 11.526), (1.875, 0.415, 1.019), 0.073)
    m.box(c["black"], (0, 0.547, 12.137), (0.379, 0.112, 0.243), 0.04)
    m.pipe(c["silver"], [(0, 0.55, 12.193), (0.271, 0.382, 12.263)], 0.015, 7)
    m.group = "shell"
    for s in (-1, 1):
        m.pipe(c["polish"], [(s * 0.862, 0.402, 12.113), (s * 0.862, 0.276, 12.113)], 0.016, 6)
        m.pipe(c["blacksteel"], [(s * 0.862, 0.303, 12.113), (s * 0.862, 0.348, 12.113)], 0.024, 6)


def recessed_lamp(m, c, s, patch, upper):
    # Project each boundary edge down onto a succession of rolled lips.
    # Keep every loft vertex on the edge so the bowl cannot open a crack
    # at a panel joint, even when the removable panel is off.
    x, y = (1.109, 1.355) if upper else (1.074, 0.78)
    depth = 0.044 if upper else 0.083
    centre = surface(s * x, y, -depth)
    right = unit((1, 0, -0.142 * s))
    up = unit(cross(unit(cross(right, (0, 1, -0.151 if upper else 0.012))), right))
    axis = cross(right, up)
    boundary = patch[0] + [q[-1] for q in patch[1:-1]] + patch[-1][::-1] + [q[0] for q in patch[-2:0:-1]]

    def angle(p):
        return atan2(p[1] - y, p[0] * s - x)

    def contour(p):
        t = angle(p)
        u, v = cos(t), sin(t)
        direction = add(scale(right, s * u), scale(up, v))
        radius = min(0.143, hypot(p[0] * s - x, p[1] - y) * 0.986)
        bx, by = x + radius * u, y + radius * v
        # Interpolate on the actual cheek radius where it falls away to
        # the side. A circular rim on a flat plane leaves a pointed ridge.
        bz = lerp(by, [(row[0][1], lerp(bx, [(sx * s, sz) for sx, _, sz in row])) for row in patch])
        bead = (s * bx, by, bz)
        bowl = [
            add(add(centre, scale(direction, r)), scale(axis, d))
            for r, d in ((0.116, 0.021), (0.109, 0.011), (0.097, 0.008), (0.092, 0.004))
        ]
        return [p, bead, *bowl]

    m.group = "shell"
    rings = []
    for a, b in pairwise(boundary + [boundary[0]]):
        count = ceil(((angle(b) - angle(a)) % tau) * 28 / tau)
        assert 0 < count < 15
        for j in range(count):
            rings.append(contour(add(a, scale(sub(b, a), j / count))))
    for a, b in pairwise(rings + [rings[0]]):
        for i, mat in enumerate(("bluechin", "bluechin", "blueedge", "frame", "rubber")):
            q = [a[i], b[i], b[i + 1], a[i + 1]]
            m.face(c[mat], q, normals=[face_normal(p, s) for p in q] if not i else None, reverse=s < 0)
    lens(m, c, centre, right, up, 0.098)


def marker(m, c, s, x, r, high_beam=False):
    right = unit((1, 0, -0.11 * x * s))
    up = unit(cross(unit(cross(right, UP)), right))
    lens(m, c, surface(s * x, 3.288, 0.007), right, up, r, True, high_beam)


def lens(m, c, o, right, up, r, marker=False, high_beam=False):
    axis = cross(right, up)

    def disc(key, h, k):
        circle(m, c[key], add(o, scale(axis, h)), r * k, right, up, 20)

    m.group = "shell"
    disc("windowrubber", 0.006, 1.06)
    disc("headlamp_bowl", 0.008, 0.93)
    disc("grey_led" if marker else "unlit", 0.010, 0.821)
    if not high_beam:
        m.group = "head_lights"
        disc("day_led", 0.013, 0.805)
        if marker:
            m.group = "tail_lights"
            disc("red_led", 0.013, 0.805)


def lower_fairing(m, c, s):
    # The lower headlamp sits beneath a crease which dies out in the
    # coupler cover. Taper both the upper lip and recessed blue underside.
    edge = [
        (0.453, 0.926, 0.002, 0.007),
        (0.798, 0.946, 0.025, 0.031),
        (0.912, 0.952, 0.039, 0.038),
        (1.059, 0.957, 0.042, 0.039),
        (1.127, 0.958, 0.039, 0.037),
        (1.189, 0.949, 0.023, 0.025),
        (1.224, 0.939, 0.014, 0.019),
    ]
    for (x, y, u, t), (x1, y1, u1, t1) in pairwise(edge):
        m.group = "coupler_cover" if x < 0.912 else "shell"
        p, q = surface(s * x, y, u), surface(s * x1, y1, u1)
        m.face(c["bluechin"], [p, q, surface(s * x1, y1 + t1, -0.01), surface(s * x, y + t, -0.01)], reverse=s < 0)
        m.face(c["blueedge"], [surface(s * x, y - t, 0.001), surface(s * x1, y1 - t1, 0.001), q, p], reverse=s < 0)
    m.group = "recess"
    x, y, u, t = edge[2]
    m.face(c["blueedge"], [surface(s * x, y + dy, dz) for dy, dz in ((-t, 0.001), (0, u), (t, -0.01))], reverse=s < 0)


def build(m, c, car):
    loft(m, c)
    coupling(m, c, car)
    for s in (-1, 1):
        m.group = "shell"
        lower_fairing(m, c, s)
        marker(m, c, s, 0.883, 0.095, True)
        marker(m, c, s, 0.685, 0.066)
    o, w, h, _ = sign()
    m.group = "shell"
    m.box(c["matrix"], add(o, scale(cross(X, UP), -0.04)), (w / 16 + 0.065, h / 16 + 0.047, 0.067), 0.009, up=UP)
    m.panel(c["tint"], add(o, scale(cross(X, UP), -0.004)), w / 16 + 0.009, h / 16 + 0.009, up=UP)
    for x in (-0.74, 0.74):
        lathe(
            m,
            c["rubber"],
            surface(x, 1.993, 0.035),
            [(-0.041, 0.062), (0, 0.044), (0.021, 0.024)],
            cross(X, UP),
            UP,
            10,
        )
        circle(m, c["silver"], surface(x, 2.009, 0.056), 0.014, X, UP, 10)
    # Two unequal, parked pantograph wipers. One stands up against the left pillar.
    for path, blade in [
        (
            [(0.74, 1.991), (0.511, 2.054), (0.367, 2.09), (0.136, 2.122), (0.02, 2.106)],
            [(0.603, 2.083), (-0.583, 2.083)],
        ),
        (
            [(-0.74, 1.991), (-0.815, 2.143), (-0.916, 2.396), (-0.94, 2.525), (-0.946, 2.55)],
            [(-0.841, 2.127), (-0.991, 2.982)],
        ),
    ]:
        m.pipe(c["black"], [surface(x, y, 0.065) for x, y in path], 0.016, 7)
        a, b = blade
        m.pipe(
            c["rubber"],
            [surface(a[0] + (b[0] - a[0]) * i / 4, a[1] + (b[1] - a[1]) * i / 4, 0.024) for i in range(5)],
            0.013,
            6,
        )
        for i in (0.24, 0.76):
            x, y = path[-1]
            m.pipe(
                c["frame"],
                [surface(x, y, 0.061), surface(a[0] + (b[0] - a[0]) * i, a[1] + (b[1] - a[1]) * i, 0.031)],
                0.009,
                6,
            )
    for x in (-0.716, 0, 0.716):
        circle(m, c["black"], surface(x, 1.647, 0.005), 0.027, X, UP, 10)
        circle(m, c["lip"], surface(x, 1.647, 0.007), 0.011, X, UP, 8)
    m.group = "coupler_cover"
    m.panel(c["transport"], surface(0, 1.317, 0.009), 0.352, 0.283, up=unit((0, 1, -0.363)))
    for num in car.numbers:
        m.group = "number_" + num
        m.panel(c[num], surface(-0.358, 1.944, 0.008), 0.565, 0.171, right=unit((1, 0, 0.04)), up=UP)
    m.group = "lining"
    m.box(c["rubber"], (0, 3.23, 11.245), (2.285, 0.29, 0.337), 0.038)
    m.pipe(c["blacksteel"], [(-1.029, 3.094, 11.355), (1.029, 3.094, 11.355)], 0.037, 8)
    for group, y in (("visor", 2.911), ("sunblind", 2.464)):
        m.group = group
        m.box(c["blind"], (0, (3.102 + y) / 2, 11.365), (1.963, 3.102 - y, 0.012))
        m.pipe(c["anodised"], [(-0.995, y, 11.365), (0.995, y, 11.365)], 0.011, 6)
