"""Alstom bogies, underfloor cabinets, couplers and the two horn trumpets."""

from itertools import pairwise

from hcmt.mesh import Mesh, Y, Z, scale
from metro.geometry import circle, lathe
from metro.running import coupling_head, wheel

from .stock import FLOOR as F
from .stock import STOCK


def sideframe(m, c, s):
    # Section through the outside web of the Alstom bogie. Drop the bolster
    # below the axle top, then sweep back up over the pairs of rubber springs.
    # Each station is (distance from pivot, bottom edge, top edge).
    half = [
        (0.337, 0.291, 0.541),
        (0.431, 0.301, 0.563),
        (0.479, 0.333, 0.589),
        (0.564, 0.501, 0.664),
        (0.612, 0.553, 0.722),
        (0.679, 0.579, 0.781),
        (0.779, 0.595, 0.824),
        (0.871, 0.612, 0.823),
        (1.052, 0.653, 0.807),
        (1.205, 0.662, 0.807),
        (1.382, 0.653, 0.796),
        (1.479, 0.649, 0.769),
        (1.516, 0.661, 0.728),
        (1.521, 0.677, 0.709),
    ]
    web = [(-z, a, b) for z, a, b in reversed(half)] + half
    right = scale(Z, -s)
    for (u, a, b), (v, h, k) in pairwise(web):
        for x, out in ((0.872, False), (1.094, True)):
            m.face(
                c["box" if out else "under"],
                [(s * x, y, z) for z, y in ((u, a), (v, h), (v, k), (u, b))],
                reverse=(s > 0) == out,
            )
        for i, j, top in ((a, h, False), (b, k, True)):
            m.face(
                c["shock" if top else "carbon"],
                [(s * x, y, z) for x, z, y in ((0.872, u, i), (0.872, v, j), (1.094, v, j), (1.094, u, i))],
                reverse=(s > 0) != top,
            )
    # Continuous fillet weld and a narrow return lip around the casting.
    for edge, offset in ((1, 0.014), (2, -0.015)):
        m.pipe(c["strut"], [(s * 1.095, p[edge] + offset, p[0]) for p in web], 0.011, 5, False)
    for d in (-1, 1):
        m.panel(c["under"], (s * 0.983, 0.693, d * 1.521), 0.222, 0.032, (d, 0, 0))
        for u, y in ((0.309, 0.422), (0.541, 0.469), (0.633, 0.631), (1.344, 0.797)):
            m.pipe(c["under"], [(s * 1.079, y, u * d), (s * 1.117, y, u * d)], 0.058, 9)
            m.pipe(c["strut"], [(s * 1.113, y, u * d), (s * 1.147, y, u * d)], 0.037, 6)
            circle(m, c["bar"], (s * 1.148, y, u * d), 0.021, right, n=7)
    m.panel(c["running"], (s * 1.096, 0.392, 0.071), 0.142, 0.055, right)
    m.panel(c["bar"], (s * 1.096, 0.46, 0.071), 0.102, 0.031, right)

    # Secondary air bag, levelling valve and its linkage to the car floor.
    x = s * 0.809
    m.pipe(c["carbon"], [(x, 0.508, 0), (x, 0.984, 0)], 0.266, 12)
    for y, r, col in (
        (0.582, 0.309, "axle"),
        (0.616, 0.272, "under"),
        (0.883, 0.273, "under"),
        (0.944, 0.306, "strut"),
    ):
        m.pipe(c[col], [(x, y - 0.021, 0), (x, y + 0.021, 0)], r, 13)
    lathe(
        m,
        c["graphite"],
        (x, 0, 0),
        [(0.62, 0.263), (0.662, 0.328), (0.726, 0.355), (0.801, 0.352), (0.859, 0.314), (0.888, 0.257)],
        Y,
        Z,
        14,
    )
    m.box(c["axle"], (s * 1.097, 0.949, 0.581), (0.162, 0.108, 0.25), 0.017)
    m.pipe(c["strut"], [(s * 1.129, 0.643, 0.644), (s * 1.138, 0.466, 0.541)], 0.039, 6)
    m.pipe(c["bar"], [(s * 1.149, 0.457, 0.545), (s * 1.158, 0.935, 0.541)], 0.012, 6)
    m.pipe(
        c["carbon"],
        [
            (s * 1.105, 0.931, 0.682),
            (s * 1.121, 0.952, 0.754),
            (s * 1.121, 0.944, 1.323),
            (s * 1.221, 0.868, 1.461),
            (s * 1.221, 0.742, 1.461),
        ],
        0.016,
        5,
    )
    m.pipe(c["under"], [(s * 1.112, 0.36, -0.259), (s * 1.167, 0.86, -0.312)], 0.056, 8)
    m.pipe(c["axle"], [(s * 1.148, 0.702, -0.295), (s * 1.174, 0.959, -0.322)], 0.037, 7)
    m.box(c["blacksteel"], (s * 1.156, 0.898, -0.322), (0.145, 0.119, 0.159), 0.019)


