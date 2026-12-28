"""Interior safety decals, wayfinding, floor markings and ventilation."""

import itertools
from math import hypot

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from .art import Atlas, bitmap, gradient, label
from .livery import wheelchair

INK = "#152235"
WHITE = "#f7f9fa"
NAVY = "#112f5c"
GOLD = "#ffd02d"
RED = "#b72834"


def network():
    """An original small schematic for the partition, with the Metro Tunnel link."""
    im = Image.new("RGB", (500, 648), "#f4f5f5")
    d = ImageDraw.Draw(im)
    label(d, 16, 25, "Victorian train network", 28, INK, anchor="lm")
    d.ellipse((423, 10, 455, 42), fill="#0984c7")
    d.ellipse((459, 10, 491, 42), fill="#922a92")
    for x in (439, 475):
        d.rounded_rectangle((x - 7, 16, x + 7, 32), radius=2, fill=WHITE)
        d.rectangle((x - 5, 18, x + 5, 24), fill="#33435b")
        d.line((x - 7, 35, x + 7, 35), fill=WHITE, width=2)
    d.rectangle((14, 59, 485, 374), fill="white", outline="#bbc2c7")
    d.polygon(
        ((15, 373), (15, 251), (77, 251), (124, 268), (193, 261), (274, 302), (288, 348), (358, 373)), fill="#dae9f1"
    )
    routes = (
        (
            "#e52139",
            "Mernda   /   Hurstbridge",
            [(222, 225), (266, 225), (287, 204), (287, 134), (321, 100), (397, 100)],
        ),
        ("#e52139", "", [(287, 184), (338, 133), (429, 133)]),
        ("#ffad1a", "Craigieburn   /   Upfield", [(155, 85), (155, 163), (202, 210), (202, 231), (222, 231)]),
        ("#ffad1a", "", [(211, 87), (211, 128), (179, 160), (179, 184)]),
        (
            "#e8779b",
            "Werribee   /   Williamstown   /   Sandringham",
            [(32, 235), (112, 235), (148, 199), (185, 199), (223, 237), (264, 237), (284, 257), (284, 339)],
        ),
        (
            "#164991",
            "Lilydale   /   Belgrave   /   Alamein   /   Glen Waverley",
            [(224, 243), (299, 243), (375, 167), (447, 167)],
        ),
        ("#164991", "", [(384, 167), (448, 231)]),
        ("#164991", "", [(298, 243), (330, 275), (405, 275)]),
        (
            "#008853",
            "Frankston   /   Stony Point",
            [(218, 249), (285, 249), (310, 274), (310, 338), (332, 360), (398, 360)],
        ),
        (
            "#008fc9",
            "Sunbury   /   East Pakenham   /   Cranbourne",
            [
                (100, 111),
                (100, 160),
                (137, 197),
                (185, 197),
                (210, 172),
                (232, 172),
                (254, 194),
                (254, 246),
                (281, 273),
                (308, 273),
                (367, 332),
                (457, 332),
            ],
        ),
        ("#008fc9", "", [(365, 330), (365, 350)]),
        ("#92358e", "Regional services", [(43, 103), (94, 154), (94, 174), (119, 199), (178, 199), (201, 222)]),
        ("#92358e", "", [(40, 303), (40, 246), (86, 200), (123, 200)]),
        ("#92358e", "", [(152, 79), (152, 121), (152, 164), (196, 208)]),
    )
    line = 0
    for colour, name, points in routes:
        d.line(points, fill=colour, width=4, joint="curve")
        for (x0, y0), (x1, y1) in itertools.pairwise(points):
            steps = max(1, int(hypot(x1 - x0, y1 - y0) / 12))
            for i in range(steps + 1):
                x, y = x0 + (x1 - x0) * i / steps, y0 + (y1 - y0) * i / steps
                d.ellipse((x - 1, y - 1, x + 1, y + 1), fill="white")
        if name:
            y = 426 + line * 30
            d.line((24, y, 67, y), fill=colour, width=7)
            label(d, 80, y, name, 14, INK, False, "lm", 388)
            line += 1
    for x, y, name in [
        (94, 101, "Sunbury"),
        (153, 71, "Craigieburn"),
        (397, 90, "Mernda"),
        (433, 122, "Hurstbridge"),
        (440, 156, "Lilydale"),
        (40, 226, "Werribee"),
        (150, 186, "Footscray"),
        (201, 257, "Town Hall"),
        (396, 321, "East Pakenham"),
        (400, 346, "Cranbourne"),
        (288, 353, "Frankston"),
    ]:
        label(d, x, y, name, 10, INK)
    label(d, 18, 395, "Metropolitan and regional lines", 18, INK, anchor="lm")
    return im


