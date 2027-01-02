"""Set 05 artwork. Project the mesh onto the same side elevation through every window reveal."""

from math import pi
from random import Random

import numpy as np
from hcmt.art import Atlas, bitmap, gradient, label, ramp, rgb
from hcmt.livery import wheelchair
from hcmt.mesh import Tile
from metro import instruments, materials
from metro.saloon import bellows
from PIL import Image, ImageDraw

from .stock import CARS, STOCK

DARK = "#151922"
WHITE = "#f7f7f1"
GOLD = "#ffcd16"
SKY = "36bbf7"


def livery_uv(z, y):
    return (z + 13) / 26, (y - 0.7) / 3.2


def elevation(folder, car):
    # A brushed stainless centre, bright capping rail and continuous
    # tessellation across the cab access doors, apron and gangway ends.
    w, h = 4096, 512
    im = gradient(
        (w, h),
        [
            (0, "76d3ff"),
            (0.21, SKY),
            (0.211, "263850"),
            (0.22, "adbbbf"),
            (0.265, "d9e1e3"),
            (0.48, "f6f9f7"),
            (0.665, "ecefed"),
            (0.745, "ccd3da"),
            (0.84, "b6bcc1"),
            (0.95, "dee3e5"),
            (1, "8894a2"),
        ],
    )
    d = ImageDraw.Draw(im)
    for sign in (-1, 1):
        cab = car.cab and sign == 1
        length = 5.05 if cab else 3.10
        end = STOCK.nose if cab else abs(car.rear)

        def pos(k, v, sign=sign, end=end, length=length):
            return (round((13 + sign * (end - k * length)) * w / 26), round((3.9 - v) * 160))

        # The blue field stops diagonally part way through the end window.
        p = [
            (-0.14, 3.67),
            (0.40, 3.67),
            (0.76, 3.67),
            (1.09, 3.67),
            (-0.14, 3.12),
            (0.34, 3.29),
            (0.61, 2.86),
            (1.09, 3.24),
            (-0.14, 2.10),
            (0.35, 2.37),
            (0.71, 1.86),
            (0.84, 2.22),
            (-0.14, 1.39),
            (0.19, 1.57),
            (0.43, 1.14),
            (0.63, 1.42),
            (0.88, 1.04),
            (1.06, 1.04),
            (-0.14, 0.78),
            (0.48, 0.78),
            (1.05, 0.78),
        ]
        if cab:
            p[4], p[5], p[6] = (-0.14, 2.958), (0.277, 3.223), (0.577, 2.849)
            p[9], p[10], p[11] = (0.42, 2.221), (0.587, 1.918), (0.81, 2.329)
            p[13], p[14], p[15] = (0.265, 1.531), (0.348, 1.106), (0.594, 1.113)
        for a, b, c, tone in [
            (0, 1, 5, SKY),
            (0, 5, 4, SKY),
            (1, 5, 6, "218bd7"),
            (1, 6, 2, SKY),
            (2, 3, 7, SKY),
            (2, 7, 6, "167ccd"),
            (4, 5, 9, "0d4a91"),
            (5, 9, 6, "1559ab"),
            (6, 7, 11, "0d397b"),
            (4, 9, 8, "0c3578"),
            (6, 9, 10, "1887cf"),
            (6, 10, 11, "14a2dd"),
            (8, 9, 13, "1254a2"),
            (8, 12, 13, "112e64"),
            (9, 10, 13, "167bc8"),
            (10, 11, 17, "43c3ed"),
            (10, 15, 17, "6ad0ef"),
            (13, 10, 15, "53c5eb"),
            (13, 14, 15, "1372b9"),
            (14, 15, 16, "153b7c"),
            (15, 16, 17, "0b5baa"),
            (12, 13, 14, "0e428a"),
            (12, 18, 14, "1459a7"),
            (14, 18, 19, "1a74bf"),
            (14, 16, 19, "12569f"),
            (16, 19, 20, "268dda"),
            (16, 17, 20, "1574b7"),
        ]:
            d.polygon([pos(*p[i]) for i in (a, b, c)], fill="#" + tone)
        for path in ((8, 9, 6, 7), (13, 9, 10, 11), (12, 13, 10, 15, 17), (5, 9), (14, 13, 15)):
            d.line([pos(*p[j]) for j in path], fill="#99e0fc", width=2)
        for j in (9, 10, 13, 15):
            x, y = pos(*p[j])
            d.ellipse((x - 4, y - 4, x + 4, y + 4), fill="white")
    for y, col, width in (
        (3.57, "#72cef4", 3),
        (3.23, "#257bc3", 2),
        (3.211, "#152735", 2),
        (1.151, "#687384", 2),
        (1.145, "#d2dce1", 1),
    ):
        x = round((3.9 - y) * 160)
        d.line((0, x, w, x), fill=col, width=width)
    for z in (-9.107, -4.31, -0.911, 4.31, 9.107):
        u = (z + 13) * w / 26
        d.line((u, 52, u, 108), fill="#2c78af")
        for y in (60, 96):
            d.ellipse((u + 3, y, u + 5, y + 2), fill="#bfe5f0")
    name = "wrap_" + car.code
    grain = np.random.default_rng(8105).normal(0, 0.8, (h, 1, 1))
    colours = np.asarray(im, dtype=np.float32)
    colours *= np.where((colours[:, :, 2] > colours[:, :, 0] + 16)[:, :, None], 1.168, 1)
    bitmap(colours + grain).save(folder / (name + ".png"))
    return Tile(name)


