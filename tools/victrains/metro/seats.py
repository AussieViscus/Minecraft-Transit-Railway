"""Modelled seating, including the folded seats in the accessible areas.

Rows are specified at the seat back, on the car floor. Each instance uses the
same right-handed local axes, so the cloth always runs up the backrest and the
top handle is on the aisle edge of a transverse pair.
"""

import itertools
from dataclasses import dataclass

from hcmt.mesh import Mesh, X, Y, Z, point, scale

from .body import depth
from .geometry import circle, handrail


@dataclass(frozen=True)
class Row:
    x: float
    z: float
    dx: int
    dz: int
    count: int
    pitch: float
    priority: bool = False
    folded: bool = False
    fixed: bool = False

    @property
    def forward(self):
        return self.dx, 0, self.dz

    @property
    def right(self):
        return self.dz, 0, -self.dx

    def centre(self, i):
        return point((self.x, 0, self.z), self.right, self.pitch * (i - (self.count - 1) / 2), self.forward, 0)


def layout(car):
    v = car.stock
    wall = v.half_width - depth(v)
    rows = []

    def transverse(z, d, priority=False, small=False, side=0):
        for s in (side,) if side else (-1, 1):
            # Keep the offset three-plus-two aisle wide enough for the .60 block player.
            pitch = 0.411 if v.c else 0.458 if v.x else 0.454
            n = 3 if v.c and s == 1 and not small else 2
            rows.append(Row(s * (wall - 0.026 - n * pitch / 2), z, 0, d, n, pitch, priority))

    def side_seats(z, n, folded=False, side=0, priority=True, pitch=0.441):
        for s in (side,) if side else (-1, 1):
            rows.append(Row(s * (wall - 0.078), z, -s, 0, n, pitch, priority, folded, True))

    if v.s:
        # Five rows at the gangway. Nine rows through the centre on a motor,
        # ten on the intermediate carriage. Tip-up banks meet at the cab wall.
        for side in (-1,) if car.cab else (-1, 1):
            for i, (z, d) in enumerate(((11.326, 1), (10.431, 1), (8.925, -1), (8.708, 1), (7.168, -1))):
                transverse(side * z, -side * d, i == 4)
        middle = [
            (-4.291, 1),
            (-3.411, 1),
            (-1.858, -1),
            (-1.645, 1),
            (-0.105, -1),
            (0.105, 1),
            (1.645, -1),
            (1.858, 1),
            (3.411, -1),
        ]
        if not car.cab:
            middle.append((4.291, -1))
        for i, (z, d) in enumerate(middle):
            transverse(z, d, i == 0 or i == len(middle) - 1)
        if car.cab:
            side_seats(7.994, 4, True, pitch=0.456)
            for s in (-1, 1):
                rows.append(Row(s * 0.874, v.cab_wall - 0.216, 0, -1, 2, 0.428, True, True, True))
    elif v.c:
        for side in (-1,) if car.cab else (-1, 1):
            for i, (z, d) in enumerate(((11.338, 1), (10.42, 1), (8.887, -1))):
                transverse(side * z, -side * d, False, i == 0)
        # Bench pairs next to the cab-end doorway face the wheelchair bays.
        for d in (-1, 1):
            near = car.cab and d == 1
            for i, (z, face) in enumerate(((1.237, 1), (2.801, -1), (3.015, 1), (4.578, -1))):
                transverse(d * z, d * face, i == 0)
            if near:
                side_seats(5.892, 3, True, side=-1, pitch=0.456)
                side_seats(6.115, 2, True, side=1, pitch=0.456)
                side_seats(9.362, 1, True)
            else:
                transverse(d * 5.606, -d, True)
    else:
        # Longitudinal benches flank each entrance. The two short banks beside
        # the driver's door leave the expanded wheelchair spaces clear.
        for side in (-1,) if car.cab else (-1, 1):
            end = car.doors[0 if side < 0 else -1] + side * 1.285
            side_seats(end, 2, priority=False, pitch=0.421)
        for i, (first, second) in enumerate(zip(car.doors, car.doors[1:])):
            low = first + v.door_width / 2
            high = second - v.door_width / 2
            side_seats(low + 0.601, 2)
            if i == 1 and car.cab:
                for s in (-1, 1):
                    # One bank starts with a single row, the other with a pair.
                    a = [(1.305, 1), (2.661, -1), (2.85, 1), (4.198, -1), (4.391, 1), (5.741, -1)]
                    b = [(1.307, 1), (2.131, 1), (3.542, -1), (3.74, 1), (5.158, -1)]
                    for z, d in a if s > 0 else b:
                        transverse(low + z, d, side=s)
                side_seats(10.264, 1, priority=False)
            else:
                side_seats(high - 0.601, 2)
                # The extra seat row at the outer end follows the window bays.
                for z, d in ((1.305, 1), (2.131, 1), (3.541, -1), (3.738, 1), (5.153, -1), (5.35, 1), (6.678, -1)):
                    transverse(low + z if not i else high - z, d if not i else -d)
    total = sum(r.count for r in rows)
    assert total == v.seats[0 if car.cab else 1], (car, total)
    return rows


