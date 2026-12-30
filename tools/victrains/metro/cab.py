"""Driver's positions in the Siemens, Alstom Comeng and X'Trapolis.

All dials and switch faces look aft. A driver's right is -X in the local car
frame. Articulated controls have their own origins, shared here with the desk
so rapid cab changes and reversed cars cannot give the controls a double offset.
"""

import itertools
from math import cos, sin

from hcmt.mesh import Mesh, X, Y, Z, add, cross, point, scale, unit

from .geometry import bevel, circle

RIGHT = scale(X, -1)
AFT = scale(Z, -1)


def deck(v):
    return v.floor + (0.863 if v.s else 0.842 if v.c else 0.889)


def speed_pivot(v):
    return v.cab_x + (-0.069 if v.s else -0.075 if v.c else -0.059), deck(v) + 0.242, v.desk_z + 0.143


def speed_display(v):
    x, y, z = speed_pivot(v)
    return (x, y - 0.143, z + 0.004), 3, 1


def emergency(v):
    # Keep the emergency cap and bezel beyond the swept arc of the brake grip.
    if v.c:
        return v.cab_x + 0.322, deck(v) + 0.056, v.desk_z - 0.052
    return v.cab_x + (-0.516 if v.s else 0.118), deck(v) + (0.032 if v.s else 0.068), v.desk_z - 0.213


def controller(v):
    return (v.cab_x + (0.465 if v.s else -0.559), deck(v) + 0.006, v.desk_z - 0.137)


def comeng(v, power):
    return v.cab_x + (-0.542 if power else 0.516), deck(v) + (0.122 if power else 0.057), v.desk_z - 0.14


def controls(c, v):
    m = Mesh()
    positions = {}

    def pivot(name, behavior, p):
        positions[name] = (behavior, p)
        m.group = name

    pivot("needle", "SPEEDOMETER_160", speed_pivot(v))
    tip = 0.077 if v.c else 0.088
    # A counterweight and concentric boss make the instrument readable at low light.
    m.face(
        c["black" if v.x else "light"],
        [(0.005, -0.017, -0.004), (-0.005, -0.017, -0.004), (-0.0015, tip, -0.004), (0.0015, tip, -0.004)],
    )
    m.face(
        c["red" if not v.x else "black"],
        [(0.003, 0.022, -0.005), (-0.003, 0.022, -0.005), (-0.001, tip, -0.005), (0.001, tip, -0.005)],
    )
    m.pipe(c["black"], [(0, 0, -0.011), (0, 0, 0.006)], 0.011, 10)
    circle(m, c["silver"], (0, 0, -0.012), 0.005, RIGHT, n=8)
    pivot("emergency_button", "EMERGENCY_BRAKE_BUTTON", emergency(v))
    for y, h, r, key in [
        (-0.021, 0.059, 0.019, "red"),
        (0.027, 0.026, 0.037, "rim"),
        (0.042, 0.018, 0.04, "red"),
        (0.058, 0.005, 0.035, "marker"),
    ]:
        m.pipe(c[key], [(0, y, 0), (0, y + h, 0)], r, 14)
    circle(m, c["red"], (0, 0.0635, 0), 0.022, X, AFT, n=10)
    if v.c:
        pivot("power_handle", "COMENG_POWER_HANDLE", comeng(v, True))
        m.pipe(c["silver"], [(0, 0, 0), (0.116, 0, -0.001), (0.191, -0.044, -0.016), (0.263, -0.044, -0.05)], 0.016, 8)
        m.pipe(c["axle"], [(0.247, -0.044, -0.04), (0.257, -0.044, -0.179)], 0.021, 8)
        m.pipe(c["black"], [(0.253, -0.044, -0.065), (0.257, -0.044, -0.174)], 0.027, 10)
        m.pipe(c["chrome"], [(0.257, -0.044, -0.172), (0.257, -0.044, -0.183)], 0.02, 9)
        pivot("brake_handle", "COMENG_BRAKE_HANDLE", comeng(v, False))
        m.pipe(c["chrome"], [(0, 0, 0), (-0.059, 0, -0.069), (-0.061, -0.017, -0.163)], 0.016, 8)
        m.pipe(c["black"], [(-0.06, 0, -0.064), (-0.061, -0.017, -0.188)], 0.024, 10)
        m.pipe(c["polish"], [(-0.061, -0.017, -0.178), (-0.061, -0.017, -0.193)], 0.022, 9)
    else:
        pivot("power_brake_lever", "POWER_BRAKE_LEVER", controller(v))
        m.pipe(c["seal"], [(0, -0.015, 0), (0, 0.041, 0)], 0.026, 9)
        m.pipe(c["chrome" if v.s else "grey"], [(0, 0.027, 0), (0, 0.139, 0)], 0.0135, 9)
        m.pipe(c["black"], [(-0.079, 0.141, 0), (0.079, 0.141, 0)], 0.028, 10)
        m.pipe(c["grip"], [(-0.056, 0.141, 0), (0.056, 0.141, 0)], 0.03, 10)
        m.pipe(c["seal"], [(-0.077, 0.141, 0), (-0.056, 0.141, 0)], 0.032, 10)
        m.pipe(c["black" if v.s else "amber"], [(0.076, 0.141, 0), (0.084, 0.141, 0)], 0.021, 10)
    return m, positions