def axlebox(m, c, s, d, z):
    # Cast axlebox carrier, rubber chevrons, axle end cover and speed probe.
    x = s * 1.003
    right = scale(Z, -s)
    m.box(c["box"], (x, 0.235, z), (0.808, 0.132, 0.229), 0.029, right=right)
    m.panel(c["builder"], (s * 1.119, 0.232, z), 0.286, 0.079, right)
    m.box(c["under"], (x, 0.32, z), (0.285, 0.156, 0.217), 0.024, right=right)
    for j in (-1, 1):
        t = z + j * 0.27
        m.pipe(c["carbon"], [(x, 0.289, t), (x, 0.534, t)], 0.106, 9)
        for y, r, col in ((0.35, 0.123, "under"), (0.449, 0.131, "blacksteel"), (0.497, 0.135, "axle")):
            m.pipe(c[col], [(x, y - 0.023, t), (x, y + 0.023, t)], r, 9)
        m.pipe(c["box"], [(x, 0.508, t), (x, 0.674 if j == d else 0.628, t)], 0.088, 8)
        m.panel(c["bar"], (s * 1.132, 0.435, t), 0.088, 0.033, right)
    m.box(c["blacksteel"], (s * 1.09, 0.649, z), (0.144, 0.152, 0.101), 0.027, right=right)
    m.pipe(c["strut"], [(s * 1.138, 0.65, z), (s * 1.157, 0.65, z)], 0.031, 6)
    t = z + 0.151 * d
    m.box(c["strut"], (s * 1.136, 0.436, t - 0.049 * d), (0.145, 0.051, 0.096), 0.014, right=right)
    m.pipe(c["axle"], [(s * 1.136, 0.438, t), (s * 1.136, 0.782, t)], 0.053, 8)
    m.pipe(c["blacksteel"], [(s * 1.136, 0.613, t), (s * 1.136, 0.777, t)], 0.062, 8)
    m.panel(c["bar"], (s * 1.2, 0.694, t), 0.076, 0.058, right)
    m.pipe(
        c["strut"],
        [
            (s * 1.151, 0.367, z - 0.108 * d),
            (s * 1.159, 0.322, z - 0.177 * d),
            (s * 1.158, 0.309, z - 0.284 * d),
            (s * 1.143, 0.325, z - 0.359 * d),
            (s * 1.14, 0.393, z - 0.41 * d),
            (s * 1.129, 0.469, z - 0.424 * d),
            (s * 1.098, 0.494, z - 0.38 * d),
        ],
        0.009,
        5,
    )
    m.pipe(
        c["under"],
        [
            (s * 1.074, 0.649, z + 0.307 * d),
            (s * 1.161, 0.517, z + 0.466 * d),
            (s * 1.174, 0.419, z + 0.566 * d),
            (s * 1.165, 0.401, z + 0.649 * d),
            (s * 1.157, 0.451, z + 0.736 * d),
            (s * 1.11, 0.832, z + 0.767 * d),
            (s * 0.96, 0.963, z + 0.811 * d),
        ],
        0.015,
        5,
    )