def signs():
    a = Atlas("signs")
    a.put("network", network())

    def tag(key, wh, bg, rows, colour=WHITE):
        im = Image.new("RGB", wh, bg)
        d = ImageDraw.Draw(im)
        for i, t in enumerate(rows):
            y = wh[1] * (i + 0.5) / len(rows)
            label(d, wh[0] / 2, y, t, int(wh[1] * 0.74 / len(rows)), colour, i == 0, limit=wh[0] - 14)
        a.put(key, im)

    tag("assistance", (267, 123), NAVY, ("Press Button", "for Assistance", "Speak to the driver"))
    tag("companion", (228, 72), NAVY, ("COMPANION SEATS", "Please offer these seats"))
    tag("intercom", (178, 66), INK, ("Passenger", "Intercom"))
    tag("loop", (245, 78), "#f6f8f9", ("Hearing loop", "available on this train"), NAVY)
    tag("exit", (146, 62), "#006955", ("EXIT   →",))
    tag("stop", (210, 58), RED, ("Emergency only",))
    tag("help", (196, 88), INK, ("Driver call", "Press for help"))
    tag("monitor", (289, 63), WHITE, ("CCTV in operation", "For your safety"), INK)
    tag("priority_seats", (394, 104), NAVY, ("PRIORITY SEATS", "Please offer these seats to people who need them"))
    tag("zone", (304, 72), NAVY, ("Bike and Pram Zone", "Secure your bike or pram"))
    tag("keep", (230, 73), GOLD, ("KEEP CLEAR", "Driver access"), INK)
    tag("no_entry", (230, 72), WHITE, ("NO ACCESS", "Authorised personnel only"), INK)
    for key, code in (("bell", "Assistance"), ("emergency", "Emergency")):
        im = gradient((178, 166), [(0, "cdd3da"), (0.51, "b2b9c1"), (1, "92979d")])
        d = ImageDraw.Draw(im)
        d.rectangle((7, 8, 170, 33), fill=RED if key == "emergency" else NAVY)
        label(d, 89, 20, code, 18)
        for y in range(55, 136, 7):
            for x in range(19, 63, 7):
                d.ellipse((x, y, x + 2, y + 2), fill="#242d3a")
        for r, k in ((42, INK), (39, GOLD), (24, INK), (20, RED if key == "emergency" else "#125393")):
            d.ellipse((115 - r, 94 - r, 115 + r, 94 + r), fill=k)
        a.put(key, im)
    im = Image.new("RGB", (160, 212), "#ab2533")
    d = ImageDraw.Draw(im)
    label(d, 80, 22, "EMERGENCY", 19)
    label(d, 80, 45, "RELEASE", 19)
    d.rounded_rectangle((13, 60, 78, 195), radius=7, fill="#621b26", outline="white", width=2)
    d.rectangle((28, 76, 62, 168), fill="#df3631")
    for j, line in enumerate(("Lift", "cover", "and", "pull")):
        label(d, 117, 90 + 22 * j, line, 17)
    a.put("release_lever", im)
    im = Image.new("RGB", (282, 75), NAVY)
    d = ImageDraw.Draw(im)
    label(d, 8, 23, "PRIORITY SPACE", 19, anchor="lm")
    label(d, 8, 51, "For mobility aids", 16, anchor="lm")
    wheelchair(d, 203, 37, 64)
    d.line([(251, 13), (251, 61), (231, 39), (251, 61), (271, 39)], fill=WHITE, width=6)
    a.put("allocated", im)
    im = Image.new("RGB", (132, 229), WHITE)
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, 132, 61), fill=INK)
    label(d, 66, 17, "STAND", 23)
    label(d, 66, 42, "CLEAR", 23)
    d.ellipse((27, 70, 105, 148), fill=GOLD, outline=INK, width=4)
    for x in (50, 72):
        d.rectangle((x, 85, x + 10, 134), fill=INK)
    for i, t in enumerate(("Doors open", "and close", "automatically")):
        label(d, 66, 165 + 22 * i, t, 15, INK)
    a.put("stand_clear", im)
    for number in ("9001", "9101", "9201", "9301", "9701", "9801", "9901"):
        im = Image.new("RGB", (240, 63), "#12161b")
        d = ImageDraw.Draw(im)
        label(d, 8, 39, "Carriage", 22, WHITE, False, "lm")
        label(d, 167, 32, number, 51)
        a.put(number, im)
    # Plenum grilles, flush hatches and long diffusers in the roof.
    im = Image.new("RGB", (100, 258), "#59616a")
    d = ImageDraw.Draw(im)
    for i in range(3, 100, 7):
        d.line((i, 0, i, 257), fill="#181f27", width=4)
        d.line((i + 3, 0, i + 3, 257), fill="#9ca5a8", width=1)
    a.put("grille", im)
    im = Image.new("RGB", (256, 270), "#e0e4e4")
    d = ImageDraw.Draw(im)
    d.rectangle((2, 2, 253, 267), outline="#858e98", width=2)
    for x in range(24, 234, 6):
        d.line((x, 24, x, 243), fill="#434d59", width=3)
    for x in (10, 245):
        for y in (10, 259):
            d.ellipse((x - 3, y - 3, x + 3, y + 3), fill="#6b727a")
    a.put("fan", im)
    a.put(
        "striplight",
        gradient(
            (96, 64),
            [(0, "9fa6ac"), (0.04, "dfedfb"), (0.20, "ffffff"), (0.83, "ffffff"), (0.96, "e2effd"), (1, "c4cdd4")],
            True,
        ),
    )
    return a


