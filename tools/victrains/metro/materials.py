"""Paint and prints for the Victorian suburban fleet. All artwork is generated here.
Side sheets use an absolute elevation grid shared by the sheet metal and openings.
"""

from math import cos, pi, sin

import numpy as np
from hcmt import art, livery, prints, roof
from hcmt.art import Atlas, bitmap, gradient, label, ramp, rgb
from hcmt.mesh import Tile
from PIL import Image, ImageDraw

DARK = "#192737"
WHITE = "#f5f7f7"
PT_BLUE = "#0074b7"
GOLD = "#ffcb19"
SEAM = "#344555"


def paint_tile(key, z, y):
    return ((z + 12.4) / 25.6, (y - 0.78) / 3.6)


def body_sheet(folder, car):
    """Continuous wrap across window jambs, door wells, nose shoulders and sill."""
    v = car.stock
    w, h = 4096, 576
    y, x = np.mgrid[:h, :w].astype(np.float32)
    z = x / 160 - 12.4
    y = 4.38 - y / 160
    rng = np.random.default_rng(310)
    if v.x:
        base = ramp(
            y,
            [
                (0.78, "89969e"),
                (1.05, "b6bec7"),
                (1.51, "dce0e3"),
                (1.78, "f0f2f1"),
                (2.83, "f5f6f4"),
                (3.29, "e5edef"),
                (3.82, "bbc9d0"),
            ],
        )
    else:
        base = ramp(
            y,
            [
                (0.78, "798381"),
                (1, "939899"),
                (1.37, "b0b2b1"),
                (1.64, "c4c4be"),
                (1.94, "abaaab"),
                (2.56, "c9cac7"),
                (3.15, "d2d1cd"),
                (3.49, "eff0ed"),
                (3.86, "a6afb8"),
            ],
        )
    waves = 4.7 * np.sin(1.91 * z) + 2.8 * np.sin(5.83 * z) + 2.0 * np.sin(8 * y + 0.8 * z)
    brushed = (rng.normal(0, 3.3, (h, 1)) + rng.normal(0, 2.7, (h, w))) * (0.19 if v.x else 1)
    grime = (rng.uniform(0.4, 1.1, (1, w)) * 18 + 3.4 * np.cos(z * 4.9)) * np.exp(-np.abs(y - 1.08) * 2.7)
    im = bitmap(base + (waves + brushed - grime)[:, :, None])
    d = ImageDraw.Draw(im)

    def xy(t, u):
        return round((t + 12.4) * 160), round((4.38 - u) * 160)

    def rect(t1, y1, t2, y2, colour):
        d.rectangle([xy(min(t1, t2), max(y1, y2)), xy(max(t1, t2), min(y1, y2))], fill=colour)

    def stroke(points, col, width=1):
        d.line([xy(*pt) for pt in points], fill=col, width=width)

    def wrap_end(sign):
        end = car.front if sign > 0 else -car.rear
        terminal = sign == 1 and car.cab
        door = abs(car.doors[-1 if sign == 1 else 0])
        lower = 1.78 if v.c else (v.floor - 0.052)
        top = v.eave + 0.19
        outer = end + 0.14
        inner = door - (-1.032 if v.s else 0.989 if v.c else 1.691 if terminal else 1.328)
        # Irregular radial fans, anchored on the side-sheet fold and cab reveal.
        colours = ["#0b3069", "#104686", "#0064a6", "#007abf", "#0097d1", "#19afe3", "#54c7eb", "#7fd6f3", "#1a558f"]

        def pt(a, b):
            return xy(sign * (inner + a * (outer - inner)), lower + b * (top - lower))

        def facet(points, k):
            d.polygon([pt(*p) for p in points], fill=colours[k])

        rim = [
            (0.03, 0),
            (0.23, 0),
            (0.45, 0),
            (0.72, 0),
            (1, 0),
            (1, 0.47),
            (1, 1),
            (0.71, 1),
            (0.42, 1),
            (0.16, 1),
            (-0.07, 1),
            (0.015, 0.38),
        ]
        centre = (0.54, 0.48)
        for i, k in enumerate((4, 6, 3, 1, 2, 5, 0, 3, 6, 4, 7, 5)):
            facet((centre, rim[i], rim[(i + 1) % len(rim)]), k)
        facet(((0.015, 0.38), (0.22, 0.60), (0.03, 0)), 4)
        facet(((0.54, 0.48), (0.42, 1), (0.27, 0.86)), 5)
        facet(((0.45, 0), (0.72, 0), (0.54, 0.48)), 2)
        facet(((0.71, 1), (0.54, 0.48), (1, 0.47)), 1)
        facet(((0.71, 1), (0.94, 1), (0.87, 0.71)), 0)
        facet(((0.54, 0.48), (0.72, 0), (0.93, 0.16)), 3)
        facet(((0.16, 1), (0.23, 0.62), (0.42, 1)), 5)
        for a, b in [(0.23, 0), (0.71, 1), (0.42, 1), (1, 0.47)]:
            d.line([pt(*centre), pt(a, b)], fill="#a3dcf0", width=1)
        u, vv = pt(*centre)
        d.ellipse((u - 3, vv - 3, u + 3, vv + 3), fill="#d5eff5")
        if terminal and v.s:
            rect(10.9, lower, outer, top, "#ffc514")
        if v.c:
            rect(sign * (door - 0.85), lower, sign * (door + 0.85), 3.208, "#40a8d6")
        if terminal and not v.s:
            rect(v.cab_wall + 0.11, 2.82 if v.c else 3.05, end + 0.05, top, "#123866")

    for sign in (-1, 1):
        wrap_end(sign)

    # Blue cant rail with the narrow highlight visible above the glazing.
    bottom = v.eave - (0.251 if v.c else 0.134)
    for a, b, c in [(-0.018, 0, "#aeb7c0"), (0, 0.022, "#3185b8"), (0.022, 0.18, "#5db7ed"), (0.18, 0.44, "#2889c4")]:
        rect(-12.25, bottom + a, 13, bottom + b, c)
    if v.c:
        rect(-12.25, 3.142, 13, 3.237, "#409ede")
    for zz in car.doors:
        a, b = zz - v.door_width / 2, zz + v.door_width / 2
        if not v.c:
            rect(a - 0.077, v.floor - 0.042, b + 0.077, v.floor + v.door_height + 0.081, "#fcb904")
            rect(a - 0.016, v.floor - 0.02, b + 0.016, v.floor + v.door_height + 0.024, "#243b50")
        for t in (a - 0.098, b + 0.098):
            stroke([(t, v.floor - 0.04), (t, v.floor + v.door_height + 0.058)], "#9f8961" if v.x else "#53657a")
    if v.c:
        for j in range(7):
            cy = 1.055 + j * 0.111
            for a, b, c in [
                (-0.029, -0.022, "#979897"),
                (-0.022, -0.004, "#656c71"),
                (-0.004, 0.017, "#c4c4c2"),
                (0.017, 0.029, "#edeeed"),
                (0.029, 0.038, "#a9acae"),
            ]:
                rect(-12.24, cy + a, 12.5, cy + b, c)
    # Maintenance joins are deliberately subdued beneath the vinyl.
    for t in np.arange(car.rear + 0.18, car.front, 1.12):
        for cy in [v.floor - 0.089, v.eave - 0.032]:
            u, w1 = xy(t, cy)
            d.ellipse((u - 1, w1 - 1, u + 1, w1 + 1), fill="#6a7580")
    rect(-12.22, v.floor - 0.156, 12.54, v.floor - 0.116, "#879399")
    rect(-12.22, v.floor - 0.116, 12.54, v.floor - 0.097, "#bfc6c6")
    # The same reference frame serves both sides. Lettering has dedicated UVs.
    name = "skin_" + car.code
    im.save(folder / (name + ".png"), compress_level=7)
    return Tile(name)


