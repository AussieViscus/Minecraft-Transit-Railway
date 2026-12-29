"""Passenger compartments, facing the cab at +Z. Doors and side glazing
belong to body.py. The passenger floor, cove and the two ends are built here."""

from itertools import pairwise
from math import cos, pi, sin

import numpy as np
from hcmt.art import bitmap
from hcmt.livery import wheelchair
from hcmt.mesh import Mesh, Tile, X, Y, Z, add, cross, scale, unit
from PIL import Image, ImageDraw

from . import seats
from .body import depth
from .geometry import aperture, bevel, circle, handrail
from .roof import arch


def spaces(v):
    if v.s:
        return [(0.691, 7.079, 7.969), (0.691, 7.969, 8.986)]
    if v.c:
        return [(0.798, 5.29, 6.661), (0.824, 8.518, 9.424)]
    return [(0.813, 6.264, 7.205), (0.813, 7.205, 8.153)]


def art(folder, car, c):
    v = car.stock
    w, h = 512, 4096
    k = car.front - car.rear
    wall = v.half_width - depth(v)
    rng = np.random.default_rng(7331)
    zz, xx = np.mgrid[:h, :w].astype(np.float32)
    x = (xx / w - 0.5) * 2 * wall
    z = car.rear + zz / h * k
    # Through-colour slip-resistant floor, lighter down the centre from wear,
    # a little darker under each cantilever and next to the threshold.
    blue = [77, 92, 136] if v.x else [70, 76, 88] if v.c else [137, 135, 143]
    edge = wall - np.abs(x)
    shade = 6 * np.exp(-((x / 0.586) ** 2)) - 21 * np.exp(-edge / 0.16)
    shade += rng.normal(0, 5.7, shade.shape)
    shade += np.where(rng.uniform(size=shade.shape) < 0.076, rng.normal(7, 26, shade.shape), 0)
    for r in seats.layout(car):
        centrex = r.x + r.dx * 0.17
        centrez = r.z + r.dz * 0.17
        halfx = r.count * r.pitch * 0.47 if not r.dx else 0.237
        halfz = r.count * r.pitch * 0.47 if not r.dz else 0.237
        a = max(0, int(h * (centrez - halfz - 0.45 - car.rear) / k))
        b = min(h, int(h * (centrez + halfz + 0.45 - car.rear) / k))
        shade[a:b] -= 24 * np.exp(
            -(
                (np.maximum(0, abs(x[a:b] - centrex) - halfx) / 0.193) ** 2
                + (np.maximum(0, abs(z[a:b] - centrez) - halfz) / 0.19) ** 2
            )
        )
    shade[z >= car.salon] -= 23
    im = bitmap(shade[:, :, None] + blue)
    d = ImageDraw.Draw(im)

    def uv(x, z):
        return int((x + wall) * w / (2 * wall)), int((z - car.rear) * h / k)

    for sign in (-1, 1):
        for door in car.doors:
            low = door - v.door_width / 2 - 0.049
            high = door + v.door_width / 2 + 0.049
            d.line(
                [uv(sign * (wall - 0.143), low), uv(sign * (wall - 0.143), high)],
                fill="#d5b350" if not v.s else "#8d8b82",
                width=4,
            )
    if car.cab:
        ink = "#ffca49" if not v.s else "#f2df94"
        for sign in (-1, 1):
            for cx, a, b in spaces(v):
                p = uv(sign * cx - 0.369, a)
                q = uv(sign * cx + 0.369, b)
                d.rectangle([p, q], outline=ink, width=4)
                wheelchair(d, *uv(sign * cx, (a + b) * 0.5), 94, ink)
    key = "deck_" + car.code
    im.save(folder / (key + ".png"), compress_level=7)
    c[key] = Tile(key)


def bellows(folder, v):
    u, t = np.meshgrid(np.arange(192) / 192, np.arange(280) / 280)
    fold = (np.cos(u * pi * 16) * 0.48 + 0.5) ** 0.368
    for key, vals in [("side", [65, 65, 66]), ("outer", [40, 41, 43])]:
        a = fold * 52 - 39 - 4 * np.sin(t * 4)
        bitmap(a[:, :, None] + vals).save(folder / ("gangway_" + key + ".png"))
    for name, tone in (("ceiling", "aab0b0"), ("floor", "636879")):
        im = Image.new("RGB", (168, 96), "#" + tone)
        d = ImageDraw.Draw(im)
        for x in range(0, 168, 24):
            d.line((x, 0, x, 96), fill="#42474b", width=2)
            d.line((x + 3, 0, x + 3, 96), fill="#a1a7ac", width=1)
        im.save(folder / ("gangway_" + name + ".png"))


def floor(m, c, car):
    v = car.stock
    wall = v.half_width - depth(v)
    f = v.floor
    m.group = "saloon"
    pts = [(-wall, f, car.rear), (-wall, f, car.front), (wall, f, car.front), (wall, f, car.rear)]
    m.face(c["deck_" + car.code], pts, [(0, 1), (0, 0), (1, 0), (1, 1)])
    cut = [car.rear] + [z + d * (v.door_width / 2 + 0.042) for z in car.doors for d in (-1, 1)] + [car.front]
    for side in (-1, 1):
        for a, b in zip(cut[::2], cut[1::2]):
            m.box(
                c["mat" if not v.c else "anodised"],
                (side * (wall - 0.011), f + 0.101, (a + b) / 2),
                (0.023, 0.198, b - a - 0.006),
            )
            m.box(c["sill"], (side * (wall - 0.019), f + 0.2, (a + b) / 2), (0.014, 0.016, b - a - 0.013))


