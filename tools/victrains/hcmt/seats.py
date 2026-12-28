"""HCMT seating and saloon layout, in the local coordinates of each car.

Transverse pairs use +Z as the sitting direction and +X as the aisle side.
The shaped shell, cushion, grab handle and floor foot use the same profile
on both sides. Longitudinal cushions can be modelled up or down.
"""

from collections import Counter
from math import cos, pi, sin

import numpy as np

from .art import bitmap, ramp, rgb
from .mesh import Mesh, Tile, X, Y, Z, lerp, scale

FLOOR = 1.17
CAPACITY = {"tc": 62, "dmp": 70, "mp": 80, "dt": 78}


def fabric(orange):
    """Interlaced bands on woven dark wool. The seed also fixes every seat cut."""
    rng = np.random.default_rng(433 if orange else 432)
    x, y = np.meshgrid(np.linspace(0, 1, 320), np.linspace(0, 1, 512))
    tones = (
        ["10182a", "f37916", "fb8f24", "59557b", "a4a1b4", "f5bd3e"]
        if orange
        else ["061534", "144998", "1762b9", "326ebb", "92b6df", "8ac8e6"]
    )
    base = np.zeros((512, 320, 3), np.float32)
    base[:] = rgb(tones[0])

    def wave(curve, width, k):
        dist = abs(y - curve)
        base[dist < width + 0.003] = rgb("071021")
        base[dist < width] = rgb(tones[k])

    for j in range(-1, 7):
        i = j * 0.183 + 0.05
        wave(i + 0.041 * np.sin(3.4 * x + j * 2.1) + 0.052 * x, 0.053 + 0.015 * np.sin(5 * x + j), 1 if j % 3 else 3)
    for j in range(-1, 7):
        curve = j * 0.22 + 0.04 - 0.191 * x + 0.017 * np.sin(7 * x + 2 * j)
        wave(curve, 0.035 + 0.015 * np.cos(4 * x + 3 * j), 2 if j % 3 else 4)
    for j in range(-1, 7):
        curve = j * 0.181 - 0.13 + 0.137 * x + 0.023 * np.sin(6 * x + 2 * j)
        wave(curve, 0.019 + 0.008 * np.sin(6 * x + j), 0 if j % 2 == 0 else 3)
    grain = rng.normal(0, 6, x.shape) + 3.4 * np.sin(615 * x + 725 * y)
    light = 1 - 0.34 * np.exp(-np.minimum(x, 1 - x) * 31) - 0.18 * np.exp(-np.minimum(y, 1 - y) * 48)
    return bitmap(base * light[:, :, None] + grain[:, :, None])


def upholstery(atlas):
    for name, orange in (("moquette", False), ("priority", True)):
        atlas.put(name, fabric(orange))
    x, y = np.meshgrid(np.linspace(0, 1, 288), np.linspace(0, 1, 352))
    # Shallow moulded wavy ribs on the reverse of the stamped seat shells.
    colour = ramp(y, [(0, "e9eef1"), (0.028, "c7cfd3"), (0.34, "b8c0c5"), (0.76, "a9b1b6"), (1, "838e95")])
    ell = ((x - 0.5) / 0.407) ** 2 + ((y - 0.501) / 0.389) ** 2
    ribs = np.cos((y + 0.0095 * np.sin(x * 9 + y * 27) + 0.009 * np.sin(x * 17 - y * 11)) * 31 * pi)
    colour += (12 * np.tanh(ribs * 1.4) * np.clip(2.7 - 2.75 * ell, 0, 1))[:, :, None]
    distance = np.minimum(np.minimum(x, 1 - x), np.minimum(y, 1 - y))
    colour += (20 * np.exp(-(((distance - 0.021) / 0.011) ** 2)) - 43 * np.exp(-distance * 62))[:, :, None]
    atlas.put("shell_back", bitmap(colour))