def glazing(folder):
    g = Atlas("glass", 1024, True)
    for k, alpha in [
        ("outside", 134),
        ("inside", 32),
        ("screen", 160),
        ("pilot_inside", 14),
        ("pilot_side", 138),
        ("divide", 70),
    ]:
        x, y = np.meshgrid(np.linspace(0, 1, 320), np.linspace(0, 1, 312))
        outside = k in ("outside", "screen", "pilot_side")
        tones = (
            [(0, "3b4a56"), (0.24, "687f93"), (0.53, "415975"), (0.56, "2d475a"), (0.81, "273441"), (1, "172230")]
            if outside
            else [(0, "8cabbf"), (0.43, "4c697b"), (1, "537a88")]
        )
        a = ramp(y, tones)
        rim = np.minimum(np.minimum(x, 1 - x), np.minimum(y, 1 - y))
        opacity = alpha + (46 if outside else 8) * np.exp(-rim * 26)
        if outside:
            a += (
                15 * np.exp(-(((x - 0.14 * y - 0.2) / 0.05) ** 2))
                + 6 * np.cos(5 * x)
                - 7 * np.sin(12 * y)
                + 9 * np.exp(-(((x - 0.135 * y - 0.77) / 0.068) ** 2))
            )[:, :, None]
        g.put(k, bitmap(np.dstack((a, opacity))))
    g.save(folder)
    return g