def driver(m, c, v):
    x = v.cab_x
    z = v.seat_z + (0.09 if v.x else 0.11)
    f = v.floor
    m.group = "cab"
    # Seat slide, air pedestal, height adjustment handwheel and head restraint.
    for d in (-1, 1):
        m.box(c["blacksteel"], (x + d * 0.167, f + 0.019, z), (0.052, 0.04, 0.599), 0.009)
        m.box(c["steel"], (x + d * 0.167, f + 0.041, z), (0.028, 0.017, 0.502))
    for y0, y1, r, t in [
        (0.038, 0.113, 0.217, "carbon"),
        (0.098, 0.279, 0.128, "under"),
        (0.253, 0.433, 0.078, "steel"),
        (0.395, 0.443, 0.191, "black"),
    ]:
        m.pipe(c[t], [(x, f + y0, z), (x, f + y1, z)], r, 14)
    f += 0.05  # Raise the moving assembly while leaving the slide on the floor.
    m.box(c["doorseal"], (x, f + 0.379, z), (0.521, 0.059, 0.487), 0.019)
    m.box(c["arm"], (x, f + 0.443, z), (0.506, 0.483, 0.113), 0.072, 3, front=c["driver"], right=X, up=AFT)
    m.box(c["grip"], (x, f + 0.831, z - 0.27), (0.519, 0.858, 0.132), 0.098, 3, up=unit((0, 1, -0.117)))
    m.box(
        c["arm"], (x, f + 0.818, z - 0.192), (0.46, 0.719, 0.094), 0.077, 3, front=c["driver"], up=unit((0, 1, -0.117))
    )
    for d in (-1, 1):
        m.pipe(
            c["blacksteel"],
            [
                (x + 0.211 * d, f + 0.644, z - 0.27),
                (x + 0.275 * d, f + 0.627, z - 0.184),
                (x + 0.275 * d, f + 0.691, z + 0.126),
            ],
            0.03,
            7,
        )
        m.box(c["black"], (x + 0.276 * d, f + 0.694, z - 0.038), (0.067, 0.056, 0.421), 0.025, 3)
        m.pipe(c["polish"], [(x + 0.099 * d, f + 1.181, z - 0.318), (x + 0.099 * d, f + 1.341, z - 0.333)], 0.013, 7)
    m.box(c["rubber"], (x, f + 1.34, z - 0.321), (0.376, 0.192, 0.124), 0.051, 3, front=c["driver"])
    m.pipe(c["seal"], [(x - 0.271, f + 0.414, z - 0.144), (x - 0.301, f + 0.414, z - 0.144)], 0.046, 10)
    m.pipe(c["rail_edge"], [(x + 0.091, f + 0.356, z + 0.143), (x + 0.091, f + 0.356, z + 0.318)], 0.013, 7)
    m.box(c["grip"], (x + 0.091, f + 0.354, z + 0.314), (0.113, 0.029, 0.043), 0.01)
    if v.c:
        # The Alstom cab has a small auxiliary seat on the offside.
        f, z = v.floor, v.seat_z
        m.box(c["arm"], (-0.831, f + 0.444, z - 0.221), (0.465, 0.407, 0.099), 0.063, front=c["cloth0"], up=AFT)
        m.box(c["seatback0"], (-0.831, f + 0.783, z - 0.448), (0.468, 0.689, 0.118), 0.055, front=c["cloth0"])
        m.pipe(c["seal"], [(-0.831, f, z - 0.221), (-0.831, f + 0.421, z - 0.221)], 0.068, 8)