def pair(c, priority, pole):
    mesh = Mesh("saloon")
    # Each level describes the shell half-width, height and offset behind
    # the cushion. A narrower top leaves a tapered handhold between seats.
    back = [
        (0.229, 0.375, 0.118),
        (0.229, 0.417, 0.066),
        (0.229, 0.516, 0.029),
        (0.221, 0.744, 0.011),
        (0.193, 1.017, -0.049),
        (0.172, 1.083, -0.064),
        (0.139, 1.105, -0.066),
    ]
    for aisle in (-1, 1):
        x = 0.231 * aisle
        cloth = c["priority" if aisle == 1 and priority else "moquette"]
        # Offset the adjacent upholstery cuts, as on the photographed pairs.
        if aisle < 0:
            cloth = Tile(
                cloth.material, cloth.u + cloth.w * 0.96, cloth.v + 0.073 * cloth.h, -0.923 * cloth.w, 0.927 * cloth.h
            )
        # Shell edges are an actual return, including where the top curls over.
        prev, last = None, 0
        for w, y, z in back:
            q = [(x - w, y, z), (x + w, y, z), (x + w, y, z + 0.040), (x - w, y, z + 0.040)]
            t = (y - 0.375) / 0.730
            if prev is None:
                mesh.face(c["steel"], q)
            else:
                mesh.face(c["shell_back"], [prev[1], prev[0], q[0], q[1]], [(0, last), (1, last), (1, t), (0, t)])
                mesh.face(c["shell"], [prev[3], prev[2], q[2], q[3]])
                mesh.face(c["silver"], [prev[0], prev[3], q[3], q[0]])
                mesh.face(c["silver"], [prev[2], prev[1], q[1], q[2]])
            prev, last = q, t
        mesh.face(c["chrome"], prev[::-1])
        # Curved lumbar roll and a stitched edge returning into the frame.
        pad = [
            (0.201, 0.453, 0.105),
            (0.209, 0.483, 0.134),
            (0.207, 0.647, 0.134),
            (0.195, 0.835, 0.077),
            (0.169, 1.008, 0.024),
            (0.152, 1.059, 0.001),
            (0.121, 1.081, -0.021),
        ]
        for i, (w, y, z) in enumerate(pad):
            # Sink the return into the frame, never through its ribbed back.
            edge = lerp(y, [(h, t) for w, h, t in back]) + 0.024
            q = [(x - w, y, edge), (x - w + 0.014, y, z), (x + w - 0.014, y, z), (x + w, y, edge)]
            t = (y - 0.453) / 0.628
            if i:
                # Most of the cloth width spans the flat face. Preserve the
                # pattern round both sides without squeezing it at the fold.
                for k, (a, b) in enumerate(((0, 0.034), (0.034, 0.966), (0.966, 1))):
                    mesh.face(cloth, [prev[k], prev[k + 1], q[k + 1], q[k]], [(a, last), (b, last), (b, t), (a, t)])
            prev, last = q, t
        # Rolled over front edge of the cushion with a slight bucket.
        prev = None
        for y, z, t in [
            (0.341, 0.532, 0),
            (0.415, 0.551, 0.049),
            (0.449, 0.529, 0.099),
            (0.458, 0.403, 0.274),
            (0.443, 0.161, 0.550),
            (0.447, 0.098, 0.641),
        ]:
            q = [(x - 0.218, y - 0.018, z), (x - 0.203, y, z), (x + 0.203, y, z), (x + 0.218, y - 0.018, z)]
            if prev:
                for side, idx in ((-1, 0), (1, 3)):
                    # Close the side of the curved cushion down to its carrier.
                    top, tail = q[idx], prev[idx]
                    mesh.face(c["seat"], [tail, top, (top[0], 0.377, 0.322)], reverse=side > 0)
                for k, (a, b) in enumerate(((0, 0.034), (0.034, 0.966), (0.966, 1))):
                    mesh.face(cloth, [prev[k], prev[k + 1], q[k + 1], q[k]], [(a, last), (b, last), (b, t), (a, t)])
            prev, last = q, t
        mesh.box(c["silver"], (x, 0.374, 0.312), (0.45, 0.048, 0.43), 0.017, 1)
        mesh.box(c["arm"], (x, 0.404, 0.311), (0.433, 0.037, 0.426), 0.009, 1)
        # A bent metal edge follows each side around to the seat nose.
        xx = x + aisle * 0.222
        mesh.pipe(
            c["silver"],
            [(xx, 0.374, 0.498), (xx, 0.374, 0.159), (xx, 0.391, 0.098), (xx, 0.441, 0.066), (xx, 0.646, 0.033)],
            0.016,
            5,
        )
    # Centre dip and the low handle across the two backs.
    mesh.pipe(c["rail"], [(0.127 * cos(t), 1.042 + 0.094 * sin(t), -0.034) for t in np.linspace(0, pi, 8)], 0.0155, 6)
    if pole:
        mesh.pipe(
            c["steel"],
            [(0.420, 0.926, -0.023), (0.454, 0.941, -0.027), (0.472, 0.978, -0.027), (0.472, 1.034, -0.027)],
            0.0205,
        )
        mesh.pipe(
            c["rail"],
            [
                (0.472, 1.03, -0.027),
                (0.472, 1.346, -0.027),
                (0.452, 1.505, -0.027),
                (0.395, 1.647, -0.027),
                (0.280, 1.822, -0.027),
                (0.233, 1.916, -0.027),
                (0.211, 2.014, -0.027),
                (0.211, 2.083, -0.027),
            ],
            0.017,
        )
        mesh.pipe(c["silver"], [(0.211, 2.081, -0.027), (0.211, 2.439, -0.027)], 0.016)
        mesh.pipe(c["steel"], [(0.211, 2.419, -0.027), (0.211, 2.441, -0.027)], 0.027, 8)
    else:
        mesh.pipe(
            c["rail"],
            [
                (0.414, 0.912, 0.007),
                (0.456, 0.953, -0.005),
                (0.476, 1.029, -0.018),
                (0.471, 1.106, -0.025),
                (0.442, 1.153, -0.033),
                (0.395, 1.180, -0.039),
                (0.341, 1.166, -0.041),
                (0.304, 1.129, -0.042),
                (0.285, 1.084, -0.042),
            ],
            0.019,
        )
    return mesh