def weave(priority, index):
    # Repeating faceted triangle moquette, with real seams, edge shading and warp.
    rng = Random(231 + index + 13 * priority)
    tones = (
        ("282939", "54423a", "845732", "b27c30", "ed992f", "ffb731", "66605d", "c4812b")
        if priority
        else ("051631", "081e42", "0c305e", "074388", "1569c4", "2579d9", "233d78", "26599c")
    )
    im = Image.new("RGB", (208, 532))
    d = ImageDraw.Draw(im)
    points = {
        (i, r): (i * 34 + rng.randint(-6, 6), r * 32 + rng.randint(-6, 6)) for i in range(-1, 9) for r in range(-1, 19)
    }
    for r in range(-1, 18):
        for i in range(-1, 8):
            a, b, c, e = points[i, r], points[i + 1, r], points[i + 1, r + 1], points[i, r + 1]
            centre = (i * 34 + rng.randint(10, 22), r * 32 + rng.randint(10, 22))
            for p in ((a, b, centre), (b, c, centre), (c, e, centre), (e, a, centre)):
                d.polygon(p, fill=rgb(rng.choice(tones)))
                if rng.random() < 0.37:
                    d.line((p[0], p[2]), fill="#e3c79e" if priority else "#5a94cb", width=1)
    yy, xx = np.mgrid[:532, :208]
    shading = 1 - 0.29 * np.exp(-np.minimum(xx, 207 - xx) / 14) - 0.19 * np.exp(-(531 - yy) / 20)
    yarn = 5 * np.sin(xx * 2 + yy) + np.random.default_rng(97).normal(0, 8.5, xx.shape)
    return bitmap(np.asarray(im) * shading[:, :, None] + yarn[:, :, None])


def plate(a, key, lines, bg=DARK, ink=WHITE, w=280, h=85):
    im = Image.new("RGB", (w, h), bg)
    d = ImageDraw.Draw(im)
    for i, word in enumerate(lines):
        label(d, w / 2, (i + 0.5) * h / len(lines), word, int(0.73 * h / len(lines)), ink, limit=w - 13)
    a.put(key, im)


