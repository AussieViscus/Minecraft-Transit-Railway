"""Original artwork for the three cabs. Scale artwork is in the local dial
frame so its tick positions correspond to CabControl.SPEEDOMETER_160."""

from math import cos, pi, sin

from hcmt.art import Atlas, gradient, label
from PIL import Image, ImageDraw

DARK = "#141920"
CREAM = "#eeeee6"
STEEL = "#bcc2c3"


def dial(v, style):
    speed = style == "speed"
    xtrap = v.x
    lime = "#d5e177"
    ink = "#141b22" if xtrap else "#e7ebdf"
    im = Image.new("RGB", (384, 384), DARK)
    d = ImageDraw.Draw(im)

    def disk(r, col):
        d.ellipse((192 - r, 192 - r, 192 + r, 192 + r), fill=col)

    disk(191, "#747779")
    disk(184, "#10141b")
    disk(173, lime if xtrap else "#13191f")
    d.arc((20, 20, 364, 364), 190, 314, fill="#e9eee2" if xtrap else "#42515b", width=4)

    def at(a, r):
        t = a * pi / 180
        return (192 + sin(t) * r, 192 - cos(t) * r)

    if speed:
        for n in range(0, 161, 2):
            a = -130 + n * 260 / 160
            color = "#ae341b" if xtrap and n >= 120 else "#e25d42" if n >= 140 else ink
            d.line((at(a, 166), at(a, 134 if n % 10 == 0 else 150)), fill=color, width=6 if n % 10 == 0 else 2)
            if n % 20 == 0:
                label(d, *at(a, 113), str(n), 26, ink)
        label(d, 192, 241, "km/h", 19, ink)
        d.rounded_rectangle((145, 263, 239, 292), 6, fill="#292930", outline="#868986", width=2)
        label(d, 192, 276, "M E T R O", 11, CREAM)
        for k in range(10):
            color = "#df301e" if k in (0, 9) else "#95d442"
            x = 131 + k * 13
            if xtrap:
                d.ellipse((x, 304, x + 7, 311), fill=color)
    else:
        for n in range(51):
            a = -135 + n * 270 / 50
            col = "#ed3c29" if n > 41 or n < 7 else ink
            d.line((at(a, 166), at(a, 136 if n % 5 == 0 else 151)), fill=col, width=6 if n % 5 == 0 else 3)
            if not n % 5:
                label(d, *at(a, 109), str(n // 5), 27, ink)
        label(d, 192, 221, "bar", 24, ink)
        label(d, 192, 269, "BRAKE" if style == "air" else "MAIN RES", 21, ink)
        for a, col in [((-50 if style == "air" else 71), ink), ((-10 if style == "air" else 52), "#d94a39")]:
            d.polygon((at(a, 148), at(a + 92, 8), at(a + 180, 37), at(a - 92, 8)), fill=col)
        disk(16, "#90989a")
        disk(12, "#42464b")
    return im


def lcd(v, screen):
    im = Image.new("RGB", (512, 336), "#17212a")
    d = ImageDraw.Draw(im)
    if screen == "radio":
        d.rectangle((7, 7, 504, 328), outline="#A8ADB1", width=3)
        label(d, 256, 43, "TRAIN RADIO", 34, "#c5d2d8")
        d.rectangle((58, 74, 454, 227), fill="#40674f")
        d.rectangle((67, 82, 445, 219), fill="#79b97e")
        label(d, 256, 117, "M E T R O", 45, DARK)
        label(d, 256, 187, "Metrol      Ready", 38, DARK)
        for i, word in enumerate(("Call", "List", "Test", "Menu")):
            x = 53 + 107 * i
            d.rectangle((x, 249, x + 84, 302), fill="#525c62")
            label(d, x + 42, 275, word, 23, CREAM)
    elif screen == "status":
        label(d, 256, 32, "TRAIN MANAGEMENT", 24, "#e3e9e7")
        d.line((8, 62, 503, 62), fill="#94bfc7", width=2)
        for i in range(3):
            x = 59 + i * 134
            d.rounded_rectangle((x, 106, x + 123, 161), 10, fill="#626f79", outline="#bde0e9", width=3)
            for j in (0, 1, 2):
                u = x + 12 + j * 35
                d.rectangle((u, 114, u + 25, 134), fill="#222935")
                d.rectangle((u, 143, u + 25, 149), fill="#88db96")
            label(d, x + 61, 189, ("M", "T", "M")[i], 19, CREAM)
        label(d, 256, 229, "System status", 18, STEEL)
        for i, word in enumerate(("Train", "Doors", "Brakes", "Menu")):
            x = 12 + 123 * i
            d.rectangle((x, 267, x + 117, 319), fill="#729597" if i else "#9dd2d0")
            label(d, x + 59, 291, word, 25, DARK)
    elif screen == "cctv":
        d.rectangle((12, 15, 500, 325), outline="#697379", width=2)
        label(d, 42, 45, "DVR", 24, "#b7bcb8", anchor="lm")
        d.polygon([(226, 185), (256, 124), (286, 185)], fill="#c48226")
        label(d, 256, 162, "!", 30, DARK)
        label(d, 256, 218, "STANDBY", 26, "#dbdcd8")
    else:
        d.rectangle((97, 47, 419, 289), outline="#7f8788", width=5)
        label(d, 256, 91, "DRIVER", 26, CREAM)
        label(d, 256, 148, "Display", 24, STEEL)
        d.rounded_rectangle((166, 192, 346, 248), 4, fill="#188d9a")
        label(d, 256, 219, "Main menu", 22, CREAM)
    return im


def fascia(v, name):
    pale = v.c
    fg = "#232a32" if pale else "#efeedd"
    top = "d4d4cc" if pale else "444c57" if v.s else "383944"
    low = "afb3af" if pale else "282f38" if v.s else "252833"
    im = gradient((584, 249), [(0, top), (0.57, top), (1, low)])
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((3, 3, 580, 245), 11, outline="#696e6e" if pale else "#969588", width=3)
    for x in (18, 565):
        for y in (18, 231):
            d.ellipse((x - 6, y - 6, x + 6, y + 6), fill="#90979a", outline=DARK, width=1)
            d.line((x - 4, y, x + 4, y), fill=DARK, width=2)
    if name == "keys":
        for i, labels in enumerate(
            (("1", "2", "3", "F1"), ("4", "5", "6", "F2"), ("7", "8", "9", "F3"), ("*", "0", "#", "F4"))
        ):
            for j, word in enumerate(labels):
                x = 66 + j * 116
                y = 15 + i * 55
                d.rounded_rectangle(
                    (x, y, x + 98, y + 46), 4, fill="#989fa0" if j == 3 else "#626b75", outline=DARK, width=2
                )
                label(d, x + 49, y + 21, word, 26, CREAM)
    elif name == "drive":
        im = Image.new("RGB", (281, 569), "#282d35")
        d = ImageDraw.Draw(im)
        for j, (word, bg) in enumerate(
            [("POWER", "#4ed197"), ("COAST", "#f0f0ee"), ("BRAKE", "#eff75a"), ("EMERG", "#ed5d44")]
        ):
            y = (47, 236, 319, 496)[j]
            label(d, 214, y, word, 19, bg, limit=121)
            d.line((103, y, 143, y), fill=bg, width=7)
        d.rounded_rectangle((67, 26, 99, 539), 15, fill="#171d1c")
        for i in range(17):
            d.line((44, 47 + 28 * i, 62, 47 + 28 * i), fill="#929d9f", width=4)
    else:
        rows = (
            [["DOOR CLOSE", "RELEASE L", "RELEASE R", "HORN", "ALERT"], ["PANTO", "HEAD", "TAIL", "CAB", "WIPER"]]
            if name == "switches"
            else [["EMERGENCY", "BRAKE", "POWER", "RESET", "RADIO"], ["LIGHTS", "OPEN L", "CLOSE", "OPEN R", "TEST"]]
        )
        for j, row in enumerate(rows):
            for i, word in enumerate(row):
                x = 62 + i * 115
                y = 17 + 112 * j
                label(d, x, y + 12, word, 15, fg, limit=93)
                d.rounded_rectangle((x - 45, y + 29, x + 45, y + 102), 7, outline="#8d9091", width=2)
    return im


def art(folder, v, c):
    a = Atlas("desk")
    for name in ("air", "reservoir", "speed"):
        a.put(name, dial(v, name))
    for name in ("radio", "status", "cctv", "standby"):
        a.put(name, lcd(v, name))
    for name in ("keys", "switches", "drive", "annunciator"):
        a.put(name, fascia(v, name))
    for key, txt, bg, fg in [
        ("kms", "km/h", "#13181d", "#ebeee4"),
        ("eb", "EMERGENCY", "#e3b726", DARK),
        ("tag", v.name.upper(), "#cacac2", "#1d2427"),
        ("isolated", "DANGER   1500 V", "#e7e2d8", "#af2420"),
        ("attention", "WARNING", "#e5c337", DARK),
    ]:
        im = Image.new("RGB", (272, 64), bg)
        label(ImageDraw.Draw(im), 136, 31, txt, 43, fg, limit=252)
        a.put(key, im)
    a.save(folder)
    c.update(a.items)