def moquette(style, seed):
    """Blue and orange geometric woven covers, plus the older multicolour X'Trapolis wool."""
    w, h = 256, 332
    rng = np.random.default_rng(seed)
    if style == "squiggle":
        im = Image.new("RGB", (w, h), "#234663")
        d = ImageDraw.Draw(im)
        for k in range(95):
            x, y = rng.integers([0, 0], [w, h])
            color = str(
                rng.choice(["#dda03d", "#386896", "#62a0ac", "#457293", "#e1773c", "#c34e54", "#588692", "#a7926d"])
            )
            r = rng.integers(5, 29)
            if k % 3 == 0:
                d.arc((x - r, y - r, x + r, y + r), int(k * 7), int(k * 7 + 195), fill=color, width=2)
            elif k % 3 == 1:
                d.line([(x - r, y + r), (x + 5, y - 7), (x + r, y + r // 2), (x + 7, y + r // 3)], color, width=2)
            else:
                for a in range(3):
                    d.line((x + a * 5, y, x + 6 + a * 5, y - 10), color, width=2)
        arr = np.asarray(im).astype(np.float32)
    else:
        palette = ["10204d", "173671", "28538a", "3167a0", "264779", "496db1", "639ad0", "0b1e39", "122547"]
        if style == "priority":
            palette = ["453a39", "5c4a38", "c1772b", "654e47", "f09326", "715c43", "f9b746", "48433c", "37373b"]
        if style == "driver":
            palette = ["163452", "193957", "194268", "1a4a77", "153253", "203b57", "184573", "0e2640"]
        im = Image.new("RGB", (w, h), "#203049")
        d = ImageDraw.Draw(im)
        pts = {}
        for i in range(-2, 10):
            for j in range(-2, 12):
                pts[i, j] = ((i + 0.54 * (j % 2)) * 38 + rng.uniform(-6, 6), j * 37 + rng.uniform(-6, 6))
        for i in range(-2, 9):
            for j in range(-2, 11):
                sides = [pts[i, j], pts[i + 1, j], pts[i + 1, j + 1], pts[i, j + 1]]
                if not j % 2:
                    sides = sides[1:] + sides[:1]
                for triangle in [sides[:3], sides[2:] + sides[:1]]:
                    d.polygon(triangle, fill="#" + str(rng.choice(palette)))
        arr = np.asarray(im).astype(np.float32)
    y, x = np.mgrid[:h, :w]
    detail = rng.normal(0, 10, (h, w)) + 3 * np.cos(x * 2.6 + y * 1.65) + 6 * np.sin(x * 0.88 - y * 2.04)
    light = 1 - 0.34 * np.exp(-np.minimum(x, w - x) / 9) - 0.21 * np.exp(-np.minimum(y, h - y) / 12)
    piping = np.minimum(np.minimum(x, w - 1 - x), np.minimum(y, h - 1 - y)) == 6
    detail[piping] -= 11
    return bitmap(arr * light[:, :, None] + detail[:, :, None])


def textiles(v, folder):
    a = Atlas("trim", 1024)
    for i, style in enumerate(("squiggle" if v.x else "blue", "priority")):
        for k in (0, 1):
            a.put(("priority" if i else "cloth") + str(k), moquette(style, 2026 + 61 * i + 7 * k))
    a.put("driver", moquette("driver", 612))
    for j in (0, 1):
        stops = (
            [(0, "f4f2ec"), (0.33, "e7e9e7"), (0.94, "d9dddf"), (1, "b7bec2")]
            if v.s
            else [(0, "8c9398"), (0.07, "787f86"), (0.68, "696f75"), (1, "444d56")]
        )
        im = gradient((203, 246), stops)
        y, x = np.mgrid[:246, :203]
        e = np.minimum(np.minimum(x, 202 - x), np.minimum(y, 245 - y))
        shade = 14 * np.exp(-(((e - 6) / 3.8) ** 2)) - 36 * np.exp(-e / 1.99)
        if j:
            shade += np.where((x > 24) & (x < 179) & (y > 22) & (y < 227), np.sin(y * 0.53) * 1.7, 0)
        a.put("seatback" + str(j), bitmap(np.asarray(im) + shade[:, :, None]))
    a.save(folder)
    return a.items


def decals(v, folder):
    a = Atlas("decals")
    a.put("map", prints.network())

    def plate(key, size, bg, lines, fg=WHITE):
        im = Image.new("RGB", size, bg)
        w, h = size
        d = ImageDraw.Draw(im)
        for i, row in enumerate(lines):
            text, fs, *color = row
            label(d, w * 0.5, h * (i + 0.5) / len(lines), text, fs, color[0] if color else fg, limit=w - 12)
        a.put(key, im)

    if v.c:
        im = Image.new("RGB", (400, 188), "#e1e2e2")
        d = ImageDraw.Draw(im)
        for px in (12, 387):
            for py in (12, 175):
                d.ellipse((px - 5, py - 5, px + 5, py + 5), fill="#484f53", outline="#a4a9ad", width=2)
        label(d, 154, 41, "Emergency and Driver Assistance", 20, DARK, limit=267)
        label(d, 154, 74, "Push Button and Listen", 21, DARK, limit=255)
        for dx in range(-8, 9):
            for dy in range(-8, 9):
                if dx * dx + dy * dy < 66:
                    d.ellipse((332 + dx * 6, 95 + dy * 6, 335 + dx * 6, 98 + dy * 6), fill="#2d3134")
        help_comeng = im
    plate("pinch", (149, 76), GOLD, [("CAUTION", 23), ("KEEP CLEAR", 16)], DARK)
    plate("clear", (276, 146), "#ffd125", [("Warning", 32), ("Keep doorways clear", 22), ("at all times", 20)], DARK)
    plate(
        "doorwarning",
        (170, 104),
        "#027db4",
        [("Power operated doors", 15), ("Press button to open", 13), ("Stand clear of doors", 12)],
    )
    plate(
        "emergency",
        (215, 168),
        "#ac2330",
        [("EMERGENCY", 21), ("DOOR RELEASE", 21), ("Lift cover", 15), ("Pull handle down", 15)],
    )
    plate(
        "access",
        (236, 114),
        PT_BLUE,
        [("Priority seats", 23), ("Please offer these seats", 15), ("to people who need them", 15)],
    )
    plate("watch", (334, 37), GOLD, [("Keep your distance where you can", 17)], DARK)
    plate(
        "authorised",
        (215, 182),
        "#f8f8f7",
        [
            ("No public access", 21, "#c62831"),
            ("Authorised Officers", 18),
            ("travel on this service", 15),
            ("Always travel with", 15),
            ("a valid ticket", 15),
        ],
        DARK,
    )
    plate("control", (199, 84), GOLD, [("DRIVER'S CAB", 21), ("Keep clear", 16)], DARK)
    plate("slide", (200, 53), WHITE, [("SLIDE TO OPEN", 20, DARK), ("Doors close automatically", 11, DARK)])
    plate(
        "cover", (144, 135), WHITE, [("DANGER", 19, "#b1232b"), ("HIGH VOLTAGE", 15, DARK), ("Keep clear", 16, DARK)]
    )
    plate("alstom", (217, 51), "#bfc1bc", [("A L S T O M", 26, "#223456")])
    plate("operator", (333, 41), "#c4c9ca" if v.s else "#e7edee", [("Operated by   M METRO", 20, "#475362")])
    plate("builder", (130, 51), "#697583", [(("SIEMENS" if v.s else "COMENG" if v.c else "ALSTOM"), 18)])
    plate("offside", (211, 56), WHITE, [("NO EXIT", 28, "#bc272a")])
    for number in v.fleet:
        plate("identity" + number, (320, 58), GOLD, [("Carriage number   " + number, 25, DARK)])
    for k, (title, message, under, bg) in enumerate(
        [
            ("PLAN YOUR TRIP", "Train, tram and bus", "Live travel updates", "#0e5190"),
            ("Look up", "Stay behind the yellow line", "Take care near trains", "#813366"),
            ("myki", "Remember to touch on", "Before you travel", "#168976"),
            ("Your train", "Belongs to everyone", "Keep seats clear of bags", "#b34443"),
        ]
    ):
        w, h = 564, 115
        im = gradient((w, h), [(0, bg), (0.75, "1a2e52"), (1, bg)], True)
        d = ImageDraw.Draw(im)
        d.polygon([(352, 0), (524, 0), (498, 115), (400, 115)], fill=bg)
        d.ellipse((399, 14, 486, 101), fill=WHITE)
        d.rounded_rectangle((420, 26, 466, 80), 7, fill=bg)
        d.rectangle((425, 33, 461, 56), fill=WHITE)
        for x in [430, 455]:
            d.ellipse((x - 4, 64, x + 4, 72), fill=WHITE)
            d.line((x, 81, x + (-5 if x < 442 else 5), 92), fill=bg, width=4)
        label(d, 18, 21, title, 19, "#93ddfa", anchor="lm")
        label(d, 18, 54, message, 26, WHITE, anchor="lm", limit=342)
        label(d, 18, 89, under, 17, WHITE, anchor="lm", limit=342)
        a.put("poster" + str(k), im)
    im = Image.new("RGB", (141, 436), "#d5d5d0")
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((3, 2, 137, 433), 9, fill="#3d4245", outline="#a7b5bf", width=3)
    label(d, 70, 33, "Help Point", 20)
    d.ellipse((16, 59, 124, 167), fill="#cbd0ca")
    for x in range(22, 123, 6):
        for y in range(64, 164, 6):
            if (x - 70) ** 2 + (y - 112) ** 2 < 2200:
                d.ellipse((x - 1, y - 1, x + 2, y + 2), fill="#35383d")
    for k, color in enumerate(("#e4da75", "#63ad83", "#383d3a")):
        d.ellipse((17, 191 + k * 31, 30, 204 + k * 31), fill=color, outline="black")
        label(d, 78, 198 + k * 31, ("Please wait", "Speak now", "Fault")[k], 14)
    d.ellipse((26, 310, 115, 399), fill="#11151a", outline="#c9cbc9", width=7)
    d.ellipse((33, 317, 108, 392), fill="#c52629", outline="#ef7c43", width=3)
    label(d, 70, 290, "Press for help", 15)
    a.put("help", im)
    im = Image.new("RGB", (230, 230), "#16386c")
    livery.wheelchair(ImageDraw.Draw(im), 115, 116, 154)
    a.put("mobility", im)
    plate("door_manual", (175, 98), "#1a4779", [("To open door", 17), ("use handle", 15), ("when stopped", 15)])
    for name, start, tip in (("stripe", 0, 51), ("stripe_left", 63, 12)):
        im = Image.new("RGB", (64, 768), "#fac900")
        d = ImageDraw.Draw(im)
        for j in range(18):
            d.polygon([(start, 43 * j + 3), (tip, 43 * j + 21), (start, 43 * j + 39)], fill="#2a2b2a")
        d.rectangle((2, 252, 61, 508), fill=GOLD)
        for i, line in enumerate(("Do not", "approach", "closing", "doors")):
            label(d, 32, 306 + 19 * i, line, 12, DARK, limit=58)
        d.ellipse((6, 401, 58, 453), outline="#cc2427", width=6)
        d.line((13, 408, 51, 446), fill="#cc2427", width=5)
        a.put(name, im)
    if v.c:
        a.put("help_comeng", help_comeng)
    a.save(folder)
    return a.items


def pt_mark(draw, centre, width, ink, arrow):
    """Rounded PT monogram and offset chevron in a 200 by 116 drawing grid."""
    factor = width / 200
    diameter = round(14 * factor)

    def stroke(points, col):
        vertices = [(round(centre[0] + (x - 100) * factor), round(centre[1] + (y - 58) * factor)) for x, y in points]
        draw.line(vertices, fill=col, width=diameter, joint="curve")
        r = diameter // 2
        for x, y in vertices:
            draw.ellipse((x - r, y - r, x + r, y + r), fill=col)

    stroke(
        [(9, 107), (9, 39)]
        + [(34 + 21 * cos(t), 60 + 21 * sin(t)) for t in np.linspace(-pi / 2, pi / 2, 18)]
        + [(9, 81)],
        ink,
    )
    stroke([(70, 39), (118, 39)], ink)
    stroke([(94, 39), (94, 107)], ink)
    stroke([(125, 9), (191, 39), (125, 71)], arrow)


def vinyl(v, folder):
    a = Atlas("vinyl", 1024, True)
    for k in (0, 1):
        im = Image.new("RGBA", (356, 202))
        d = ImageDraw.Draw(im)
        colour = WHITE if k else "#171c25"
        pt_mark(d, (178, 101), 344, colour, WHITE if k else "#e31b32")
        a.put(("pt", "ptwhite")[k], im)
    # Single-stroke letters with rounded terminals as on the door-side decals.
    im = Image.new("RGBA", (850, 173))
    d = ImageDraw.Draw(im)

    def line(vertices):
        d.line(vertices, fill=WHITE, width=16, joint="curve")
        for x, y in vertices:
            d.ellipse((x - 7, y - 7, x + 7, y + 7), fill=WHITE)

    line(
        [
            (13, 151),
            (13, 31),
            (20, 17),
            (32, 16),
            (42, 26),
            (83, 139),
            (90, 146),
            (97, 139),
            (138, 26),
            (148, 16),
            (160, 17),
            (167, 31),
            (167, 151),
        ]
    )
    line([(210, 147), (338, 147)])
    line([(210, 84), (300, 84)])
    line([(210, 22), (338, 22)])
    line([(376, 22), (498, 22)])
    line([(437, 22), (437, 147)])
    line(
        [
            (531, 148),
            (531, 22),
            (625, 22),
            (648, 30),
            (660, 44),
            (660, 62),
            (648, 76),
            (625, 84),
            (563, 84),
            (655, 148),
        ]
    )
    d.ellipse((692, 9, 838, 158), outline=WHITE, width=16)
    a.put("metro", im)
    for num in v.fleet:
        im = Image.new("RGBA", (296, 115))
        d = ImageDraw.Draw(im)
        label(d, 147, 55, num, 106, WHITE, limit=290)
        a.put(num, im)
    im = Image.new("RGBA", (240, 270))
    livery.wheelchair(ImageDraw.Draw(im), 120, 135, 165)
    ImageDraw.Draw(im).ellipse((16, 31, 224, 239), outline="white", width=6)
    a.put("space", im)
    a.save(folder)
    return a.items


def base_materials(v, folder):
    a = art.colours()
    for key, val in {
        "whitecross": "ffffff",
        "yellow": "ffc61a",
        "faceblue": "318ad2" if not v.c else "2673bd",
        "frontblue": "2463b6",
        "band": "55b2e8",
        "flute": "aeb1b1",
        "polish": "dad9d5",
        "joint": "41484c",
        "lip": "868e96",
        "ptblue": "0a9ed3",
        "charcoal": "30363c",
        "doorseal": "20252b",
        "frame": "c7c9cb" if v.c else "242931",
        "tint": "192532",
        "windowrubber": "141920",
        "matrix": "11151c",
        "warm": "fffae8",
        "bluegreen": "3498bf",
        "pole": "ffcc32" if v.s else "abd364" if v.x else "a4c944",
        "grab": "ffca2e" if v.s else "c2e876" if v.x else "bbed42",
        "moulding": "e6e8de" if v.s else "778189",
        "windbreak": "fffde9" if v.x else "e4e7e6",
        "mat": "364958",
        "doorblue": "20a8db",
        "jamb": "e6e2da",
        "blister": "63676a",
        "carbon": "242a32",
        "under": "363c3f",
        "box": "55585a",
        "axle": "696966",
        "worn": "6d5e53",
        "beam": "514941",
        "rust": "8d6f58",
        "insulator": "654540",
        "dirt": "554639",
        "running": "939697",
        "blacksteel": "343b46",
        "bar": "aeb5b7",
        "fender": "e4e6e5",
        "cup": "cfd1ce",
        "strut": "757976",
        "night": "363334",
        "shock": "696058",
        "wire": "765337",
        "bright": "fff5cb",
        "glow": "ff6865",
        "redlight": "ff3431",
        "butter": "fff0a0",
        "button": "0ccc81",
        "endblue": "172f60",
    }.items():
        a.put(key, Image.new("RGB", (14, 14), rgb(val)), True)
    roof.textures(a)
    for key, colors, horizontal in [
        ("headlamp_bowl", [(0, "20272d"), (0.22, "646c71"), (0.51, "949ea1"), (0.79, "4f595b"), (1, "242937")], False),
        (
            "comeng_leaf",
            [(0, "52b5e6"), (0.684, "4db6e7"), (0.685, "c5c6c4"), (0.783, "b2b6b6"), (1, "929798")],
            False,
        ),
        ("blue_leaf", [(0, "87d6ec"), (0.36, "5cc7ea"), (0.76, "30abe1"), (1, "168aca")], False),
        (
            "steel_leaf",
            [(0, "a3a9af"), (0.12, "e0dfd9"), (0.34, "b6bbb8"), (0.62, "d4d7d7"), (0.92, "9fa4a6"), (1, "ccd0ce")],
            True,
        ),
        (
            "side_in",
            [(0, "c2c8c8"), (0.18, "f1f2ed"), (0.37, "e8e7e1"), (0.57, "eceee9"), (0.85, "d6dad8"), (1, "adb8bc")],
            False,
        ),
        ("visor", [(0, "747a78"), (0.31, "909591"), (0.97, "737c7e"), (1, "b2b8b7")], False),
        ("top", [(0, "c1c6c8"), (0.19, "edece8"), (0.78, "e3e4e1"), (1, "b9bcbd")], True),
        ("rail_edge", [(0, "4b5153"), (0.25, "bcc0bd"), (0.49, "ebeeec"), (0.72, "929a9d"), (1, "676665")], False),
        ("flooredge", [(0, "3b4043"), (0.25, "899292"), (0.34, "e9edeb"), (0.82, "b5bcc0"), (1, "515557")], True),
        ("trunk", [(0, "292825"), (0.18, "4e4945"), (0.85, "615950"), (1, "36312c")], False),
        ("boot", [(0, "22272b"), (0.5, "616365"), (0.68, "414446"), (1, "2b2d2e")], True),
        ("blind", [(0, "aec0cb"), (0.65, "c6d2d7"), (0.92, "acb2bc"), (1, "516173")], False),
    ]:
        a.put(key, gradient((174, 186), colors, horizontal))
    for key, bg, fg, gap in [
        ("grate", "#8e9291", "#393e42", 8),
        ("mesh", "#585653", "#151719", 7),
        ("ceilingair", "#c0c7c9", "#636c75", 10),
        ("intake", "#575e65", "#25292e", 14),
    ]:
        im = Image.new("RGB", (264, 117), bg)
        d = ImageDraw.Draw(im)
        for y in range(4, 116, gap):
            d.line((0, y, 264, y), fill=fg, width=gap - 2)
        for x in range(0, 264, 17):
            d.line((x, 0, x, 117), fill=bg, width=2)
        a.put(key, im)
    for i, (name, high, edge) in enumerate(
        [
            ("unlit", "aeb4b8", "181a21"),
            ("lamp_on", "fffdf1", "ffcc6e"),
            ("tail_on", "ff5030", "960e1d"),
            ("dull", "ededde", "4a515c"),
        ]
    ):
        yy, xx = np.mgrid[-1:1:126j, -1:1:126j]
        r = np.hypot(xx, yy)
        val = ramp(r, [(0, high), (0.34, high), (0.76, edge), (0.81, high), (0.96, edge)])
        if i in (0, 3):
            val += ((np.sin(np.arctan2(xx, yy) * 13) + np.sin(r * 67)) * 25 - yy * 26)[:, :, None]
        if i == 2:
            val += ((np.cos(xx * 54) * np.sin(yy * 51)) * 31)[:, :, None]
        a.put(name, bitmap(val))
    # Modern marker clusters have individually visible emitters behind a clear disc.
    for key, base, diode, rim in (
        ("day_led", "c2d5e5", "fefffc", "7f8c9a"),
        ("red_led", "ce1d26", "ff8774", "a51322"),
        ("park_led", "923437", "d45044", "512628"),
        ("grey_led", "848b8e", "e4ded0", "515c65"),
    ):
        yy, xx = np.mgrid[-1:1:112j, -1:1:112j]
        r = np.hypot(xx, yy)
        mask = np.hypot((xx * 5.25 + 0.5) % 1 - 0.5, (yy * 5.25 + 0.5) % 1 - 0.5)
        val = ramp(r, [(0, base), (0.88, base), (0.93, rim), (0.98, "858585")])
        dots = (mask < 0.284) & (r < 0.911)
        val[dots] = rgb(diode)
        val += (np.exp(-(((yy + 0.51 + xx * 0.27) / 0.133) ** 2)) * 21 - r * 7)[:, :, None]
        a.put(key, bitmap(val))
    a.save(folder)
    result = dict(a.items)
    result.update(decals(v, folder))
    result.update(vinyl(v, folder))
    result.update(textiles(v, folder))
    result.update({"glass_" + k: t for k, t in glazing(folder).items.items()})
    return result