def passage_height(v):
    return 1.937 if v.s else 1.949 if v.c else 1.963


def gangway(m, c, car):
    v = car.stock
    result = Mesh()
    panel = result
    f = v.floor
    width = v.gangway
    half = width / 2
    height = passage_height(v)
    side = v.half_width
    roofline = v.eave
    panel.group = "shell"
    # Metal end wall with open passage and over-door transom. The game spans
    # the remaining air gap with its native animated gangway.
    panel.box(c["lip"], (0, f - 0.076, 0), (2 * side - 0.198, 0.148, 0.042))
    panel.face(c["flute" if not v.x else "pearl"], [(x, y, 0) for x, y in arch(v)], reverse=True)
    # Stop the transom flush at the jambs. The two outboard panels already
    # cover the rest of the end, up to the eave on both sides.
    panel.box(c["shell"], (0, (roofline + f + height) / 2, -0.052), (width, roofline - f - height, 0.104))
    for s in (-1, 1):
        inner = s * ((side + half) / 2)
        if v.c:
            y = 2.482
            aperture(
                panel,
                c,
                lambda u, dy, ofs, inner=inner, y=y: (inner + u, y + dy, ofs),
                (-(side - half) / 2, f - y, (side - half) / 2, roofline - y),
                (0.658, 1.111),
                0.097,
                c["steel_leaf"],
                c["steel_leaf"],
                outer_group="shell",
                inner_group="saloon",
                rim="polish",
                depth=0.109,
                reveal=0.036,
                bead=0.036,
                uv=lambda u, dy: (0.5 + u / (side - half), 0.5 + dy / 3.16),
                uv_inner=lambda u, dy: (0.5 + u / (side - half), 0.5 + dy / 3.16),
            )
        else:
            # A solid box here would duplicate the side wrap at x = +/- side.
            panel.panel(c["wall" if v.x else "flute"], (inner, (f + roofline) / 2, 0), side - half, roofline - f)
            panel.group = "saloon"
            panel.panel(c["wall"], (inner, (f + roofline) / 2, -0.109), side - half, roofline - f, scale(X, -1))
        panel.group = "shell"
        for x in (half + 0.033, side - 0.065):
            panel.box(c["strut"], (s * x, (f + roofline) / 2, 0.017), (0.034, roofline - f, 0.031))
        panel.box(c["blacksteel"], (s * (half + 0.086), f + height * 0.5, 0.034), (0.095, height - 0.023, 0.073))
        panel.panel(c["cover"], (s * (side - 0.239), f + 0.428, 0.036), 0.195, 0.142)
        for k in range(3):
            panel.pipe(
                c["rubber"],
                [
                    (s * (half + 0.133 + 0.043 * k), f - 0.052, 0.015),
                    (s * (half + 0.16 + 0.043 * k), f + 0.534, 0.08),
                    (s * (half + 0.153 + 0.043 * k), f + 0.82, 0.05),
                ],
                0.014,
                5,
            )
        panel.group = "saloon"
        mat = "rubber" if v.s else "silver"
        panel.box(c[mat], (s * (half + 0.011), f + height / 2, -0.052), (0.046, height - 0.005, 0.159), 0.012)
        panel.box(c["steel"], (inner, f + 0.069, -0.114), (side - half - 0.038, 0.117, 0.012))
        if v.s:
            panel.box(c["jamb"], (s * (half + 0.082), f + height / 2, -0.088), (0.127, height, 0.103), 0.029)
            for t in (0, 1):
                panel.pipe(
                    c["doorseal"],
                    [
                        (s * (half + 0.01 + t * 0.028), f + 0.01, -0.021),
                        (s * (half + 0.01 + t * 0.028), f + height - 0.012, -0.021),
                    ],
                    0.022,
                    6,
                )
        elif v.x:
            panel.panel(c["access"], (s * 0.973, f + 1.475, -0.113), 0.394, 0.164, right=scale(X, -1))
    panel.group = "saloon"
    panel.box(c["rubber"], (0, f + height, -0.038), (width + 0.081, 0.064, 0.191), 0.021)
    panel.box(c["sill"], (0, f + 0.009, -0.042), (width, 0.018, 0.123))
    if v.c:
        # Stainless communicating door and curved narrow lookout.
        cy = 2.367
        aperture(
            panel,
            c,
            lambda u, h, d: (u, cy + h, d - 0.043),
            (-half + 0.013, f + 0.012 - cy, half - 0.013, f + height - 0.021 - cy),
            (0.492, 1.112),
            0.202,
            c["steel_leaf"],
            c["steel_leaf"],
            depth=0.068,
            outer_group="shell",
            inner_group="saloon",
            rim="doorseal",
            pane="divide",
            inside="divide",
            bead=0.036,
            reveal=0.024,
            steps=4,
            uv=lambda u, h: (0.5 + u / width, 0.5 + h / 3),
            uv_inner=lambda u, h: (0.5 + u / width, 0.5 + h / 3),
        )
        panel.group = "saloon"
        panel.box(c["chrome"], (0.287, f + 0.809, -0.128), (0.09, 0.208, 0.042), 0.019)
        panel.box(c["under"], (0.272, f + 0.867, -0.147), (0.131, 0.03, 0.043), 0.008)
        panel.box(c["axle"], (0, f + 1.872, -0.132), (0.38, 0.054, 0.083))
        panel.panel(c["clear"], (0, 2.762, -0.115), 0.223, 0.086, scale(X, -1))
        panel.panel(c["alstom"], (0, f + 1.93, -0.157), 0.266, 0.05, scale(X, -1))
    elif v.x:
        for s in (-1, 1):
            x = s * half / 2
            cy = f + 0.983
            aperture(
                panel,
                c,
                lambda u, h, d, x=x, cy=cy: (x + u, cy + h, d - 0.035),
                (-half / 2 + 0.003, f + 0.018 - cy, half / 2 - 0.003, f + height - 0.027 - cy),
                (half - 0.061, 1.719),
                0.047,
                c["steel_leaf"],
                c["steel_leaf"],
                depth=0.057,
                outer_group="shell",
                inner_group="saloon",
                rim="lip",
                pane="divide",
                inside="divide",
                bead=0.015,
                reveal=0.017,
                uv=lambda u, h: (0.5 + u / half, 0.5 + h / 2),
                uv_inner=lambda u, h: (0.5 + u / half, 0.5 + h / 2),
            )
            panel.group = "saloon"
            for yy in (f + 0.782, f + 1.195):
                panel.box(c["chrome"], (x, yy, -0.079), (half - 0.06, 0.039, 0.023))
            panel.panel(c["slide" if s < 0 else "access"], (x, f + 1.061, -0.094), 0.303, 0.091, right=scale(X, -1))
            handrail(
                panel,
                c["grab"],
                [
                    (s * 0.08, y, z)
                    for y, z in ((f + 0.934, -0.082), (f + 0.966, -0.141), (f + 1.143, -0.141), (f + 1.172, -0.082))
                ],
                0.022,
            )
        panel.box(c["black"], (0, f + height * 0.5, -0.071), (0.023, height - 0.012, 0.051))
    m.place(result, (0, 0, car.rear), scale(X, -1), Y, scale(Z, -1))
    if not car.cab:
        m.place(result, (0, 0, car.front))