def signage(a):
    """Original pictograms for the door, accessibility and help-point markings."""
    red = "#c52628"
    blue = "#174583"
    im = Image.new("RGB", (164, 108), "#007856")
    d = ImageDraw.Draw(im)
    d.rectangle((44, 7, 117, 101), fill=WHITE)
    d.ellipse((76, 14, 90, 28), fill="#007856")
    d.line([(62, 48), (72, 32), (91, 37), (108, 52)], fill="#007856", width=7)
    d.line([(86, 31), (80, 54), (98, 67), (107, 87)], fill="#007856", width=9)
    d.line([(80, 51), (69, 75), (49, 75)], fill="#007856", width=9)
    a.put("exit", im)
    im = Image.new("RGB", (141, 253), GOLD)
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, 141, 64), fill=red)
    label(d, 70, 18, "Emergency", 21, limit=135)
    label(d, 70, 44, "Help Point", 21, limit=135)
    for i, t in enumerate(
        ("For Emergency", "or Safety", "issues only", "1   Press button", "2   Wait for reply", "3   Speak clearly")
    ):
        label(d, 70, 81 + 25 * i + (14 if i > 2 else 0), t, 17, DARK, limit=132)
    a.put("helppoint", im)
    im = Image.new("RGB", (157, 403), red)
    d = ImageDraw.Draw(im)
    d.rectangle((1, 1, 155, 401), outline="#930e13", width=4)
    label(d, 78, 22, "Emergency", 22, limit=139)
    label(d, 78, 48, "Door Release", 21, limit=144)
    for x, txt in ((39, "1  Lift"), (116, "2  Pull")):
        d.rectangle((x - 24, 71, x + 24, 104), outline=WHITE, width=2)
        label(d, x, 118, txt, 16)
    a.put("trip", im)
    im = Image.new("RGB", (161, 333), "#bababa")
    d = ImageDraw.Draw(im)
    d.rectangle((2, 2, 159, 124), fill=DARK)
    for i, t in enumerate(("Emergency", "Press for", "Help")):
        label(d, 80, 23 + i * 37, t, 27, red if not i else WHITE, limit=153)
    d.rectangle((50, 265, 109, 322), fill=blue)
    d.arc((61, 272, 101, 312), 125, 387, fill=WHITE, width=5)
    d.line((62, 311, 101, 272), fill=WHITE, width=4)
    a.put("helpbutton", im)
    im = Image.new("RGB", (131, 253), WHITE)
    d = ImageDraw.Draw(im)
    d.rectangle((1, 1, 130, 54), fill=DARK)
    label(d, 65, 26, "WARNING", 23, limit=122)
    d.ellipse((7, 60, 124, 176), fill=GOLD, outline=DARK, width=5)
    for s in (-1, 1):
        x = 65 + 25 * s
        d.line((x, 86, x, 156), fill=DARK, width=6)
        d.polygon([(x, 118), (x - 13 * s, 108), (x - 13 * s, 128)], fill=DARK)
    label(d, 65, 197, "Stand clear", 19, DARK, limit=123)
    label(d, 65, 225, "of doors", 19, DARK, limit=123)
    a.put("leafwarning", im)
    im = Image.new("RGB", (64, 256), WHITE)
    d = ImageDraw.Draw(im)
    for k in range(0, 264, 91):
        d.polygon([(0, k), (0, k + 41), (64, k + 87), (64, k + 46)], fill=DARK)
    a.put("leafstripe", im)
    im = Image.new("RGB", (121, 121), "#e7e3dc")
    d = ImageDraw.Draw(im)
    for s in (-1, 1):
        x = 60 + 34 * s
        d.line((x - 20 * s, 35, x, 60, x - 20 * s, 85), fill=DARK, width=10)
    a.put("openicon", im)


