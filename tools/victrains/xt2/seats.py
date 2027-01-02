"""Seat plan in carriage space. Fixed facing bays, 2+2 rows, longitudinal
benches and sprung tip-ups have separate geometry and mounting details.
"""

from dataclasses import dataclass
from itertools import pairwise

from hcmt.mesh import Mesh, X, Y, Z, scale, unit
from metro.geometry import handrail

from .stock import FLOOR as F
from .stock import PITCH


@dataclass(frozen=True)
class Place:
    x: float
    z: float
    facing: int
    priority: bool
    kind: str
    aisle: bool = False


def layout(car):
    def row(z, direction, priority=()):
        for s in (-1, 1):
            for i, x in enumerate((0.652, 1.103)):
                yield Place(x * s, z, direction, i == 0 and s in priority, "row", not i)

    # The two opposed banks meet across a wider knee space beneath the window.
    for bay in range(2 if car.code == "m" else 1):
        start = car.doors[bay]
        for j, offset in enumerate((1.445, 2.215, 2.985, 3.755, 4.635, 5.405, 6.175)):
            # The DTP plan has three different priority patterns. In the
            # driving motor the single extra aisle seat is on the driver's left.
            amber = (-1, 1) if j in (0, 6) else ()
            if j == 1 and car.accessible:
                amber = (-1, 1)
            if j == 5 and car.accessible:
                amber = (1,) if car.cab else (-1, 1)
            yield from row(start + offset, 1 if j < 4 else -1, amber)

    if car.accessible:
        n = car.accessible * 3
        for s in (-1, 1):
            for j in range(n):
                yield Place(s * 1.221, bay_start(car) + (j + 0.5) * 0.448, -s, False, "fold")
        if car.pantograph:
            # The smaller ramp cupboard and two accessible positions per side
            # leave a short transverse bank facing the handrail partition.
            for j, z in enumerate((1.39, 2.111, 3.005)):
                yield from row(z, 1 if j == 2 else -1, (-1, 1) if j < 2 else ())
    for e in (-1, 1):
        if e > 0 and car.cab:
            continue
        if car.cab or (car.pantograph and e > 0):
            # The end window has three pairs on each side, one pair facing back.
            for i, z in enumerate((1.455, 2.452, 3.211)):
                priority = ((-1, 1), (-1, 1) if car.cab else (1,), ())[i]
                yield from row(car.doors[1] + e * (PITCH + z), e if not i else -e, priority)
        else:
            # Bike bay opposite a five-seat fixed bench, amber nearest the door.
            for i in range(5):
                z = e * (PITCH + 1.372 + 0.462 * i)
                yield Place(-e * 1.222, z, e, False, "bike")
                yield Place(e * 1.103, z, -e, i < 2, "bench")


def bay_start(car):
    return car.doors[1] + (1.19 if car.cab else 3.279)


