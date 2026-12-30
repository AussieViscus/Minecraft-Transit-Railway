"""Loft the Tc ends. The two driving cars share this mesh in opposite poses.

u runs from the centre of the destination sign round to the crew door.
Heights on the old constant-section car and the equipment roof are fixed
joins. The fairings, lights, glazing, wiper and sign follow one surface.
"""

import itertools
from math import atan, cos, degrees, pi, sin, tau

import numpy as np
from PIL import Image, ImageDraw

from .art import BLIND_BOTTOM, BLIND_RAIL, GLASS_HIGH as HIGH, GLASS_LOW as LOW, bitmap, ramp, rgb
from .mesh import X, add, cross, lerp, scale, sub, unit

JOIN = 10.530
WIDTH = (
    (0.460, 1.370),
    (0.5, 1.375417),
    (0.94, 1.435),
    (1.17, 1.477),
    (1.78, 1.52),
    (3.48, 1.52),
    (3.52, 1.512),
    (3.54, 1.514),
    (3.56, 1.528),
    (3.583, 1.525),
    (3.590, 1.517),
    (3.6, 1.505),
    (3.645, 1.487),
    (3.690, 1.450),
    (3.715, 1.405),
    (3.73, 1.340),
)
# Leading point of the coupler cover, sloping windscreen, then the rolled brow.
PROFILE = (
    (0.46, 12.158),
    (0.50, 12.204),
    (0.56, 12.248),
    (0.64, 12.277),
    (0.78, 12.306),
    (0.91, 12.320),
    (1.055, 12.324),
    (1.17, 12.318),
    (1.265, 12.307),
    (1.302, 12.300),
    (1.315, 12.290),
    (1.324, 12.269),
    (1.340, 12.268),
    (1.348, 12.294),
    (1.365, 12.298),
    (1.481, 12.276),
    (1.601, 12.244),
    (1.730, 12.201),
    (1.745, 12.191),
    (1.772, 12.179),
    (1.90, 12.123),
    (2.025, 12.062),
    (2.064, 12.043),
    (2.28, 11.935),
    (2.56, 11.795),
    (2.84, 11.655),
    (3.094, 11.528),
    (3.148, 11.501),
    (3.244, 11.453),
    (3.368, 11.391),
    (3.50, 11.325),
    (3.56, 11.293),
    (3.62, 11.251),
    (3.676, 11.196),
    (3.715, 11.141),
    (3.73, 11.107),
)
# Half the width of the clear area. The seal and the painted edge lie beyond it.
PANE = (
    (0.46, 0.724),
    (1.720, 0.772),
    (1.820, 0.755),
    (2.064, 0.780),
    (2.56, 0.857),
    (2.84, 0.897),
    (3.094, 0.926),
    (3.24, 0.935),
    (3.5, 0.940),
    (3.73, 0.920),
)
SHOULDER = (
    (0.46, 1.777),
    (0.94, 1.768),
    (1.17, 1.754),
    (1.30, 1.742),
    (1.365, 1.727),
    (1.43, 1.690),
    (1.481, 1.611),
    (1.541, 1.470),
    (1.601, 1.300),
    (1.664, 1.090),
    (1.708, 0.926),
    (1.730, 0.864),
    (1.745, 0.844),
    (1.772, 0.837),
    (1.820, 0.835),
    (1.90, 0.842),
    (2.064, 0.860),
    (2.56, 0.937),
    (2.84, 0.977),
    (3.094, 1.006),
    (3.24, 1.015),
    (3.50, 1.020),
    (3.73, 1.000),
)
# Plan view, X at the nominal 3.04 m width, and fractional setback from the tip.
PLAN_X = (
    (0, 0),
    (1.0, 1.0),
    (1.10, 1.099),
    (1.2, 1.193),
    (1.3, 1.282),
    (1.4, 1.365),
    (1.5, 1.430),
    (1.6, 1.473),
    (1.7, 1.500),
    (1.8, 1.512),
    (1.9, 1.518),
    (2, 1.520),
)
SETBACK = (
    (0, 0),
    (0.45, 0.0025),
    (0.78, 0.008),
    (0.9, 0.012),
    (1, 0.023),
    (1.1, 0.039),
    (1.2, 0.061),
    (1.3, 0.094),
    (1.4, 0.142),
    (1.5, 0.208),
    (1.6, 0.311),
    (1.7, 0.447),
    (1.8, 0.608),
    (1.90, 0.789),
    (2, 1),
)
ROOF = ((0, 3.810), (0.54, 3.806), (0.90, 3.793), (1.21, 3.763), (1.34, 3.73))
BOARD_Y = 3.325
BOARD_Z = 11.425
BOARD_PITCH = degrees(atan(0.5))


