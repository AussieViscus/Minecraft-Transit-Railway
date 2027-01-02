"""Bodysides, cab access, glazed exterior-hung passenger doors and thresholds."""

from hcmt.mesh import Mesh, X, Y, Z, scale
from metro.body import door_group
from metro.geometry import aperture, circle, handrail

from .paint import livery_uv
from .stock import DOOR, STOCK
from .stock import FLOOR as F
from .stock import LINING as IN

OUT = 1.431
HEAD = F + STOCK.door_height
SILL = F - 0.014
LED_Y = 3.389


def side(m, mat, s, x, a, b, low, high, inside=False, wrapped=False):
    corners = [(s * x, y, z) for z, y in ((b, low), (a, low), (a, high), (b, high))]
    uv = [livery_uv(z, y) for _, y, z in corners] if wrapped else None
    m.face(mat, corners, uv, reverse=(s < 0) != inside)


def wall(m, c, car, s, a, b, low, high):
    m.group = "shell"
    side(m, c[car.code], s, OUT, a, b, low, high, wrapped=True)
    m.group = "lining"
    side(m, c["warmwall"], s, IN, a, b, low, high, True)


def window(m, c, car, s, z, width, kind):
    crew = kind == "crew"
    cab = kind != "saloon"
    cy = 2.495 if crew else 2.62 if cab else 2.50
    height = 1.05 if crew else 0.645 if cab else 1.083
    r = 0.076 if cab else 0.125
    outside = OUT + (0.008 if crew else 0)

    def frame(u, v, t):
        return s * (outside + t), cy + v, z - s * u

    aperture(
        m,
        c,
        frame,
        (-width / 2, SILL - cy, width / 2, HEAD - cy),
        (width - 0.075, height),
        r,
        c[car.code],
        c["panel" if cab else "warmwall"],
        depth=outside - IN,
        pane="pilot_side" if cab else "outside",
        inside="pilot_inside" if cab else "inside",
        uv=lambda u, v: livery_uv(z - s * u, cy + v),
        bead=0.051 if cab else 0.045,
    )
    if not crew:
        return
    # Door lines, hinges, stainless grab bars and retractable step.
    m.group = "shell"
    for sign in (-1, 1):
        p = z + sign * (width / 2 - 0.008)
        m.box(c["rubber"], (s * OUT, (SILL + HEAD) / 2, p), (0.028, HEAD - SILL, 0.02))
        t = p + sign * 0.073
        handrail(
            m,
            c["silver"],
            [(s * x, y, t) for x, y in ((OUT, 1.32), (1.481, 1.364), (1.481, 2.658), (OUT, 2.701))],
            0.015,
            8,
        )
        for y in (1.339, 2.691):
            m.box(c["rail_edge"], (s * 1.455, y, t), (0.053, 0.105, 0.052))
        for y in (1.33, 3.075):
            m.box(c["blueedge"], (s * 1.452, y, p), (0.041, 0.084, 0.126), 0.009)
        m.group = "lining"
        m.box(c["lip"], (s * (IN - 0.01), 2.19, p), (0.023, 2.045, 0.023))
        m.group = "shell"
    for y in (1.886, 2.706):
        m.box(c["anodised"], (s * 1.449, y, z + 0.202), (0.024, 0.134, 0.068), 0.008)
        m.box(c["black"], (s * 1.466, y, z + 0.202), (0.015, 0.094, 0.041))
    m.panel(c["firstaid"], (s * 1.44, 2.875, z + 0.372), 0.154, 0.154, right=scale(Z, -s))
    m.box(c["rail_edge"], (s * 1.238, 1.128, z), (0.396, 0.043, 0.748))
    for e in (-1, 1):
        m.box(c["anodised"], (s * 1.263, 0.804, z + e * 0.31), (0.052, 0.612, 0.041))
    for y in (0.52, 0.819):
        m.box(c["axle"], (s * 1.264, y, z), (0.246, 0.041, 0.665))
        m.box(c["yellow"], (s * 1.391, y, z), (0.016, 0.039, 0.65))
    m.group = "lining"
    m.box(c["rubber"], (s * 1.337, 3.126, z), (0.054, 0.059, 0.61), 0.012)
    m.box(c["silver"], (s * 1.328, 1.871, z + 0.176), (0.077, 0.036, 0.166))
    m.panel(c["warning"], (s * 1.351, 1.74, z), 0.356, 0.081, scale(Z, s))