def partition(m, c, car):
    v = car.stock
    end = v.cab_wall
    wall = v.half_width - depth(v)
    f = v.floor
    top = v.ceiling - 0.021
    centre = (top + f) / 2
    m.group = "saloon"
    # Sliding partition with separate face panels for the saloon and cab.
    m.box(c["jamb" if v.x else "wall"], (0, centre, end), (2 * wall, top - f, 0.108))
    m.box(c["rubber"], (0, f + 0.988, end - 0.056), (0.814, 1.967, 0.019), 0.013)
    m.box(c["wall" if not v.c else "jamb"], (0, f + 0.982, end - 0.067), (0.792, 1.956, 0.018), 0.013)
    m.box(c["steel"], (0, f + 0.044, end - 0.083), (0.785, 0.079, 0.019))
    m.panel(c["clear"], (0, f + 1.534, end - 0.079), 0.393, 0.176, scale(X, -1))
    m.panel(c["cover"], (0, f + 1.758, end - 0.079), 0.148, 0.116, scale(X, -1))
    if v.x:
        m.panel(c["authorised"], (-0.023, f + 1.249, end - 0.079), 0.501, 0.311, scale(X, -1))
        for y in (0.118, 1.808):
            m.box(c["charcoal"], (-0.38, f + y, end - 0.093), (0.121, 0.061, 0.038), 0.006)
        circle(m, c["anodised"], (0.314, f + 0.91, end - 0.079), 0.024, scale(X, -1))
    else:
        m.box(c["steel"], (0.324, f + 0.973, end - 0.087), (0.079, 0.214, 0.042), 0.011)
        m.box(c["anodised"], (0.265, f + 1.021, end - 0.114), (0.155, 0.025, 0.033), 0.009)
        if v.c:
            m.box(c["shell"], (0.883, f + 0.876, end - 0.145), (0.867, 1.741, 0.181), 0.029)
            m.panel(c["authorised"], (0.865, f + 1.336, end - 0.238), 0.446, 0.296, scale(X, -1))
            m.box(c["grate"], (0, f + 1.908, end - 0.115), (1.284, 0.135, 0.096))
        else:
            m.panel(c["authorised"], (0.071, f + 1.204, end - 0.08), 0.386, 0.239, scale(X, -1))
    if v.s:
        for s in (-1, 1):
            m.panel(c["map"], (s * 0.872, f + 1.571, end - 0.062), 0.642, 0.354, scale(X, -1))
            m.panel(c["access"], (s * 0.887, f + 1.208, end - 0.062), 0.466, 0.191, scale(X, -1))
    if v.x:
        m.box(c["cab"], (-0.544, f + 0.992, end - 0.128), (0.157, 0.413, 0.139), 0.016)
        m.panel(c["help"], (-0.544, f + 0.992, end - 0.199), 0.131, 0.392, scale(X, -1))
        m.panel(c["control"], (-0.546, f + 1.498, end - 0.058), 0.199, 0.082, scale(X, -1))
    for ident in car.numbers:
        m.group = "carriage_" + ident
        m.panel(
            c["identity" + ident],
            (-0.986 if v.c else -0.911, f + (1.772 if v.c else 1.836), end - 0.06),
            0.517,
            0.091,
            scale(X, -1),
        )
    m.group = "cab"
    m.box(c["seal"], (0, f + 0.99, end + 0.057), (0.811, 1.973, 0.016))
    m.box(c["cab"], (0, f + 0.987, end + 0.066), (0.787, 1.955, 0.028), 0.012)
    m.box(c["steel"], (0.308, f + 0.845, end + 0.097), (0.08, 0.174, 0.058), 0.012)
    m.box(c["under"], (0.269, f + 0.884, end + 0.119), (0.151, 0.027, 0.043), 0.009)
    for s in (-1, 1):
        m.box(c["cab"], (s * 0.889, f + 0.982, end + 0.094), (0.871, 1.956, 0.081), 0.023)
        m.panel(c["intake"], (s * 0.876, f + 0.444, end + 0.136), 0.527, 0.261)
        m.panel(c["isolated"], (s * 0.876, f + 1.285, end + 0.137), 0.297, 0.068)