def surface(u, y, offset=0):
    """The sign of u selects the side. Offset follows the rounding in plan."""
    f = abs(u)
    width = lerp(y, WIDTH)
    # Tuck in the shoulders at the face, flattening back to the existing join.
    top = lerp(
        y,
        (
            (0.46, 0.012),
            (1.72, 0),
            (2.15, 0.007),
            (2.75, 0.031),
            (3.20, 0.055),
            (3.48, 0.082),
            (3.56, 0.104),
            (3.645, 0.118),
            (3.690, 0.124),
            (3.73, 0.100),
        ),
    )
    x = lerp(f, PLAN_X) * width / 1.52 - top * lerp(
        f, ((0, 0), (0.90, 0.30), (1.25, 0.76), (1.50, 1), (1.71, 0.68), (2, 0))
    )
    z = lerp(y, PROFILE)
    if 1.265 < y < 1.365:
        fade = lerp(f, ((0.79, 0), (1.08, 1)))
        z += (lerp(y, ((1.265, 12.307), (1.365, 12.298))) - z) * fade
    z -= (z - JOIN) * lerp(f, SETBACK)
    # Small step and a sculpted shoulder on either side of the dark face.
    rel = f - lerp(y, SHOULDER)
    bevel = lerp(
        rel,
        (
            (-0.018, 0),
            (-0.008, -0.004),
            (0, 0.003),
            (0.013, 0.021),
            (0.033, 0.028),
            (0.08, 0.027),
            (0.20, 0.021),
            (0.48, 0),
        ),
    )
    offset += bevel * min(1, (2 - f) * 6) * lerp(y, ((0.46, 0.40), (1.3, 0.51), (1.77, 1), (3.73, 0.8)))
    slope = lerp(f, ((0, 0), (0.88, 0.07), (1.2, 0.29), (1.4, 0.77), (1.6, 1.30), (2, pi / 2)))
    x += offset * sin(slope)
    z += offset * cos(slope)
    # The lower centre rises twice, leaving a black equipment recess between the arrows.
    y += lerp(
        f,
        (
            (0, 0.166),
            (0.31, 0.166),
            (0.355, 0.112),
            (0.636, 0.112),
            (0.723, 0.074),
            (0.857, 0.074),
            (0.937, 0.018),
            (1.10, 0),
        ),
    ) * max(0, (0.83 - y) / 0.37)
    return (x if u >= 0 else -x, y, z)


def front_uv(u, y):
    return 0.5 + u / 4, (y - 0.46) / 3.40


