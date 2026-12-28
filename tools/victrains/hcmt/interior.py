"""Build four saloons, with the same live screens and gangway openings as VicTrains."""

import itertools
import json

from . import desk, prints, seats
from .mesh import Mesh, X, Z, scale, unit
from .seats import FLOOR


def door_centres(kind):
    return (-8.4, -1.05, 6.30) if kind == "tc" else (-7.35, 0, 7.35)


def limits(kind):
    return (-12.024, 8.925) if kind == "tc" else (-10.79, 10.79)


def plate(mesh, c, tile, s, x, y, z, w, h, depth=0.008):
    if 0.999 < x < 1.436 and x + depth / 2 < 1.436:
        # Keep the printed face in place. Extend its backing into the wall.
        front = x - depth / 2
        depth = 1.438 - front
        x = front + depth / 2
    mesh.box(c["silver"], (s * x, y, z), (w, h, depth), 0.005, 1, right=scale(Z, s), front=tile)


def grab(mesh, c, path, r=0.016):
    """Steel bends on each end of a yellow handrail."""
    mesh.pipe(c["silver"], path[:3], r)
    mesh.pipe(c["rail"], path[2:-2], r)
    mesh.pipe(c["silver"], path[-3:], r)


def handstrap(mesh, c, x, y, z):
    """A flat yellow webbing loop, folded back through the riveted clamp."""
    mesh.box(c["sun"], (x, y - 0.016, z), (0.036, 0.066, 0.041), 0.008, 2)
    mesh.pipe(c["anodised"], [(x, y - 0.030, z - 0.024), (x, y - 0.030, z + 0.024)], 0.0065, 6)
    half = [
        (0.031, 0.004),
        (0.064, 0.014),
        (0.123, 0.041),
        (0.160, 0.056),
        (0.183, 0.059),
        (0.204, 0.055),
        (0.218, 0.046),
        (0.228, 0.032),
        (0.234, 0.017),
    ]
    path = [(-a, b) for b, a in half] + [(0, 0.236)] + [(a, b) for b, a in reversed(half)]
    prev = None
    for u, v in path:
        q = [(x - 0.016, y - v, z + u), (x + 0.016, y - v, z + u)]
        if prev is not None:
            p = [prev[0], prev[1], q[1], q[0]]
            mesh.face(c["sun"], p)
            mesh.face(c["ochre"], p, reverse=True)
        prev = q


def mount(mesh, c, x, y, z, top, r=0.016):
    """Connect the last few centimetres of a rail to the actual ceiling plane."""
    mesh.pipe(c["silver"], [(x, y, z), (x, top, z)], r * 0.98)
    mesh.pipe(c["steel"], [(x, top - 0.017, z), (x, top + 0.003, z)], r * 1.75, 8)