def press(m, c, at, tile, normal=AFT, r=0.013):
    # Raised buttons share three parts for the collar, bezel and lens.
    for color, low, high, size in (
        ("black", -0.004, 0.006, 1.33),
        ("steel", 0.005, 0.009, 1.18),
        (tile, 0.008, 0.016, 1),
    ):
        m.pipe(c[color], [add(at, scale(normal, low)), add(at, scale(normal, high))], r * size, 8)


def bank(m, c, pos, w, h, right=RIGHT, up=Y, name="switches"):
    axis = cross(right, up)
    bevel(m, c, pos, w, h, 0.046, name, right, up, "charcoal", 0.006, 0.009)
    for j, row in enumerate(
        (("red", "ochre", "lemon", "black", "blue"), ("black", "amber", "button", "lemon", "charcoal"))
    ):
        for i, key in enumerate(row):
            p = point(pos, right, (i - 2) * w * 0.194, up, (0.164 - 0.451 * j) * h)
            press(m, c, p, key, axis, min(w * 0.048, h * 0.086))


def monitor(m, c, pos, w, h, texture, right=RIGHT, up=Y, edge="rubber", glow=True):
    axis = cross(right, up)
    m.box(c[edge], add(pos, scale(axis, -0.034)), (w, h, 0.068), 0.011, 2, right=right, up=up)
    m.group = "illuminated" if glow else "cab"
    loc = point(pos, right, -w * 0.044, up, 0.002)
    m.panel(c[texture], add(loc, scale(axis, 0.0017)), w * 0.78, h * 0.792, right, up, r=0.005)
    m.group = "cab"
    for i in range(5):
        p = point(pos, right, w * 0.417, up, h * (0.34 - i * 0.167))
        m.box(
            c["blacksteel" if edge == "cab" else "steel"],
            add(p, scale(axis, 0.002)),
            (0.017, h * 0.085, 0.007),
            0.003,
            1,
            right=right,
            up=up,
        )
    circle(
        m, c["button"], point(add(pos, scale(axis, 0.0015)), right, -w * 0.417, up, -h * 0.431), 0.0045, right, up, n=6
    )


def radio(m, c, pos, w, h, right=RIGHT):
    axis = cross(right, Y)
    m.box(c["rubber"], add(pos, scale(axis, -0.025)), (w, h, 0.05), 0.009, right=right)
    m.group = "illuminated"
    m.panel(c["radio"], add(point(pos, right, -0.137 * w, Y, 0), scale(axis, 0.002)), 0.676 * w, 0.943 * h, right)
    m.group = "cab"
    m.panel(c["keys"], add(point(pos, right, 0.348 * w, Y, 0), scale(axis, 0.002)), 0.271 * w, 0.776 * h, right)
    for d in (-1, 1):
        m.pipe(
            c["black"],
            [
                point(pos, right, -0.429 * w, Y, d * h * 0.256),
                point(add(pos, scale(axis, 0.017)), right, -0.429 * w, Y, d * h * 0.256),
            ],
            0.009,
            7,
        )