def transverse(c, p, index):
    """One seat, looking towards +Z. Shape the lumbar, head and waterfall nose
    as continuous strips with piping and a separate hard back shell.
    """
    m = Mesh("saloon")
    mat = c[("priority" if p.priority else "cloth") + str(index)]
    # Y, Z, half breadth, position in the fabric repeat.
    section = [
        (0.39, 0.233, 0.185, 0.00),
        (0.427, 0.243, 0.204, 0.022),
        (0.459, 0.199, 0.212, 0.056),
        (0.464, 0.122, 0.214, 0.106),
        (0.447, -0.138, 0.214, 0.279),
        (0.466, -0.164, 0.21, 0.302),
        (0.574, -0.167, 0.209, 0.376),
        (0.713, -0.203, 0.204, 0.486),
        (0.831, -0.248, 0.20, 0.585),
        (1.066, -0.266, 0.191, 0.787),
        (1.16, -0.277, 0.181, 0.854),
        (1.191, -0.294, 0.161, 0.881),
        (1.2, -0.323, 0.14, 0.899),
        (1.19, -0.35, 0.139, 0.913),
        (1.168, -0.371, 0.162, 0.928),
        (1.132, -0.377, 0.174, 0.959),
        (1.097, -0.373, 0.172, 0.986),
    ]

    def edge(s, y, z, w, v):
        if v < 0.303 and y <= 0.466:
            return s * (w - 0.009), y - 0.057, z - 0.031
        # Carry the foam to the hard shell even at the lumbar curve.
        # Leave a rounded cap above the frame.
        return (
            s * (w - 0.009),
            y - 0.022,
            min(z - 0.015, -0.269 - 0.158 * (y - 0.744)) if z > -0.31 else -0.337,
        )

    for a, b in pairwise(section):
        y, z, w, v = a
        h, t, r, k = b
        m.face(mat, [(-w, y, z), (w, y, z), (r, h, t), (-r, h, t)], [(0, v), (1, v), (1, k), (0, k)])
        for s in (-1, 1):
            q = [(s * w, y, z), edge(s, *a), edge(s, *b), (s * r, h, t)]
            m.face(mat, q, [(0.09, v), (0, v), (0, k), (0.09, k)], reverse=s < 0)
    m.box(c["moulding"], (0, 0.378, -0.003), (0.401, 0.085, 0.423), 0.031, 1)
    up = unit((0, 1, -0.158))
    m.box(c["moulding"], (0, 0.744, -0.287), (0.415, 0.803, 0.077), 0.065, 2, back=c["seatback0"], up=up)
    m.panel(c["graphite"], (0, 0.742, -0.329), 0.345, 0.665, scale(X, -1), up, 0.043, 2)
    m.panel(c["moulding"], (0, 0.742, -0.332), 0.333, 0.649, scale(X, -1), up, 0.039, 2)
    m.box(c["blacksteel"], (0, 0.725, -0.328), (0.337, 0.031, 0.016), 0.013, 1)
    if p.priority:
        m.panel(c["priority_tag"], (0, 0.994, -0.377), 0.211, 0.089, scale(X, -1), up)
    if p.aisle:
        s = -p.facing if p.x > 0 else p.facing
        # Grab across the backs and curved wrap-around handhold on the aisle side.
        handrail(
            m,
            c["grab"],
            [
                (s * x, y, z - 0.019)
                for x, y, z in (
                    (0.133, 1.068, -0.342),
                    (0.159, 1.082, -0.384),
                    (0.196, 1.075, -0.401),
                    (0.221, 1.036, -0.396),
                    (0.225, 0.951, -0.379),
                    (0.218, 0.869, -0.357),
                    (0.183, 0.856, -0.312),
                )
            ],
            0.021,
            7,
        )
        handrail(
            m,
            c["grab"],
            [
                (s * x, 1.066, z - 0.019)
                for x, z in ((-0.146, -0.333), (-0.164, -0.37), (-0.312, -0.37), (-0.335, -0.335))
            ],
            0.016,
            7,
        )
        m.panel(c["coolwhite"], (0, 0.339, 0.211), 0.305, 0.027)
    return m


def longitudinal(m, c, p, k):
    fold = p.kind != "bench"
    s = -p.facing
    right = scale(Z, s)

    def block(tile, x, y, w, h, l, r=0.021, front=None):
        m.box(c[tile], (x * s, F + y, p.z), (w, h, l), r, 1, front=front, right=right)

    mat = c[("bench_priority" if p.priority else "bench_blue") + str(k)]
    if fold:
        block("graphite", 1.302, 0.592, 0.423, 0.481, 0.051)
        block("ebony", 1.252, 0.611, 0.427, 0.505, 0.068, 0.049, mat)
        block("graphite", 1.188, 0.556, 0.418, 0.427, 0.072, 0.044)
        block("moulding", 1.147, 0.552, 0.344, 0.354, 0.013)
        block("coolwhite", 1.138, 0.447, 0.23, 0.027, 0.005, 0)
        block("black", 1.224, 0.314, 0.353, 0.055, 0.07)
    else:
        block("graphite", 1.292, 0.673, 0.447, 0.584, 0.062)
        block("moulding", 1.264, 0.691, 0.445, 0.55, 0.081, 0.052, mat)
        block("blacksteel", 1.071, 0.372, 0.444, 0.105, 0.425)
        m.box(
            c["moulding"],
            (s * 1.066, F + 0.431, p.z),
            (0.448, 0.415, 0.061),
            0.031,
            1,
            front=mat,
            right=right,
            up=scale(X, s),
        )
        block("moulding", 0.856, 0.414, 0.445, 0.068, 0.023, 0.02, mat)


def build(m, c, car):
    m.group = "saloon"
    places = list(layout(car))
    assert len(places) == car.seats, (car.code, len(places))
    for i, p in enumerate(places):
        if p.kind != "row":
            longitudinal(m, c, p, i % 2)
            continue
        chair = transverse(c, p, i % 2)
        m.place(chair, (p.x, F, p.z), scale(X, p.facing), Y, scale(Z, p.facing))
        if not p.aisle:
            continue
        # The seat frame cantilevers from the wall, leaving the floor clear.
        s = 1 if p.x > 0 else -1
        m.box(c["blacksteel"], (s * 0.944, F + 0.328, p.z), (0.803, 0.075, 0.128))
        for d in (-1, 1):
            z = p.z + d * 0.122
            m.pipe(c["under"], [(s * 1.334, F + 0.139, z), (s * 0.841, F + 0.297, z)], 0.031, 5)
            m.box(c["graphite"], (s * 1.324, F + 0.151, z), (0.049, 0.102, 0.104))
    return places