def overhead(mesh, c, doors, kind, first, last):
    for s in (-1, 1):
        if kind in ("tc", "dmp"):
            zones = [(first + 0.21, doors[0] - 0.42), (doors[2] - 4.327, last - 0.23)]
        else:
            zones = [(first + 0.21, doors[0] - 0.56), (doors[-1] + 0.56, last - 0.21)]
        for a, b in zones:
            x = 0.707 * s
            y = 3.231
            mesh.pipe(c["rail"], [(x, y, a), (x, y, b)], 0.017)
            sections = max(1, round((b - a) / 1.04))
            for i in range(sections + 1):
                z = a + i * (b - a) / sections
                if abs(doors[2] - 3.675 - z) < 0.48:
                    continue
                mesh.pipe(c["steel"], [(x, y, z - 0.022), (x, y, z + 0.022)], 0.025)
                mesh.pipe(c["rail"], [(x, y, z), (0.900 * s, y, z)], 0.015)
                mesh.pipe(
                    c["silver"],
                    [(0.899 * s, y, z), (0.944 * s, y + 0.018, z), (0.981 * s, y + 0.072, z), (0.981 * s, 3.344, z)],
                    0.015,
                )
                mount(mesh, c, 0.981 * s, 3.343, z, 3.430, 0.015)
                if s == 1 and i in (0, sections):
                    mesh.pipe(c["rail"], [(-0.703, y, z), (0.703, y, z)], 0.016)
            # Do not hang a loop where it would obstruct a side door.
            from_z = a + 0.203
            while from_z < b - 0.09:
                if all(abs(from_z - door) > 0.648 for door in doors) and abs(doors[2] - 3.675 - from_z) > 0.56:
                    handstrap(mesh, c, x, y, from_z)
                from_z += 0.399
    for door in doors:
        y = 3.103
        mesh.pipe(c["rail"], [(-0.662, y, door), (0.662, y, door)], 0.0175)
        for s in (-1, 1):
            mesh.pipe(c["rail"], [(s * 0.661, y, door), (s * 0.869, 3.195, door)], 0.017)
            mesh.pipe(
                c["silver"],
                [
                    (s * 0.862, 3.191, door),
                    (s * 0.911, 3.224, door),
                    (s * 0.934, 3.301, door),
                    (s * 0.934, 3.355, door),
                ],
                0.017,
            )
            mount(mesh, c, s * 0.934, 3.354, door, 3.452, 0.017)
        if door == doors[2] and kind in ("tc", "dmp"):
            continue
        # Split standing pole with metal ferrules and a single floor socket.
        mesh.pipe(c["steel"], [(0, 1.17, door), (0, 1.26, door)], 0.026, 8)
        mesh.pipe(c["rail"], [(0, 1.245, door), (0, 1.634, door)], 0.021, 8)
        for s in (-1, 1):
            mesh.pipe(
                c["rail"],
                [
                    (0.011 * s, 1.615, door),
                    (0.061 * s, 1.804, door),
                    (0.088 * s, 2.087, door),
                    (0.090 * s, 2.585, door),
                    (0.065 * s, 2.781, door),
                    (0.014 * s, 3.043, door),
                    (0.011 * s, 3.103, door),
                ],
                0.0175,
                8,
            )
        for yt, yb, r in ((1.844, 1.587, 0.069), (2.826, 3.045, 0.057)):
            q = [(-r, yt, door), (0, yt + 0.037 * (1 if yb > yt else -1), door), (r, yt, door), (0, yb, door)]
            for i in (0, 1):
                poly = [q[i], q[i + 1], q[3]]
                mesh.face(c["rail"], poly)
                mesh.face(c["rail"], poly, reverse=True)


