"""Stainless side sheets, two different polygon wraps and printed passenger signs."""

import numpy as np
from PIL import Image, ImageDraw

from .art import bitmap, gradient, label, rgb


def sides(folder, tc):
    """Coordinates are in metres on the existing body UV, independent of image DPI."""
    size = w, h = (4096, 640)
    start, length = (-12.024, 24.348) if tc else (-10.79, 21.58)

    def pt(z, y):
        return (round((z - start) / length * w), round((3.76 - y) / 3.31 * h))

    side = gradient(
        size,
        [
            (0, "9daab8"),
            (0.06, "b3c0cc"),
            (0.081, "939eae"),
            (0.089, "808b9e"),
            (0.108, "a1aebb"),
            (0.17, "b4bfcd"),
            (0.29, "c7cdd4"),
            (0.46, "d3d6d8"),
            (0.54, "c1c6c9"),
            (0.565, "aeb4b9"),
            (0.61, "c5c6c6"),
            (0.70, "d8d5cf"),
            (0.755, "c4c3c2"),
            (0.80, "969da4"),
            (0.85, "656d78"),
            (1, "434e5b"),
        ],
    )
    d = ImageDraw.Draw(side)

    def poly(col, points):
        d.polygon([pt(*q) for q in points], fill=rgb(col))

    def line(col, points, width=1):
        d.line([pt(*q) for q in points], fill=rgb(col), width=width)

    def node(z, y, r=0.03):
        d.ellipse([pt(z - r, y + r), pt(z + r, y - r)], fill=rgb("d5f1f8"))

    def rect(col, z, y, width, height):
        d.rectangle([pt(z - width / 2, y + height / 2), pt(z + width / 2, y - height / 2)], fill=rgb(col))

    def wrap(z0, direction, numbered):
        # Distance inwards from the car end. Numbered and unnumbered sheets
        # are different prints, including the position of the junction dots.
        def p(x, y):
            return (z0 + x * direction, y)

        if numbered:
            a, b = p(0.88, 1.640), p(1.688, 2.835)
            cut = [p(0.004, 3.485), p(2.869, 3.485), p(1.948, 1.604), p(2.067, 0.831), p(0.004, 0.831)]
            poly("104382", cut)
            patches = [
                ("0479c9", [cut[0], cut[1], b]),
                ("06b4ed", [p(0.344, 3.48), cut[1], b]),
                ("1392d8", [b, cut[1], p(2.506, 2.760)]),
                ("18a1e2", [a, b, p(0.344, 3.48)]),
                ("205296", [a, cut[0], p(0.344, 3.48)]),
                ("094283", [a, p(0.004, 2.177), cut[0]]),
                ("038dd5", [a, p(0.004, 1.749), p(0.004, 2.177)]),
                ("00c1ed", [a, p(0.004, 1.749), p(0.004, 1.407)]),
                ("085096", [a, b, p(2.506, 2.760), p(2.190, 2.073)]),
                ("027cc7", [a, cut[2], p(2.190, 2.073)]),
                ("0f396c", [a, cut[2], p(2.039, 1.007)]),
                ("11305e", [a, cut[4], p(0.004, 1.407)]),
                ("006cac", [a, p(1.093, 0.834), p(1.392, 0.834)]),
            ]
            lines = [(a, q) for q in (p(0.167, 0.834), p(1.092, 0.834), p(2.035, 1.002), p(0.005, 1.746), b)]
        else:
            a, b = p(0.485, 2.938), p(2.052, 1.935)
            cut = [p(0.003, 3.486), p(1.060, 3.486), p(2.600, 1.451), p(2.498, 0.831), p(0.003, 0.831)]
            poly("104587", cut)
            patches = [
                ("058ada", [cut[0], cut[1], a]),
                ("064686", [cut[1], p(0.511, 3.486), a]),
                ("135fa7", [cut[1], a, p(1.583, 2.793)]),
                ("083d80", [cut[0], a, p(0.002, 2.548)]),
                ("079de5", [a, p(0.002, 2.548), p(0.002, 1.992), b]),
                ("04afec", [a, p(0.250, 1.981), b]),
                ("1081cf", [a, p(1.583, 2.793), b]),
                ("058ada", [b, p(1.583, 2.793), cut[2]]),
                ("0f4c88", [b, cut[2], cut[3]]),
                ("0079c2", [b, p(1.857, 0.835), p(1.134, 0.835)]),
                ("11305d", [b, p(1.134, 0.835), p(0.531, 0.835), p(0.002, 1.991)]),
                ("0d396b", [cut[4], p(0.531, 0.835), p(0.002, 1.991)]),
            ]
            lines = [(a, q) for q in (cut[0], p(1.242, 3.259), b)] + [
                (b, q) for q in (cut[2], cut[3], p(1.875, 0.836), p(0.008, 1.991))
            ]
        for col, q in patches:
            poly(col, q)
        for q in lines:
            line("48addc", q, 2)
        node(*a, 0.037)
        node(*b, 0.026)
        for t in [0.025, 0.046, 0.070, 0.111]:
            line("314054" if t in (0.025, 0.070) else "d4d9de", [p(t, 0.938), p(t, 3.485)], 2)
        for t in (0.163, 0.577):
            q = p(t, 1.009)
            rect("c6cdd3", *q, 0.162, 0.047)
            rect("242c36", *q, 0.142, 0.037)
            rect("c6cdd3", *q, 0.063, 0.018)

    wrap(start, 1, False)
    if tc:
        # Cab quarter, driver's door, camera mount and the narrow saloon window.
        a, b, e = (8.699, 1.848), (7.393, 2.819), (10.506, 1.780)
        poly(
            "084184",
            [
                (7.136, 3.482),
                (10.58, 3.482),
                (10.58, 0.45),
                (8.891, 0.45),
                (8.891, 0.94),
                (7.748, 0.94),
                (7.874, 1.585),
                (7.37, 2.814),
            ],
        )
        patches = [
            ("04a6ea", [b, (7.136, 3.482), (7.683, 3.482)]),
            ("035398", [b, (7.683, 3.482), (8.485, 3.482)]),
            ("0563ae", [b, (8.485, 3.482), (9.043, 3.482), (9.046, 3.104)]),
            ("148ad9", [b, (9.046, 3.104), a]),
            ("0eb3ee", [b, (7.83, 2.185), a]),
            ("0092d8", [(7.83, 2.185), (7.874, 1.585), a]),
            ("047dc1", [(7.874, 1.585), (7.748, 0.94), a]),
            ("10315c", [(7.748, 0.94), (8.988, 0.94), a]),
            ("067dc6", [a, (9.046, 3.104), (9.081, 3.484)]),
            ("0d94da", [a, (9.081, 3.484), (9.053, 1.426)]),
            ("056cb4", [a, (9.053, 1.426), (8.988, 0.94)]),
            ("108cd6", [(9.081, 3.484), (9.589, 1.290), (10.239, 3.484)]),
            ("0276be", [(9.081, 3.484), (9.589, 1.29), (9.081, 1.505)]),
            ("2ca0dd", [(9.081, 1.505), (9.375, 1.33), (9.953, 2.121), (9.97, 2.534)]),
            ("023872", [(9.589, 1.290), (9.983, 1.673), (9.963, 2.02)]),
            ("0068b6", [(10.239, 3.484), (9.714, 2.306), (10.58, 3.16), (10.58, 3.484)]),
            ("003e80", [(10.58, 3.21), (10.58, 2.468), (10.096, 2.604)]),
            ("127ec9", [(10.096, 2.604), (9.964, 1.69), e, (10.58, 2.477)]),
            ("0a4584", [e, (9.79, 1.546), (10.137, 0.45)]),
            ("153662", [e, (10.137, 0.45), (10.58, 0.45)]),
            ("0d739f", [(8.891, 0.5), (9.42, 0.5), (9.1, 1.975), (8.891, 1.855)]),
        ]
        for colour, pts in patches:
            poly(colour, pts)
        for startp, endp in (
            (b, (8.485, 3.482)),
            (a, (7.748, 0.94)),
            (a, (9.053, 1.426)),
            (e, (10.137, 0.45)),
            (e, (9.6, 1.531)),
            (e, (10.598, 1.804)),
            ((10.097, 2.604), (10.56, 2.477)),
        ):
            line("44a9db", [startp, endp], 2)
        node(*a)
        node(*e, 0.041)
        rect("062b50", 9.038, 2.209, 0.016, 2.54)
        rect("addcec", 9.054, 2.219, 0.007, 2.54)
        rect("0a5445", 9.134, 3.107, 0.149, 0.154)
        rect("e5faf4", 9.134, 3.107, 0.029, 0.099)
        rect("e5faf4", 9.134, 3.107, 0.099, 0.029)
        rect("dce3ec", 8.779, 1.016, 0.346, 0.067)
        for z in (9.151, 10.045):
            d.rounded_rectangle(
                [pt(z - 0.083, 2.973), pt(z + 0.083, 1.169)], radius=15, fill="#434852", outline="#a2aebd", width=2
            )
            d.rounded_rectangle([pt(z - 0.062, 2.935), pt(z + 0.062, 1.194)], radius=11, fill="#292f38")
        rect("bbc3c9", 10.21, 1.42, 0.082, 0.146)
        rect("50545c", 10.21, 1.42, 0.033, 0.043)
        d.ellipse((pt(10.116, 1.205), pt(10.20, 1.121)), fill="#ac3026", outline="#383b44", width=2)
    else:
        wrap(10.79, -1, True)
    # Paired saloon windows share a black bonded fascia and a thin polished perimeter.
    for z in [-4.725, 2.625] if tc else [-3.675, 3.675]:
        d.rounded_rectangle(
            [pt(z - 1.985, 3.120), pt(z + 1.985, 1.964)], radius=37, fill="#262b33", outline="#888e92", width=2
        )
        for q in (z - 0.985, z + 0.985):
            d.rounded_rectangle(
                [pt(q - 0.913, 3.061), pt(q + 0.913, 2.010)], radius=24, fill="#161c23", outline="#525c65", width=2
            )
    for z in [-8.4, -1.05, 6.30] if tc else [-7.35, 0, 7.35]:
        rect("e6edef", z, 1.019, 0.327, 0.058)
        rect("39434e", z - 0.817, 1.066, 0.085, 0.067)
        rect("dae3e8", z - 0.817, 1.066, 0.058, 0.033)
    for y in (1.933, 3.158):
        for dy, col, t in ((-0.010, "6a7178", 2), (0, "dde4e6", 2), (0.009, "f5fbfd", 1)):
            line(col, [(start, y + dy), (9.016 if tc else 10.790, y + dy)], t)
    # A very fine grain keeps the stainless panels from looking like flat grey paint.
    rng = np.random.default_rng(9001 if tc else 9101)
    pixels = np.asarray(side, dtype=np.float32)
    grain = rng.normal(0, 0.9, (h, 1, 1)) + rng.normal(0, 1, (h, w, 1))
    pixels += grain
    pixels *= np.interp(
        np.linspace(3.76, 0.45, h),
        [0.45, 0.90, 1.2, 1.68, 1.86, 2.10, 3.3, 3.51],
        [0.73, 0.84, 0.94, 1.05, 0.99, 1.0, 1.0, 0.89],
    )[:, None, None]
    bitmap(pixels).save(folder / ("skin_tc.png" if tc else "skin_intermediate.png"))