def mask_texture(folder):
    """Projected paint with clear-coat roll-off, door seams and skirt returns."""
    n = 2048
    # Vectorise in strips so this works in modest memory.
    im = Image.new("RGB", (n, n))

    def at(value, control):
        return np.interp(value, *zip(*control))

    for row in range(0, n, 128):
        s, y = np.meshgrid((np.arange(n) + 0.5) * 4 / n - 2, 3.86 - (np.arange(row, row + 128) + 0.5) * 3.4 / n)
        x = abs(s)
        c = ramp(
            y,
            [
                (0.46, "242932"),
                (0.70, "3b424c"),
                (1.12, "48505c"),
                (1.32, "4c5462"),
                (1.345, "303842"),
                (1.37, "434b58"),
                (1.72, "38414d"),
                (1.76, "252a33"),
                (1.9, "303745"),
                (2.04, "1a212e"),
                (3.12, "111824"),
                (3.18, "1c222f"),
                (3.51, "182130"),
                (3.545, "101620"),
                (3.56, "283241"),
                (3.72, "404c5d"),
                (3.81, "546073"),
            ],
        )
        border = at(y, SHOULDER)
        blend = np.clip((x - 0.78) * 7, 0, 1) * np.clip((1.73 - y) * 2.5, 0, 1)
        plain = ramp(y, [(0.46, "252d34"), (0.73, "3b424c"), (1.12, "48505c"), (1.37, "47505c"), (1.73, "38414d")])
        c += (plain - c) * blend[:, :, None]
        # Black rubber surrounds, recessed shut line and brushed arch under the lights.
        wing = x - border
        c += (13 * np.exp(-(((x - 1.16) / 0.071) ** 2)) - 20 * np.exp(-(((wing + 0.013) / 0.013) ** 2)))[:, :, None]
        yellow = at(
            y,
            (
                (0.92, 0.52),
                (0.925, 0.561),
                (0.94, 0.6),
                (0.97, 0.632),
                (1, 0.652),
                (1.05, 0.671),
                (1.19, 0.701),
                (1.34, 0.742),
                (1.735, 0.842),
            ),
        )
        gold = ramp(
            y,
            [
                (0.90, "ffc414"),
                (1.17, "ffd126"),
                (1.272, "ffcd14"),
                (1.318, "e0a516"),
                (1.335, "ac751a"),
                (1.35, "eeb711"),
                (1.366, "ffd013"),
                (1.68, "ffda28"),
                (1.73, "ffdf35"),
            ],
        )
        painted = (x <= yellow) & (y >= 0.92) & (y <= 1.731)
        c[painted] = gold[painted]
        # Folded seam round the retractable coupler cover.
        curve = at(
            y,
            (
                (0.46, 1.201),
                (0.69, 1.234),
                (0.856, 1.222),
                (0.998, 1.181),
                (1.083, 1.146),
                (1.177, 1.088),
                (1.247, 1.008),
                (1.292, 0.924),
                (1.320, 0.833),
                (1.33, 0.742),
            ),
        )
        d = x - curve
        c += (np.where(y <= 1.33, 19 * np.exp(-(((d + 0.023) / 0.013) ** 2)) - 15 * np.exp(-((d / 0.027) ** 2)), 0))[
            :, :, None
        ]
        c[((abs(d) < 0.009) & (y < 1.331)) | ((abs(y - 1.33) < 0.008) & (x <= 0.772))] = rgb("181d26")
        c[(abs(y - 1.735) < 0.005) & (x < border)] = rgb("30353a")
        # Pearl white GRP and the light blue canopy flow around the lamp lens.
        c[wing >= 0] = rgb("f3f5f8")
        blue = at(
            y,
            (
                (0.46, 1.815),
                (1.325, 1.797),
                (1.7, 1.738),
                (2.0, 1.690),
                (2.04, 1.660),
                (2.090, 1.575),
                (2.102, 1.435),
                (2.14, 1.327),
                (2.38, 1.262),
                (2.90, 1.176),
                (3.50, 1.097),
                (3.81, 1.12),
            ),
        )
        shoulder = ramp(y, [(2.10, "48a6dc"), (2.80, "46b4f1"), (3.48, "62bdf9"), (3.76, "9edfff")])
        paint = (x >= blue) & (y > 2.094 + 0.097 * np.clip((x - 1.46) / 0.19, 0, 1) ** 2)
        c[paint] = shoulder[paint]
        # Continue the faceted wrap onto the return beside the quarterlight.
        l = 2 - x
        # The white sweep between the blue brow and dark blue cheek runs
        # from the crew door drip rail down to the edge of the black skirt.
        edge = at(
            y,
            (
                (0.46, 1.801),
                (0.94, 1.789),
                (1.31, 1.759),
                (1.48, 1.728),
                (1.62, 1.719),
                (1.92, 1.717),
                (2.25, 1.727),
                (2.60, 1.760),
                (2.84, 1.792),
                (3.12, 1.840),
                (3.28, 1.876),
                (3.39, 1.919),
                (3.457, 1.970),
                (3.485, 2.01),
            ),
        )
        c[
            (x > edge - at(y, ((1.9, 0.068), (2.35, 0.049), (3.16, 0.037), (3.5, 0.065))))
            & (x < edge)
            & (y < 3.48)
            & (wing >= 0)
        ] = rgb("eef2f6")
        turn = x >= edge
        for k, colour in (
            (y < 3.48, "0068b6"),
            (y < 3.16 - 1.3 * l, "003e80"),
            (y < 2.487 - 1.05 * l, "127ec9"),
            (y < 1.78 + 0.94 * l, "0a4584"),
            (y < 1.78 - 4.6 * l, "153662"),
        ):
            c[turn & k] = rgb(colour)
        for d in (y - 1.78 - 0.94 * l, y - 1.78 + 4.6 * l, y - 2.487 + 1.05 * l):
            c[turn & (abs(d) < 0.008)] = rgb("549fd2")
        c[(y > 0.95) & (y < 1.018) & (x > 1.828) & (x < 1.934)] = rgb("dce4ec")
        c[(y < 0.54) & turn] *= 0.70
        # Edge shading and a narrow specular return at the shoulder. Keep it
        # restrained as the game supplies the directional lighting.
        light = 1 - 0.095 * np.exp(-(((wing - 0.008) / 0.014) ** 2)) + 0.065 * np.exp(-(((wing - 0.041) / 0.033) ** 2))
        light -= 0.092 * np.exp(-(((x - 1.685) / 0.115) ** 2))
        light += 0.058 * np.exp(-(((x - 1.32 - y * 0.015) / 0.074) ** 2))
        c *= light[:, :, None]
        im.paste(bitmap(c), (0, row))
    dr = ImageDraw.Draw(im)

    def px(q):
        u, v = front_uv(*q)
        return (round(u * (n - 1)), round((1 - v) * (n - 1)))

    def line(points, colour, w):
        dr.line([px(a) for a in points], fill=rgb(colour), width=w, joint="curve")

    # Recessed washer service hatch, screws and the small underbody lift markers.
    hatch = [
        (-0.44, 1.907),
        (-0.419, 1.70),
        (-0.391, 1.647),
        (-0.361, 1.625),
        (-0.331, 1.619),
        (0.331, 1.619),
        (0.361, 1.625),
        (0.391, 1.647),
        (0.419, 1.70),
        (0.44, 1.907),
        (-0.44, 1.907),
    ]
    line(hatch, "15191f", 5)
    line([(u, y + 0.006) for u, y in hatch[1:-2]], "ecc12c", 2)
    for s in (-1, 1):
        for x, y in ((0.351, 1.754), (0.276, 1.667), (0.373, 1.865), (0.052, 1.673)):
            a, b = px((s * x, y))
            dr.ellipse((a - 3, b - 3, a + 3, b + 3), fill=rgb("564c32"), outline=rgb("292a2d"))
        u = s * 0.542
        a, b = px((u, 0.624))
        dr.rectangle((a - 26, b - 32, a + 26, b + 35), fill=rgb("009fe0"), outline=rgb("b2daef"), width=2)
        dr.polygon(
            [
                (a + dx, b + dy)
                for dx, dy in ((0, -25), (-20, -4), (-14, 2), (-5, -8), (-5, 22), (5, 22), (5, -8), (14, 2), (20, -4))
            ],
            fill="white",
        )
        for rx, ry, col in ((0.091, 0.049, "545e67"), (0.083, 0.042, "0d1319"), (0.072, 0.031, "080c10")):
            x = 1.392 * s
            dr.ellipse([px((x - rx, 0.565 + ry)), px((x + rx, 0.565 - ry))], fill=rgb(col))
    im.save(folder / "cab_mask.png", compress_level=8)