def screens(car):
    v = car.stock
    for s in (-1, 1):
        z = car.rear + 0.261 if s < 0 else car.salon - (0.286 if v.c or not car.cab else 0.222)
        yield (
            (0, v.floor + (2.106 if v.s else 2.111 if v.c else 2.097), z),
            22 if v.s else 26 if v.c else 19,
            2,
            0 if s < 0 else 180,
        )


def indicators(m, c, car):
    v = car.stock
    for (x, y, z), w, h, yaw in screens(car):
        s = -1 if yaw == 0 else 1
        right = scale(X, -s)
        m.group = "saloon"
        # Black glass strip in the Siemens, projecting white case in the
        # Alstom cars. The whole active area remains in front of the mask.
        W = w / 16
        H = h / 16
        shell = "charcoal" if v.s else "wall"
        m.box(c[shell], (0, y + 0.012, z + s * 0.106), (W + 0.297, H + 0.136, 0.194), 0.026)
        m.box(c["black" if v.s else "jamb"], (0, y, z + s * 0.031), (W + 0.236, H + 0.081, 0.047), 0.017)
        m.panel(c["matrix"], (0, y, z + s * 0.004), W + 0.016, H + 0.012, right)
        for d in (-1, 1):
            circle(
                m,
                c["lip" if v.s else "black"],
                (d * (W / 2 + 0.079), y, z + s * 0.004),
                0.009 if v.s else 0.023,
                right,
                n=10,
            )
        if v.c:
            for d in (-1, 1):
                m.box(c["chrome"], (d * (W / 2 + 0.134), y + 0.084, z + s * 0.083), (0.027, 0.158, 0.188), 0.011)
        if v.x:
            m.box(c["shell"], (0, y + 0.113, z + s * 0.029), (W + 0.492, 0.039, 0.054))


def ceiling(m, c, car):
    v = car.stock
    start, end = car.rear, car.front
    wall = v.half_width - depth(v)
    t = v.ceiling
    mid = (start + end) / 2
    m.group = "saloon"
    # Interior headliner follows the shoulders of the outside arch. Light
    # strips are one-sided, recessed behind a visible aluminium extrusion.
    inner = 0.625 if v.s else 0.853 if v.c else 0.746
    m.panel(c["top"], (0, t, mid), inner * 2, end - start, up=Z)
    for s in (-1, 1):
        profile = [
            (inner, t),
            (inner + 0.08, t - 0.019),
            (wall - 0.195, t - 0.103),
            (wall - 0.064, t - 0.205),
            (wall, v.eave - 0.132),
        ]
        if v.c:
            profile = [
                (inner, t),
                (inner + 0.108, t - 0.018),
                (1.115, t - 0.104),
                (wall - 0.135, t - 0.184),
                (wall - 0.061, t - 0.261),
                (wall, 3.062),
            ]
        if v.s:
            profile = [
                (inner, t),
                (inner + 0.083, t - 0.026),
                (0.957, t - 0.079),
                (1.175, t - 0.101),
                (wall, t - 0.106),
            ]
        for j, ((x, y), (u, h)) in enumerate(pairwise(profile)):
            m.group = "saloon"
            tile = "wall" if j else "cab"
            m.face(c[tile], [(s * x, y, start), (s * u, h, start), (s * u, h, end), (s * x, y, end)], reverse=s < 0)
        railx = 0.786 if v.c else 0.612 if v.s else 0.71
        for q in (-1, 1):
            m.box(c["shadow"], (s * railx + q * 0.03, t - 0.02, mid), (0.015, 0.043, end - start - 0.128))
        m.panel(c["joint"], (s * railx, t - 0.03, mid), 0.049, end - start, up=Z)
        if not v.c:
            count = 13 if v.x else 15
            length = (car.salon - start - 0.893) / count
            for j in range(count):
                z = start + 0.422 + length * (j + 0.5)
                x0 = 0.936 if v.s else 1.015
                up = unit((s, -0.16 if v.s else -0.277, 0))
                # Z cross ±X must face down.
                right = scale(Z, -s)
                normal = cross(right, up)
                loc = (s * x0, t - 0.106, z)
                m.group = "saloon"
                m.box(c["sill"], loc, (length - 0.005, 0.281, 0.041), 0.007, 1, right=right, up=up)
                m.group = "illuminated"
                m.panel(
                    c["warm" if v.s else "light"], add(loc, scale(normal, 0.023)), length - 0.057, 0.218, right, up
                )
                m.group = "saloon"
                m.panel(c["ceilingair"], (s * (railx - 0.039), t - 0.015, z), 0.047, length - 0.121, up=Z)
        else:
            m.box(c["ceilingair"], (s * 0.938, t - 0.055, mid), (0.137, 0.08, end - start - 0.123))
            m.panel(c["joint"], (s * 0.917, t - 0.097, mid), 0.073, end - start, up=Z)
    start += 0.419
    end = car.salon - 0.419
    length = end - start
    m.group = "saloon"
    if v.c:
        count = round(length / 0.92)
        for j in range(count):
            z = start + length * (j + 0.5) / count
            m.box(c["shell"], (0, t - 0.024, z), (1.504, 0.052, 0.233), 0.015)
            for d in (-1, 1):
                m.box(c["lip"], (0, t - 0.052, z + d * 0.099), (1.471, 0.02, 0.021))
            m.group = "illuminated"
            m.panel(c["light"], (0, t - 0.052, z), 1.431, 0.15, up=Z)
            m.group = "saloon"
    for j in range(12):
        z = start + length * (j + 0.5) / 12
        if j % 3 == 0 and not v.c:
            m.box(c["shell"], (0, t - 0.011, z), (0.562, 0.027, 0.574), 0.007)
            m.panel(c["ceiling"], (0, t - 0.027, z), 0.529, 0.536, up=Z)
            for s in (-1, 1):
                m.panel(c["lip"], (s * 0.213, t - 0.028, z), 0.035, 0.082, up=Z)
        elif not v.c:
            m.panel(c["ceilingair"], (0, t - 0.002, z), 0.824, 0.157, up=Z)
        if not v.c:
            m.box(c["shell"], (0, t - 0.012, start + length * j / 12), (1.198, 0.02, 0.016))
    for z in (start + 0.237, (end + start) / 2, end - 0.237):
        m.pipe(c["jamb"], [(0, t - 0.004, z), (0, t - 0.077, z)], 0.079, 11)
        m.pipe(c["seal"], [(0, t - 0.074, z), (0, t - 0.111, z)], 0.047, 10)
        m.pipe(c["black"], [(0, t - 0.106, z), (0, t - 0.121, z)], 0.03, 9)
        circle(m, c["bluegrey"], (0, t - 0.122, z), 0.017, up=Z, n=9)


