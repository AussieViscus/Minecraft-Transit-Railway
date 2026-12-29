"""Crown sections, ventilation plant and raised collectors for the suburban sets."""

from itertools import pairwise

from hcmt.mesh import Z, lerp, scale

from .geometry import circle


def arch(v):
    a = v.half_width
    h = v.crown
    if v.c:
        profile = [
            (0, h),
            (0.376, h - 0.013),
            (0.774, h - 0.041),
            (1.034, h - 0.082),
            (1.241, h - 0.132),
            (a - 0.123, h - 0.203),
            (a - 0.049, h - 0.274),
            (a - 0.009, h - 0.372),
            (a, v.eave),
        ]
    elif v.s:
        profile = [
            (0, h),
            (0.469, h - 0.015),
            (0.844, h - 0.048),
            (1.134, h - 0.097),
            (a - 0.178, h - 0.157),
            (a - 0.071, h - 0.204),
            (a - 0.018, h - 0.28),
            (a, v.eave),
        ]
    else:
        profile = [
            (0, h),
            (0.542, h - 0.009),
            (0.989, h - 0.044),
            (1.237, h - 0.083),
            (a - 0.158, h - 0.122),
            (a - 0.064, h - 0.195),
            (a - 0.022, h - 0.266),
            (a, v.eave),
        ]
    return [(-x, y) for x, y in profile[:0:-1]] + profile


def roof_section(m, c, car):
    v = car.stock
    profile = arch(v)
    m.group = "shell"
    for (x, y), (u, h) in pairwise(profile):
        x0 = abs((x + u) / 2)
        color = "roof_ribs"
        if v.c:
            color = "flute" if x0 > v.half_width - 0.119 else "roof_ribs"
        elif x0 > v.half_width - (0.175 if v.s else 0.256):
            color = "faceblue" if x0 > v.half_width - 0.036 else "band"
        elif x0 > v.half_width - (0.322 if v.s else 0.481):
            color = "top" if v.x else "polish"
        ring = [(x, y, car.rear), (x, y, car.front), (u, h, car.front), (u, h, car.rear)]
        m.face(
            c[color],
            ring,
            [(0.5 + xx / (2 * v.half_width), (zz - car.rear) / (car.front - car.rear)) for xx, yy, zz in ring],
        )
    for s in (-1, 1):
        x = v.half_width - (0.012 if v.c else 0.018)
        t = v.eave + 0.063 if v.c else v.eave + 0.007
        m.pipe(c["lip" if v.c else "sky"], [(s * x, t, car.rear - 0.004), (s * x, t, car.front + 0.004)], 0.025, 7)
        x = 1.035 if v.s else 1.124
        y = lerp(x, profile)
        for k in (-1, 1):
            m.pipe(
                c["strut"],
                [
                    (s * (x + k * 0.036), y + 0.014, car.rear + 0.136),
                    (s * (x + k * 0.036), y + 0.014, car.front - 0.136),
                ],
                0.014,
                5,
            )
        for z in range(-10, 11, 2):
            m.box(c["box"], (s * x, y + 0.029, z), (0.139, 0.027, 0.055))
            if v.c:
                m.box(c["lip"], (s * (v.half_width - 0.127), v.eave + 0.271, z), (0.049, 0.036, 0.111))
    if car.cab:
        if not v.s:
            m.box(c["charcoal"], (0, v.crown + 0.021, car.front - 0.484), (0.694, 0.066, 0.619), 0.025)
            m.box(c["lip"], (0, v.crown + 0.086, car.front - 0.484), (0.556, 0.074, 0.368), 0.028)
            m.pipe(
                c["under"], [(0.153, v.crown + 0.102, car.front - 0.574), (0.172, 4.358, car.front - 0.711)], 0.018, 6
            )
        else:
            m.box(c["lip"], (0, v.crown + 0.038, car.front - 0.49), (1.255, 0.093, 0.432), 0.04)
            m.box(c["box"], (0, v.crown + 0.105, car.front - 0.49), (0.938, 0.107, 0.36), 0.037)


def ac(m, c, v, z, length):
    """Bent sheet cover. Siemens grilles wrap down the flanks and over the lid."""
    a = 0.96 if v.s else 0.997 if v.c else 0.922
    base = v.crown - 0.042
    peak = v.crown + (0.302 if v.s else 0.244 if v.c else 0.307)
    l = length / 2
    m.box(c["box"], (0, base - 0.016, z), (a * 2 - 0.037, 0.115, length - 0.064))
    m.box(c["bluegrey" if v.x else "strut"], (0, base + 0.054, z), (a * 2, 0.092, length - 0.016))
    profile = [
        (-a, base + 0.078),
        (-a + 0.022, peak - 0.131),
        (-a + 0.214, peak - 0.043),
        (-a + 0.361, peak - 0.014),
        (0, peak),
        (a - 0.361, peak - 0.014),
        (a - 0.214, peak - 0.043),
        (a - 0.022, peak - 0.131),
        (a, base + 0.078),
    ]
    for i, ((x, y), (u, h)) in enumerate(pairwise(profile)):
        for t1, t2 in pairwise([-1.0, -0.87, -0.36, 0.0, 0.36, 0.87, 1.0]):
            grill = v.s and i in [1, 2, 5, 6] and 0.35 < abs(t1 + t2) / 2 < 0.87
            mat = "mesh" if grill else ("steel" if i in [0, 7] else "unit_lid" if i in (3, 4) else "bar")
            m.face(c[mat], [(x, y, z + l * t1), (x, y, z + l * t2), (u, h, z + l * t2), (u, h, z + l * t1)])
    for factor in [-0.873, -0.357, 0.357, 0.873]:
        m.pipe(c["shadow"], [(x, y + 0.005, z + l * factor) for x, y in profile[1:-1]], 0.012, 4, False)
    for d in (-1, 1):
        m.face(c["lip"], [(x, y, z + d * l) for x, y in profile], reverse=d > 0)
        for q in (-1, 1):
            m.panel(
                c["ac_vent"], (d * (a + 0.005), base + 0.054, z + q * l * 0.514), 0.825 * l, 0.071, right=scale(Z, -d)
            )
        if not v.s:
            for q in (-1, 1):
                cx = 0.438 * d
                cy = lerp(cx, profile)
                centre = (cx, cy + 0.023, z + q * 0.562 * l)
                if v.c:
                    m.panel(c["intake"], centre, 0.617, 0.525 * l, up=scale(Z, -1))
                else:
                    m.pipe(c["lip"], [(cx, cy - 0.014, centre[2]), (cx, cy + 0.018, centre[2])], 0.347, 16)
                    circle(m, c["condenser"], centre, 0.337, up=scale(Z, -1), n=20)
    m.panel(c["mesh"], (0, peak + 0.006, z), 1.15, length * 0.176, up=scale(Z, -1))


