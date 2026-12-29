"""Side sheets, glazing, open pockets, crew entrances and powered passenger doors."""

from itertools import pairwise

from hcmt.mesh import Mesh, X, Y, Z, scale

from .geometry import aperture, circle
from .materials import paint_tile


def depth(v):
    return 0.110 if v.s else 0.144


def side_rect(m, tile, s, x, a, b, low, high, inside=False, skin=False):
    if b - a < 0.00001 or high - low < 0.00001:
        return
    coords = [(a, low), (b, low), (b, high), (a, high)]
    uv = [paint_tile(tile, z, y) for z, y in coords] if skin else None
    m.face(tile, [(s * x, y, z) for z, y in coords], uv, reverse=(s == 1) != inside)


def wall(m, c, v, skin, s, a, b, low, high):
    m.group = "shell"
    side_rect(m, skin, s, v.half_width, a, b, low, high, skin=True)
    m.group = "lining"
    side_rect(m, c["side_in"], s, v.half_width - depth(v), a, b, low, high, True)


def fixed_window(m, c, car, skin, s, centre, width, crew=False):
    v = car.stock
    x = v.half_width
    low, high = (2.014, 3.067) if v.x else (1.961, 2.965) if v.c else (2.02, 3.026)
    if crew:
        low, high = (2.04, 3.069) if v.s else (1.975, 2.811) if v.c else (2.032, 3.142)
    cy = (low + high) / 2
    radius = min(0.147 if v.s else 0.079 if v.c else 0.117, width / 4)
    half = width / 2 + 0.022

    def frame(u, h, d):
        return s * (x + d), cy + h, centre - s * u

    aperture(
        m,
        c,
        frame,
        (-half, v.floor - cy, half, v.eave - cy),
        (width, high - low),
        radius,
        skin,
        c["side_in"],
        depth=depth(v),
        pane="pilot_side" if crew else "outside",
        inside="pilot_inside" if crew else "inside",
        rail="windowrubber",
        rim="polish" if v.c else "frame",
        uv=lambda u, y: paint_tile(skin, centre - s * u, cy + y),
        uv_inner=lambda u, y: (0.5 + u / (2 * half), 1 - (v.eave - cy - y) / (v.eave - v.floor)),
    )
    if crew and v.c:
        for sign in (-1, 1):
            m.group = "shell" if sign == 1 else "lining"
            m.box(c["windowrubber"], (s * (x - 0.024 + sign * 0.009), cy, centre), (0.016, high - low - 0.056, 0.039))
    m.group = "lining"
    # Satin extrusion and inset liner.
    r = scale(Z, s)
    m.box(c["shell"], ((x - depth(v) - 0.011) * s, low - 0.021, centre), (0.044, 0.034, width + 0.024))
    if not crew and v.c:
        m.panel(c["watch"], (s * (x - 0.042), low + 0.121, centre), 0.704, 0.077, right=r)