def bogie(c, powered):
    m = Mesh("bogie")
    # Match the conicity and flange profile of the rest of the MTR fleet.
    for d in (-1, 1):
        z = d * STOCK.wheelbase / 2
        m.pipe(c["under"], [(-1.055, 0.43, z), (1.055, 0.43, z)], 0.098, 12)
        if powered:
            m.pipe(c["box"], [(-0.523, 0.421, z - d * 0.346), (0.523, 0.421, z - d * 0.346)], 0.255, 12)
            m.box(c["beam"], (d * 0.403, 0.436, z - d * 0.125), (0.218, 0.342, 0.577), 0.059)
            for i in range(3):
                x = d * (0.359 - i * 0.057)
                m.pipe(c["under"], [(x - 0.015, 0.421, z - d * 0.346), (x + 0.015, 0.421, z - d * 0.346)], 0.27, 10)
        m.box(c["under"], (0, 0.593, z + 0.467 * d), (1.89, 0.122, 0.128))
        for s in (-1, 1):
            wheel(m, c, STOCK, s, z, powered)
            axlebox(m, c, s, d, z)
    for s in (-1, 1):
        sideframe(m, c, s)
    m.box(c["under"], (0, 0.421, 0), (1.91, 0.243, 0.599), 0.051)
    m.pipe(c["blacksteel"], [(0, 0.512, 0), (0, F - 0.137, 0)], 0.287, 9)
    return m