def ceiling(mesh, c, a, doors, kind, first, last):
    length, centre = last - first, (last + first) / 2
    mesh.group = "saloon"
    mesh.panel(c["ceiling"], (0, 3.61, centre), 1.526, length, up=Z)
    for s in (-1, 1):

        def strip(tile, xy, xy2, z0=first, z1=last, s=s):
            p = [(s * x, y, z) for (x, y), z in ((xy, z0), (xy, z1), (xy2, z1), (xy2, z0))]
            mesh.face(tile, p, [(0, 0), (0, 1), (1, 1), (1, 0)], reverse=s < 0)

        # Return the coving to the existing vertical side LCD. The working
        # panel at x=1.3699 must be visible all the way to its top edge.
        prev = first
        for k in range(3):
            z = (doors[k] + doors[k + 1]) / 2 if k < 2 else last + 0.850
            strip(c["wall"], (1.440, 3.126), (1.238, 3.142), prev, z - 0.850)
            strip(c["panel"], (1.238, 3.142), (1.040, 3.413), prev, z - 0.850)
            if k == 2:
                break
            strip(c["wall"], (1.440, 3.126), (1.375, 3.169), z - 0.850, z + 0.850)
            strip(c["wall"], (1.375, 3.169), (1.375, 3.413), z - 0.850, z + 0.850)
            strip(c["wall"], (1.375, 3.413), (1.040, 3.413), z - 0.850, z + 0.850)
            for t in (-1, 1):
                lip = [
                    (s * x, y, z + t * 0.850)
                    for x, y in ((1.440, 3.126), (1.375, 3.169), (1.375, 3.413), (1.040, 3.413), (1.238, 3.142))
                ]
                mesh.face(c["panel"], lip[1:], reverse=t > 0 if s > 0 else t < 0)
                mesh.face(c["panel"], [lip[-1], lip[0], lip[1]], reverse=t > 0 if s > 0 else t < 0)
            prev = z + 0.850
        strip(c["wall"], (1.040, 3.413), (0.812, 3.520))
        strip(c["silver"], (0.812, 3.520), (0.763, 3.610))
        # Recessed black HVAC runs and the continuous ceiling lighting.
        mesh.panel(a["grille"], (s * 0.681, 3.606, centre), 0.157, length, up=Z)
        for i in range(round(length / 1.367) + 1):
            z = first + i * 1.367
            if z >= last - 0.03:
                break
            mesh.box(c["fold"], (s * 0.309, 3.606, z), (0.612, 0.010, 0.009))
        n = round(length / 1.5)
        for i in range(n):
            z = first + (i + 0.5) * length / n
            mesh.group = "luminaires"
            mesh.panel(
                a["striplight"], (0.928 * s, 3.453, z), 0.212, length / n - 0.008, right=unit((1, -0.47 * s, 0)), up=Z
            )
        mesh.group = "saloon"
        for door in doors:
            rt = scale(Z, s)
            # The screen immediately above the doorway is framed by the white
            # upper liner. Leave the black NEXT_STATION display completely clear.
            mesh.panel(a["exit"], (1.128 * s, 3.264, door + 0.119), 0.211, 0.100, right=rt, up=unit((-0.73 * s, 1, 0)))
            mesh.panel(a["loop"], (1.128 * s, 3.264, door - 0.264), 0.355, 0.113, right=rt, up=unit((-0.73 * s, 1, 0)))
        for k in range(2):
            z = (doors[k] + doors[k + 1]) / 2
            mesh.box(c["seal"], (s * 1.395, 3.295, z), (1.685, 0.216, 0.049), 0.010, 1, right=scale(Z, s))
            mesh.panel(
                a["allocated" if k == 1 and kind in ("tc", "dmp") else "priority_seats"],
                (1.127 * s, 3.264, z + 1.408),
                0.555,
                0.135,
                right=scale(Z, s),
                up=unit((-0.73 * s, 1, 0)),
            )
        for z in [doors[0] - 1.46, doors[2] + 1.31]:
            badge = "allocated" if kind in ("tc", "dmp") else "zone"
            mesh.panel(a[badge], (1.127 * s, 3.264, z), 0.556, 0.143, right=scale(Z, s), up=unit((-0.73 * s, 1, 0)))
    for firstdoor, seconddoor in itertools.pairwise(doors):
        mid = (firstdoor + seconddoor) / 2
        for z in (mid - 1.68, mid + 1.68):
            mesh.panel(a["fan"], (0, 3.597, z), 0.529, 0.644, up=Z)
        mesh.pipe(c["panel"], [(0, 3.611, mid), (0, 3.573, mid)], 0.062, 10)
        mesh.pipe(c["void"], [(0, 3.574, mid), (0, 3.54, mid)], 0.038, 10)
    for z in doors:
        # Ceiling screen housing, following the pitch of the original live text.
        for s in (-1, 1):

            def fascia(y, x, z=z, s=s):
                return (x, y, z + s * (0.150 + (y - 3.228) * 0.44))

            mesh.face(
                c["panel"],
                [fascia(y, x) for x, y in ((-0.623, 3.188), (0.623, 3.188), (0.623, 3.612), (-0.623, 3.612))],
                reverse=s < 0,
            )
            mesh.face(
                c["shell"],
                [
                    (s * 0.623, y, z + d * (0.150 + (y - 3.228) * 0.44))
                    for y, d in ((3.188, 1), (3.188, -1), (3.612, -1), (3.612, 1))
                ],
                reverse=s < 0,
            )
        mesh.panel(c["wall"], (0, 3.188, z), 1.246, 0.265, up=Z)