def crew_door(m, c, car, skin, s, centre, w):
    v = car.stock
    x = v.half_width
    f = v.floor
    right = scale(Z, -s)
    h = 1.89 if v.x else 2.066 if not v.c else 2.023
    cy = f + h * 0.668

    def frame(u, y, d):
        return s * (x + d), cy + y, centre - u * s

    width = w * (0.66 if v.c else 0.562)
    aperture(
        m,
        c,
        frame,
        (-w / 2, f - cy, w / 2, f + h - cy),
        (width, 0.916 if v.c else 0.852),
        0.108,
        skin,
        c["jamb"],
        depth=depth(v),
        pane="pilot_side",
        inside="pilot_inside",
        rim="lip",
        uv=lambda u, y: paint_tile(skin, centre - s * u, cy + y),
        bead=0.031,
    )
    wall(m, c, v, skin, s, centre - w / 2, centre + w / 2, f + h, v.eave)
    m.group = "shell"
    for r, tile, x1 in [(0.025, "joint", x + 0.003), (0.011, "polish", x + 0.017)]:
        p = [
            (centre - w / 2, f + 0.004 + r * 0.25),
            (centre - w / 2, f + h - 0.058),
            (centre - w / 2 + 0.018, f + h - 0.021),
            (centre - w / 2 + 0.054, f + h),
            (centre + w / 2 - 0.054, f + h),
            (centre + w / 2 - 0.018, f + h - 0.021),
            (centre + w / 2, f + h - 0.058),
            (centre + w / 2, f + 0.004 + r * 0.25),
        ]
        m.pipe(c[tile], [(s * x1, y, z) for z, y in p], r, 5)
    m.box(c["rail_edge"], (s * x, f - 0.02, centre), (0.092, 0.047, w + 0.027))
    m.box(c["seal"], (s * (x + 0.011), f + 0.704, centre + 0.115), (0.032, 0.151, 0.181))
    m.box(c["rail_edge"], (s * (x + 0.033), f + 0.708, centre + 0.115), (0.022, 0.119, 0.147))
    m.box(c["black"], (s * (x + 0.048), f + 0.744, centre + 0.115), (0.016, 0.024, 0.112))
    if v.c:
        circle(m, c["black"], (s * (x + 0.02), f + 0.569, centre + 0.154), 0.023, right)
        m.box(c["steel"], (s * (x + 0.037), f + h + 0.022, centre), (0.12, 0.038, 0.896))
    for i in (-1, 1):
        z = centre + i * (w / 2 + 0.079)
        if i < 0 or not v.s:
            m.pipe(
                c["chrome"],
                [
                    (s * (x + 0.006), f + 0.095, z),
                    (s * (x + 0.064), f + 0.095, z),
                    (s * (x + 0.079), f + 0.13, z),
                    (s * (x + 0.079), f + 1.46, z),
                    (s * (x + 0.066), f + 1.49, z),
                    (s * (x + 0.003), f + 1.49, z),
                ],
                0.015,
            )
        m.pipe(
            c["under"],
            [(s * (x - 0.082), f - 0.095, centre + i * 0.241), (s * (x - 0.082), 0.48, centre + i * 0.241)],
            0.025,
        )
        m.group = "lining"
        m.box(c["steel"], (s * (x - depth(v) - 0.007), f + h / 2, centre + i * w / 2), (0.021, h - 0.01, 0.026))
        m.group = "shell"
    for y in (0.49, 0.761, 1.016):
        m.box(c["trunk"], (s * (x - 0.061), y, centre), (0.139, 0.045, 0.496))
        m.box(c["steel"], (s * (x + 0.010), y + 0.008, centre), (0.012, 0.022, 0.475))
    m.group = "lining"
    m.box(c["seal"], (s * (x - depth(v) - 0.006), f + 0.788, centre - 0.101), (0.039, 0.142, 0.097), 0.017)
    m.pipe(
        c["steel"],
        [
            (s * (x - depth(v) - 0.026), f + 0.79, centre - 0.101),
            (s * (x - depth(v) - 0.075), f + 0.79, centre - 0.101),
            (s * (x - depth(v) - 0.075), f + 0.79, centre + 0.046),
        ],
        0.016,
    )


def jamb(m, c, v, skin, s, centre):
    half = v.door_width / 2
    a, b = centre - half, centre + half
    x = v.half_width
    f = v.floor
    top = f + v.door_height
    inside = x - depth(v)
    wall(m, c, v, skin, s, a, b, top, v.eave)
    m.group = "shell"
    m.box(c["seal"], (s * (x - 0.053), top + 0.012, centre), (0.111, 0.028, v.door_width + 0.005))
    if v.c:
        m.box(c["lip"], (s * (x + 0.015), top + 0.075, centre), (0.084, 0.051, v.door_width + 0.15))
        m.panel(c["rail_edge"], (s * (x + 0.059), top + 0.075, centre), v.door_width + 0.15, 0.051, right=scale(Z, -s))
    for msign in (-1, 1):
        z = centre + msign * (half + 0.01)
        m.group = "shell"
        m.box(c["seal"], (s * (x - 0.011), f + v.door_height / 2, z), (0.027, v.door_height, 0.026))
        m.group = "lining"
        width = depth(v) - (0.092 if not v.s else 0.075)
        m.box(
            c["shadow"],
            (s * (inside + width / 2), f + v.door_height / 2, z),
            (width - 0.006, v.door_height - 0.004, 0.029),
        )
        m.box(c["doorseal"], (s * (inside - 0.006), f + v.door_height / 2, z), (0.017, v.door_height, 0.02))
        m.box(
            c["wall"],
            (s * (inside - 0.036), f + v.door_height / 2, z + msign * 0.059),
            (0.067, v.door_height, 0.103),
            0.024,
        )
    m.group = "lining"
    m.box(c["sill"], (s * (x - 0.072), f - 0.023, centre), (0.22, 0.044, v.door_width + 0.084))
    m.panel(c["flooredge"], (s * (x - 0.067), f + 0.001, centre), 0.20, v.door_width + 0.052, right=X, up=scale(Z, -1))
    m.box(c["lemon"], (s * (x + 0.038), f - 0.031, centre), (0.011, 0.041, v.door_width + 0.008))