def doors(folder):
    size = w, h = (576, 768)
    for exterior in (True, False):
        im = gradient(
            size,
            [
                (0, "0b659f"),
                (0.04, "197ac0"),
                (0.24, "238dd0"),
                (0.53, "2b9cd8"),
                (0.676, "1488cd"),
                (0.716, "2295d2"),
                (0.768, "59aee0"),
                (0.89, "2d83bd"),
                (0.97, "1d619e"),
                (1, "184976"),
            ]
            if exterior
            else [(0, "babec1"), (0.14, "e0e2e4"), (0.55, "d2d6d9"), (0.76, "c5c9cf"), (1, "9daab1")],
        )
        draw = ImageDraw.Draw(im)
        for i in [0, 1]:
            x = i * w // 2
            draw.rounded_rectangle(
                (x + 47, 30, x + 241, 452),
                radius=38,
                fill="#161e27" if exterior else "#a3abb1",
                outline="#12202d" if exterior else "#eff3f5",
                width=3,
            )
            draw.rounded_rectangle((x + 55, 38, x + 233, 444), radius=34, fill="#0c141d")
            if not exterior:
                # Yellow and black diagonal strike strips on the inside edges.
                xx = 258 if i == 0 else 293
                draw.rectangle((xx, 4, xx + 23, h - 24), fill="#fff7db")
                for j in range(22, 388, 64):
                    draw.polygon([(xx, j), (xx + 23, j - 23), (xx + 23, j + 10), (xx, j + 33)], fill="#18212b")
        draw.line(((0, h - 13), (w, h - 13)), fill="#3c4752", width=3)
        draw.line(((0, h - 9), (w, h - 9)), fill="#b0c1cf", width=2)
        im.save(folder / ("door_outside.png" if exterior else "door_inside.png"))
    im = Image.new("RGBA", (512, 384))
    d = ImageDraw.Draw(im)
    for i in range(2):
        x = 256 * i
        for y, end in ((1, 173), (177, 382)):
            d.rounded_rectangle((x + 1, y, x + 254, end), radius=11, fill="#006344", outline="#ccceca", width=8)
        for k, t in enumerate(("Wait for Button to", "show Green before", "pressing")):
            label(d, x + 16, 42 + k * 43, t, 25, anchor="lm", limit=224)
        for k, t in enumerate(("Press to", "Open Door")):
            label(d, x + 17, 218 + k * 43, t, 34, anchor="lm")
        s = 1 if i else -1
        x0 = x + 128 + 78 * s
        d.line([(x0 - 51 * s, 316), (x0, 316)], fill="white", width=6)
        d.line([(x0 - 19 * s, 297), (x0, 316), (x0 - 19 * s, 335)], fill="white", width=6)
        for a in range(18):
            for b in range(3):
                if (a * 7 + b * 3) % 5 < 3:
                    d.ellipse((x + 20 + 12 * a, 345 + 7 * b, x + 24 + 12 * a, 349 + 7 * b), fill="#dadfd7")
    im.save(folder / "door_decal.png")