def passenger_leaf(m, c, s, i, z, d):
    name = door_group(s, i, d)
    out, dep = 1.499, 0.046
    w = DOOR / 2 - 0.004
    mid = z + d * DOOR / 4
    cy = 2.512
    low, high = F + 0.009, HEAD - 0.012

    def frame(u, v, t):
        return s * (out + t), cy + v, mid - u * s

    def uv(u, v):
        return 0.5 + u / w, (cy + v - low) / (high - low)

    aperture(
        m,
        c,
        frame,
        (-w / 2, low - cy, w / 2, high - cy),
        (0.488, 1.069),
        0.105,
        c["door_skin"],
        c["liner"],
        depth=dep,
        reveal=0.014,
        bead=0.03,
        outer_group=name,
        inner_group="in_" + name,
        glass_group="glass_" + name,
        uv=uv,
        uv_inner=uv,
    )
    m.group = name
    for zz in (mid - d * (w / 2 - 0.006), mid + d * (w / 2 - 0.006)):
        m.box(c["rubber"], (s * (out - dep / 2), (low + high) / 2, zz), (dep + 0.002, high - low, 0.018))
    m.box(c["rail_edge"], (s * (out - dep / 2), low + 0.013, mid), (dep + 0.003, 0.029, w))
    m.box(c["seal"], (s * (out - dep / 2), high - 0.009, mid), (dep + 0.002, 0.018, w))
    right = scale(Z, -s)
    m.panel(c["yellow"], (s * (out + 0.001), (low + high) / 2, z + d * 0.041), 0.046, high - low - 0.018, right)
    m.panel(c["yellow"], (s * (out + 0.001), high - 0.038, mid), w - 0.012, 0.042, right)
    back = out - dep
    m.group = "in_" + name
    m.panel(c["coolwhite"], (s * (back - 0.001), F + 0.621, z + d * 0.049), 0.056, 1.21, scale(Z, s))
    m.panel(c["leafstripe"], (s * (back - 0.002), F + 1.144, z + d * 0.049), 0.056, 0.216, scale(Z, s))
    m.panel(c["leafwarning"], (s * (back - 0.003), 2.735, z + d * 0.111), 0.127, 0.235, scale(Z, s))
    m.panel(c["steel"], (s * (back - 0.002), F + 0.653, z + d * 0.124), 0.054, 0.114, scale(Z, s))
    m.panel(c["graphite"], (s * (back - 0.003), F + 0.656, z + d * 0.124), 0.031, 0.083, scale(Z, s), r=0.009)
    if s * d > 0:
        for x, side, group in ((out, s, name), (back, -s, "in_" + name)):
            m.group = group
            right = scale(Z, -side)
            for j, (colour, radius) in enumerate(
                (("black", 0.068), ("yellow", 0.064), ("silver", 0.041), ("openicon", 0.035))
            ):
                circle(
                    m, c[colour], (s * x + side * (0.002 + j * 0.001), F + 0.931, z + d * 0.122), radius, right, n=14
                )
        m.group = "in_" + name
        m.panel(c["opendoor"], (s * (back - 0.003), F + 0.945, z + d * 0.336), 0.196, 0.113, scale(Z, s))


def portal(m, c, car, s, i, z):
    m.group = "shell"
    m.box(c["rail_edge"], (s * 1.391, F - 0.034, z), (0.203, 0.066, DOOR + 0.072))
    m.box(c["lemon"], (s * 1.375, F + 0.001, z), (0.06, 0.006, DOOR))
    m.box(c["black"], (s * 1.47, HEAD - 0.007, z), (0.058, 0.014, DOOR + 0.04))
    m.box(c["yellow"], (s * 1.493, HEAD + 0.015, z), (0.015, 0.03, DOOR + 0.024))
    m.group = "lining"
    for d in (-1, 1):
        t = z + d * (DOOR / 2 + 0.054)
        m.box(c["seal"], (s * 1.386, 2.184, t - 0.008 * d), (0.134, 2.081, 0.121))
        m.box(c["grey"], (s * 1.297, 2.181, t + d * 0.067), (0.163, 2.038, 0.211), 0.037)
        m.box(c["lip"], (s * 1.295, 1.437, t + d * 0.069), (0.177, 0.51, 0.214), 0.038)
        handrail(
            m,
            c["grab"],
            [
                (s * x, F + y, t + d * 0.033)
                for x, y in (
                    (1.232, 0.378),
                    (1.154, 0.406),
                    (1.138, 0.447),
                    (1.138, 1.783),
                    (1.157, 1.821),
                    (1.223, 1.854),
                )
            ],
            0.017,
            7,
        )
        if s * d < 0:
            p = t + d * 0.098
            m.panel(c["helppoint"], (s * 1.213, 2.971, p), 0.115, 0.211, scale(Z, s))
            m.box(c["red"], (s * 1.207, 2.643, p), (0.031, 0.419, 0.135), 0.009, 1)
            m.panel(c["trip"], (s * 1.19, 2.643, p), 0.131, 0.415, scale(Z, s))
            m.box(c["rim"], (s * 1.18, 2.647, p - 0.014 * d), (0.023, 0.124, 0.046), 0.009)
            m.panel(c["helpbutton"], (s * 1.212, 2.277, p), 0.124, 0.292, scale(Z, s))
            for x, mat, r in ((1.208, "yellow", 0.042), (1.203, "silver", 0.032), (1.196, "red", 0.025)):
                circle(m, c[mat], (s * x, 2.247, p), r, scale(Z, s), n=14)
    m.box(c["warmwall"], (s * 1.311, 3.326, z), (0.226, 0.204, DOOR + 0.37), 0.025)
    m.panel(c["exit"], (s * 1.143, 3.174, z), 0.173, 0.108, scale(Z, s))
    m.panel(c["door" + str(1 + 2 * i + int(s > 0))], (s * 1.142, 3.175, z - s * 0.183), 0.138, 0.054, scale(Z, s))
    m.box(c["rubber"], (s * 1.279, 3.221, z), (0.06, 0.009, 0.206), 0.004)