def strap(m, c, v, x, y, z):
    # Webbing loops, including the blue reel found in the Siemens saloon.
    m.box(c["petrol" if v.s else "rubber"], (x, y - 0.005, z), (0.048, 0.061, 0.052), 0.011)
    w = 0.057
    h = 0.238 if v.s else 0.217
    path = [
        (x, y, z),
        (x, y - 0.084, z - 0.019),
        (x, y - h + 0.049, z - w),
        (x, y - h + 0.019, z - w * 0.866),
        (x, y - h, z),
        (x, y - h + 0.019, z + w * 0.866),
        (x, y - h + 0.049, z + w),
        (x, y - 0.084, z + 0.019),
        (x, y, z),
    ]
    handrail(m, c["rail"], path, 0.009, 5)
    m.pipe(
        c["navy" if v.s else "ochre"],
        [(x - 0.021, y - 0.057, z), (x + 0.021, y - 0.057, z)],
        0.029 if v.s else 0.021,
        8,
    )


def pole(m, c, x, z, base, top):
    m.pipe(c["pole"], [(x, base + 0.015, z), (x, top - 0.011, z)], 0.021, 7, False)
    m.pipe(c["steel"], [(x, base, z), (x, base + 0.023, z)], 0.046, 8)
    m.pipe(c["grab"], [(x, top - 0.054, z), (x, top, z)], 0.024, 7)


def overhead(m, c, car):
    v = car.stock
    t = v.ceiling
    f = v.floor
    m.group = "saloon"
    railx = 0.67 if v.c else 0.565 if v.s else 0.721
    y = t - (0.208 if v.c else 0.189 if v.x else 0.222)
    for s in (-1, 1):
        x = s * railx
        a = car.rear + 0.734
        b = car.salon - 0.715
        m.pipe(c["pole"], [(x, y, a), (x, y, b)], 0.018, 7)
        for i in range(12):
            z = a + (b - a) * i / 11
            m.pipe(c["steel"], [(x, y, z), (x, t, z)], 0.015, 6)
            m.pipe(c["pole"], [(x, y + 0.019, z), (x, y + 0.058, z)], 0.021, 6)
        for z in car.doors:
            if v.x or v.s:
                for q in (-1, 1):
                    for i in (0, 1):
                        u = z + q * (0.176 + i * 0.341)
                        if a < u < b:
                            strap(m, c, v, x, y, u)
            else:
                for q in (-1, 1):
                    u = z + q * 0.444
                    if a < u < b:
                        strap(m, c, v, x, y, u)
            if v.s:
                # Double returns above the plug door vestibule.
                for q in (-1, 1):
                    u = z + q * 0.663
                    handrail(
                        m,
                        c["pole"],
                        [
                            (x, y, u),
                            (s * 0.893, y - 0.031, u),
                            (s * 1.052, y - 0.016, u),
                            (s * 1.145, y + 0.042, u),
                            (s * 1.238, t - 0.109, u),
                        ],
                        0.019,
                        7,
                    )
                m.pipe(c["pole"], [(s * 0.905, y - 0.038, z - 0.663), (s * 0.905, y - 0.038, z + 0.663)], 0.016, 7)
        if v.x or v.s:
            for a, b in pairwise(car.doors):
                if v.x:
                    # Pairs near the longitudinal seats and regular spacing
                    # through the centre, clear of the upright returns.
                    for offset in (1.177, 1.629, 2.456, 3.415, 4.477):
                        for sign in (-1, 1):
                            strap(m, c, v, x, y, a + offset if sign < 0 else b - offset)
                else:
                    for k in (-1, 1):
                        strap(m, c, v, x, y, (a + b) / 2 + 0.26 * k)
            if v.s and car.cab:
                for z in (7.433, 8.044, 8.622):
                    strap(m, c, v, x, y, z)
    for z in car.doors:
        if v.x:
            for s in (-1, 1):
                for q in (-1, 1):
                    handrail(
                        m,
                        c["pole"],
                        [(s * railx, y, z + q * 0.506), (s * 0.614, y, z + q * 0.368), (s * 0.206, y, z + q * 0.174)],
                        0.019,
                    )
            handrail(
                m, c["grab"], [(0.254 * cos(i * pi / 9), y, z + 0.254 * sin(i * pi / 9)) for i in range(19)], 0.017
            )
        else:
            for d in (-1, 1):
                u = z + d * (0.681 if v.s else 0.856)
                handrail(m, c["pole"], [(-railx, y, u), (railx, y, u)], 0.02)
        if v.c:
            # Three-pronged central stanchion in the standard vestibules.
            if z == car.doors[-1] and car.cab:
                continue
            m.pipe(c["pole"], [(0, f + 0.014, z), (0, f + 0.219, z)], 0.022, 7)
            m.pipe(c["steel"], [(0, f, z), (0, f + 0.026, z)], 0.062, 9)
            for k in range(3):
                x = 0.112 * cos(k * 2 * pi / 3)
                u = 0.112 * sin(k * 2 * pi / 3)
                handrail(
                    m,
                    c["pole"],
                    [
                        (0, f + 0.19, z),
                        (0.711 * x, f + 0.243, z + 0.711 * u),
                        (x, f + 0.341, z + u),
                        (x, y - 0.341, z + u),
                        (0.84 * x, y - 0.272, z + 0.84 * u),
                        (0, y - 0.177, z),
                    ],
                    0.019,
                )
            m.pipe(c["pole"], [(0, y - 0.191, z), (0, t - 0.045, z)], 0.021, 7)
            m.pipe(c["pole"], [(-railx, y, z), (railx, y, z)], 0.02, 7)
    return railx, y