def wheelchair(draw, x, y, size, colour="white"):
    """International Symbol of Access, centred at x,y."""
    r = size / 100

    def xy(a, b):
        return round(x + r * a), round(y + r * b)

    draw.ellipse([xy(-21, -46), xy(-3, -28)], fill=colour)
    draw.arc([xy(-35, -9), xy(16, 42)], start=17, end=272, fill=colour, width=max(1, round(7 * r)))
    draw.line(
        [xy(-13, -31), xy(-7, 3), xy(17, 3), xy(28, 30), xy(40, 25)],
        fill=colour,
        width=max(1, round(8 * r)),
        joint="curve",
    )
    draw.line([xy(-9, -12), xy(14, -12)], fill=colour, width=max(1, round(7 * r)))


def bike_pram(draw, x, y, r, pram, ink="white"):
    def xy(a, b):
        return round(x + r * a / 50), round(y + r * b / 50)

    def wheel(u, v, rad, fill=None):
        draw.ellipse(
            [xy(u - rad, v - rad), xy(u + rad, v + rad)], outline=ink, fill=fill, width=max(1, round(0.076 * r))
        )

    def stroke(points):
        draw.line([xy(*p) for p in points], fill=ink, width=max(1, round(0.079 * r)), joint="curve")

    if pram:
        draw.polygon([xy(-33, -2), xy(21, -2), xy(9, 15), xy(-17, 15)], fill=ink)
        draw.pieslice([xy(-34, -28), xy(21, 26)], 180, 265, fill=ink)
        stroke([(11, 14), (28, -24), (35, -24)])
        for z in (-16, 8):
            wheel(z, 22, 6)
    else:
        for z in (-23, 23):
            wheel(z, 11, 13)
        stroke([(-23, 11), (-12, -10), (13, -10), (-1, 11), (-23, 11)])
        stroke([(-1, 11), (-14, -19), (-20, -19), (-8, -19)])
        stroke([(23, 11), (9, -23), (18, -23)])