def door_logo(m, c, v, s, door, x, left, right):
    # The continuous X'Trapolis vinyl is cut at the jamb and each sliding leaf.
    # Map all four pieces from the same printed sheet. Keep the word readable
    # on either side, including the car with the reversed door groups.
    lo = door - 1.486
    hi = door + 1.515
    portion = [(left, 1.327), (right, 1.327), (right, 1.911), (left, 1.911)]
    uv = [((zz - lo) / (hi - lo) if s < 0 else (hi - zz) / (hi - lo), (yy - 1.327) / 0.584) for zz, yy in portion]
    m.face(c["metro"], [(x * s, yy, zz) for zz, yy in portion], uv, reverse=s > 0)


def leaf(m, c, car, s, number, z, dir):
    """A passenger door leaf. Its centre, outside, inner face and glass move together."""
    v = car.stock
    f = v.floor
    dz = v.door_width / 2
    height = v.door_height - 0.008
    mid = z + dir * dz / 2
    w = dz - 0.004
    low = f + 0.009
    high = f + height
    out = v.half_width - (0.012 if v.s else 0.032)
    dep = 0.056 if v.s else 0.053
    inward = out - dep
    narrow = 0.538 if v.s else 0.448 if v.x else 0.429
    gh = 0.956 if v.s else 1.075 if v.x else 0.948
    cy = high - 0.199 - gh / 2
    translate = -dir * (0.036 if v.s else 0.026)
    glass_z = mid + translate

    def frame(u, y, d):
        return s * (out + d), cy + y, glass_z - u * s

    def plane_uv(u, y):
        return 0.5 + (u - translate * s) / w, (cy + y - low) / (high - low)

    name = door_group(s, number, dir)
    aperture(
        m,
        c,
        frame,
        (-w / 2 + s * translate, low - cy, w / 2 + s * translate, high - cy),
        (narrow, gh),
        0.103 if v.s else 0.078,
        c["comeng_leaf" if v.c else "blue_leaf"],
        c["jamb" if v.s else "steel_leaf"],
        outer_group=name,
        inner_group="in_" + name,
        glass_group="glass_" + name,
        rail="doorseal",
        rim="frame" if not v.s else "windowrubber",
        depth=dep,
        reveal=0.016,
        bead=0.031,
        uv=plane_uv,
        uv_inner=plane_uv,
    )
    m.group = name
    z1 = mid - dir * w / 2
    z2 = mid + dir * w / 2
    width = out - inward
    for zz in (z1, z2):
        m.box(
            c["rubber"],
            (s * (out - dep / 2), (low + high) / 2, zz + dir * 0.008 * (1 if zz == z1 else -1)),
            (width + 0.005, high - low, 0.017),
        )
    m.box(c["rail_edge"], (s * (out - dep / 2), low + 0.013, mid), (dep + 0.009, 0.029, w))
    m.box(c["rubber"], (s * (out - dep / 2), high - 0.013, mid), (dep + 0.006, 0.026, w))
    right = scale(Z, -s)
    if v.s:
        zs = z1 + dir * 0.069
        m.panel(
            c["stripe" if s * dir > 0 else "stripe_left"],
            (s * (out + 0.005), (low + high) / 2, zs),
            0.106,
            high - low - 0.036,
            right=right,
        )
    if v.s or (v.x and dir * s > 0):
        zx = z1 + dir * (0.07 if v.s else 0.093)
        yy = f + 0.972 if v.s else f + 0.868
        for d, yoff, side, layer in [(out + 0.007, 0, s, name), (inward - 0.005, 0, -s, "in_" + name)]:
            m.group = layer
            r = scale(Z, -side)
            # Use shallow buttons so the standard pocket remains clear during the slide.
            t = 1 if layer == name else -1
            circle(m, c["joint"], (s * d, yy + yoff, zx), 0.053, r, n=12)
            circle(m, c["lemon" if v.s else "chrome"], (s * (d + t * 0.002), yy + yoff, zx), 0.047, r, n=12)
            circle(m, c["button" if v.x else "steel"], (s * (d + t * 0.004), yy + yoff, zx), 0.029, r, n=12)
            if v.s:
                circle(m, c["lemon"], (s * d, yy + 0.382, zx), 0.045, r, n=12)
                circle(m, c["silver"], (s * (d + t * 0.003), yy + 0.382, zx), 0.028, r, n=12)
        m.group = "in_" + name
        m.panel(
            c["doorwarning"],
            (s * (inward - 0.006), cy - gh * 0.29, glass_z + dir * 0.036),
            0.172,
            0.103,
            right=scale(Z, s),
        )
    if car.cab and v.x and number == len(car.doors) - 1:
        m.group = name
        door_logo(m, c, v, s, z, out + 0.004, min(z1, z2) + 0.014, max(z1, z2) - 0.014)
    if v.c:
        m.group = "in_" + name
        m.panel(
            c["stripe" if s * dir < 0 else "stripe_left"],
            (s * (inward - 0.009), (low + high) / 2, z1 + dir * 0.048),
            0.062,
            high - low - 0.038,
            right=scale(Z, s),
        )
        m.group = name
        m.box(c["rubber"], (s * (out + 0.007), f + 0.847, z1 + dir * 0.068), (0.013, 0.125, 0.051))
        m.pipe(
            c["yellow"],
            [(s * (out + 0.009), f + 0.796, z1 + dir * 0.068), (s * (out + 0.019), f + 0.882, z1 + dir * 0.068)],
            0.011,
            5,
        )
        m.group = "in_" + name
        m.box(c["charcoal"], (s * (inward - 0.007), f + 0.847, z1 + dir * 0.091), (0.013, 0.127, 0.04))
        m.pipe(
            c["yellow"],
            [(s * (inward - 0.011), f + 0.796, z1 + dir * 0.091), (s * (inward - 0.026), f + 0.882, z1 + dir * 0.091)],
            0.011,
            5,
        )
    if car.cab and number == len(car.doors) - 1:
        m.group = name
        if v.c:
            if s * dir > 0:
                m.panel(c["mobility"], (s * (out + 0.004), cy + 0.271, glass_z), 0.159, 0.159, right=right)
            else:
                m.panel(c["door_manual"], (s * (out + 0.004), cy - 0.302, glass_z), 0.167, 0.089, right=right)
        else:
            m.panel(c["mobility"], (s * (out + 0.008), high - 0.095, mid + dir * 0.181), 0.119, 0.119, right=right)