def chair(c, v, pitch, priority, folded, index, aisle, along):
    m = Mesh("saloon")
    shell = "moulding"
    cloth = ("priority" if priority else "cloth") + str(index % 2)
    # Cross-sections from base to crown. Each stores height, front edge, rear
    # edge and corner radius. The rolled profile avoids a boxy cushion seam.
    half = pitch * 0.5 - 0.006
    top = 0.955 if v.s else 0.981 if v.c else 1.004
    lift = 0.867 if folded else top
    rows = [
        (0.424, 0.087, -0.009, 0.019),
        (0.501, 0.133, 0.008, 0.008),
        (0.59, 0.126, 0.009, 0),
        (0.793, 0.074, -0.02, 0),
        (lift - 0.039, 0.045, -0.038, 0.009),
        (lift - 0.008, 0.037, -0.035, 0.028),
        (lift, 0.023, -0.018, 0.051),
    ]
    if folded:
        rows = [
            (0.371, 0.053, -0.023, 0.012),
            (0.721, 0.068, -0.023, 0),
            (0.909, 0.054, -0.037, 0),
            (0.944, 0.042, -0.031, 0.022),
            (0.956, 0.017, -0.011, 0.049),
        ]
        lift = 0.956
    # The shell flares out at the hips. Top and bottom corners are radiused
    # in projection. Back and upholstery have independent UVs.
    for i, (r0, r1) in enumerate(itertools.pairwise(rows)):
        for sign in (-1, 1):
            coords = [
                (sign * (half - k), y, z)
                for (y, a, b, k), front in ((r0, False), (r0, True), (r1, True), (r1, False))
                for z in [a if front else b]
            ]
            m.face(c[shell], coords, reverse=sign > 0)
        for front in (False, True):

            def pts(r, sign, front=front):
                y, z, b, k = r
                return (sign * (half - k), y, z if front else b)

            corners = [pts(r0, -1), pts(r0, 1), pts(r1, 1), pts(r1, -1)]
            uv = [(0.5 + x / (2 * half), (y - rows[0][0]) / (lift - rows[0][0])) for x, y, z in corners]
            if not front:
                m.face(c["seatback" + str(index % 2)], corners, uv, reverse=True)
            else:
                inner = [(x * 0.948, y, z + 0.002) for x, y, z in corners]
                m.face(c[cloth], inner, uv)
                for t in (0, 1):
                    m.face(c[shell], [corners[t], inner[t], inner[3 - t], corners[3 - t]], reverse=t == 1)
                if i == len(rows) - 2:
                    m.face(c[shell], [corners[2], inner[2], inner[3], corners[3]])
    for r in (rows[0], rows[-1]):
        y, z, b, k = r
        a = half - k
        m.face(c[shell], [(-a, y, z), (a, y, z), (a, y, b), (-a, y, b)], reverse=r == rows[0])
    if folded:
        if v.s:
            m.box(c["fold"], (0, 0.595, 0.123), (pitch - 0.022, 0.421, 0.086), 0.044)
            m.box(c["jamb"], (0, 0.602, 0.176), (pitch - 0.039, 0.399, 0.034), 0.038)
        else:
            m.box(c["seatback0"], (0, 0.598, 0.126), (pitch - 0.018, 0.396, 0.078), 0.039)
            m.box(c["cab"], (0, 0.604, 0.177), (pitch - 0.039, 0.363, 0.031), 0.041)
        m.box(c["shadow"], (0, 0.392, 0.132), (pitch - 0.081, 0.052, 0.071), 0.011)
        if index == 0:
            m.panel(c["access"], (0, 0.748, 0.196), 0.184, 0.079)
    else:
        # Separate waterfall cushion, inset wool, contrasting rim and lower pan.
        m.box(c[shell], (0, 0.402, 0.239), (pitch - 0.013, 0.468, 0.061), 0.041, 2, right=X, up=scale(Z, -1))
        m.box(c[cloth], (0, 0.444, 0.241), (pitch - 0.035, 0.452, 0.063), 0.043, 2, right=X, up=scale(Z, -1))
        if not along:
            if v.s:
                for d in (-1, 1):
                    m.pipe(
                        c["jamb"],
                        [
                            (d * (half - 0.003), 0.443, 0.451),
                            (d * (half - 0.003), 0.434, 0.125),
                            (d * (half - 0.007), 0.473, 0.076),
                            (d * (half - 0.013), 0.632, 0.042),
                        ],
                        0.013,
                        5,
                        False,
                    )
            if v.c or v.s or aisle:
                p = 0.057 if v.s else 0.07
                loc = 0 if not v.x else (half - 0.073) * aisle
                if v.x:
                    path = [
                        (loc - aisle * 0.051, lift - 0.006, 0.016),
                        (loc - aisle * 0.021, lift + p, 0.006),
                        (loc + aisle * 0.086, lift + p, 0.006),
                        (loc + aisle * 0.104, lift + 0.052, 0.005),
                        (loc + aisle * 0.118, lift - 0.123, 0.014),
                    ]
                elif v.c:
                    path = [
                        (-0.116, lift - 0.016, 0),
                        (-0.086, lift + 0.036, 0.004),
                        (-0.058, lift + 0.055, 0.004),
                        (0.062, lift + 0.055, 0.004),
                        (0.089, lift + 0.036, 0.004),
                        (0.107, lift - 0.014, 0),
                    ]
                else:
                    path = [
                        (-0.147, lift - 0.017, 0.008),
                        (-0.134, lift + 0.037, 0.008),
                        (-0.097, lift + 0.052, 0.004),
                        (0.096, lift + 0.052, 0.004),
                        (0.131, lift + 0.036, 0.008),
                        (0.151, lift - 0.024, 0.012),
                    ]
                handrail(m, c["grab"], path, 0.019 if v.c else 0.018)
        elif v.x:
            m.box(c["grab"], (0, lift + 0.009, 0.011), (0.26, 0.024, 0.046), 0.01)
    return m