def flip_seat(c, folded, priority=False):
    """Longitudinal seat. Local +Z points out from the sidewall."""
    mesh = Mesh("saloon")
    cloth = c["priority" if priority else "moquette"]
    mesh.box(c["shell"], (0, 0.516, 0.041), (0.414, 0.421, 0.075), 0.034, 2, front=cloth)
    mesh.box(c["silver"], (0, 0.375, 0.074), (0.419, 0.066, 0.108), 0.009, 1)
    if folded:
        mesh.box(c["seat"], (0, 0.524, 0.120), (0.393, 0.353, 0.067), 0.035, 2, front=cloth)
        mesh.box(c["silver"], (0, 0.499, 0.170), (0.400, 0.390, 0.041), 0.026, 2, front=c["shell_back"])
        mesh.pipe(c["panel"], [(-0.211, 0.361, 0.138), (0.211, 0.361, 0.138)], 0.041, 8)
    else:
        mesh.box(c["panel"], (0, 0.359, 0.252), (0.422, 0.043, 0.458), 0.012, 1)
        mesh.box(cloth, (0, 0.407, 0.264), (0.410, 0.067, 0.430), 0.023, 2)
    return mesh


def seating(mesh, c, kind):
    """Return a count from placed seats, including stowed positions."""
    count = Counter()
    tc, accessible = kind == "tc", kind in ("tc", "dmp")
    doors = (-8.4, -1.05, 6.30) if tc else (-7.35, 0, 7.35)
    pairs = {(pri, pole): pair(c, pri, pole) for pri in (False, True) for pole in (False, True)}
    tips = {(fold, pri): flip_seat(c, fold, pri) for fold in (False, True) for pri in (False, True)}
    mesh.group = "saloon"

    def transverse(s, z, facing, priority, pole, foot, locker=False):
        mesh.place(pairs[priority, pole], (s * 0.949, FLOOR, z), scale(X, -s), Y, scale(Z, facing))
        count["transverse"] += 2
        if foot:
            if not locker:
                # The end pair rests on a single pressed steel pedestal.
                x = s * 0.806
                mesh.box(c["steel"], (x, 1.348, z + 0.214 * facing), (0.235, 0.350, 0.063), 0.014, 2)
                mesh.box(c["anodised"], (x, 1.179, z + 0.214 * facing), (0.254, 0.018, 0.074), 0.009, 2)
                mesh.box(c["silver"], (s * 0.949, 1.494, z + 0.214 * facing), (0.802, 0.059, 0.065))
            else:
                # Electrical locker below the first full pair against a screen.
                mesh.box(c["steel"], (s * 0.950, 1.348, z + 0.205 * facing), (0.858, 0.356, 0.392), 0.022, 2)
                mesh.box(c["tealgrey"], (s * 0.950, 1.350, z + 0.009 * facing), (0.799, 0.284, 0.012), 0.009, 1)
                mesh.box(c["rubber"], (s * 0.950, 1.443, z - 0.003 * facing), (0.121, 0.046, 0.022), 0.009, 1)
                mesh.box(c["chrome"], (s * 0.950, 1.433, z - 0.015 * facing), (0.092, 0.009, 0.010))
                mesh.box(c["silver"], (s * 0.646, 1.255, z - 0.001 * facing), (0.113, 0.044, 0.013))
        else:
            # Cantilever the centre pairs from the body side, with a dropped
            # bracket visible under the cushion at the aisle.
            mesh.box(c["steel"], (s * 1.393, 1.435, z + 0.244 * facing), (0.093, 0.181, 0.271), 0.013)
            mesh.box(c["anodised"], (s * 0.980, 1.506, z + 0.225 * facing), (0.854, 0.043, 0.088), 0.009)
            mesh.pipe(
                c["steel"], [(s * 1.366, 1.394, z + 0.225 * facing), (s * 1.092, 1.494, z + 0.225 * facing)], 0.021
            )

    def bench(s, centre, states, priority=(), x=1.425):
        length = 0.431 * len(states)
        mesh.box(c["wall"], (s * (x + 0.003), 1.626, centre), (0.027, 0.436, length - 0.023))
        if any(states):
            mesh.box(c["shadow"], (s * (x - 0.064), 1.425, centre), (0.155, 0.196, length))
        for i, up in enumerate(states):
            z = centre + (i - (len(states) - 1) / 2) * 0.431
            mesh.place(tips[up, i in priority], (s * x, FLOOR, z), scale(Z, s), Y, scale(X, -s))
            count["tip_up" if up else "longitudinal"] += 1
        if not any(states):
            mesh.box(c["wall"], (s * (x - 0.225), 1.404, centre), (0.45, 0.184, length))
            mesh.box(c["steel"], (s * (x - 0.205), 1.251, centre), (0.401, 0.158, length - 0.035))

    for side in (-1, 1):
        for bay in (0, 1):
            left, right = doors[bay : bay + 2]
            if bay == 1 and accessible:
                # Two rows face the wheelchair space. The remainder of the
                # bay consists of six individual stowed seats on each wall.
                transverse(side, left + 1.001, 1, False, True, True, side < 0)
                transverse(side, left + 1.944, 1, True, False, False)
                bench(side, right - 2.245, [True] * 6)
            else:
                # Stagger the facing bays across the aisle. In each full bay
                # the walk-through shows a short bank of two pairs opposite
                # a long bank of five, with the orange aisle seats at the door.
                nleft = 2 if side < 0 else 5
                for start, number, facing in ((left, nleft, 1), (right, 7 - nleft, -1)):
                    for i in range(number):
                        locker = i == 0 and number == 2 and start == doors[1]
                        transverse(
                            side,
                            start + (1.011 + 0.751 * i) * facing,
                            facing,
                            i == 0 or (number == 5 and i == 1),
                            i % 2 == 0,
                            i == 0,
                            locker,
                        )
        if tc:
            bench(side, -10.56, [side > 0] * 6)
            bench(side, 8.567, [True])
        elif kind == "dmp":
            bench(side, 9.415, [side < 0] * 6)
            bench(side, -9.36, [side > 0] * 3 + [False, False], (3, 4) if side > 0 else ())
        else:
            bench(side, -9.412, [side < 0] * 6)
            n = 5 if kind == "dt" else 6
            bench(side, 9.428, [False, False] + [side < 0] * (n - 2), (0, 1) if side < 0 else ())
    assert sum(count.values()) == CAPACITY[kind], (kind, count)
    print(f"{kind:3} {sum(count.values())} seats {dict(count)}")
    return count