def vestibules(mesh, c, a, doors, kind, glass):
    """Side handrails, door warnings, intercom and the transverse glass screens."""
    for index, z in enumerate(doors):
        for s in (-1, 1):
            rt = scale(Z, s)
            for t in (-1, 1):
                post = z + t * 0.817
                mesh.group = "saloon"
                mesh.box(c["silver"], (s * 1.396, 2.154, post), (0.083, 1.968, 0.055), 0.008, 1, right=rt)
                mesh.box(c["wall"], (s * 1.389, 2.17, post + t * 0.046), (0.066, 1.982, 0.060), right=rt)
                points = [
                    (x * s, y, post)
                    for x, y in (
                        (1.376, 1.397),
                        (1.318, 1.397),
                        (1.283, 1.436),
                        (1.272, 1.575),
                        (1.304, 1.890),
                        (1.304, 2.758),
                        (1.319, 2.793),
                        (1.382, 2.798),
                    )
                ]
                grab(mesh, c, points, 0.0165)
                # A windbreak sits behind just the rows with their backs to an entrance.
                if (index == 0 and t < 0) or (index == 2 and t > 0) or (index == 2 and kind in ("tc", "dmp")):
                    continue
                pane_z = z + t * 0.951
                mesh.box(c["silver"], (s * 1.393, 2.508, pane_z), (0.093, 0.963, 0.038))
                for y in (2.48, 2.973):
                    mesh.box(c["silver"], (s * 0.947, y, pane_z), (0.971, 0.039, 0.026))
                mesh.pipe(c["tealgrey"], [(s * 0.472, 2.229, pane_z), (s * 0.472, 2.984, pane_z)], 0.010)
                for y in (2.48, 2.973):
                    mesh.pipe(c["silver"], [(s * 0.466, y, pane_z - 0.019), (s * 0.466, y, pane_z + 0.019)], 0.019)
                mesh.group = "screen_glass"
                for face in (-1, 1):
                    mesh.panel(glass["screen"], (0.919 * s, 2.593, pane_z), 0.874, 0.758, right=scale(X, face), r=0.024)
                mesh.group = "saloon"
            # Call panel on the pier beside the doors.
            t = 1 if index != 2 else -1
            q = z + t * 1.211
            plate(mesh, c, a["emergency"], s, 1.392, 2.100, q, 0.134, 0.183, 0.041)
            plate(mesh, c, a["release_lever"], s, 1.396, 2.100, q + t * 0.135, 0.119, 0.191, 0.038)
            plate(mesh, c, a["intercom"], s, 1.412, 2.288, q, 0.138, 0.081)
            plate(mesh, c, a["stop"], s, 1.412, 2.266, q + t * 0.134, 0.116, 0.045)
            plate(mesh, c, a["network"], s, 1.423, 2.675, q + t * 0.057, 0.371, 0.458)
            if index == 2 and kind in ("tc", "dmp"):
                # White equipment locker extending into the accessible saloon.
                mesh.box(c["panel"], (s * 1.285, 2.155, z - 0.969), (0.286, 1.97, 0.206), 0.017, 2)
                mesh.box(c["steel"], (s * 1.285, 1.222, z - 0.969), (0.293, 0.106, 0.215))
                mesh.box(c["seal"], (s * 1.131, 2.129, z - 0.975), (0.015, 0.094, 0.026))
            # Handle below the window, including alarm switch in the centre.
            for direction in (-1, 1):
                if direction == -1 and index == 2 and kind in ("tc", "dmp"):
                    continue
                if (index in (0, 2)) and direction == (index - 1):
                    turn = direction
                    folded = s < 0 if kind in ("dt", "mp") else ((s > 0 and turn < 0) or (s < 0 and turn > 0))
                    if folded or (kind == "tc" and turn > 0):
                        continue
                    x = s * 0.856
                    zz = z + turn * 0.928
                    mesh.pipe(c["rail"], [(x, 1.239, zz), (x, 3.319, zz)], 0.018)
                    mount(mesh, c, x, 3.315, zz, 3.489, 0.018)
                    mesh.pipe(c["steel"], [(x, FLOOR, zz), (x, 1.27, zz)], 0.028)
                    mesh.pipe(c["rail"], [(x, 1.984, zz), (s * 1.38, 1.984, zz)], 0.017)
                    mesh.pipe(c["steel"], [(s * 1.377, 1.984, zz), (s * 1.437, 1.984, zz)], 0.022)
                    mesh.pipe(c["steel"], [(x, 1.961, zz), (x, 2.010, zz)], 0.023)