def gauge(m, c, p, tile, r):
    m.pipe(c["seal"], [add(p, (0, 0, 0.031)), add(p, (0, 0, 0.009))], r + 0.011, 24)
    m.pipe(c["black"], [add(p, (0, 0, 0.012)), add(p, (0, 0, 0.003))], r + 0.005, 24)
    m.group = "illuminated"
    circle(m, c[tile], add(p, (0, 0, 0.001)), r, RIGHT, n=32)
    m.group = "cab"
    for s in (-1, 1):
        for t in (-1, 1):
            circle(
                m,
                c["polish"],
                (p[0] + s * (r + 0.003) * 0.83, p[1] + t * (r + 0.003) * 0.83, p[2] + 0.021),
                0.0036,
                RIGHT,
                n=6,
            )


def phone(m, c, p, right=RIGHT):
    axis = cross(right, Y)
    m.box(c["black"], p, (0.107, 0.256, 0.055), 0.027, right=right)
    m.panel(c["radio"], add(p, scale(axis, 0.029)), 0.088, 0.061, right)
    m.panel(c["keys"], add(add(p, scale(axis, 0.029)), (0, -0.073, 0)), 0.088, 0.073, right)
    a = add(add(p, scale(axis, 0.05)), scale(right, -0.061))
    m.box(c["doorseal"], a, (0.047, 0.154, 0.048), 0.016, right=right)
    for s in (-1, 1):
        m.box(c["grip"], add(a, (0, s * 0.079, 0)), (0.061, 0.048, 0.061), 0.012, right=right)
    m.pipe(
        c["black"],
        [
            add(a, (0, -0.083, 0)),
            add(a, (0, -0.17, 0)),
            add(a, (0.035, -0.214, 0.002)),
            add(a, (0.064, -0.193, 0.018)),
            add(p, (0, -0.051, 0.017)),
        ],
        0.007,
        6,
    )


