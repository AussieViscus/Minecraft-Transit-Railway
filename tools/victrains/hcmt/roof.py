"""HCMT roof equipment, built in the same local coordinates as the car body.

Keep the pack's pantograph arms and wire contact positions. The AC condensers
face the car centre. Each driving car also has a separate single-fan unit.
"""

from math import cos, sin, tau

import numpy as np
from PIL import Image, ImageDraw

from .art import bitmap, gradient, rgb
from .mesh import Mesh, X, Y, Z, scale

# Centres of the two long housings. The short cab unit sits farther forward.
CONDENSERS = {"tc": (-6.30, 4.073), "dt": (-5.70, 5.70), "dmp": (-6.00, 3.58), "mp": (-6.00, 3.58)}
CAB_UNIT = 8.621


def textures(c):
    # Project the roof as one sheet. Mapping the old metal tile separately
    # on each segment of the crown produced a tight interference pattern.
    s, t = np.meshgrid(np.linspace(-1, 1, 768), np.linspace(0, 1, 126))
    seam = np.mod(12 * s + 0.5, 1) - 0.5
    ribs = 20 * np.exp(-(((seam + 0.083) / 0.069) ** 2)) - 42 * np.exp(-((seam / 0.071) ** 2))
    edge = 1 - 0.31 * np.power(abs(s), 6)
    noise = np.random.default_rng(9001)
    val = (179 + ribs + 5 * np.cos(s * 21) + noise.normal(0, 1.8, s.shape)) * edge
    val -= 12 * np.exp(-(((t - 0.5) / 0.31) ** 2))
    c.put("roof_ribs", bitmap(val[:, :, None] + [-2, 4, 8]))

    # Circular axial fan, radial stays, black blades and a stainless centre cap.
    u, v = np.meshgrid(np.linspace(-1, 1, 256), np.linspace(-1, 1, 256))
    rad = np.hypot(u, v)
    angle = np.arctan2(v, u)
    base = 39 + 8 * np.sin(angle * 9 + rad * 2.3)
    base += 21 * (np.cos(9 * angle + rad * 2.3) > 0.19)
    base += 19 * np.exp(-np.square(np.sin(15 * np.pi * rad) * 3.1))
    base += 38 * np.exp(-np.square(np.sin(4 * angle) * 36 * rad))
    base[rad < 0.25] = (183 + u * 53 - v * 41)[rad < 0.25]
    base[rad > 0.925] = 67
    base[rad > 0.962] = 148
    base[rad > 0.985] = 100
    c.put("condenser", bitmap(base[:, :, None] + [-5, 2, 7]))

    # Cassette seams, stiffening ribs, fixings and edge louvres.
    for label, w, h, cab in (("unit_lid", 320, 686, False), ("driver_lid", 236, 272, True)):
        im = gradient(
            (w, h), [(0, "a3acb5"), (0.16, "d2d5d7"), (0.44, "c9d0d7"), (0.85, "c5cdd3"), (1, "acb6bf")], True
        )
        d = ImageDraw.Draw(im)
        for k in range(2):
            d.rectangle((k, k, w - k - 1, h - k - 1), outline=rgb("steel" if k else "anodised"))
        join = int(h * (0.514 if cab else 0.548))
        for x in range(61, w - 32, 33):
            d.line((x, 2, x, join - 2), fill=rgb("steel"), width=2)
            d.line((x + 2, 2, x + 2, join - 2), fill=rgb("chrome"), width=1)
        if not cab:
            for x in (w // 2 - 14, w // 2 + 14):
                d.line((x, 2, x, join - 3), fill=rgb("anodised"), width=2)
            for x in (4, w - 66):
                d.rectangle((x, join + 2, x + 61, h - 3), fill=rgb("seal"))
                for i in range(3):
                    for j in range(6):
                        a, b = x + i * 21, join + 3 + j * (h - join - 5) // 6
                        d.rectangle((a, b, a + 17, b + 45), fill=rgb("void"), outline=rgb("silver"), width=2)
            for x in (67, w - 67):
                d.line((x, join, x, h - 2), fill=rgb("anodised"), width=2)
        for y in [join] if cab else [join // 2, join, (h + join) // 2]:
            d.line((1, y, w - 1, y), fill=rgb("anodised"), width=3)
            d.line((2, y + 2, w - 2, y + 2), fill=rgb("chrome"), width=1)
            for x in (19, 48, w / 2, w - 49, w - 20):
                d.ellipse((x - 2, y - 6, x + 2, y - 2), fill=rgb("bluegrey"))
        for x in (6, w - 8):
            for y in range(14, join, 30):
                d.ellipse((x - 2, y - 2, x + 2, y + 2), fill=rgb("steel"), outline=rgb("silver"))
        c.put(label, im)
    im = Image.new("RGB", (244, 64), rgb("rubber"))
    d = ImageDraw.Draw(im)
    for x in (3, 124):
        d.rectangle((x, 2, x + 116, 60), outline=rgb("steel"), width=2)
        for y in range(6, 60, 6):
            d.line((x + 3, y, x + 113, y), fill=rgb("bluegrey"), width=2)
    c.put("ac_vent", im)


def unit(c, cab=False):
    """One casing with a bevelled lid and fixtures. The fan end points towards -Z."""
    m = Mesh("gear")
    half, width = (0.782, 0.72) if cab else (2.025, 0.94)
    split = 0 if cab else -0.173
    m.box(c["anodised"], (0, 3.823, 0), (2 * width - 0.192, 0.082, 2 * half - 0.083))
    m.box(c["bluegrey"], (0, 3.933, 0), (2 * width - 0.014, 0.162, 2 * half - 0.016))
    m.box(c["seal"], (0, 4.009, 0), (2 * width + 0.007, 0.034, 2 * half))
    m.box(c["steel"], (0, 4.039, 0), (2 * width, 0.042, 2 * half - 0.004))
    top = width - 0.076
    m.face(
        c["driver_lid" if cab else "unit_lid"],
        [(x * top, 4.168, z * half) for x, z in ((-1, 1), (1, 1), (1, -1), (-1, -1))],
        [(0, 1), (1, 1), (1, 0), (0, 0)],
    )
    for side in (-1, 1):
        # Slats continue over the outer chamfer of the large intake.
        x = side * width
        m.face(
            c["silver"],
            [(x, 4.057, half), (x, 4.057, -half), (top * side, 4.168, -half), (top * side, 4.168, half)],
            reverse=side < 0,
        )
        m.face(
            c["steel"],
            [(x1, y, side * half) for x1, y in ((-width, 4.056), (width, 4.056), (top, 4.168), (-top, 4.168))],
            reverse=side < 0,
        )
        m.panel(c["ac_vent"], (0, 3.929, side * (half - 0.005)), 2 * width - 0.18, 0.129, right=scale(X, side))
        if not cab:
            p = side * top
            m.face(
                c["rubber"],
                [
                    (x + side * 0.004, 4.059, split),
                    (x + side * 0.004, 4.059, -half + 0.015),
                    (p + side * 0.004, 4.166, -half + 0.015),
                    (p + side * 0.004, 4.166, split),
                ],
                reverse=side < 0,
            )
            for h in (0.06, 0.47, 0.92):
                m.box(
                    c["silver"],
                    (side * (width + 0.008 - 0.076 * h), 4.06 + 0.108 * h, (split - half) / 2),
                    (0.011, 0.014, half + split),
                )
            for i in range(7):
                z = -half + 0.023 + (half + split - 0.046) * i / 6
                m.face(
                    c["silver"],
                    [
                        (x + side * 0.011, 4.053, z + 0.011),
                        (x + side * 0.011, 4.053, z - 0.011),
                        (p + side * 0.009, 4.17, z - 0.011),
                        (p + side * 0.009, 4.17, z + 0.011),
                    ],
                    reverse=side < 0,
                )
        else:
            m.panel(c["ac_vent"], (side * (width + 0.008), 3.975, -0.02), 1.290, 0.205, right=scale(Z, -side))
        for z in (-half + 0.101, half - 0.101) if cab else (-half + 0.127, 0, half - 0.127):
            m.box(c["anodised"], (x, 3.844, z), (0.098, 0.126, 0.070))
            m.box(c["steel"], (x, 3.806, z), (0.144, 0.034, 0.142), 0.011)
    for z in [-0.349] if cab else [-1.567, -0.636]:
        r = 0.294 if cab else 0.410
        pts = [(r * cos(i * tau / 32), 4.186, z - r * sin(i * tau / 32)) for i in range(32)]
        m.face(c["condenser"], pts, [(0.5 + 0.5 * x / r, 0.5 - 0.5 * (a - z) / r) for x, _, a in pts])
        for j, a in enumerate(pts):
            b = pts[j - 1]
            m.face(c["bluegrey"], [a, b, (b[0], 4.167, b[2]), (a[0], 4.167, a[2])])
    return m


def fairing(m, c, x, z):
    """Low, pressed aluminium cover with a raked cap at each end."""
    outline = [
        (-0.432, -0.052),
        (-0.325, -0.123),
        (0.321, -0.123),
        (0.43, -0.05),
        (0.43, 0.05),
        (0.321, 0.123),
        (-0.325, 0.123),
        (-0.432, 0.052),
    ]
    lower = [(x + a, 3.772, z + b) for b, a in outline]
    upper = [(x + a, 3.878, z + b) for b, a in outline]
    cap = [(x + a * 0.66, 3.935, z + b * 0.762) for b, a in outline]
    for i in range(8):
        m.face(c["anodised"], [lower[i - 1], lower[i], upper[i], upper[i - 1]])
        m.face(c["steel"], [upper[i - 1], upper[i], cap[i], cap[i - 1]])
    m.face(c["silver"], cap)


def radome(m, c, x, z):
    previous = None
    for level in (0, 0.39, 0.79, 1.19, 1.46):
        ring = [
            (x + 0.101 * cos(level) * cos(phi), 4.116 + 0.065 * sin(level), z - 0.161 * cos(level) * sin(phi))
            for phi in np.arange(16) * tau / 16
        ]
        if previous:
            for i in range(16):
                m.face(c["steel"], [previous[i - 1], previous[i], ring[i], ring[i - 1]])
        previous = ring
    m.face(c["steel"], previous)


def antennas(m, c):
    """Open HCS frames across the dark raft, smaller pair aft of the cab unit."""
    m.box(c["seal"], (0, 3.811, 10.016), (1.740, 0.078, 0.816), 0.033)
    m.box(c["anodised"], (0, 3.852, 10.016), (1.663, 0.011, 0.750))
    for s in (-1, 1):
        for x, z, tall in ((s * 0.724, 10.023, True), (s * 0.656, 7.496, False)):
            w = 0.433 if tall else 0.234
            base, y = (3.86, 4.104) if tall else (3.806, 4.108)
            m.box(c["anodised"], (x, base, z), (0.205, 0.026, w + 0.025))
            for i in (-1, 1):
                for j in (-1, 1):
                    m.box(
                        c["steel"], (x + i * 0.081, (base + y) / 2, z + j * (w / 2 - 0.012)), (0.016, y - base, 0.020)
                    )
            if tall:
                for j in (-1, 0, 1):
                    m.box(c["steel"], (x - 0.076 * s, (base + y) / 2, z + j * 0.085), (0.021, y - base, 0.017))
            m.box(c["silver"], (x, y, z), (0.198, 0.019, w + 0.012))
            m.box(c["gasket"], (x, y + 0.015, z), (0.104, 0.014, w - 0.040))
            m.pipe(c["seal"], [(x - 0.053, y + 0.006, z), (x + 0.053, y + 0.006, z)], 0.060, 12)
            if tall:
                # Perforated stainless guards seen in the close-up of the PID.
                for f in (-1, 1):
                    for v in (3.875, 3.978, 4.085):
                        m.box(c["steel"], (x, v, z + f * 0.206), (0.232, 0.041, 0.024))
                        m.box(c["steel"], (x + f * 0.107, v + 0.002, z), (0.021, 0.039, 0.391))
                    for j in (-1, 1):
                        m.box(c["steel"], (x + j * 0.101, 3.981, z + f * 0.202), (0.022, 0.235, 0.034))
                        m.box(c["steel"], (x + f * 0.110, 3.981, z + j * 0.070), (0.020, 0.243, 0.025))
                m.box(c["anodised"], (x, 4.112, z), (0.210, 0.011, 0.360), 0.004)
                radome(m, c, x, z)
            m.pipe(
                c["black"],
                [
                    (x - s * 0.066, y + 0.004, z - 0.02),
                    (x - s * 0.106, y - 0.02, z - 0.09),
                    (x - s * 0.112, base + 0.051, z - 0.17),
                    (x - s * 0.136, base - 0.019, z - 0.207),
                ],
                0.010,
                5,
            )
        fairing(m, c, s * 0.944, 6.941)
        m.pipe(
            c["seal"],
            [
                (s * 0.724, 3.933, 6.059),
                (s * 0.732, 3.91, 6.214),
                (s * 0.879, 3.91, 6.240),
                (s * 0.950, 3.886, 6.313),
                (s * 0.949, 3.817, 6.509),
            ],
            0.023,
        )
        m.pipe(c["rubber"], [(s * 0.463, 3.91, 7.871), (s * 0.46, 3.847, 7.722), (s * 0.46, 3.802, 7.568)], 0.019)
    m.pipe(c["steel"], [(0, 3.8, 6.592), (0, 3.943, 6.592)], 0.088, 8)
    m.pipe(c["sill"], [(0, 3.938, 6.592), (0, 3.954, 6.592)], 0.286, 18)
    m.box(c["seal"], (0, 3.968, 6.592), (0.099, 0.037, 0.166), 0.009)


def leads(m, c):
    # Three curved conductors and terminal brackets on the end facing the gangway.
    for s in (-1, 1):
        for z in (6.505, 8.275):
            m.box(c["anodised"], (s * 0.515, 3.814, z), (0.228, 0.05, 0.239))
            m.box(c["steel"], (s * 0.515, 3.836, z), (0.217, 0.016, 0.225))
            for i in (-1, 1):
                m.box(c["seal"], (s * 0.515 + i * 0.086, 3.844, z + 0.09), (0.022, 0.013, 0.022))
        fairing(m, c, s * 0.955, 6.262)
        m.pipe(
            c["seal"],
            [(s * 0.657, 3.90, 5.602), (s * 0.684, 3.92, 5.736), (s * 0.898, 3.91, 5.761), (s * 0.952, 3.876, 5.938)],
            0.023,
        )
    m.box(c["steel"], (-0.941, 3.831, 10.032), (0.288, 0.116, 0.201))
    m.box(c["bluegrey"], (-0.676, 3.897, 7.588), (0.291, 0.204, 0.46), 0.026)
    m.box(c["silver"], (-0.676, 4.005, 7.588), (0.294, 0.026, 0.462), 0.011)
    for z in (8.55, 9.47):
        m.box(c["steel"], (-0.475 if z < 9 else -0.726, 3.843, z), (0.293, 0.144, 0.040))
    for i in (0, 1):
        m.box(c["anodised"], (0.3 + 0.21 * i, 3.817, 9.856), (0.110, 0.051, 0.185))
    m.pipe(
        c["steel"], [(0.321, 3.82, 9.68), (0.323, 3.881, 9.695), (0.494, 3.881, 9.695), (0.504, 3.822, 9.68)], 0.013, 5
    )
    m.pipe(c["black"], [(-0.734, 3.912, 7.82), (-0.698, 3.969, 8.037), (-0.51, 3.978, 8.155)], 0.018, 5)
    for k in (-1, 0, 1):
        x = -0.943 + k * 0.070
        m.pipe(
            c["black"],
            [
                (-0.417 + k * 0.063, 4.008, 8.166),
                (-0.424 + k * 0.063, 3.942, 8.525),
                (-0.485 + k * 0.067, 3.894, 8.934),
                (-0.796 + k * 0.074, 3.904, 9.646),
                (x, 4.028, 9.834),
                (x, 4.046, 9.948),
                (x, 4.018, 10.029),
                (x, 3.886, 10.033),
            ],
            0.024,
            7,
        )
    for j in range(5):
        z = 8.436 + 0.392 * j
        m.box(c["bluegrey"], (0.577, 3.842, z), (0.094, 0.089, 0.065))
        m.box(c["steel"], (0.577, 3.886, z), (0.154, 0.018, 0.106))
    m.pipe(
        c["anodised"],
        [(0.577, 3.898, 8.192), (0.577, 3.900, 10.043), (0.397, 3.862, 10.154), (0.397, 3.82, 10.158)],
        0.011,
        5,
    )


def equipment(path, c):
    kind = path.stem[5:]
    tc = kind == "tc"
    mesh = Mesh.read(path)
    mesh.group = "gear"
    key = "gear", "hardware"
    keep = []
    # Preserve the underframe, pantographs, and handrails on the running boards.
    for points, uv, normals in mesh.faces[key]:
        u, v = uv[0]
        tile = int(u * 8) + 8 * int((1 - v) * 4)
        if min(y for _, y, _ in points) > 3.7:
            if tile == 16:
                start, length = (-12.024, 22.554) if tc else (-10.79, 21.58)
                tex = [(0.5 + x / 2.68, (z - start) / length) for x, _, z in points]
                mesh.face(c["roof_ribs"], points, tex, normals)
                continue
            # Four individual insulating feet replace the large white plate.
            if kind in ("mp", "dmp") and min(z for _, _, z in points) > 6.25 and tile in (9, 22):
                continue
            if max(z for _, _, z in points) < 5.70 or kind in ("tc", "dt"):
                if tile in (6, 7, 8, 9, 10, 11, 22, 30) or tile == 18 and min(y for _, y, _ in points) > 4.16:
                    continue
                if tile == 2 and max(abs(x) for x, _, _ in points) < 1.1 or tc and tile == 0:
                    continue
        if kind == "dt":
            # Two adjacent underfloor cabinets shared a 25 mm strip of lid.
            points = [(-0.072 if x == -0.115 else x, y, z) for x, y, z in points]
        if tile == 18:
            points = [(x, 1.008 if y == 1.005 else y, z) for x, y, z in points]
        keep.append((points, uv, normals))
    mesh.faces[key] = keep
    large = unit(c)
    for s, centre in zip((-1, 1), CONDENSERS[kind]):
        mesh.place(large, (0, 0, centre), scale(X, s), Y, scale(Z, s))
    if tc:
        mesh.place(unit(c, True), (0, 0, CAB_UNIT))
        antennas(mesh, c)
    elif kind in ("mp", "dmp"):
        leads(mesh, c)
    for s in (-1, 1):
        fairing(mesh, c, s * 0.927, -1.036 if tc else -0.884 if kind != "dt" else 0)
    mesh.write(path, "gear")