def spaces(mesh, c, a, kind, doors):
    if kind not in ("tc", "dmp"):
        return
    for s in (-1, 1):
        z = doors[2] - 3.682
        # Curve toward the seat pair, joining the longitudinal rail just
        # outside the destination display instead of crossing its centre.
        mesh.pipe(
            c["rail"],
            [
                (s * 0.541, 1.187, z),
                (s * 0.541, 2.159, z),
                (s * 0.552, 2.332, z - 0.097),
                (s * 0.593, 2.572, z - 0.345),
                (s * 0.673, 2.815, z - 0.572),
                (s * 0.707, 2.969, z - 0.645),
                (s * 0.707, 3.231, z - 0.645),
            ],
            0.017,
        )
        mesh.pipe(c["silver"], [(s * 0.541, FLOOR, z), (s * 0.541, 1.255, z)], 0.022)
        for y in (1.576, 1.985):
            mesh.pipe(c["rail"], [(s * 0.541, y, z), (s * 1.405, y, z)], 0.016)
            mesh.pipe(c["steel"], [(s * 1.390, y, z), (s * 1.437, y, z)], 0.024)
            mesh.pipe(c["steel"], [(s * 0.541, y - 0.031, z), (s * 0.541, y + 0.031, z)], 0.023)
        for zz in (doors[2] - 2.904, doors[2] - 1.700):
            plate(mesh, c, a["bell"], s, 1.336, 1.973, zz, 0.164, 0.155, 0.062)
            plate(mesh, c, a["assistance"], s, 1.365, 2.116, zz, 0.145, 0.074)
            for k in (-1, 1):
                p = zz + k * 0.312
                grip(mesh, c, s, p, 1.963, 0.350)
    for s, mid in ((1, doors[0] - 2.114), (-1, doors[2] + 2.071)):
        if s < 0 and kind == "tc":
            continue
        plate(mesh, c, a["bell"], s, 1.339, 1.979, mid, 0.176, 0.160, 0.074)
        for step in (-0.79, -0.31, 0.31, 0.79):
            grip(mesh, c, s, mid + step, 1.962, 0.413)


def grip(mesh, c, s, z, y, length):
    p = length / 2
    grab(
        mesh,
        c,
        [
            (s * 1.437, y, z - p),
            (s * 1.343, y + 0.014, z - p + 0.026),
            (s * 1.319, y + 0.038, z - p + 0.06),
            (s * 1.319, y + 0.038, z + p - 0.06),
            (s * 1.343, y + 0.014, z + p - 0.026),
            (s * 1.437, y, z + p),
        ],
        0.0135,
    )