def normal(u, y):
    return unit(
        cross(sub(surface(u + 0.001, y), surface(u - 0.001, y)), sub(surface(u, y + 0.001), surface(u, y - 0.001)))
    )


def loft(mesh, colours, glass):
    """Leave a real window opening, bridge it to the reveals and close the roof."""
    c = colours
    heights = sorted(set([q[0] for q in WIDTH + PROFILE + SHOULDER + PANE] + [0.73, 1.222, 1.96, 3.22]))

    def row(y, lower=False):
        glass_edge = lerp(y, PANE)
        lip = lerp(y, SHOULDER)
        start = lip + 0.043
        # Keep the same index for the seal and for the lip on every section.
        inner = [glass_edge * i / 6 for i in range(7)] + [glass_edge + 0.019]
        if lower:
            inner.extend(glass_edge + 0.019 + (lip - glass_edge - 0.037) * i / 14 for i in range(1, 14))
        return (
            inner
            + [lip - 0.018, lip - 0.008, lip, lip + 0.013, lip + 0.033, start]
            + [start + (2 - start) * i / 16 for i in range(1, 17)]
        )

    def vertex(u, y, inner=False):
        p = surface(u, y)
        if not inner:
            return p
        # Wall thickness matches the body lining at the joint.
        return (p[0] * (1 - 0.084 / lerp(y, WIDTH)), p[1], p[2] - 0.062 * (1 - lerp(abs(u), SETBACK)))

    for sign in (1, -1):
        for low, high in itertools.pairwise(heights):
            a, b = row(low, low < 1.772), row(high, low < 1.772)
            for j in range(len(a) - 1):
                coords = [(sign * a[j], low), (sign * a[j + 1], low), (sign * b[j + 1], high), (sign * b[j], high)]
                outer = [surface(*p) for p in coords]
                norms = [scale(normal(*p), sign) for p in coords]
                inset = [vertex(*p, True) for p in coords]
                opening = LOW <= low and high <= HIGH and j < 6
                if opening:
                    mesh.group = "cab_glass"
                    uv = [(0.5 + 0.5 * u / lerp(y, PANE), (y - LOW) / (HIGH - LOW)) for u, y in coords]
                    mesh.face(glass["windscreen"], outer, uv, norms, reverse=sign < 0)
                    mesh.face(glass["clear"], outer, uv, norms, reverse=sign > 0)
                    mesh.group = "lining"
                    if j == 5:
                        mesh.face(c["void"], [outer[1], inset[1], inset[2], outer[2]], reverse=sign > 0)
                    if low == LOW:
                        mesh.face(c["seal"], [outer[0], outer[1], inset[1], inset[0]], reverse=sign < 0)
                    if high == HIGH:
                        mesh.face(c["seal"], [outer[2], outer[3], inset[3], inset[2]], reverse=sign < 0)
                else:
                    mesh.group = "shell"
                    mesh.face("cab_mask", outer, [front_uv(*q) for q in coords], norms, reverse=sign < 0)
                    if low >= 1.17:
                        mesh.group = "lining"
                        mesh.face(c["rubber" if j < 10 else "seal"], inset, reverse=sign > 0)
                if low == 0.46:
                    mesh.group = "shell"
                    mesh.face(c["black"], [outer[1], outer[0], (0, 0.46, JOIN)], reverse=sign < 0)
                if low == 1.17:
                    mesh.group = "lining"
                    mesh.face(c["carpet"], [inset[0], inset[1], (0, 1.17, JOIN)], reverse=sign < 0)
        # Roll the roof back to the exact equipment deck contour at z=10.53.
        mesh.group = "shell"

        def cap(u, t, sign=sign):
            x, _, z = surface(sign * u, 3.73)
            h = lerp(abs(x), ROOF)
            return (x, 3.73 + (h - 3.73) * (1 - (1 - t) ** 3), z + (JOIN - z) * t)

        top = row(3.73)
        for a, b in itertools.pairwise(top):
            for g, h in ((0, 0.18), (0.18, 0.41), (0.41, 0.68), (0.68, 1)):
                uv = [(sign * u, t) for u, t in ((a, g), (b, g), (b, h), (a, h))]
                poly = [cap(abs(u), t) for u, t in uv]
                mesh.face("cab_mask", poly, [front_uv(u, 3.73 + t * 0.08) for u, t in uv], reverse=sign < 0)
                mesh.group = "lining"
                mesh.face(
                    c["seal"],
                    [(x * 0.93731, y - 0.004, z - 0.062 * (z - JOIN) / 0.58) for x, y, z in poly],
                    reverse=sign > 0,
                )
                mesh.group = "shell"
        # Windscreen glue line and two joined moulded white returns.
        seal = [surface(sign * lerp(h, PANE), h, 0.002) for h in heights if LOW <= h <= HIGH]
        mesh.pipe(c["void"], seal, 0.012)
        mesh.pipe(c["pearl"], [surface(sign * (lerp(h, SHOULDER) + 0.016), h, 0.003) for h in heights], 0.008, 5)
    mesh.group = "shell"
    for h in (LOW, HIGH):
        mesh.pipe(c["rubber"], [surface(lerp(h, PANE) * i / 6, h, 0.004) for i in range(-6, 7)], 0.011)
    # Anti-glare roller and lower aluminium stiffener behind the screen.
    for y0, y1, tile in [(BLIND_RAIL, HIGH + 0.001, glass["inside"]), (BLIND_BOTTOM, BLIND_RAIL, c["silver"])]:
        mesh.group = "cab_glass" if tile.material == "glass" else "lining"
        q = [surface(u, y, -0.066) for u, y in ((-0.791, y0), (0.791, y0), (0.791, y1), (-0.791, y1))]
        mesh.face(tile, q)
        mesh.face(tile, q, reverse=True)
    mesh.group = "shell"
    # Slightly proud black sign enclosure. Leave the live display in front.
    up = unit((0, 1, -0.5))
    towards = cross(X, up)
    mesh.box(c["void"], (0, BOARD_Y, BOARD_Z), (1.828, 0.370, 0.032), 0.039, 3, up=up)
    mesh.panel(c["film"], add((0, BOARD_Y, BOARD_Z), scale(towards, 0.0175)), 1.752, 0.321, up=up, r=0.020)
    mesh.panel(c["matrix"], add((0, BOARD_Y, BOARD_Z), scale(towards, 0.0195)), 1.647, 0.291, up=up, r=0.008)
    mesh.pipe(c["seal"], [surface(i * 0.108, 3.536, 0.007) for i in range(-9, 10)], 0.006)
    mesh.box(c["void"], (0, 0.56, 11.79), (1.86, 0.159, 0.396), 0.04)
    mesh.box(c["seal"], (0, 0.535, 12.016), (0.595, 0.151, 0.151), 0.032)
    mesh.box(c["black"], (0, 0.527, 12.083), (0.45, 0.113, 0.048), 0.017)
    for side in (-1, 1):
        mesh.box(c["anodised"], (0.369 * side, 0.502, 12.017), (0.077, 0.117, 0.19), 0.018)
        for i in range(3):
            mesh.box(c["steel"], (0.369 * side, 0.477 + i * 0.029, 12.117), (0.056, 0.009, 0.011))