def door_group(s, i, dir):
    return f"leaf_{'p' if s > 0 else 'n'}{i}_{'p' if dir > 0 else 'n'}"


def doors(m, c, car):
    moving = Mesh()
    for s in (-1, 1):
        for i, z in enumerate(car.doors):
            for d in (-1, 1):
                leaf(moving, c, car, s, i, z, d)
    for (group, tile), tris in moving.faces.items():
        m.faces[group, tile].extend(tris)
    if car.cab:
        # OBJ door bounds are mapped in car coordinates, before rendering. Bake the
        # opposite hand once for the reverse car to keep platform detection local.
        reverse = Mesh()
        reverse.place(moving, (0, 0, 0), scale(X, -1), Y, scale(Z, -1))
        for (group, tile), tris in reverse.faces.items():
            m.faces["reverse_" + group, tile].extend(tris)


def side_details(m, c, car, s):
    v = car.stock
    x = v.half_width
    f = v.floor
    right = scale(Z, -s)
    m.group = "shell"
    for sign in (-1, 1):
        if v.s:
            m.panel(c["operator"], (s * (x + 0.004), 3.195, sign * 3.354), 1.399, 0.144, right=right)
        else:
            z = 1.272 * sign if v.c else car.doors[1] + sign * 1.323
            m.panel(
                c["pt"], (s * (x + 0.005), 2.679, z), 0.665 if v.x else 0.722, 0.383 if v.x else 0.412, right=right
            )
        end = car.front if sign > 0 else -car.rear
        # Build and fleet number plates face outwards on both sides.
        leading = car.cab and sign == 1
        nz = (9.351 if v.s else 11.554 if v.c else 11.076) if leading else sign * (end - (0.354 if v.c else 0.461))
        for number in car.numbers:
            m.group = "number_" + number
            ny = 3.188 if v.s else 2.97 if v.c else 3.194
            if sign == -1 or not car.cab:
                ny = 3.211 if v.x else 3.181 if v.s else 2.956
            m.panel(c[number], (s * (x + 0.008), ny, nz), 0.472 if leading and v.x else 0.543, 0.191, right=right)
        m.group = "shell"
        if sign > 0 and car.cab:
            if v.c:
                m.panel(c["metro"], (s * (x + 0.005), 2.679, 9.243), 1.602, 0.377, right=right)
            if v.x:
                door = car.doors[-1]
                for lo, hi in (
                    (door - 1.486, door - v.door_width / 2 - 0.027),
                    (door + v.door_width / 2 + 0.027, door + 1.515),
                ):
                    door_logo(m, c, v, s, door, x + 0.006, lo, hi)
                m.panel(c["emerald"], (s * (x + 0.007), 2.911, 11.427), 0.109, 0.14, right)
                for w, h in ((0.032, 0.083), (0.076, 0.032)):
                    m.panel(c["whitecross"], (s * (x + 0.008), 2.911, 11.427), w, h, right)
        if v.x:
            m.box(c["grate"], (s * (x + 0.014), 3.185, sign * 6.963), (0.022, 0.081, 0.702))
    # Sill and distinct raised beads in the fluted stainless belt.
    m.group = "shell"
    intervals = [car.rear] + [t for z in car.doors for t in (z - v.door_width / 2, z + v.door_width / 2)] + [car.front]
    for lo, hi in zip(intervals[::2], intervals[1::2]):
        if v.c:
            spans = [(lo, hi)]
            if car.cab and hi == car.front:
                spans = [(lo, 10.203), (10.955, hi)]
            for a, b in spans:
                for j in range(7):
                    y = 1.055 + j * 0.111
                    m.box(c["flute"], (s * (x + 0.006), y, (a + b) / 2), (0.017, 0.035, b - a - 0.013))
                    m.panel(c["rail_edge"], (s * (x + 0.016), y, (a + b) / 2), b - a - 0.014, 0.036, right=right)
        else:
            m.box(
                c["shell" if v.x else "lip"],
                (s * (x - 0.009), f - 0.077, (lo + hi) / 2),
                (0.028, 0.022, hi - lo - 0.016),
            )
    for z in car.doors:
        m.box(c["under"], (s * (x - 0.082), f - 0.162, z), (0.185, 0.082, v.door_width + 0.113))
        m.box(c["polish"], (s * (x + 0.003), f - 0.134, z), (0.043, 0.036, v.door_width + 0.097))
        m.panel(c["rail_edge"], (s * (x + 0.026), f - 0.134, z), v.door_width + 0.098, 0.037, right=right)
        if v.s:
            for k in (-1, 1):
                m.pipe(
                    c["steel"],
                    [(s * (x - 0.122), f - 0.142, z + k * 0.205), (s * (x - 0.122), f - 0.429, z + k * 0.205)],
                    0.021,
                    5,
                )
            m.box(c["under"], (s * (x - 0.116), f - 0.423, z), (0.17, 0.041, 0.478))
    m.group = "lining"