def signage(c):
    im = Image.new("RGB", (160, 160), "#154789")
    d = ImageDraw.Draw(im)
    wheelchair(d, 79, 80, 146)
    c.put("accessible", im)
    im = Image.new("RGB", (150, 270), "#184483")
    d = ImageDraw.Draw(im)
    wheelchair(d, 74, 67, 137)
    for j, t in enumerate(("Wheelchair", "boarding", "point")):
        label(d, 75, 152 + j * 36, t, 24, limit=140)
    c.put("boarding", im)
    im = Image.new("RGB", (588, 144), "#f0f1f0")
    d = ImageDraw.Draw(im)
    for i in range(2):
        x = 74 + i * 137
        d.ellipse((x - 64, 8, x + 64, 136), fill="#152338")
        bike_pram(d, x, 72, 64, i)
    for j, t in enumerate(("Bike and", "Pram Zone")):
        label(d, 291, 42 + 61 * j, t, 50, "#182534", False, "lm")
    c.put("cycle_zone", im)
    im = gradient((262, 148), [(0, "ccd3d9"), (0.035, "697483"), (0.05, "b4bcc4"), (0.95, "aab1b9"), (1, "283544")])
    d = ImageDraw.Draw(im)
    d.rectangle((48, 19, 215, 127), fill="#e2e5e8")
    for i, t in enumerate(("EMERGENCY", "DOOR", "RELEASE")):
        label(d, 132, 40 + 32 * i, t, 21, "#9d3126" if i == 0 else "#29323a")
    for x in (20, 242):
        d.ellipse((x - 6, 66, x + 6, 78), fill="#31343f")
        d.line((x - 4, 72, x + 4, 72), fill="#c7d0d5", width=2)
    c.put("release", im)
    im = Image.new("RGB", (512, 36), "#b6b5b1")
    d = ImageDraw.Draw(im)
    for i in range(0, 512, 6):
        d.line((i, 6, i, 35), fill="#4d5056", width=3)
    for i in range(12, 512, 49):
        d.rectangle((i - 4, 13, i + 4, 24), fill="#2e3033")
    d.line((0, 1, 512, 1), fill="#ede5d7", width=3)
    c.put("tread", im)


def paint(folder):
    sides(folder, True)
    sides(folder, False)
    doors(folder)
