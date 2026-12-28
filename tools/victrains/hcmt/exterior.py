"""Car body, running lights and plug doors shared by the seven car registrations."""

import json

from . import interior, livery, roof
from .cab import JOIN, build_cab
from .mesh import Mesh, Z, cross, scale, sub, unit


def models(folder, c, glass, cars, signs):
    livery.paint(folder)
    for path in sorted(folder.glob("gear_*.obj")):
        roof.equipment(path, c)
    for tc in (True, False):
        path = folder / ("exterior_tc.obj" if tc else "exterior_mid.obj")
        mesh = Mesh.read(path)
        if tc:
            for key in list(mesh.faces):
                group, material = key
                if group in ("head_lights", "tail_lights") or material == "cab_mask":
                    del mesh.faces[key]
                elif group in ("shell", "lining"):
                    mesh.faces[key] = [t for t in mesh.faces[key] if max(p[2] for p in t[0]) <= JOIN + 0.00001]
            quarterlight(mesh)
            build_cab(mesh, c, glass)
        fittings(mesh, tc, c, glass)
        for group, mat in list(mesh.faces):
            if mat == "door_outside":
                points = [v for tri, uv, norm in mesh.faces[group, mat] for v in tri]
                s = 1 if points[0][0] > 0 else -1
                ctr = (min(q[2] for q in points) + max(q[2] for q in points)) / 2
                direction = -1 if group.endswith("_zp") else 1
                if group.startswith("reverse_"):
                    direction *= -1
                mesh.group = group
                mesh.panel(
                    signs["stand_clear"], (1.446 * s, 2.792, ctr + direction * 0.285), 0.097, 0.188, right=scale(Z, s)
                )
        for number, kind in cars.items():
            if tc == (kind == "tc"):
                interior.identity(mesh, signs, kind, number)
        mesh.write(path, "exterior")
    for number, kind in cars.items():
        path = folder / f"exterior_{number}.json"
        doc = json.loads(path.read_bytes())
        parts = doc["parts"]
        parts[0]["names"].append("badges_" + kind)
        parts[1]["names"].append("carriage_" + number)
        for part in list(parts):
            if "doorXMultiplier" in part:
                # Pop both skins and the pane beyond the 1.52 m half-width
                # before the 768.75 mm slide. Keep the original handedness.
                part["doorXMultiplier"] = 2.32 if part["doorXMultiplier"] > 0 else -2.32
                parts.append(dict(part, names=["glass_" + n for n in part["names"]], renderStage="ALWAYS_ON_LIGHT"))
        parts.append(
            {
                "names": ["side_glass"] + (["cab_glass"] if kind == "tc" else []),
                "positionDefinitions": ["pose"],
                "renderStage": "ALWAYS_ON_LIGHT",
            }
        )
        path.write_text(json.dumps(doc, indent=2) + "\n", encoding="utf-8", newline="\n")


def clear_fittings(mesh, tc):
    def keep(tri):
        p, uv, _ = tri
        col = int(uv[0][0] * 8) + int((1 - uv[0][1]) * 8) * 8
        if col == 16:  # former blue camera cuboids
            return False
        if tc and min(z for x, y, z in p) > 8.9:
            if col == 15 and all(y == 1.17 for x, y, z in p):
                return False  # old top of the crew step is now inside the floor
            if col in (11, 24) and max(y for x, y, z in p) < 3:  # handrails
                return False
            if col == 5 and max(y for x, y, z in p) < 1.17:  # steps
                return False
        return True

    key = "shell", "trim"

    def reveal(v):
        x, y, z = v
        # Stop the doorway jamb at the lintel and butt the gangway frame
        # against the crossbar instead of drawing both faces at the corner.
        if abs(x) in (1.52, 1.527) and y == 1.123:
            return x, 1.126, z
        if abs(x) == 1.522 and y == 3.169:
            return x, 3.158, z
        if abs(x) in (0.8, 0.872) and y == 3.276:
            return x, 3.25, z
        return v

    mesh.faces[key] = [(tuple(map(reveal, p)), uv, n) for p, uv, n in mesh.faces[key] if keep((p, uv, n))]