def trim(folder):
    a = Atlas("saloon", 2048)
    for i in range(2):
        for priority in range(2):
            a.put(("priority" if priority else "cloth") + str(i), weave(priority, i))
    for i in range(2):
        for priority in range(2):
            a.put(
                ("bench_priority" if priority else "bench_blue") + str(i), weave(priority, i).crop((0, 85, 208, 307))
            )
    for car in CARS:
        for number in car.numbers:
            plate(a, "id" + number, ["Carriage  " + number], w=254, h=61)
    for key, lines, bg, ink in [
        ("bike", ["Bike Zone", "Secure your bicycle here"], WHITE, "#075692"),
        ("call", ["Press button", "for assistance"], "#154377", WHITE),
        ("fire_notice", ["In an emergency", "fire doors will", "close in this area"], WHITE, DARK),
        ("attention", ["KEEP CLEAR", "Driver access"], GOLD, DARK),
        ("assisted", ["Assisted boarding", "Ramp cabinet"], "#164a84", WHITE),
        ("opendoor", ["Press to", "Open Door"], "#007557", WHITE),
        ("low", ["LOW HORN", "TONE"], DARK, WHITE),
        ("warning", ["Keep clear of doors"], WHITE, DARK),
        ("firstaid", ["+"], "#008b64", WHITE),
    ]:
        plate(a, key, lines, bg, ink, 98 if key == "firstaid" else 224, 96)
    im = Image.new("RGB", (248, 105), "#152c6d")
    d = ImageDraw.Draw(im)
    d.rectangle((1, 1, 246, 103), outline=WHITE, width=4)
    label(d, 72, 32, "Priority", 30)
    label(d, 53, 66, "Seat", 30)
    d.ellipse((160, 14, 234, 88), fill="#da352c")
    d.rectangle((188, 25, 205, 77), fill=WHITE)
    d.rectangle((171, 42, 222, 59), fill=WHITE)
    a.put("priority_tag", im)
    for i in range(1, 7):
        plate(a, "door" + str(i), ["DOOR  " + str(i)], "#eeeae1", DARK, 118, 40)
    im = Image.new("RGB", (384, 232), "#737376")
    d = ImageDraw.Draw(im)
    d.line([(0, 0), (0, 228), (383, 228), (383, 0)], fill=GOLD, width=6)
    wheelchair(d, 192, 120, 119, GOLD)
    a.put("floor_access", im)
    im = Image.new("RGB", (320, 64), "#252933")
    for k in range(-64, 320, 80):
        ImageDraw.Draw(im).polygon([(k, 0), (k + 40, 0), (k + 79, 64), (k + 39, 64)], fill=GOLD)
    a.put("hazard", im)
    # Diamond tread plate and slip-resistant vinyl.
    yy, xx = np.mgrid[:256, :256]
    noise = np.random.default_rng(87).normal(0, 2.6, yy.shape)
    pattern = np.minimum((xx + yy) % 16, (xx - yy) % 16)
    for name, tone in (("floor", (115, 115, 118)), ("plate", (155, 161, 164))):
        val = noise if name == "floor" else noise + np.where(pattern < 2, 34, np.where(pattern < 4, -27, 0))
        a.put(name, bitmap(np.array(tone) + val[:, :, None]))
    signage(a)
    a.save(folder)
    return a.items


