"""Cab interior. Leave the three live controls to the mod at their real local pivots."""

from math import cos, pi, sin

from PIL import ImageDraw

from .art import Atlas, gradient, label
from .mesh import X, Y, Z, add, cross, scale, unit

C = "#d2d7dc"
BLACK = "#10161d"
BG = "#303941"
INK = "#151f27"
ICE = "#bbedff"


def art(folder):
    a = Atlas("cab_desk", 1024)

    def surround(size, title=None):
        im = gradient(size, [(0, "1d2026"), (0.02, "4b545c"), (0.045, "38434d"), (0.9, "242c35"), (1, "1a1c20")])
        w, h = size
        d = ImageDraw.Draw(im)
        d.rounded_rectangle((1, 1, w - 2, h - 2), radius=11, outline="#798189", width=2)
        d.rounded_rectangle((10, 10, w - 11, h - 11), radius=6, outline="#0a1015", width=3)
        if title:
            label(d, w // 2, 26, title, 15, C)
        for x in (7, w - 8):
            for y in (7, h - 8):
                d.ellipse((x - 2, y - 2, x + 2, y + 2), fill="#a6adb0")
        return im, d

    def key(d, x, y, k, r):
        for t, col in [(r, "#b3b7b9"), (r - 2, "#0e1218"), (r - 4, k)]:
            d.ellipse((x - t, y - t, x + t, y + t), fill=col)
        d.arc((x - r + 6, y - r + 6, x + r - 6, y + r - 6), 215, 326, fill=C, width=1)

    def keys(d, y, count, start, pitch, w):
        for i in range(count):
            x = start + i * pitch
            d.rounded_rectangle((x, y, x + w, y + 12), radius=2, fill="#626e74", outline="#14181e")
            d.line((x + 3, y + 6, x + w - 3, y + 6), fill=C)

    im, d = surround((384, 288))
    d.rectangle((21, 22, 363, 240), fill=BLACK)
    label(d, 192, 48, "Train status", 19, ICE)
    d.line((31, 68, 354, 68), fill="#38475d")
    for i in range(7):
        x = 35 + 45 * i
        d.rounded_rectangle((x, 94, x + 38, 131), radius=4, outline=C, width=2)
        label(d, x + 19, 113, str(i + 1), 13, C)
        for j in range(3):
            d.rectangle((x + 5, 148 + 18 * j, x + 34, 157 + 18 * j), fill="#447565", outline="#b2d4cd")
        for x1 in (x + 7, x + 28):
            d.ellipse((x1 - 4, 129, x1 + 4, 137), fill=C)
    keys(d, 252, 9, 34, 36, 29)
    a.put("status", im)
    im, d = surround((320, 288))
    d.rectangle((20, 15, 299, 239), fill=BLACK)
    # The game supplies the digits. Never paint a second (static) speed.
    for i in range(37):
        t = pi * (1.04 + i * 0.92 / 36)
        r = 82 if i % 6 == 0 else 89
        x0, y0 = 160 + r * cos(t), 156 + r * sin(t)
        d.line((x0, y0, 160 + 96 * cos(t), 156 + 96 * sin(t)), fill="#eac453" if i >= 30 else ICE, width=2)
        if i % 6 == 0:
            label(d, 160 + 111 * cos(t), 156 + 111 * sin(t), str(i * 5), 13, C)
    label(d, 160, 211, "km/h", 16, C)
    for j in range(5):
        x = 33 + 56 * j
        d.rounded_rectangle((x, 251, x + 30, 268), radius=3, fill="#922e2d", outline=BLACK, width=2)
    a.put("gauge", im)
    im, d = surround((303, 288))
    d.rectangle((22, 22, 280, 109), fill=INK, outline="#9da4a5", width=2)
    d.rectangle((32, 27, 176, 79), fill="#144375")
    label(d, 105, 53, "METRO  RADIO", 14, ICE)
    keys(d, 87, 6, 35, 24, 20)
    for i in range(3):
        for j in range(4):
            x = 190 + j * 22
            y = 38 + i * 28
            key(d, x, y, "#454949", 10)
    for k, col in enumerate(["#d38017", "#bc4339", "#ee7a11", "#ed9612", "#243340", "#263e3f"]):
        key(d, 48 + k % 3 * 55, 146 + 50 * (k // 3), col, 18)
    d.rectangle((186, 123, 279, 261), fill="#15181c", outline="#a6aeb1")
    for i, col in enumerate(("#c4403a", "#c9d1ce")):
        key(d, 231, 157 + 69 * i, col, 26)
    label(d, 102, 246, "DOOR CONTROL", 14, C)
    a.put("radio", im)
    im, d = surround((272, 288), "SYSTEM")
    d.rectangle((18, 51, 253, 236), fill="#10171c")
    for j in range(3):
        for i in range(4):
            key(d, 47 + 58 * i, 81 + 59 * j, ["#9dcfd4", "#b4c9c7", "#427963", "#bc3f31"][i], 18)
    keys(d, 251, 6, 22, 39, 31)
    a.put("systems", im)
    im, d = surround((342, 254))
    d.rounded_rectangle((20, 16, 320, 207), radius=4, fill="#121d24")
    label(d, 171, 105, "METRO", 32, "#4786b0")
    label(d, 171, 143, "MELBOURNE", 13, "#669ab9")
    keys(d, 222, 8, 26, 37, 31)
    a.put("monitor", im)
    im, d = surround((190, 106))
    keys(d, 20, 5, 18, 32, 28)
    keys(d, 40, 5, 18, 32, 28)
    for j, k in enumerate(["#19637b", "#737e85", "#d28d3c", "#d03a2a"]):
        key(d, 31 + j * 42, 78, k, 14)
    a.put("keys", im)
    a.save(folder)
    return a


def driver_seat(m, c, x, z):
    m.pipe(c["black"], [(x, 1.177, z), (x, 1.40, z)], 0.115, 10)
    for r, y, h, t in [(0.231, 1.18, 0.026, "seal"), (0.158, 1.209, 0.059, "grip"), (0.082, 1.362, 0.202, "steel")]:
        m.pipe(c[t], [(x, y, z), (x, y + h, z)], r, 10)
    m.box(c["seal"], (x, 1.556, z), (0.533, 0.075, 0.507), 0.027)
    m.box(c["arm"], (x, 1.633, z), (0.496, 0.116, 0.503), 0.043, 3)
    m.box(c["rubber"], (x, 1.987, z - 0.260), (0.532, 0.856, 0.143), 0.063, 3, up=unit((0, 1, -0.108)))
    m.box(c["arm"], (x, 1.979, z - 0.198), (0.414, 0.695, 0.072), 0.04, 3, up=unit((0, 1, -0.108)))
    for s in (-1, 1):
        m.pipe(c["steel"], [(x + s * 0.088, 2.354, z - 0.295), (x + s * 0.088, 2.51, z - 0.310)], 0.016)
        m.box(c["grip"], (x + s * 0.275, 1.870, z - 0.044), (0.05, 0.067, 0.386), 0.015)
        m.pipe(c["seal"], [(x + s * 0.27, 1.823, z - 0.166), (x + s * 0.213, 1.779, z - 0.201)], 0.039)
    m.box(c["grip"], (x, 2.538, z - 0.286), (0.384, 0.192, 0.128), 0.053, 3)


def build(m, c, a):
    m.group = "saloon"
    m.panel(c["cab"], (0, 3.495, 9.777), 2.87, 1.51, up=Z)
    m.box(c["seal"], (0, 2.235, 9.029), (0.885, 2.108, 0.026), 0.024)
    m.box(c["cab"], (0, 2.233, 9.056), (0.848, 2.044, 0.03), 0.024)
    m.box(c["anodised"], (-0.308, 2.181, 9.078), (0.054, 0.171, 0.019), 0.006)
    m.box(c["steel"], (-0.278, 2.213, 9.097), (0.111, 0.029, 0.031), 0.006)
    for s in (-1, 1):
        m.box(c["cab"], (s * 0.943, 2.316, 9.071), (0.974, 2.235, 0.097), 0.024)
        m.box(c["rubber"], (0.952 * s, 1.90, 9.131), (0.545, 0.687, 0.026), 0.021)
        m.box(c["seal"], (0.95 * s, 1.90, 9.169), (0.504, 0.638, 0.142), 0.023)
        m.box(c["seal"], (s * 1.334, 3.288, 9.957), (0.202, 0.252, 1.809), 0.022)
        m.box(c["steel"], (s * 1.413, 2.008, 9.897), (0.015, 0.073, 0.114), 0.005)
        m.pipe(c["rubber"], [(s * 1.408, 2.011, 9.92), (s * 1.341, 2.011, 9.92), (s * 1.341, 2.011, 9.806)], 0.014)
        m.group = "luminaires"
        m.panel(c["day"], (s * 0.614, 3.486, 9.846), 0.086, 1.039, up=Z)
        m.group = "saloon"
    driver_seat(m, c, 0.115, 10.267)
    # Knee wells, foot rest and fascia below the front window.
    m.box(c["grip"], (0, 1.969, 11.587), (1.835, 0.118, 0.438), 0.027)
    m.box(c["anodised"], (0, 1.566, 11.551), (1.749, 0.779, 0.287), 0.039)
    m.box(c["grip"], (0, 1.281, 11.251), (0.75, 0.066, 0.356), 0.022)
    for s in (-1, 1):
        m.box(c["steel"], (s * 0.159, 1.337, 11.23), (0.148, 0.032, 0.194), 0.011, up=unit((0, 1, -0.18)))
        m.box(c["seal"], (s * 0.878, 1.565, 11.239), (0.448, 0.796, 0.477), 0.043)
        m.box(c["anodised"], (s * 1.132, 1.977, 10.987), (0.386, 0.173, 0.56), 0.043)
    m.box(c["seal"], (0, 1.993, 11.229), (1.867, 0.160, 0.697), 0.024)
    m.box(c["console"], (0, 2.067, 11.221), (1.774, 0.015, 0.656))
    # Main screens are mounted on the same slope as the live speedometer.
    up = unit((0, 1, 0.41956))
    right = scale(X, -1)
    look = cross(right, up)
    m.box(c["black"], add((0, 2.235, 11.355), scale(look, -0.087)), (1.656, 0.406, 0.172), 0.032, 3, right=right, up=up)
    for x, width, key in (
        (0.643, 0.272, "systems"),
        (0.304, 0.386, "status"),
        (-0.009, 0.285, "gauge"),
        (-0.338, 0.329, "radio"),
    ):
        if key == "status":
            width = 0.337
            x = 0.316
        m.box(c["rubber"], (x, 2.233, 11.356), (width, 0.319, 0.046), 0.005, 2, front=a[key], right=right, up=up)
    # Angled outboard monitors and radio handset.
    for s in (-1, 1):
        rt = unit((-1, 0, s * 0.75))
        axis = cross(rt, Y)
        incline = unit(add(Y, scale(axis, -0.34)))
        m.box(c["black"], (s * 0.989, 2.231, 11.155), (0.426, 0.390, 0.165), 0.025, 3, right=rt, up=incline)
        m.box(
            c["seal"],
            add((s * 0.989, 2.231, 11.155), scale(cross(rt, incline), 0.084)),
            (0.380, 0.315, 0.018),
            0.015,
            2,
            front=a["monitor"],
            right=rt,
            up=incline,
        )
    m.box(c["seal"], (-0.67, 2.218, 11.283), (0.246, 0.286, 0.126), 0.021)
    m.box(c["grip"], (-0.662, 2.228, 11.178), (0.083, 0.306, 0.071), 0.024)
    for y in (2.094, 2.354):
        m.box(c["rubber"], (-0.662, y, 11.148), (0.126, 0.084, 0.102), 0.026)
    m.pipe(c["void"], [(-0.623, 2.095, 11.136), (-0.612, 2.068, 11.04), (-0.664, 2.061, 11.011)], 0.009)
    # Leave the lever slot and the emergency mushroom base exposed for the
    # two moving OBJ controllers. Their pivots are defined in forward/reverse.
    m.box(c["black"], (0.68, 2.074, 11.094), (0.108, 0.019, 0.268), 0.007)
    m.box(c["steel"], (0.765, 2.076, 11.094), (0.027, 0.013, 0.275))
    for i in range(10):
        m.box(c["pearl"], (0.762, 2.084, 10.982 + i * 0.0245), (0.019, 0.005, 0.006))
    m.box(c["lemon"], (-0.52, 2.080, 11.084), (0.115, 0.015, 0.110), 0.004)
    for x in (-0.302, 0.382):
        m.panel(a["keys"], (x, 2.079, 11.052), 0.214, 0.129, right=right, up=Z)
    for i in range(5):
        x = -0.153 + i * 0.075
        m.pipe(c["grip"], [(x, 2.072, 11.114), (x, 2.086, 11.114)], 0.022, 8)
        m.pipe(c[("rail", "red", "light", "emerald", "teal")[i]], [(x, 2.086, 11.114), (x, 2.095, 11.114)], 0.016, 8)