def instrument_panel(m, c, v):
    x, y, z = speed_pivot(v)
    dx = v.cab_x
    top = deck(v)
    col = "cup" if v.c else "console" if v.s else "charcoal"
    width = 1.11 if v.s else 0.887 if v.c else 1.217
    mid = dx if not v.x else dx + 0.084
    m.box(c["black"], (mid, top + 0.194, z + 0.127), (width + 0.041, 0.409, 0.18), 0.022)
    m.box(c[col], (mid, top + 0.204, z + 0.052), (width, 0.374, 0.049), 0.008)
    m.box(c["doorseal"], (mid, top + 0.406, z + 0.051), (width + 0.052, 0.032, 0.198), 0.012)
    # Dial glass is recessed relative to the needle, the digital repeater sits below.
    gauge(m, c, (x, y, z), "speed", 0.082 if v.c else 0.093)
    (cx, cy, cz), wid, ht = speed_display(v)
    m.box(c["black"], (cx, cy, cz + 0.019), (wid / 16 + 0.026, ht / 16 + 0.017, 0.035), 0.006)
    m.panel(c["kms"], (cx, cy - 0.056, cz - 0.002), 0.082, 0.021, RIGHT)
    m.panel(c["tag"], (mid, top + 0.407, z - 0.05), 0.141, 0.024, RIGHT)
    if v.c:
        gauge(m, c, (dx + 0.303, y, z), "air", 0.071)
        gauge(m, c, (dx + 0.119, y, z), "reservoir", 0.071)
        gauge(m, c, (dx - 0.289, y, z), "air", 0.068)
        # A separate white two-row bank stands proud of the main instruments.
        bank(m, c, (dx + 0.014, top + 0.099, z - 0.232), 0.407, 0.169, up=unit((0, 1, 0.439)), name="annunciator")
        m.box(c["black"], (dx + 0.014, top + 0.048, z - 0.194), (0.453, 0.095, 0.102), 0.012)
        bank(m, c, (dx + 0.608, top + 0.193, z - 0.039), 0.269, 0.299, unit((-1, 0, 0.277)))
        bank(m, c, (dx - 0.641, top + 0.197, z - 0.033), 0.324, 0.274, unit((-1, 0, -0.277)))
        monitor(m, c, (dx - 0.706, top + 0.578, z - 0.113), 0.352, 0.269, "cctv", unit((-1, 0, -0.288)), edge="cab")
        m.pipe(c["seal"], [(dx - 0.706, top + 0.308, z - 0.014), (dx - 0.706, top + 0.511, z - 0.076)], 0.026, 8)
        phone(m, c, (dx + 0.681, top + 0.537, z - 0.069))
        m.pipe(c["black"], [(dx + 0.681, top + 0.399, z - 0.058), (dx + 0.646, top + 0.322, z - 0.01)], 0.021, 6)
        m.pipe(c["charcoal"], [(dx - 0.48, top + 0.481, z - 0.1), (dx - 0.449, top + 0.552, z - 0.062)], 0.026)
    elif v.s:
        gauge(m, c, (dx + 0.477, top + 0.201, z), "air", 0.049)
        monitor(m, c, (dx + 0.221, top + 0.255, z + 0.011), 0.309, 0.213, "standby", edge="cab")
        radio(m, c, (dx - 0.361, top + 0.274, z + 0.005), 0.304, 0.141)
        for j, tile in enumerate(["marine", "lemon", "ochre", "yellow"]):
            m.box(c[tile], (dx + 0.062 - 0.052 * j, top + 0.366, z + 0.014), (0.043, 0.031, 0.028), 0.006)
        for j, tile in enumerate(["blue", "lemon", "red", "ochre", "chrome", "steel"]):
            press(m, c, (dx - 0.239 - 0.05 * j, top + 0.151, z + 0.021), tile, r=0.017)
        for j, tile in enumerate(["lemon", "charcoal", "ochre", "button", "blue", "marker"]):
            press(m, c, (dx + 0.405 - 0.052 * j, top + 0.067, z + 0.023), tile)
        for d in (-1, 1):
            bank(m, c, (dx + d * 0.734, top + 0.217, z - 0.116), 0.371, 0.284, unit((-1, 0, d * 0.683)))
        phone(m, c, (dx - 0.931, top + 0.242, z - 0.301), unit((-1, 0, -0.746)))
    else:
        monitor(m, c, (dx + 0.408, top + 0.214, z + 0.011), 0.431, 0.281, "status", edge="black")
        for i, tile in enumerate(("red", "lemon", "amber")):
            press(m, c, (dx + 0.131, top + 0.136 + i * 0.077, z + 0.023), tile, r=0.02)
        for sign in (-1, 1):
            gauge(m, c, (dx - 0.321 + 0.079 * sign, top + 0.183, z), "air" if sign < 0 else "reservoir", 0.063)
        for j, key in enumerate(("red", "amber", "blue", "button", "yellow", "grey")):
            m.box(c[key], (dx - 0.196 - 0.047 * j, top + 0.316, z + 0.016), (0.039, 0.029, 0.024), 0.006)
        left = unit((-1, 0, 0.652))
        radio(m, c, (dx + 0.796, top + 0.295, z - 0.103), 0.314, 0.139, left)
        phone(m, c, (dx + 0.763, top + 0.118, z - 0.157), left)
        bank(m, c, (dx - 0.701, top + 0.224, z - 0.116), 0.369, 0.277, unit((-1, 0, -0.652)))
        m.panel(c["alstom"], (dx + 0.433, top + 0.372, z + 0.025), 0.127, 0.031, RIGHT)
        m.box(c["butter"], (dx + 0.196, top + 0.203, z - 0.012), (0.058, 0.316, 0.01))
        for i in range(13):
            m.panel(c["joint"], (dx + 0.196, top + 0.334 - i * 0.0186, z - 0.019), 0.027 + i % 3 * 0.007, 0.003, RIGHT)