def fixed_pane(mesh, glass, side, x, y, z, width, height, kind="window", r=0.087):
    mesh.group = "side_glass"
    right = scale(Z, -side)
    centre = (side * x, y, z)
    mesh.panel(glass[kind], centre, width, height, right=right, r=r)
    mesh.panel(glass["inside" if kind == "window" else "clear"], centre, width, height, right=scale(right, -1), r=r)


def plug_glass(mesh, glass):
    for (group, material), tris in list(mesh.faces.items()):
        if material != "door_outside":
            continue
        # Derive positions from each physical leaf, including the 180° versions.
        zed = [p[2] for tri, _, _ in tris for p in tri]
        side = 1 if tris[0][0][0][0] > 0 else -1
        centre = (1.477 * side, 2.531, (min(zed) + max(zed)) / 2)
        mesh.group = "glass_" + group
        for direction, tint in [(-side, "window"), (side, "inside")]:
            mesh.panel(glass[tint], centre, 0.464, 1.054, right=scale(Z, direction), r=0.09, steps=4)


def quarterlight(mesh):
    """Give the driver's quarterlight an arched crown, with a sloped leading edge.

    Move the paint, rubber, reveals and interior together. Both rings in the
    source have four segments in each corner and share the side wall vertices.
    """
    from math import cos, pi, sin

    remap = {}
    outer = mesh.faces["shell", "skin_tc"]
    rings = mesh.faces["shell", "trim"]

    def points(faces):
        return {(y, z) for t, _, _ in faces for x, y, z in t if x == 1.52 and 1.994 < y < 3.07 and 10.06 < z < 10.50}

    bezel = points(outer)
    glass = points(rings) - bezel
    for ring, low, high, near, far, r, bottom in [
        (bezel, 1.977, 3.077, 10.063, 10.513, 0.144, 0.064),
        (glass, 2.044, 3.017, 10.118, 10.445, 0.091, 0.034),
    ]:
        for top in (False, True):
            for left in (False, True):
                corner = sorted(q for q in ring if (q[0] > 2.5) == top and (q[1] < 10.190) == left)
                if len(corner) != 5:
                    raise ValueError("The source quarterlight has changed")
                radius = r if top else bottom
                for i, q in enumerate(corner):
                    angle = (i if top else 4 - i) * pi / 8
                    y = high - radius * (1 - sin(angle)) if top else low + radius * (1 - sin(angle))
                    if left:
                        z = near + radius * (1 - cos(angle))
                    elif top:
                        z = near + r + 0.009 + radius * cos(angle)
                    else:
                        z = far - radius * (1 - cos(angle))
                    remap[q] = y, z
    for key in (("shell", "skin_tc"), ("shell", "trim"), ("lining", "trim")):
        for i, (points, uv, n) in enumerate(mesh.faces[key]):
            moved = tuple(
                (x, *remap.get((y, z), (y, z))) if abs(x) in (1.52, 1.436) else (x, y, z) for x, y, z in points
            )
            if points != moved:
                a, b, d = moved
                norm = unit(cross(sub(b, a), sub(d, a)))
                if key[1] == "skin_tc":
                    uv = tuple(((z + 12.024) / 24.348, (y - 0.45) / 3.31) for x, y, z in moved)
                mesh.faces[key][i] = (moved, uv, (norm,) * 3)