def matrix_tile(c):
    # The old MTR text renderer still draws the letters. Only the unlit LED
    # matrix and the lightly reflective mask are part of the texture.
    u, v = np.meshgrid(np.linspace(0, 1, 768), np.linspace(0, 1, 128))
    matrix = ramp(v, [(0, "181d24"), (0.04, "252a30"), (0.7, "191c21"), (1, "0f1519")])
    points = (1 + np.cos(2 * pi * u * 176)) * (1 + np.cos(2 * pi * v * 29))
    glare = 12 * np.exp(-(((u + 0.054 * v - 0.139) / 0.055) ** 2)) + 6 * np.exp(-(((u + 0.071 * v - 0.68) / 0.03) ** 2))
    c.put("matrix", bitmap(matrix + (points * 2.25 + glare)[:, :, None]))


def wiper(mesh, c):
    """Separate pivot pins, double arm, link and slim sprung blade."""
    mesh.group = "shell"

    def w(u, y, d):
        # The pantograph is ahead of the glass, including across the heel of the blade.
        return surface(u, y, d)

    for i in range(2):
        a = -0.036 + i * 0.067
        mesh.pipe(c["black"], [w(a, 1.863, 0.008), w(a, 1.863, 0.064)], 0.040, 10)
        mesh.pipe(c["steel"], [w(a, 1.863, 0.060), w(a, 1.863, 0.069)], 0.019, 8)
        arm = [
            (a, 1.86),
            (a - 0.027, 1.936),
            (-0.505 + 0.044 * i, 2.415),
            (-0.514 + 0.044 * i, 2.454),
            (-0.492 + 0.044 * i, 2.625),
            (-0.462 + 0.027 * i, 2.672),
        ]
        mesh.pipe(c["void"], [w(u, y, 0.046 + i * 0.004) for u, y in arm], 0.0105, 6)
    blade = [(-0.30, 2.091), (-0.419, 2.54), (-0.456, 2.72), (-0.535, 3.136)]
    mesh.pipe(c["black"], [w(u, y, 0.016) for u, y in blade], 0.0125, 6)
    mesh.pipe(c["anodised"], [w(u, y, 0.026) for u, y in blade], 0.005, 5)
    mesh.pipe(c["rubber"], [w(-0.512, 2.672, 0.05), w(-0.386, 2.672, 0.05)], 0.014, 8)
    mesh.pipe(c["silver"], [w(-0.464, 2.674, 0.055), w(-0.464, 2.674, 0.072)], 0.012, 8)