def console(folder):
    a = Atlas("console")
    # Speckled charcoal upholstery on the driver's pneumatic seat.
    noise = np.random.default_rng(601).normal(0, 11, (210, 173, 1))
    a.put("driver", bitmap(noise + np.array([78, 78, 85])))
    a.put("switches", instruments.fascia(STOCK, "switches"))
    im = Image.new("RGB", (391, 524), "#b7b6b6")
    d = ImageDraw.Draw(im)
    for k, tag in enumerate(
        ("AUXILIARIES", "DOOR CONTROL", "AIR SUPPLY", "HVAC", "BATTERY", "TRACTION", "3 CAR SPLIT MODE")
    ):
        y = 16 + k * 71
        d.rectangle((8, y, 377, y + 63), outline="#65666a")
        label(d, 194, y + 12, tag, 12, DARK)
        for j in range(14):
            x = 19 + j * 25
            d.rectangle((x, y + 26, x + 19, y + 48), fill="#292932")
            d.rectangle((x + 6, y + 29, x + 13, y + 44), fill=("#76727a" if (k + j) % 5 else "#bb3937"))
    a.put("breakers", im)
    for key in ("speed", "air", "reservoir"):
        im = instruments.dial(STOCK, key)
        if key == "speed":
            ImageDraw.Draw(im).rounded_rectangle((126, 250, 258, 306), 6, fill="#200e0d")
        a.put(key, im)
    a.put("keys", instruments.fascia(STOCK, "keys"))
    for name in ("radio", "tms", "pa", "stopping"):
        im = Image.new("RGB", (512, 328), "#11151d")
        d = ImageDraw.Draw(im)
        title = {"radio": "TRAIN RADIO", "tms": "", "pa": "PA / PIS", "stopping": "Stopping mark aid"}[name]
        label(d, 256, 24, title, 21, WHITE)
        d.rectangle((12, 44, 500, 45), fill="#96aab4")
        if name == "tms":
            # Six-car status overview and the function strip on the Alstom HMI.
            for i, text in enumerate(("ALERTS", "AUX", "M", "BRAKE", "DOORS", "PA", "EB", "FIRE", "BYPASS")):
                x = 14 + i * 54
                d.rectangle((x, 6, x + 51, 41), fill="#202738", outline="#ccd7de")
                label(d, x + 26, 23, text, 23 if len(text) < 3 else 11, WHITE, limit=48)
            label(d, 253, 59, "Doors closed", 17, "#a1e7c3")
            for j in range(6):
                x = 56 + 67 * j
                d.rounded_rectangle(
                    (x, 79, x + 62, 116), radius=12 if j in (0, 5) else 2, fill="#171922", outline="#c5ced4", width=2
                )
                for k in (7, 27, 47):
                    d.rectangle((x + k, 85, x + k + 9, 109), fill="#7acca5")
                label(d, x + 31, 133, str(8105 + 100 * j), 13, WHITE)
            released = im.copy()
            panel = ImageDraw.Draw(released)
            panel.rectangle((15, 47, 497, 73), fill="#e8b642")
            label(panel, 256, 60, "Doors released", 19, DARK)
            for j in range(6):
                for k in (7, 27, 47):
                    x = 56 + 67 * j + k
                    panel.rectangle((x, 85, x + 9, 109), fill="#e8b642")
                    panel.line((x + 4, 86, x + 4, 108), fill=DARK, width=3)
            a.put("tms_open", released.crop((0, 46, 512, 126)))
            for j, line in enumerate(("Parking brake", "Service brake", "Traction", "MSCB")):
                y = 157 + 26 * j
                label(d, 56, y + 12, line, 13, WHITE)
                for i in range(6):
                    x = 106 + 60 * i
                    d.rectangle((x, y, x + 60, y + 26), outline="#9ca4ac")
                    if i not in (1, 4) or j < 2:
                        d.rectangle((x + 23, y + 7, x + 38, y + 18), fill="#9dd8b4" if j != 3 else "#f0cd81")
        elif name == "pa":
            d.rectangle((21, 50, 487, 75), fill="#b62733")
            label(d, 256, 63, "Emergency Message", 16, WHITE)
            for x, w, text in ((20, 164, "Special Message"), (197, 202, "Emergency Message"), (414, 77, "Type")):
                label(d, x + 2, 91, text, 14, WHITE, anchor="lm", limit=w - 5)
                d.rectangle((x, 107, x + w, 273), fill="#161924", outline="#79818d")
            for j, line in enumerate(
                ("Special Message", "Delay", "Service Change", "Passenger Information", "End of Service")
            ):
                y = 110 + 27 * j
                label(d, 28, y + 12, line, 12, WHITE, anchor="lm", limit=153)
                d.rectangle((200, y, 396, y + 25), fill="#394297" if j == 1 else "#222430")
                label(
                    d,
                    206,
                    y + 12,
                    ("Service disruption", "Evacuation", "Interchange", "Passenger safety", "Platform change")[j],
                    13,
                    WHITE,
                    anchor="lm",
                )
            for i, word in enumerate(("PIDS", "LEDS", "DVA", "Alerts")):
                y = 110 + 29 * i
                d.rectangle((417, y, 488, y + 26), fill="#394297" if not i else "#222430")
                label(d, 452, y + 13, word, 14, WHITE)
        elif name == "radio":
            d.rectangle((35, 64, 477, 243), fill="#203490")
            label(d, 256, 117, "METROL", 51, WHITE)
            label(d, 256, 196, "Ready", 31, WHITE)
        else:
            label(d, 256, 143, "Standby", 34, WHITE)
            d.line((54, 196, 454, 196), fill="#95ced4", width=3)
        for j, line in enumerate(("Menu", "Train", "Radio", "Status", "Help")):
            x = 16 + 96 * j
            d.rectangle((x, 285, x + 91, 316), fill="#bcc0c2")
            label(d, x + 45, 300, line, 15, DARK)
        a.put(name, im)
    im = Image.new("RGB", (356, 460), DARK)
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((95, 42, 136, 416), 20, fill="#08090b", outline="#565961", width=3)
    for i, word in enumerate(("BRAKE", "EMG", "MAX", "MIN", "COAST", "MIN", "MAX", "POWER")):
        y = (28, 53, 78, 193, 228, 262, 383, 420)[i]
        label(d, 192, y, word, 19, WHITE, anchor="lm")
        d.line((150, y, 182, y), fill=WHITE, width=4)
    d.line((150, 53, 150, 383), fill=WHITE, width=4)
    for y, word in ((82, "OFF"), (154, "ON"), (306, "FOR"), (346, "NEU"), (384, "REV")):
        label(d, 318, y, word, 14, WHITE)
    a.put("drive", im)
    plate(a, "crew_warning", ["Be aware of passengers", "when opening the door"], GOLD, DARK, 327, 85)
    for i, word in enumerate(
        (
            "DOOR CLOSE",
            "HEADLIGHT",
            "VIGILANCE ACK",
            "SAFETY B'KING ACK",
            "HORN",
            "LEFT DOORS",
            "RIGHT DOOR RELEASE",
            "LOW HORN TONE",
            "LEFT AWD",
            "ATO START",
            "EMERGENCY",
            "m/s²",
        )
    ):
        plate(a, "label" + str(i), [word], w=170, h=41)
    for i, word in enumerate(
        (
            "PA",
            "PTT",
            "PI",
            "CAB",
            "DER COVER OPEN",
            "DER ACTIVATION",
            "RIGHT AWD",
            "CANCEL DER INHIBIT",
            "DER INHIBIT",
            "RIGHT ASDC OVERRIDE",
            "WIPER / WASHER",
            "RIGHT DOOR RELEASE",
        )
    ):
        plate(a, "wing" + str(i), [word], w=144, h=31)
    for j, line in enumerate(("LEFT", "RIGHT", "DOOR", "DOOR", "TRAIN", "AUTO", "FAULT", "BATTERY")):
        plate(
            a,
            "square" + str(j),
            [line, ("DOORS", "DOORS", "ALARM", "FAULT", "FAULT", "FAULT", "OVERRIDE", "FAULT")[j]],
            "#a7231c",
            "#fff0d8",
            76,
            69,
        )
    a.save(folder)
    return a.items