def sides(m, c, car, skin):
    v = car.stock
    x = v.half_width
    for s in (-1, 1):
        sections = [(z, v.door_width, "entry") for z in car.doors]
        sections.extend((z, w + 0.044, "window") for z, w in car.windows)
        if car.cab:
            crew, port = (
                ((10.042, 0.642), (10.8, 0.432))
                if v.s
                else ((10.571, 0.716), (11.55, 0.922))
                if v.c
                else ((11.063, 0.549), (11.701, 0.394))
            )
            sections.extend([(*crew, "crew"), (port[0], port[1] + 0.044, "port")])
        start = car.rear
        for centre, width, kind in sorted(sections):
            end = centre - width / 2
            assert end >= start, (car, centre, end, start)
            wall(m, c, v, skin, s, start, end, v.floor, v.eave)
            if kind == "entry":
                jamb(m, c, v, skin, s, centre)
            elif kind == "crew":
                crew_door(m, c, car, skin, s, centre, width)
            else:
                fixed_window(m, c, car, skin, s, centre, width - 0.044, kind == "port")
            start = centre + width / 2
        assert car.front >= start
        wall(m, c, v, skin, s, start, car.front, v.floor, v.eave)
        m.group = "shell"
        # Continuous lower sill and its return under the body.
        for (x0, y0), (x1, y1) in pairwise(
            [(x - 0.098, v.floor - 0.183), (x - 0.022, v.floor - 0.152), (x, v.floor - 0.088), (x, v.floor)]
        ):
            p = [
                (s * xx, y, z)
                for xx, y, z in [(x0, y0, car.rear), (x0, y0, car.front), (x1, y1, car.front), (x1, y1, car.rear)]
            ]
            m.face(skin, p, [paint_tile(skin, z, y) for xx, y, z in p], reverse=s == 1)
        side_details(m, c, car, s)
    doors(m, c, car)