def fit(m, c, car, rows):
    v = car.stock
    cache = {}
    f = v.floor
    m.group = "saloon"
    for j, r in enumerate(rows):
        for i in range(r.count):
            cx, _, cz = r.centre(i)
            aisle = 0
            if not r.dx and abs(cx) < abs(r.x):
                aisle = -r.dz if cx > 0 else r.dz
            key = (r.pitch, r.priority, r.folded, (i + j) % 2, aisle, r.fixed)
            if key not in cache:
                cache[key] = chair(c, v, *key)
            m.place(cache[key], (cx, f, cz), r.right, Y, r.forward)

        def at(x, y, z, r=r):
            return point((r.x, f + y, r.z), r.right, x, r.forward, z)

        width = r.pitch * r.count
        if r.folded:
            m.box(
                c["jamb" if v.s else "shadow"],
                at(0, 0.198, 0.052),
                (width - 0.012, 0.364, 0.192),
                0.021,
                right=r.right,
            )
            for d in (-1, 1):
                circle(m, c["seal"], at(d * (width / 2 - 0.057), 0.292, 0.151), 0.011, r.right, n=6)
        elif r.fixed:
            m.box(c["arm"], at(0, 0.193, 0.135), (width - 0.121, 0.386, 0.274), 0.032, right=r.right)
        else:
            m.box(
                c["steel" if v.s else "blacksteel"],
                at(0, 0.358, 0.19),
                (width - 0.065, 0.056, 0.197),
                0.012,
                right=r.right,
            )
            if v.x and j % 6 < 2:
                m.box(c["arm"], at(0, 0.172, 0.222), (width - 0.128, 0.344, 0.338), 0.021, right=r.right)
            else:
                for k in [-0.096, 0.096] if v.s else [0]:
                    m.pipe(
                        c["arm" if not v.s else "anodised"],
                        [at(k, 0.017, 0.215), at(k, 0.349, 0.185)],
                        0.045 if v.s else 0.063,
                        7,
                    )
                    m.box(c["anodised"], at(k, 0.014, 0.215), (0.11, 0.028, 0.218), 0.009, right=r.right)
    m.group = "saloon"