def sides(m, c, car):
    moving = Mesh()
    for s in (-1, 1):
        openings = [(z, w + 0.075, "saloon") for z, w in car.windows]
        openings.extend((z, DOOR, "door") for z in car.doors)
        if car.cab:
            openings.extend(((9.562, 0.69, "crew"), (10.36, 0.46, "lookout")))
        a = car.rear
        for z, w, k in sorted(openings):
            b = z - w / 2
            assert b > a, (a, z, w)
            wall(m, c, car, s, a, b, SILL, HEAD)
            if k == "door":
                i = car.doors.index(z)
                portal(m, c, car, s, i, z)
                for d in (-1, 1):
                    passenger_leaf(moving, c, s, i, z, d)
            else:
                window(m, c, car, s, z, w, k)
            a = z + w / 2
        wall(m, c, car, s, a, car.front, SILL, HEAD)
        m.group = "shell"
        # Canted skirt, door runner and overhanging blue roof fairing.
        for (x, y), (x2, y2) in (
            ((1.329, 0.989), (1.424, 1.093)),
            ((1.424, 1.093), (OUT, SILL)),
            ((OUT, HEAD), (1.499, HEAD + 0.012)),
            ((1.499, HEAD + 0.012), (1.499, 3.547)),
        ):
            q = [
                (s * u, h, t)
                for u, h, t in ((x, y, car.front), (x, y, car.rear), (x2, y2, car.rear), (x2, y2, car.front))
            ]
            m.face(c[car.code], q, [livery_uv(t, h) for _, h, t in q], reverse=s < 0)
        m.box(c["lip"], (s * 1.298, 0.993, (car.front + car.rear) / 2), (0.116, 0.057, car.front - car.rear))
        if car.cab:
            m.group = "lining"
            m.box(
                c["panel"],
                (s * 1.39, (HEAD + 3.53) / 2, (car.salon + car.front) / 2),
                (0.076, 3.53 - HEAD, car.front - car.salon),
            )
            m.group = "shell"
        for t in [car.rear + 0.644, car.front - (1.129 if car.cab else 0.644)]:
            # Side surveillance camera bracket and domed lens.
            m.box(c["blueedge"], (s * 1.516, 3.342, t), (0.067, 0.113, 0.167), 0.014)
            m.box(c["frame"], (s * 1.561, 3.34, t), (0.068, 0.086, 0.143), 0.016)
            m.pipe(c["ebony"], [(s * 1.555, 3.339, t - 0.061), (s * 1.555, 3.339, t + 0.076)], 0.055, 10)
            circle(m, c["bluegrey"], (s * 1.596, 3.338, t), 0.024, scale(Z, -s), n=10)
            for sign in (-1, 1):
                circle(m, c["tint"], (s * 1.565, 3.34, t + sign * 0.077), 0.036, scale(X, sign), n=10)
        if car.cab:
            m.box(c["warmwall"], (s * 1.527, 3.34, 9.777), (0.072, 0.078, 0.101), 0.021)
            m.panel(c["blueedge"], (s * 1.504, 3.34, 10.32), 0.584, 0.263, scale(Z, -s), r=0.018)
        for t in car.doors:
            m.box(c["blacksteel"], (s * 1.499, 3.294, t - 0.56), (0.014, 0.038, 0.216))
        m.panel(c["matrix"], (s * 1.502, LED_Y, car.side_pid), 1.19, 0.213, scale(Z, -s), r=0.023)
        m.panel(c["operator"], (s * 1.434, 1.545, car.doors[1] - 1.671), 0.559, 0.072, scale(Z, -s))
        for num in car.numbers:
            m.group = "number_" + num
            m.panel(c[num], (s * 1.508, 3.345, 10.32 if car.cab else -10.57), 0.562, 0.201, scale(Z, -s))
        if car.accessible:
            m.group = "shell"
            m.panel(c["space"], (s * 1.502, 3.395, car.doors[2]), 0.164, 0.18, scale(Z, -s))
    for (group, tile), faces in moving.faces.items():
        m.faces[group, tile].extend(faces)
    # MTR tests animated OBJ bounds before the per-instance rotation.
    reverse = Mesh()
    reverse.place(moving, (0, 0, 0), scale(X, -1), Y, scale(Z, -1))
    for (group, tile), faces in reverse.faces.items():
        m.faces["reverse_" + group, tile].extend(faces)