def gangway(mesh, c, a, kind, sign, z):
    """Walk-through opening remains 1.6 by 2.08 m, including the open fire doors."""
    fire = (kind == "dmp" and sign < 0) or (kind == "dt" and sign > 0)
    width = 0.249 if fire else 0.118
    frame = z - sign * width
    # Keep the rear faces inside the stainless end sheet. Fit the transom
    # between the jambs to avoid coplanar faces on either side of the join.
    depth = width - 0.014
    for s in (-1, 1):
        mesh.box(c["wall"], (s * 1.118, 2.392, frame + sign * depth / 2), (0.63, 2.436, depth))
        mesh.box(c["steel"], (s * 1.116, 1.214, frame - sign * 0.002), (0.622, 0.085, 0.013))
        mesh.box(c["silver" if fire else "shadow"], (s * 0.809, 2.21, frame - sign * 0.017), (0.049, 2.08, 0.058))
        hand = frame - sign * 0.028
        grab(
            mesh,
            c,
            [
                (s * 0.879, 1.519, hand),
                (s * 0.879, 1.524, hand - sign * 0.05),
                (s * 0.879, 1.572, hand - sign * 0.071),
                (s * 0.879, 2.576, hand - sign * 0.071),
                (s * 0.879, 2.608, hand - sign * 0.050),
                (s * 0.879, 2.638, hand),
            ],
        )
        if fire:
            mesh.box(c["seal"], (0.84 * s, 2.205, frame - sign * 0.015), (0.023, 2.066, 0.051))
            mesh.box(
                c["silver"],
                (0.82 * s, 2.923, frame - sign * 0.045),
                (0.054, 0.104, 0.014),
                right=scale(X, -sign),
                front=a["stand_clear"],
            )
        if s * sign < 0:
            mesh.panel(a["network"], (1.131 * s, 2.558, frame - sign * 0.013), 0.36, 0.504, right=scale(X, -sign))
        else:
            mesh.panel(a["monitor"], (1.133 * s, 2.89, frame - sign * 0.013), 0.349, 0.081, right=scale(X, -sign))
        mesh.group = "luminaires"
        mesh.pipe(c["light"], [(0.456 * s, 3.251, z - sign * 0.059), (0.456 * s, 3.242, z - sign * 0.059)], 0.061, 10)
        mesh.group = "saloon"
    mesh.box(c["panel"], (0, 3.432, frame + sign * depth / 2), (1.606, 0.356, depth))
    mesh.box(c["steel" if fire else "sill"], (0, 3.267, frame - sign * 0.013), (1.657, 0.038, 0.028))


def identity(mesh, a, kind, number):
    """The shared OBJ body selects its real car number from the existing registration."""
    mesh.group = "carriage_" + number
    start, end = limits(kind)
    for s, z in ((-1, start), (1, end)):
        if kind == "tc" and s == 1:
            mesh.panel(a[number], (0, 3.351, 8.909), 0.540, 0.140, right=scale(X, -1))
        else:
            fire = (kind == "dmp" and s < 0) or (kind == "dt" and s > 0)
            mesh.panel(
                a[number],
                (1.119 * (-s if fire else s), 2.938 if fire else 2.735, z - s * (0.269 if fire else 0.136)),
                0.427,
                0.108,
                right=scale(X, -s),
            )
    if kind == "tc":
        for s in (-1, 1):
            mesh.panel(a[number], (0.987 * s, 2.219, 7.623), 0.145, 0.052, right=scale(Z, s))