def coupling(m, c, car):
    """Scharfenberg head and drawgear shown in place of the blue fairing.

    Match the other Metro fleets' .783 m centreline. The projecting cone
    enters the opposing socket, with the machined faces at the car boundary.
    """
    m.group = "recess"
    front = car.length / 2
    y = 0.783
    m.box(c["ebony"], (0, 0.939, 11.356), (1.823, 1.182, 0.281), 0.054)
    m.box(c["blacksteel"], (0, 1.328, 11.489), (1.632, 0.214, 0.106), 0.032)
    m.box(c["under"], (0, 0.503, 11.567), (1.42, 0.157, 0.39), 0.043)
    m.box(c["graphite"], (0, y, 11.539), (0.662, 0.517, 0.206), 0.056)
    # The head and shaft are on a shared axis between the two car pivots.
    # Run the inner cylinder back into the housing for telescopic travel.
    m.group = "coupler"
    m.pipe(c["blacksteel"], [(0, y, 11.243), (0, y, 12.197)], 0.149, 14)
    for pos, key in ((11.677, "strut"), (11.866, "carbon"), (11.988, "box")):
        m.pipe(c[key], [(0, y, pos), (0, y, pos + 0.047)], 0.171, 14)
    m.box(c["box"], (0, y, front - 0.341), (0.431, 0.311, 0.293), 0.064)
    m.box(c["olive"], (0, y, front - 0.231), (0.514, 0.306, 0.239), 0.042)
    coupling_head(m, {**c, "axle": c["olive"], "box": c["olive"], "strut": c["bar"]}, front, y)
    # Fill the 0.5 mm casting relief at each mating face. One inset seal
    # per guide side leaves the opposing alignment socket unobstructed.
    for direction in (-1, 1):
        m.box(c["graphite"], (-0.133, y + 0.144 * direction, front), (0.26, 0.031, 0.003))
        m.box(c["graphite"], (-0.133 + 0.122 * direction, y, front), (0.016, 0.257, 0.003))
    m.box(c["axle"], (0, y + 0.263, front - 0.222), (0.113, 0.273, 0.086), 0.009)
    m.box(c["strut"], (0, y + 0.419, front - 0.238), (0.151, 0.063, 0.097), 0.016)
    m.pipe(c["beam"], [(0, y - 0.143, front - 0.085), (0, y - 0.198, front - 0.085)], 0.041, 8)
    m.pipe(
        c["polish"],
        [(0, y - 0.193, front - 0.085), (0.05, y - 0.224, front - 0.076), (0.212, y - 0.363, front - 0.065)],
        0.021,
        8,
    )
    for s in (-1, 1):
        right = scale(Z, -s)
        # Cover latches, retracted guide rails and the anticlimber plates.
        m.group = "recess"
        for pos, h in ((12.073, 0.36), (12.142, 1.011), (12.139, 1.085), (12.003, 1.422)):
            m.box(c["strut"], (s * (0.824 if h < 1.2 else 0.704), h, pos), (0.186, 0.037, 0.163))
            m.box(c["bar"], (s * (0.758 if h < 1.2 else 0.646), h + 0.011, pos + 0.034), (0.029, 0.062, 0.073))
        for h in (0.932, 1.005, 1.078, 1.151):
            m.box(c["blacksteel"], (s * 0.581, h, 11.751), (0.422, 0.036, 0.451), 0.008)
        for x in (0.172, 0.422, 0.671):
            circle(m, c["black"], (s * x, 1.332, 11.546), 0.031, n=9)
        m.group = "coupler"
        for pos in (11.979, 12.144, 12.298):
            m.pipe(c["strut"], [(s * 0.199, y, pos), (s * 0.275, y, pos)], 0.054, 10)
            circle(m, c["bar"], (s * 0.277, y, pos), 0.032, right, n=6)
        for k in (-1, 1):
            m.pipe(
                c["strut"],
                [(s * 0.253, y + k * 0.117, front - 0.066), (s * 0.278, y + k * 0.117, front - 0.066)],
                0.024,
                7,
            )
            circle(m, c["bar"], (s * 0.28, y + k * 0.117, front - 0.066), 0.014, right, n=6)
        m.box(c["axle"], (s * 0.244, 0.914, front - 0.226), (0.087, 0.161, 0.096), 0.02)
        m.pipe(
            c["rubber"],
            [
                (s * 0.604, 1.064, 11.54),
                (s * 0.642, 0.834, 11.714),
                (s * 0.638, 0.55, 11.898),
                (s * 0.53, 0.452, 12.017),
                (s * 0.379, 0.499, 12.133),
                (s * 0.269, 0.699, 12.188),
            ],
            0.028,
            7,
        )
        m.pipe(
            c["carbon"],
            [
                (s * 0.497, 1.249, 11.507),
                (s * 0.566, 1.189, 11.789),
                (s * 0.562, 0.998, 11.967),
                (s * 0.472, 0.962, 12.063),
                (s * 0.236, 0.96, 12.208),
            ],
            0.022,
            7,
        )


def horn(m, c, s):
    # Separate long and short bell underneath the front cab step.
    y = 0.457
    z = 10.039
    x = s * 1.237
    m.box(c["axle"], (x, 0.725, z), (0.117, 0.529, 0.145), 0.017)
    m.box(c["strut"], (x, y, z), (0.121, 0.156, 0.167), 0.016)
    length = 0.404 if s > 0 else 0.318
    o = (x, y, z)
    lathe(
        m,
        c["blacksteel"],
        o,
        [
            (0.073, 0.041),
            (length - 0.158, 0.046),
            (length - 0.078, 0.058),
            (length - 0.025, 0.081),
            (length, 0.112),
            (length, 0.1),
            (length - 0.021, 0.073),
            (length - 0.091, 0.038),
        ],
        Z,
        Y,
        14,
    )
    circle(m, c["ebony"], (x, y, z + length - 0.088), 0.047, n=14)
    m.pipe(
        c["under"],
        [(x, 0.399, z), (x, 0.307, z + 0.059), (s * 1.102, 0.308, z + 0.105), (s * 0.967, 0.886, z + 0.129)],
        0.017,
        6,
    )
    m.panel(c["valves"], (s * 1.409, 1.072, z), 0.406, 0.064, scale(Z, -s))