def glazing(folder):
    """Dark saloon glass, a blue laminated windscreen and a clear driver's view."""
    g = Atlas("glass", 1024, True)
    for key, alpha in [("screen", 157), ("outside", 184), ("pilot_side", 177), ("inside", 28), ("pilot_inside", 11)]:
        x, y = np.meshgrid(np.linspace(0, 1, 480 if key == "screen" else 256), np.linspace(0, 1, 286))
        if key == "screen":
            stops = [
                (0, "57758c"),
                (0.213, "426589"),
                (0.66, "264361"),
                (0.73, "1c334f"),
                (0.928, "223a53"),
                (1, "4a5c6e"),
            ]
        elif key in ("outside", "pilot_side"):
            stops = [
                (0, "192431"),
                (0.22, "344656"),
                (0.487, "354358"),
                (0.547, "1a2834"),
                (0.877, "13212b"),
                (1, "0d1a27"),
            ]
        else:
            stops = [(0, "98afbf"), (0.56, "526979"), (1, "314257")]
        colour = ramp(y, stops)
        opacity = alpha + (0.24 if alpha > 100 else 0.04) * 230 * np.exp(
            -27 * np.minimum(np.minimum(x, 1 - x), np.minimum(y, 1 - y))
        )
        if alpha > 100:
            shimmer = 19 * np.exp(-np.square((x - 0.08 - 0.093 * y) / 0.077)) + 9 * np.exp(
                -np.square((x - 0.69 - 0.086 * y) / 0.045)
            )
            shimmer += 4 * np.sin(19 * x + 2 * y) + 3 * np.sin(17 * y)
            colour += shimmer[:, :, None]
        g.put("glass_" + key, bitmap(np.dstack((colour, opacity))))
    g.save(folder)
    return g.items