def partition_rail(m, c, car, z, s, upper, accessible):
    """A shield at the platform side of a bank, clear of the moving door."""
    v = car.stock
    f = v.floor
    wall = v.half_width - depth(v)
    railx, y = upper
    inner = 0.701 if v.x else 0.848 if v.s else 0.538
    if accessible and v.s:
        inner = 0.99
    if accessible and v.c:
        inner = 0.718
    x = s * inner
    if v.x:
        hi = f + 1.096
        lo = f + 0.244
        if accessible:
            # The padded panel is behind the handrails. Mount the two rails
            # and the screen-printed return on the wheelchair-bay face.
            mid = s * (wall + inner) / 2
            m.box(c["endblue"], (mid, f + 0.731, z + 0.018), (wall - inner - 0.018, 1.46, 0.052), 0.046)
            m.panel(c["space"], (mid, f + 0.714, z - 0.011), 0.363, 0.383, scale(X, -1))
            m.panel(c["space"], (mid, f + 0.714, z + 0.047), 0.363, 0.383)
            u = z - 0.046
            pole(m, c, x, u, f, y)
            for h, slope in ((0.505, 0), (0.902, 0.086), (1.018, 0.095)):
                handrail(
                    m,
                    c["pole"],
                    [
                        (s * wall, f + h + slope, u),
                        (s * (wall - 0.144), f + h + slope, u),
                        (x + s * 0.069, f + h + 0.003, u),
                        (x, f + h, u),
                    ],
                    0.017,
                )
                m.pipe(c["grab"], [(x, f + h - 0.019, u), (x, f + h + 0.019, u)], 0.024, 7)
            return
        for d in (-1, 1):
            verts = [
                (s * inner, lo, z + d * 0.019),
                (s * wall, lo, z + d * 0.019),
                (s * wall, hi - 0.072, z + d * 0.019),
                (s * inner, hi - 0.151, z + d * 0.019),
            ]
            m.face(c["wall"], verts, reverse=s != d)
        handrail(
            m, c["pole"], [(s * wall, hi - 0.029, z), (s * (wall - 0.213), hi - 0.046, z), (x, hi - 0.117, z)], 0.02
        )
        handrail(m, c["pole"], [(s * wall, hi + 0.085, z), (s * 0.96, hi + 0.076, z), (x, hi + 0.02, z)], 0.02)
        m.pipe(c["pole"], [(s * wall, lo, z), (x, lo, z)], 0.017, 6)
        pole(m, c, x, z, f, y)
    elif v.s:
        h = f + 1.639
        a = f + 0.029
        m.box(c["windbreak"], (s * (wall + inner) / 2, (a + h) / 2, z), (wall - inner - 0.009, h - a, 0.035), 0.033)
        m.box(c["navy"], (x, f + 0.543, z), (0.041, 0.971, 0.056), 0.015)
        for d in (-1, 1):
            m.panel(
                c["access" if accessible else "clear"],
                (s * (wall + inner) / 2, f + 1.284, z + 0.021 * d),
                min(0.342, (wall - inner) * 0.9),
                0.152,
                scale(X, d),
            )
        pole(m, c, x, z, f, y - 0.192)
        handrail(
            m,
            c["pole"],
            [
                (x, y - 0.192, z),
                (s * (inner - 0.032), y - 0.102, z),
                (s * (railx + 0.084), y - 0.021, z),
                (s * railx, y, z),
            ],
            0.021,
        )
    else:
        if accessible:
            handrail(
                m,
                c["pole"],
                [
                    (s * wall, f + 0.923, z),
                    (s * 1.007, f + 0.921, z),
                    (s * 0.934, f + 0.876, z),
                    (x, f + 0.876, z),
                    (x, f, z),
                ],
                0.019,
            )
            handrail(m, c["pole"], [(s * wall, f + 0.68, z), (x, f + 0.68, z)], 0.017)
        else:
            # Open Comeng vestibules have no solid windbreak.
            handrail(
                m,
                c["pole"],
                [
                    (s * wall, f + 0.954, z),
                    (s * (wall - 0.086), f + 0.954, z),
                    (s * (wall - 0.124), f + 0.985, z),
                    (s * (wall - 0.124), f + 1.62, z),
                    (s * (wall - 0.073), f + 1.66, z),
                    (s * wall, f + 1.66, z),
                ],
                0.018,
            )
            handrail(
                m,
                c["pole"],
                [
                    (s * wall, f + 0.801, z),
                    (s * (wall - 0.089), f + 0.81, z),
                    (s * (wall - 0.124), f + 0.989, z),
                ],
                0.016,
            )