# Preserve the existing collector z and the HCMT wire datum. The knuckle
# folds towards opposite ends on the Siemens and Alstom cars.
CONTACT_Y = 5.009483


def pan(m, c, v):
    z = -8.131 if v.s else -8.316 if v.c else -8.200
    d = -1 if v.s else 1
    y = v.crown
    top = CONTACT_Y
    joint = z + d * 2.066
    for k in (-1, 1):
        x = 0.458 * k
        for t in (z - d * 0.456, z + d * 0.966):
            m.pipe(c["insulator"], [(x, y - 0.039, t), (x, y + 0.195, t)], 0.063, 8)
            for h in (0.027, 0.082, 0.135):
                m.pipe(c["dirt"], [(x, y + h, t), (x, y + h + 0.021, t)], 0.113, 8)
        m.box(c["beam"], (x, y + 0.216, z + d * 0.364), (0.086, 0.099, 1.857))
        m.pipe(
            c["under"],
            [
                (x, y + 0.246, z + d * 0.985),
                (k * 0.366, y + 0.245, z + d * 1.125),
                (k * 0.287, y + 0.437, z + d * 0.519),
            ],
            0.041,
            7,
        )
        m.pipe(c["beam"], [(k * 0.205, y + 0.329, z - d * 0.431), (k * 0.263, top - 0.682, joint)], 0.057, 8)
        m.pipe(c["box"], [(k * 0.263, top - 0.682, joint), (k * 0.333, top - 0.146, z)], 0.036, 8)
        m.pipe(c["axle"], [(k * 0.247, y + 0.317, z + d * 0.347), (k * 0.301, top - 0.373, z + d * 1.08)], 0.019, 6)
        m.pipe(
            c["box"],
            [(k * 0.348, top - 0.081, z - 0.256), (k * 0.332, top - 0.15, z), (k * 0.348, top - 0.081, z + 0.256)],
            0.021,
            6,
        )
        # Two carbon strips, curved horns and a shallow yoke.
        t = z + k * 0.214
        m.box(c["rubber"], (0, top - 0.029, t), (0.946, 0.058, 0.055))
        m.pipe(
            c["axle"],
            [
                (-0.831, top - 0.278, t),
                (-0.74, top - 0.156, t),
                (-0.573, top - 0.083, t),
                (0.573, top - 0.083, t),
                (0.740, top - 0.156, t),
                (0.831, top - 0.278, t),
            ],
            0.024,
            6,
        )
        m.box(c["under"], (0, y + 0.223, z + k * 0.61 + d * 0.212), (0.995, 0.076, 0.115))
    m.pipe(c["under"], [(-0.531, y + 0.315, z - d * 0.431), (0.531, y + 0.315, z - d * 0.431)], 0.093, 10)
    m.pipe(c["beam"], [(-0.359, top - 0.682, joint), (0.359, top - 0.682, joint)], 0.078, 9)
    m.pipe(c["under"], [(-0.398, top - 0.149, z), (0.398, top - 0.149, z)], 0.038, 7)
    m.pipe(
        c["wire"],
        [
            (0.985, y - 0.081, -10.41),
            (0.98, y + 0.083, -10.416),
            (0.996, y + 0.085, z + d * 0.923),
            (0.462, y + 0.218, z + d * 0.873),
        ],
        0.018,
        6,
    )


def plant(m, c, car):
    v = car.stock
    roof_section(m, c, car)
    if v.s:
        locations = (-3.988, 6.661) if car.cab else (-6.456, 6.456)
        length = 3.487
    elif v.x:
        locations = (-5.321, 4.956) if car.cab else (-3.152, 5.11)
        length = 3.626
    else:
        locations = (-3.008, 5.53) if car.cab else (-5.004, 5.004)
        length = 4.495
    for z in locations:
        ac(m, c, v, z, length)
    if car.pantograph:
        pan(m, c, v)
    if v.c:
        for z in (-10.48, 9.084):
            m.box(c["lip"], (0, v.crown + 0.048, z), (1.389, 0.152, 1.051), 0.042)
            m.panel(c["intake"], (0, v.crown + 0.127, z), 1.145, 0.931, up=scale(Z, -1))