def gangways(folder):
    # Full-width mid-grey outer bellows with a paler arched roof section.
    # The narrower black inner tunnel, ceiling and metal footplates are
    # independent of the outboard skirt and follow the same articulation.
    bellows(folder, STOCK)
    u, v = np.meshgrid(np.arange(256) / 256, np.arange(384) / 384)
    for name, count, base in (("outer", 10, (114, 120, 126)), ("hood", 9, (143, 153, 159))):
        phase = u * count * 2 * pi
        gradient = 33 * np.cos(phase) + 14 * np.sin(phase) - 12 * np.cos(2 * phase)
        groove = -24 * np.exp(-np.square(np.cos(phase / 2) / 0.19))
        highlight = 14 * np.exp(-np.square((np.sin(phase / 2) - 0.32) / 0.11))
        trim = -24 * np.exp(-40 * np.minimum(u, 1 - u))
        grime = -14 * v**4 - 6 * np.cos(v * pi * 1.2)
        field = gradient + groove + highlight + trim + grime
        bitmap(field[:, :, None] + base).save(folder / f"gangway_{name}.png")


def build(folder):
    c = materials.base_materials(STOCK, folder)
    c.update(glazing(folder))
    a = Atlas("paint", 1024)
    for name, tone in {
        "bluecap": SKY,
        "blueedge": "187fc2",
        "bluechin": "1fb6ff",
        "sunband": "ffbb20",
        "grab": "ffda19",
        "pole": "f8cd12",
        "moulding": "30353e",
        "graphite": "252932",
        "ebony": "15161c",
        "warmwall": "eae9e3",
        "frame": "1a202a",
        "coolwhite": "fafaf3",
        "leafin": "6b7173",
        "walltrim": "adaeb4",
        "matter": "b0b4b6",
        "olive": "7b854f",
    }.items():
        a.put(name, Image.new("RGB", (12, 12), rgb(tone)), True)
    a.put("door_skin", gradient((256, 448), [(0, "73d5ff"), (0.28, "59c9fb"), (0.78, "41bdf7"), (1, "268ecf")]))
    a.put("mask", gradient((148, 352), [(0, "111722"), (0.58, "292d36"), (1, "1c2028")]))
    a.put("liner", gradient((112, 261), [(0, "b4b7b5"), (0.21, "85878a"), (0.94, "797c7e"), (1, "9a9fa1")]))
    # Production car 8605 at Flinders Street. Five dots and two bent strokes.
    im = Image.new("RGB", (222, 178), "#192532")
    d = ImageDraw.Draw(im)
    for x in (23, 67, 111, 155, 199):
        d.ellipse((x - 12, 6, x + 12, 30), fill=WHITE)
    for s in (1, -1):
        d.polygon(
            [(111 + s * x, y) for x, y in ((6, 47), (104, 47), (104, 72), (31, 72), (31, 172), (6, 172))], fill=WHITE
        )
    a.put("transport", im)
    plate(a, "valves", ["HORN (P04)    TRIP (N05)"], WHITE, DARK, 226, 35)
    a.save(folder)
    c.update(a.items)
    c.update(trim(folder))
    c.update(console(folder))
    for car in CARS:
        c[car.code] = elevation(folder, car)
    return c