def underbody(m, c, car):
    m.group = "shell"
    a, b = car.rear, car.front
    m.box(c["under"], (0, 1.057, (a + b) / 2), (2.658, 0.146, b - a))
    for s in (-1, 1):
        if car.cab:
            horn(m, c, s)
        for x in (0.225, 0.378, 0.524):
            m.pipe(c["graphite"], [(s * x, 0.957, a), (s * x, 0.957, b)], 0.039, 6)
        for z in car.pivots:
            for d in (-1, 1):
                t = z + d * 1.582
                m.box(c["blacksteel"], (s * 1.21, 0.983, t), (0.183, 0.071, 0.258))
                m.box(c["bar"], (s * 1.298, 0.948, t), (0.149, 0.045, 0.222))
                m.panel(c["polish"], (s * 1.425, 1.104, t), 0.256, 0.067, scale(Z, -s))
        cabinets = (
            (-4.68, 1.73, 0.489),
            (-2.862, 1.581, 0.511),
            (-1.402, 0.996, 0.454),
            (0.627, 2.562, 0.536),
            (2.816, 1.213, 0.462),
            (4.653, 1.994, 0.512),
        )
        for j, (z, width, h) in enumerate(cabinets):
            z += car.doors[1]
            x = 1.133 - (0.127 if (j == 0 or j == 5) else 0)
            if (j == 0 and s == 1) or (j == 4 and car.pantograph) or (j == 2 and s < 0):
                m.pipe(
                    c["blacksteel"],
                    [(s * 0.709, 0.731, z - width * 0.47), (s * 0.709, 0.731, z + width * 0.47)],
                    0.2,
                    13,
                )
                for d in (-1, 1):
                    t = z + d * width * 0.287
                    m.pipe(c["strut"], [(s * 0.709, 0.731, t - 0.026), (s * 0.709, 0.731, t + 0.026)], 0.217, 13)
                continue
            y = 0.974 - h / 2
            m.box(c["strut"], (s * (x - 0.439), y, z), (0.878, h, width), 0.019)
            count = 3 if width > 2.1 else 2 if width > 1.36 else 1
            for k in range(count):
                t = z + width * ((k + 0.5) / count - 0.5)
                tech = (j + k + (s < 0)) % 5
                m.box(c["joint"], (s * (x + 0.014), y, t), (0.037, h - 0.045, width / count - 0.031))
                m.panel(
                    c["grate" if tech == 1 else "steel_leaf" if tech < 4 else "intake"],
                    (s * (x + 0.034), y, t),
                    width / count - 0.058,
                    h - 0.065,
                    scale(Z, -s),
                )
                for dx in (-1, 1):
                    m.box(
                        c["under"],
                        (s * (x + 0.043), y + 0.039, t + dx * (width / count / 2 - 0.049)),
                        (0.026, 0.09, 0.034),
                    )
                if not k and j % 2:
                    m.panel(c["cover"], (s * (x + 0.038), y, t + 0.19), 0.105, 0.096, scale(Z, -s))
        if s > 0 and car.cab:
            continue
        z = s * car.length / 2
        m.box(c["under"], (0, 0.791, z - s * 0.576), (0.473, 0.344, 0.227), 0.047)
        m.group = car.links[s]
        m.box(c["beam"], (0, 0.772, z - s * 0.328), (0.309, 0.232, 0.649), 0.047)
        m.box(c["under"], (0, 0.76, z - s * 0.075), (0.4, 0.33, 0.149), 0.037)
        for d in (-1, 1):
            m.pipe(
                c["graphite"],
                [
                    (0.771 * d, 0.994, z - 0.47 * s),
                    (0.646 * d, 0.557, z - 0.327 * s),
                    (0.495 * d, 0.424, z - 0.164 * s),
                    (0.4 * d, 0.418, z - 0.058 * s),
                    (0.4 * d, 0.418, z),
                ],
                0.034,
                7,
                False,
            )
            m.pipe(c["strut"], [(0.4 * d, 0.418, z - 0.043 * s), (0.4 * d, 0.418, z - 0.004 * s)], 0.046, 8)
        m.group = "shell"