def vestibules(m, c, car, upper, rows):
    v = car.stock
    f = v.floor
    wall = v.half_width - depth(v)
    m.group = "saloon"
    for s in (-1, 1):
        right = scale(Z, s)
        for i, door in enumerate(car.doors):
            accessible = car.cab and i == len(car.doors) - 1
            for d in (-1, 1):
                z = door + d * (v.door_width / 2 + (0.079 if v.x else 0.155))
                partition_rail(m, c, car, z, s, upper, accessible and (not v.x or d == -1))
                if v.x or v.s:
                    a = z + d * 0.051
                    handrail(
                        m,
                        c["pole"],
                        [
                            (s * xx, y, a)
                            for xx, y in (
                                (wall, f + 0.719),
                                (wall - 0.043, f + 0.735),
                                (wall - 0.043, f + 1.167),
                                (wall, f + 1.203),
                            )
                        ],
                        0.017,
                    )
                a = door + d * (v.door_width / 2 + (0.244 if v.s else 0.247))
                if d == s and v.c:
                    # Rectangular intercom and separate red-ringed push button.
                    centre = (s * (wall - 0.028), f + 1.242, a)
                    bevel(m, c, centre, 0.282, 0.137, 0.029, "help_comeng", right, edge="steel", inset=0.004, r=0.011)
                    axis = scale(X, -s)
                    p = add(centre, add(scale(Y, -0.028), scale(right, -0.035)))
                    m.pipe(c["red"], [p, add(p, scale(axis, 0.005))], 0.016, 12)
                    m.pipe(c["chrome"], [add(p, scale(axis, 0.004)), add(p, scale(axis, 0.007))], 0.013, 12)
                    circle(m, c["black"], add(p, scale(axis, 0.008)), 0.011, right, n=12)
                elif d == s:
                    bevel(
                        m,
                        c,
                        (s * (wall - 0.047), f + 1.387, a),
                        0.159,
                        0.386,
                        0.047,
                        "help",
                        right,
                        edge="seal",
                        inset=0.006,
                        r=0.014,
                    )
                else:
                    bevel(
                        m,
                        c,
                        (s * (wall - 0.052), f + 1.565, a),
                        0.148,
                        0.227,
                        0.055,
                        "emergency",
                        right,
                        edge="red",
                        inset=0.01,
                        r=0.012,
                    )
                    m.box(c["red"], (s * (wall - 0.054), f + 1.451, a), (0.061, 0.109, 0.127), 0.013)
            if v.c:
                m.box(c["cab"], (s * (wall - 0.052), 3.166, door), (0.111, 0.083, 1.576), 0.035)
            else:
                m.box(
                    c["wall"],
                    (s * (wall - 0.032), f + v.door_height + 0.024, door),
                    (0.122, 0.063, v.door_width + 0.242),
                    0.023,
                )
        # Inset notices between the windows are sized against the measured
        # clearance to the glass and the adjoining doorway controls.
        openings = sorted([(z, v.door_width) for z in car.doors] + car.windows)
        for i, ((za, w), (zb, b)) in enumerate(pairwise(openings)):
            lo = za + w / 2
            hi = zb - b / 2
            if hi - lo < 0.43:
                continue
            if za in car.doors:
                lo += 0.374
            if zb in car.doors:
                hi -= 0.374
            space = (hi - lo) - 0.073
            if space < 0.294:
                continue
            z = (hi + lo) / 2
            if (za in car.doors or zb in car.doors) and i % 2 == 0:
                w = min(0.683, space)
                bevel(
                    m,
                    c,
                    (s * (wall - 0.015), 2.649, z),
                    w,
                    0.64 * w,
                    0.015,
                    "map",
                    right,
                    edge="shell",
                    inset=0.016,
                    r=0.005,
                )
            else:
                w = min(0.339, space)
                m.panel(c["access"], (s * (wall - 0.004), 2.582, z), w, 0.411 * w, right)
            if za in car.doors or zb in car.doors:
                w = min(0.419, space)
                for ident in car.numbers:
                    m.group = "carriage_" + ident
                    m.panel(c["identity" + ident], (s * (wall - 0.004), 2.228, z), w, 0.185 * w, right)
                m.group = "saloon"
        # Handrails along the expanded wheelchair bays.
        if car.cab:
            if v.x:
                a = car.doors[-1] - v.door_width / 2 - 0.08
                handrail(
                    m,
                    c["pole"],
                    [
                        (s * (wall - 0.022), f + 0.906, a - 0.046),
                        (s * (wall - 0.091), f + 0.871, a - 0.124),
                        (s * (wall - 0.092), f + 0.871, 6.341),
                        (s * (wall - 0.351), f + 0.864, 6.261),
                        (s * 0.586, f + 0.84, 6.261),
                        (s * 0.49, f + 0.929, 6.261),
                        (s * 0.49, upper[1] - 0.216, 6.261),
                        (s * upper[0], upper[1], 6.261),
                    ],
                    0.018,
                )
                # Side-on return at the seats and the two posts supporting
                # the emergency intercom in the wheelchair bay.
                for u in (6.267, 7.014, 7.216):
                    h = 0.84 if u < 6.4 else 0.873
                    handrail(
                        m,
                        c["pole"],
                        [
                            (s * (wall - 0.015), f + 0.103, u),
                            (s * (wall - 0.067), f + 0.103, u),
                            (s * (wall - 0.092), f + 0.148, u),
                            (s * (wall - 0.092), f + h, 6.341 if u < 6.4 else u),
                        ],
                        0.017,
                    )
                handrail(
                    m,
                    c["pole"],
                    [
                        (s * 0.549, f + 0.84, 6.261),
                        (s * 0.49, f + 0.796, 6.261),
                        (s * 0.49, f + 0.619, 6.261),
                        (s * 0.507, f + 0.548, 6.261),
                        (s * 0.566, f + 0.527, 6.261),
                        (s * (wall - 0.178), f + 0.527, 6.261),
                        (s * (wall - 0.092), f + 0.509, 6.267),
                    ],
                    0.018,
                )
                m.box(c["wall"], (s * (wall - 0.143), f + 0.716, 7.118), (0.11, 0.471, 0.179), 0.036)
                m.panel(c["help"], (s * (wall - 0.202), f + 0.73, 7.118), 0.137, 0.371, right)
            elif v.c:
                handrail(
                    m,
                    c["pole"],
                    [
                        (s * wall, f + 0.95, 8.601),
                        (s * (wall - 0.077), f + 0.95, 8.697),
                        (s * (wall - 0.077), f + 0.946, 9.14),
                        (s * wall, f + 0.946, 9.18),
                    ],
                    0.017,
                )
                m.panel(c["access"], (s * (wall - 0.008), 2.529, 9.177), 0.414, 0.186, right)
            else:
                m.panel(c["access"], (s * (wall - 0.051), 2.774, 8.294), 0.421, 0.173, right)
        for j, (z, w) in enumerate(car.windows):
            if v.s:
                continue
            count = (j + s) % 4
            y = 3.129 if v.c else 3.173
            xx = wall - 0.088 if v.c else wall - 0.026
            up = unit((-s * 0.603, 1, 0)) if v.c else Y
            m.panel(c["poster" + str(count)], (s * xx, y, z), 0.902, 0.143 if v.c else 0.167, right, up)
    if v.x:
        # Raised grab loops at the transition to the transverse bays.
        for i, (a, b) in enumerate(pairwise(car.doors)):
            for d in (-1, 1):
                if i == 1 and car.cab and d == 1:
                    continue
                z = (a if d < 0 else b) - d * (v.door_width / 2 + 1.172)
                for s in (-1, 1):
                    handrail(
                        m,
                        c["pole"],
                        [
                            (s * wall, f + 0.791, z),
                            (s * 0.559, f + 0.791, z),
                            (s * 0.485, f + 0.85, z),
                            (s * 0.469, f + 1.414, z),
                            (s * 0.518, f + 1.752, z),
                            (s * upper[0], upper[1], z),
                        ],
                        0.021,
                    )
    # Stanchions return into the frame of a specific seat bank. Derive
    # the anchor from the seat layout so both the two and three seat
    # sides and the different trailer layouts have a solid lower fixing.
    if v.c:
        for i, z in enumerate((-5.606, -3.015, -1.237, 1.237, 3.015, 4.578 if car.cab else 5.606)):
            s = 1 if i % 2 else -1
            row = next(r for r in rows if s * r.x > 0 and r.z == z and r.dz)
            edge = abs(row.x) - row.count * row.pitch / 2
            x = s * (edge - 0.003)
            at = z + row.dz * 0.01
            handrail(
                m,
                c["pole"],
                [
                    (s * (edge + 0.119), f + 0.358, z + row.dz * 0.143),
                    (s * (edge + 0.058), f + 0.358, z + row.dz * 0.06),
                    (x + s * 0.028, f + 0.364, at),
                    (x + s * 0.008, f + 0.388, at),
                    (x, f + 0.443, at),
                    (x, upper[1] - 0.196, at),
                    (x + s * 0.026, upper[1] - 0.134, at),
                    (s * (edge + 0.07), upper[1] - 0.066, at),
                    (s * upper[0], upper[1], at),
                ],
                0.019,
            )
            m.box(c["arm"], (s * (edge + 0.066), f + 0.346, z + row.dz * 0.083), (0.066, 0.05, 0.108), 0.012)
    if v.s:
        links = [-10.431, -8.925, -1.858, 1.858]
        if not car.cab:
            links += [8.925, 10.431]
        for r in rows:
            if r.z not in links or not r.dz:
                continue
            s = 1 if r.x > 0 else -1
            edge = abs(r.x) - r.count * r.pitch / 2
            x = s * (edge - 0.041)
            z = r.z + r.dz * 0.039
            handrail(
                m,
                c["pole"],
                [
                    (s * (edge + 0.031), f + 0.693, z),
                    (x + s * 0.029, f + 0.704, z),
                    (x + s * 0.006, f + 0.732, z),
                    (x, f + 0.791, z),
                    (x, upper[1] - 0.172, z),
                    (s * (edge + 0.004), upper[1] - 0.095, z),
                    (s * upper[0], upper[1], z),
                ],
                0.018,
            )
            m.box(c["moulding"], (s * edge, f + 0.694, z), (0.027, 0.079, 0.076), 0.009)


def build(m, c, car):
    floor(m, c, car)
    gangway(m, c, car)
    if car.cab:
        partition(m, c, car)
    ceiling(m, c, car)
    indicators(m, c, car)
    rows = seats.layout(car)
    seats.fit(m, c, car, rows)
    upper = overhead(m, c, car)
    vestibules(m, c, car, upper, rows)