def front_partition(mesh, c, a):
    # Recesses for the two companions flank the cab access door.
    mesh.box(c["panel"], (0, 2.389, 8.969), (2.872, 2.44, 0.084))
    mesh.box(c["steel"], (0, 1.217, 8.923), (2.835, 0.092, 0.014))
    mesh.box(c["seal"], (0, 2.216, 8.916), (0.796, 2.097, 0.011))
    mesh.box(c["wall"], (0, 2.218, 8.901), (0.779, 2.074, 0.019))
    mesh.box(c["silver"], (0, 1.209, 8.883), (0.783, 0.073, 0.020))
    for y in (1.496, 1.989, 2.526, 3.051):
        mesh.box(c["silver"], (0.390, y, 8.88), (0.116, 0.056, 0.027))
        mesh.pipe(c["steel"], [(0.391, y - 0.071, 8.87), (0.391, y + 0.071, 8.87)], 0.015, 7)
    mesh.box(c["silver"], (0.175, 3.201, 8.875), (0.295, 0.046, 0.076))
    mesh.box(c["steel"], (0.080, 3.249, 8.882), (0.569, 0.022, 0.063))
    for y, tile in ((2.976, "keep"), (2.850, "no_entry")):
        mesh.panel(a[tile], (0, y, 8.880), 0.284, 0.103, right=scale(X, -1))
    for s in (-1, 1):
        mesh.box(c["shadow"], (s * 0.688, 2.236, 8.919), (0.596, 2.016, 0.012))
        mesh.box(c["wall"], (s * 0.688, 2.237, 8.910), (0.584, 2.006, 0.012))
        mesh.panel(a["companion"], (s * 1.207, 2.712, 8.910), 0.343, 0.109, right=scale(X, -1))
        mesh.panel(a["monitor"], (s * 0.662, 3.328, 8.912), 0.520, 0.113, right=scale(X, -1))
        mesh.box(c["panel"], (s * 1.219, 2.208, 7.687), (0.449, 2.061, 1.151), 0.027)
        mesh.box(c["silver"], (s * 1.224, 1.211, 7.687), (0.457, 0.081, 1.153))
        mesh.box(c["steel"], (s * 1.035, 2.201, 7.105), (0.032, 2.012, 0.019))
        mesh.box(c["seal"], (s * 1.068, 2.194, 7.096), (0.021, 0.111, 0.017))
        grab(
            mesh,
            c,
            [
                (s * 0.996, 1.939, 7.217),
                (s * 0.958, 1.939, 7.234),
                (s * 0.932, 1.939, 7.307),
                (s * 0.932, 1.939, 8.070),
                (s * 0.958, 1.939, 8.137),
                (s * 0.996, 1.939, 8.154),
            ],
        )
        plate(mesh, c, a["bell"], s, 0.979, 2.096, 7.746, 0.144, 0.139, 0.028)
        plate(mesh, c, a["assistance"], s, 0.984, 2.221, 7.786, 0.138, 0.075)
    mesh.panel(a["network"], (0.689, 2.772, 8.890), 0.514, 0.689, right=scale(X, -1))
    for x in (-0.475, -0.147, 0.484):
        mesh.box(c["steel"], (x, 2.148, 8.877), (0.067, 0.124, 0.023))
        mesh.box(c["rubber"], (x, 2.150, 8.862), (0.031, 0.092, 0.018))


def models(folder, c, glass, a):
    for kind in ("tc", "dmp", "mp", "dt"):
        first, last = limits(kind)
        doors = door_centres(kind)
        path = folder / ("saloon_" + kind + ".obj")
        original = Mesh.read(path)
        mesh = Mesh("saloon")
        for key, tris in original.faces.items():
            if key[0].startswith("pid_"):
                mesh.faces[key] = tris
        floor_end = 10.530 if kind == "tc" else last
        seats.seating(mesh, c, kind)
        ceiling(mesh, c, a, doors, kind, first, last)
        overhead(mesh, c, doors, kind, first, last)
        vestibules(mesh, c, a, doors, kind, glass)
        spaces(mesh, c, a, kind, doors)
        gangway(mesh, c, a, kind, -1, first)
        if kind == "tc":
            front_partition(mesh, c, a)
            desk.build(mesh, c, desk.art(folder))
        else:
            gangway(mesh, c, a, kind, 1, last)
        material = prints.floor(folder, kind, doors, floor_end, first, mesh)
        mesh.group = "saloon"
        mesh.panel(material, (0, FLOOR, (first + floor_end) / 2), 2.88, floor_end - first, right=scale(X, -1), up=Z)
        mesh.write(path, "saloon")
    path = folder / "interior.json"
    doc = json.loads(path.read_bytes())
    for group, stage in [("screen_glass", "ALWAYS_ON_LIGHT"), ("luminaires", "LIGHT")]:
        doc["parts"].append({"names": [group], "renderStage": stage, "positionDefinitions": ["pose"]})
    path.write_text(json.dumps(doc, indent=2) + "\n", encoding="utf-8", newline="\n")