# Inside and outside edges of the swept headlight lens, projected onto the loft.
LAMP = (
    (1.866, 1.016, 1.066),
    (1.871, 0.984, 1.110),
    (1.884, 0.968, 1.161),
    (1.902, 0.966, 1.201),
    (1.928, 0.970, 1.233),
    (1.966, 0.979, 1.258),
    (2.035, 0.996, 1.272),
    (2.126, 1.020, 1.282),
    (2.226, 1.045, 1.295),
    (2.360, 1.078, 1.307),
    (2.560, 1.127, 1.326),
    (2.840, 1.167, 1.337),
    (3.094, 1.191, 1.328),
    (3.240, 1.198, 1.320),
    (3.277, 1.200, 1.312),
    (3.301, 1.208, 1.294),
    (3.313, 1.224, 1.268),
    (3.316, 1.239, 1.254),
)


def light_cluster(mesh, c, s):
    def lens(u, y, z):
        return surface(s * u, y, z)

    def strip(a, b, tile, depth):
        y0, l0, r0 = a
        y1, l1, r1 = b
        for i in range(4):

            def q(x, l, r, y):
                return lens(l + (r - l) * x / 4, y, depth)

            mesh.face(
                tile, [q(i, l0, r0, y0), q(i + 1, l0, r0, y0), q(i + 1, l1, r1, y1), q(i, l1, r1, y1)], reverse=s < 0
            )

    mesh.group = "shell"
    for a, b in itertools.pairwise(LAMP):
        strip(a, b, c["rubber"], 0.013)
    outline = [(left, y) for y, left, _ in LAMP] + [(right, y) for y, _, right in LAMP[::-1]]
    for offset, tile, radius in ((0.009, c["steel"], 0.014), (0.014, c["seal"], 0.009)):
        mesh.pipe(tile, [lens(u, y, offset) for u, y in outline + [outline[0]]], radius, 5, False)

    # Rim, reflector and glazed lens of the two independent beams.
    def ring(u, y, r, d, steps):
        return [lens(u + r * 1.09 * cos(i * tau / steps), y + r * sin(i * tau / steps), d) for i in range(steps)]

    def disk(u, y, radius, d, tile, steps=12):
        mesh.face(tile, ring(u, y, radius, d, steps), reverse=s < 0)

    def reflector(u, y, r, tints):
        # Concentric annuli follow the curvature, without overlapping discs
        # cutting through each other in a grazing view of either beam.
        previous = None
        for k, t, offset in tints:
            points = ring(u, y, r * k, offset, 16)
            if previous is not None:
                for j in range(16):
                    mesh.face(c[t], [previous[j - 1], previous[j], points[j], points[j - 1]], reverse=s < 0)
            previous = points
        for j in range(16):
            mesh.face(c[t], [points[j - 1], points[j], lens(u, y, offset + 0.001)], reverse=s < 0)

    for u, y, r in ((1.104, 2.080, 0.075), (1.144, 2.304, 0.057)):
        mesh.group = "shell"
        reflector(
            u,
            y,
            r,
            [
                (1, None, 0.015),
                (0.94, "void", 0.017),
                (0.86, "steel", 0.020),
                (0.77, "silver", 0.022),
                (0.65, "seal", 0.025),
                (0.52, "chrome", 0.026),
                (0.29, "bluegrey", 0.028),
                (0.22, "ice", 0.029),
            ],
        )
        mesh.group = "head_lights"
        lit = y < 2.2
        reflector(
            u,
            y,
            r,
            [(0.87, None, 0.033), (0.70, "lamp" if lit else "silver", 0.036), (0.49, "light" if lit else "day", 0.037)],
        )
    # Curved hook around the lower lamp. Tail mode has a close red strip
    # behind the emitters. The emitters themselves stay visible as points.
    led = [
        (1.016, 1.915),
        (1.057, 1.916),
        (1.098, 1.919),
        (1.139, 1.926),
        (1.174, 1.940),
        (1.204, 1.965),
        (1.222, 1.996),
    ]
    for y in np.linspace(2.035, 3.223, 31):
        led.append((lerp(y, [(h, r) for h, _, r in LAMP]) - 0.047, y))
    mesh.group = "tail_lights"
    for j in range(1, len(led)):
        u, y = led[j]
        a, b = led[j - 1]
        du, dy, _ = unit((y - b, a - u, 0))

        def at(v, h, amount, du=du, dy=dy):
            return lens(v + amount * du, h + amount * dy, 0.019)

        for d0, d1, t in ((-0.032, -0.016, "rim"), (-0.016, 0.016, "red"), (0.016, 0.032, "rim")):
            mesh.face(c[t], [at(a, b, d0), at(a, b, d1), at(u, y, d1), at(u, y, d0)], reverse=s < 0)
    mesh.pipe(c["marker"], [lens(u, y, 0.022) for u, y in led], 0.011, 4)
    for i, (u, y) in enumerate(led):
        for group, base, core in (("head_lights", "lamp", "day"), ("tail_lights", "marker", "reflector")):
            mesh.group = group
            disk(u, y, 0.0144, 0.035, c[base], 6)
            disk(u, y, 0.008, 0.037, c[core], 5)
    mesh.group = "shell"


def build_cab(mesh, colours, glass):
    loft(mesh, colours, glass)
    wiper(mesh, colours)
    for s in (-1, 1):
        light_cluster(mesh, colours, s)