def crew(mesh, c, glass, s):
    fixed_pane(mesh, glass, s, 1.474, 2.600, 9.61, 0.497, 0.837, "cabside", 0.034)
    fixed_pane(mesh, glass, s, 1.477, 2.530, 10.281, 0.435, 1.060, "cabside", 0.033)
    mesh.group = "shell"
    rt = scale(Z, -s)
    # Shallow sill at the bottom of the quarterlight, stainless door reveal.
    mesh.box(c["steel"], (s * 1.469, 2.046, 10.277), (0.263, 0.019, 0.074), 0.006, right=rt)
    for z in (9.277, 9.945):
        mesh.pipe(c["anodised"], [(s * 1.521, y, z) for y in (1.795, 3.164)], 0.007)
    mesh.box(c["steel"], (s * 1.454, 1.136, 9.604), (0.605, 0.051, 0.058), 0.008, right=rt)
    # Crew door surround and tall recessed grab rails.
    for z in (9.150, 10.035):
        path = [
            (x * s, y, z)
            for x, y in [
                (1.474, 1.195),
                (1.499, 1.223),
                (1.514, 1.289),
                (1.544, 1.777),
                (1.544, 2.838),
                (1.537, 2.874),
                (1.505, 2.893),
            ]
        ]
        mesh.pipe(c["chrome"], path, 0.016, 8)
        for p in (path[0], path[-1]):
            mesh.pipe(c["anodised"], [p, (1.507 * s, p[1] + 0.004, p[2])], 0.026, 8)
    mesh.box(c["steel"], (s * 1.520, 2.098, 9.884), (0.081, 0.075, 0.034), 0.008, right=rt)
    mesh.box(c["chrome"], (s * 1.553, 2.106, 9.82), (0.16, 0.018, 0.019), 0.006, right=rt)
    mesh.box(c["steel"], (s * 1.522, 2.598, 10.079), (0.044, 0.100, 0.026), 0.009, right=rt)
    mesh.box(c["silver"], (s * 1.523, 3.520, 10.248), (0.608, 0.052, 0.042), 0.014, right=rt)
    for z in (9.362, 9.858):
        mesh.box(c["steel"], (s * 1.509, 2.599, z), (0.024, 0.818, 0.016), 0.007, right=rt)
    for y in (2.178, 3.022):
        mesh.box(c["silver"], (s * 1.509, y, 9.61), (0.480, 0.033, 0.019), 0.009, right=rt)
    # Narrow three-rung cut-out with a sloping return each side.
    for j in (-1, 1):
        for y0, y1, x0, x1 in ((0.5, 0.94, 1.37542, 1.435), (0.94, 1.17, 1.435, 1.477)):
            zn, zf = 9.605 + j * 0.213, 9.605 + j * 0.385
            p = [(x0 * s, y0, zn), (x0 * s, y0, zf), (x1 * s, y1, zf), (x1 * s, y1, zn)]
            mesh.face("skin_tc", p, [((z + 12.024) / 24.348, (y - 0.45) / 3.31) for x, y, z in p], reverse=j == s)
            mesh.face(c["rubber"], [p[0], p[3], (1.325 * s, y1, zn), (1.325 * s, y0, zn)], reverse=j != s)
        mesh.box(c["steel"], (s * 1.355, 0.83, 9.605 + j * 0.204), (0.014, 0.647, 0.078), right=rt)
    mesh.box(c["void"], (s * 1.342, 0.829, 9.605), (0.412, 0.675, 0.025), right=rt)
    for y, x, w in [(0.516, 1.382, 0.427), (0.818, 1.409, 0.421), (1.133, 1.456, 0.587)]:
        mesh.box(c["ochre"], (s * (x - 0.052), y, 9.605), (w, 0.030, 0.141), 0.004, right=rt)
        mesh.box(c["anodised"], (s * (x - 0.064), y - 0.019, 9.605), (w, 0.012, 0.121), right=rt)
        for j in range(3):
            mesh.box(c["lemon"], (s * (x - 0.022 * j), y + 0.016, 9.605), (w, 0.005, 0.007), right=rt)


def camera(mesh, c, s, z, direction):
    mesh.group = "shell"
    mesh.box(c["seal"], (s * 1.530, 3.367, z), (0.029, 0.109, 0.197), 0.012)
    mesh.box(c["marine"], (s * 1.581, 3.369, z), (0.124, 0.140, 0.211), 0.041, 3)
    mesh.box(c["sky"], (s * 1.587, 3.389, z), (0.120, 0.109, 0.192), 0.036, 3)
    for t, r, k in ((0.110, 0.055, "petrol"), (0.114, 0.040, "void"), (0.118, 0.025, "film"), (0.120, 0.012, "steel")):
        mesh.pipe(c[k], [(s * 1.591, 3.366, z + direction * (t - 0.012)), (s * 1.591, 3.366, z + direction * t)], r, 10)
    for i in (-1, 1):
        mesh.panel(c["seal"], (s * 1.648, 3.380, z + i * 0.056), 0.012, 0.011, right=scale(Z, -s))