def contact_shadows(im, mesh, pt):
    # Use the actual furniture footprints. Wide, soft occlusion sits below
    # the cushions. Feet, lockers and pole sockets have a much tighter shadow.
    low, high = Image.new("L", im.size), Image.new("L", im.size)
    foot, seat = ImageDraw.Draw(low), ImageDraw.Draw(high)
    for triangle, _, _ in mesh.faces["saloon", "detail"]:
        y = min(p[1] for p in triangle)
        if y < 2.06:
            shape = [pt(x, z) for x, _, z in triangle]
            seat.polygon(shape, fill=90)
            if y < 1.264:
                foot.polygon(shape, fill=130)
    occlusion = 1 - np.asarray(high.filter(ImageFilter.GaussianBlur(30)), dtype=np.float32) / 255
    occlusion *= 1 - np.asarray(low.filter(ImageFilter.GaussianBlur(5)), dtype=np.float32) / 255
    return bitmap(np.asarray(im) * occlusion[:, :, None])


def floor(folder, kind, doors, end, start, mesh):
    w, h = 512, 4096
    rng = np.random.default_rng(740)
    x = np.linspace(-1, 1, w)
    base = (1 - 0.236 * np.maximum(abs(x) - 0.52, 0) / 0.48)[:, None] * np.array([43, 59, 81])
    for s in (-1, 1):
        base += np.exp(-(((x - s * 0.22) / 0.122) ** 2))[:, None] * np.array([5, 6, 7])
    grain = rng.normal(0, 4.3, (h, w, 1)) + (rng.random((h, w, 1)) > 0.926) * rng.uniform(8, 55, (h, w, 1))
    im = bitmap(base[None, :, :] + grain)
    d = ImageDraw.Draw(im)

    def pt(x, z):
        return (round(w * (0.5 - x / 2.88)), round(h * (end - z) / (end - start)))

    for door in doors:
        for s in (-1, 1):
            for t, col, size in ((1.382, "#141c24", 16), (1.387, "#f7c52a", 11), (1.421, "#b0b4b7", 2)):
                d.line([pt(s * t, door - 0.750), pt(s * t, door + 0.750)], fill=col, width=size)

    def space(s, z, x=0.812, width=0.793, length=1.278):
        # Orient the wheelchair symbol perpendicular to the direction of travel.
        d.rounded_rectangle(
            [pt(s * x + width / 2, z + length / 2), pt(s * x - width / 2, z - length / 2)],
            radius=22,
            outline="#ffc329",
            width=5,
        )
        badge = Image.new("RGBA", (91, 91))
        wheelchair(ImageDraw.Draw(badge), 45, 45, 88, "#ffc329")
        badge = badge.transpose(Image.Transpose.ROTATE_90 if s > 0 else Image.Transpose.ROTATE_270)
        px, py = pt(s * x, z)
        im.paste(badge, (px - 45, py - 45), badge)

    if kind in ("tc", "dmp"):
        for s in (-1, 1):
            for offset in (1.602, 2.900):
                space(s, doors[2] - offset)
        if kind == "tc":
            for s in (-1, 1):
                space(s, 7.683, 0.58, 0.769, 1.202)
            for z in (-11.201, -9.911):
                space(1, z)
            label(d, *pt(0, 8.632), "Keep Clear", 25, "#ffca35")
        else:
            for z in (8.774, 10.06):
                space(-1, z)
    # Tractive gangway plates are continued by the mod at the coupling.
    for s, z in ((-1, start), (1, end)):
        if kind == "tc" and s == 1:
            continue
        for i in range(16):
            t = z - 0.006 * s * i
            d.line((pt(-0.805, t), pt(0.805, t)), fill="#727e88" if i % 4 == 0 else "#b7bbbd", width=2)
    name = "saloon_floor_" + ("mid" if kind == "mp" else kind)
    contact_shadows(im, mesh, pt).save(folder / (name + ".png"))
    return name