def worktop(m, c, v):
    x = v.cab_x
    y = deck(v)
    z = v.desk_z
    f = v.floor
    frame = "jamb" if v.c else "console" if v.s else "carbon"
    colour = "arm" if v.c else "console" if v.s else "black"
    w = 0.752 if v.c else 0.936 if v.s else 1.054
    m.group = "cab"
    # The front cutout gives the driver room between the two side consoles.
    for d in (-1, 1):
        m.box(c[frame], (x + d * (w - 0.152), (f + y) / 2 - 0.035, z + 0.041), (0.304, y - f - 0.062, 0.736), 0.033)
        m.box(c["rubber"], (x + d * (w - 0.155), y - 0.092, z - 0.326), (0.306, 0.039, 0.029), 0.009)
        m.panel(c["intake"], (x + d * (w - 0.145), f + 0.264, z - 0.331), 0.183, 0.217, RIGHT)
        m.pipe(c["steel"], [(x + d * 0.15, f + 0.017, z - 0.114), (x + d * 0.15, f + 0.071, z + 0.034)], 0.026, 6)
        m.box(
            c["blacksteel"],
            (x + d * 0.15, f + 0.071, z - 0.031),
            (0.149, 0.032, 0.226),
            0.009,
            up=unit((0, 1, -0.226)),
        )
        for k in range(4):
            m.box(c["seal"], (x + d * 0.15, f + 0.086 + 0.009 * k, z - 0.095 + 0.041 * k), (0.114, 0.012, 0.022))
    m.box(c["blacksteel"], (x, f + 0.021, z - 0.062), (0.663, 0.043, 0.443), 0.014)
    m.box(c[frame], (x, (f + y) / 2, z + 0.333), (1.547 if v.c else 1.75, y - f - 0.01, 0.139), 0.016)
    m.box(c[colour], (x, y - 0.044, z + 0.105), (2 * w, 0.084, 0.618), 0.019)
    for d in (-1, 1):
        inner = 0.297 if v.c else 0.34
        pts = [
            (inner, -0.205),
            (inner + 0.036, -0.217),
            (inner + 0.097, -0.294),
            (w - 0.204, -0.363),
            (w - 0.044, -0.387),
            (w, -0.369),
        ]
        for (a, b), (u, k) in itertools.pairwise(pts):
            verts = [
                (x + d * a, y - 0.002, z + b),
                (x + d * a, y - 0.002, z - 0.201),
                (x + d * u, y - 0.002, z - 0.201),
                (x + d * u, y - 0.002, z + k),
            ]
            m.face(c[colour], verts, reverse=d < 0)
            m.face(c["black"], [(xx, yy - 0.080, zz) for xx, yy, zz in verts], reverse=d > 0)
            m.face(
                c[colour],
                [
                    (x + d * a, y - 0.082, z + b),
                    (x + d * a, y - 0.002, z + b),
                    (x + d * u, y - 0.002, z + k),
                    (x + d * u, y - 0.082, z + k),
                ],
                reverse=d < 0,
            )
        m.pipe(c["seal"], [(x + d * a, y - 0.012, z + b) for a, b in pts], 0.014, 6)
        if v.c:
            m.box(c["cab"], (x + d * 0.575, y + 0.005, z - 0.094), (0.325, 0.021, 0.451), 0.008)
        # Angled wings close the gap behind the annunciators without
        # occluding the controls when seen from the driving position.
        offset = (0.608 if d == 1 else 0.641) if v.c else 0.734 if v.s else (0.796 if d == 1 else 0.701)
        slope = 0.277 if v.c else 0.683 if v.s else 0.652
        axis = unit((-1, 0, d * slope))
        base = (x + d * offset, y + 0.193, z + (0.104 if v.c else 0.027))
        m.box(
            c["blacksteel"],
            add(base, scale(cross(axis, Y), -0.117)),
            (0.317 if v.c else 0.389, 0.391, 0.117),
            0.012,
            right=axis,
        )
    m.box(c[colour], (x, y - 0.046, z - 0.212), (0.631, 0.082, 0.036), 0.009)
    # Off-side shelving and demister vents are just below the glazing.
    left = v.half_width - 0.175
    free = left + x - w
    m.box(c[frame], (-left + free / 2, f + 0.373, z + 0.088), (free, 0.719, 0.477), 0.02)
    m.box(c["charcoal"], (-left + free / 2, f + 0.774, z + 0.079), (free + 0.022, 0.091, 0.509), 0.025)
    if free > 0.461:
        m.panel(c["intake"], (-left + free / 2, f + 0.822, z + 0.193), free * 0.65, 0.138, X, AFT)
        m.panel(c["isolated"], (-left + free / 2, f + 0.48, z - 0.153), 0.326, 0.073, RIGHT)
    if v.c:
        for d in (False, True):
            cx, cy, cz = comeng(v, d)
            for h0, h1, r, tile in (
                (0.009, 0.029, 0.078, "seal"),
                (0.028, cy - y - 0.012, 0.062, "shadow" if d else "rim"),
                (cy - y - 0.021, cy - y + 0.013, 0.053, "cup" if d else "black"),
            ):
                m.pipe(c[tile], [(cx, y + h0, cz), (cx, y + h1, cz)], r, 14)
            for i in range(7):
                a = (i * 0.144 - 0.34) + (0 if d else 1.4)
                circle(m, c["black"], (cx + 0.099 * cos(a), y + 0.018, cz + 0.096 * sin(a)), 0.005, RIGHT, Z, n=6)
    else:
        cx, cy, cz = controller(v)
        m.box(c["seal"], (cx, y + 0.004, cz), (0.156, 0.019, 0.315), 0.007)
        m.panel(c["drive"], (cx, y + 0.015, cz), 0.147, 0.299, RIGHT, Z)
        m.box(c["black"], (cx, y + 0.018, cz), (0.051, 0.011, 0.205), 0.004)
        if v.x:
            for d in (-1, 1):
                m.box(c["grip"], (x + d * 0.276, y + 0.015, z - 0.038), (0.372, 0.042, 0.186), 0.015)
                for i, key in enumerate(("lemon", "amber", "red", "button")):
                    press(m, c, (x + d * 0.266 + 0.084 * (i - 1.5), y + 0.036, z - 0.034), key, Y, 0.02)
            m.pipe(c["steel"], [(x + 0.36, y, z - 0.194), (x + 0.36, y + 0.112, z - 0.161)], 0.017, 7)
            m.pipe(c["black"], [(x + 0.36, y + 0.097, z - 0.166), (x + 0.36, y + 0.165, z - 0.141)], 0.026, 9)
    cx, cy, cz = emergency(v)
    m.pipe(c["black"], [(cx, y - 0.018, cz), (cx, cy - 0.006, cz)], 0.046, 14)
    m.pipe(c["yellow"], [(cx, cy - 0.018, cz), (cx, cy + 0.003, cz)], 0.051, 16)
    m.box(c["black"], (cx, cy - 0.023, cz - 0.052), (0.109, 0.027, 0.018), 0.004)
    m.panel(c["eb"], (cx, cy - 0.023, cz - 0.062), 0.104, 0.022, RIGHT, Y)
    instrument_panel(m, c, v)


def build(m, c, v):
    driver(m, c, v)
    worktop(m, c, v)
    # Cab ceiling and downlights are set back from the windscreen roller box.
    start = v.cab_wall
    end = v.shoulder + 0.015
    for d in (-1, 1):
        m.box(c["console"], (d * 0.653, v.ceiling - 0.158, (start + end) / 2), (0.107, 0.046, end - start - 0.061))
        m.group = "illuminated"
        m.panel(c["day"], (d * 0.653, v.ceiling - 0.183, (start + end) / 2), 0.076, (end - start) * 0.76, up=Z)
        m.group = "cab"
    m.box(c["cab"], (0, v.ceiling - 0.089, (start + end) / 2), (2.586, 0.135, end - start), 0.039)
    m.panel(c["ceilingair"], (0, v.ceiling - 0.159, end - 0.348), 0.645, 0.157, up=Z)