def bellows(mesh, c, s, edge, travel):
    """Side protection stops short of the mid-gap to leave space on curves."""
    outward = scale(Z, -s)
    mesh.group = "shell"
    # The MTR renderer stretches the walkable gangway between vehicles. Only
    # the thick padded edge on the fixed half is modelled here.
    for dx, w, d, k in (
        (-0.013, 0.033, 0.109, "steel"),
        (0.017, 0.030, 0.116, "chrome"),
        (0.044, 0.025, 0.107, "seal"),
        (0.078, 0.049, 0.114, "shadow"),
        (0.109, 0.017, 0.110, "steel"),
        (0.139, 0.042, 0.118, "shell"),
        (0.167, 0.019, 0.111, "sill"),
    ):
        mesh.box(c[k], (1.371 * s, 2.17, edge + travel * dx), (w, 1.890 + (d - 0.10), d), 0.006, 1, right=outward)
    for y in (1.249, 3.086):
        mesh.pipe(c["anodised"], [(1.435 * s, y, edge), (1.435 * s, y, edge + travel * 0.158)], 0.014, 5)
    for i in range(9):
        mesh.panel(c["anodised"], (s * 1.431, 1.337 + i * 0.212, edge + travel * 0.020), 0.009, 0.009, right=outward)


def fittings(mesh, tc, c, glass):
    clear_fittings(mesh, tc)
    plug_glass(mesh, glass)
    end = 12.024 if tc else 10.790
    door_z = (-8.40, -1.05, 6.30) if tc else (-7.35, 0, 7.35)
    bays = (-4.725, 2.625) if tc else (-3.675, 3.675)
    for s in (-1, 1):
        right = scale(Z, -s)
        for mid in bays:
            for z in (mid - 0.985, mid + 0.985):
                fixed_pane(mesh, glass, s, 1.494, 2.5365, z, 1.914, 1.047)
            mesh.group = "shell"
            # A narrow, stepped frame behind each working side destination.
            mesh.box(c["seal"], (1.524 * s, 3.306, mid), (1.351, 0.249, 0.011), 0.029, 2, right=right)
            mesh.panel(c["silver"], (s * 1.533, 3.425, mid), 1.274, 0.004, right=right)
            mesh.box(
                c["steel"],
                (s * 1.489, 1.419, mid - 0.708),
                (0.336, 0.184, 0.041),
                0.009,
                2,
                right=right,
                front=c["release"],
            )
        for z in door_z:
            mesh.panel(c["tread"], (1.5285 * s, 1.1475, z), 1.551, 0.048, right=right)
        for direction in (-1, 1):
            if tc and direction > 0:
                continue
            z = -10.587 if tc else direction * 9.445
            fixed_pane(mesh, glass, s, 1.492, 2.54, z, 1.71 if tc else 1.601, 1.040)
            camera(mesh, c, s, direction * (end - 0.365), -direction)
            bellows(mesh, c, s, direction * end, direction)
        if tc:
            fixed_pane(mesh, glass, s, 1.492, 2.54, 8.0, 0.56, 1.04)
            crew(mesh, c, glass, s)
            camera(mesh, c, s, 8.850, 1)
        for kind in ("tc",) if tc else ("dmp", "mp", "dt"):
            mesh.group = "badges_" + kind
            if kind in ("tc", "dmp"):
                z = door_z[2]
                mesh.panel(c["accessible"], (1.525 * s, 3.355, z), 0.218, 0.219, right=right)
                mesh.panel(c["boarding"], (1.525 * s, 2.075, z + 0.923), 0.110, 0.205, right=right)
            else:
                for z in (door_z[0],) if kind == "mp" else (door_z[0], door_z[2]):
                    mesh.panel(c["cycle_zone"], (1.525 * s, 3.357, z), 0.812, 0.201, right=right)
