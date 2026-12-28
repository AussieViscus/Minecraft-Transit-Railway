"""Small Wavefront builder for MTR's named, triangulated vehicle parts.

The source pack uses metres with Y measured above the tread. Keep that frame
for all modelling and apply the one vertical offset at the file boundary.
"""

import itertools
from collections import defaultdict
from dataclasses import dataclass
from math import cos, pi, sin, sqrt, tau

# The rail head is at .264280 on the default MTR 3D rail. The tyre surface
# has a slight taper. At its centre the contact is .0055 above model zero.
LIFT = 0.264280 - 0.0055
X, Y, Z = (1, 0, 0), (0, 1, 0), (0, 0, 1)
QUAD_UV = ((0, 0), (1, 0), (1, 1), (0, 1))


def add(a, b):
    return a[0] + b[0], a[1] + b[1], a[2] + b[2]


def sub(a, b):
    return a[0] - b[0], a[1] - b[1], a[2] - b[2]


def scale(a, d):
    return a[0] * d, a[1] * d, a[2] * d


def point(origin, right, x, up, y):
    return add(add(origin, scale(right, x)), scale(up, y))


def cross(a, b):
    return a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def unit(a):
    return scale(a, 1 / sqrt(dot(a, a)))


def lerp(value, points):
    if value <= points[0][0]:
        return points[0][1]
    for (a, x), (b, y) in itertools.pairwise(points):
        if value <= b:
            return x + (y - x) * ((value - a) / (b - a))
    return points[-1][1]


@dataclass(frozen=True)
class Tile:
    """Named material and optional sub-region. UV zero is the lower left."""

    material: str
    u: float = 0
    v: float = 0
    w: float = 1
    h: float = 1

    def __call__(self, s, t):
        return self.u + self.w * s, self.v + self.h * t


def rounded(w, h, r, steps=3):
    """Counterclockwise points, starting on the right edge at the top."""
    if not r:
        return [(w * (s - 0.5), h * (t - 0.5)) for s, t in QUAD_UV]
    r = min(w / 2 - 1e-5, h / 2 - 1e-5, r)
    return [
        (x * (w / 2 - r) + r * cos((i + j / steps) * pi / 2), y * (h / 2 - r) + r * sin((i + j / steps) * pi / 2))
        for i, (x, y) in enumerate(((1, 1), (-1, 1), (-1, -1), (1, -1)))
        for j in range(steps + 1)
    ]


class Mesh:
    def __init__(self, group="shell"):
        self.group = group
        self.faces = defaultdict(list)

    def face(self, tile, points, uv=None, normals=None, reverse=False):
        """Emit a triangle fan. The polygon must be convex in the drawing plane."""
        if uv is None:
            uv = QUAD_UV[: len(points)] if len(points) <= 4 else [(0, 0)] * len(points)
        if isinstance(tile, Tile):
            uv = [tile(s, t) for s, t in uv]
            tile = tile.material
        if reverse:
            points, uv = points[::-1], uv[::-1]
            if normals is not None:
                normals = [scale(n, -1) for n in normals[::-1]]
        for i in range(2, len(points)):
            indices = 0, i - 1, i
            p = tuple(points[j] for j in indices)
            normal = cross(sub(p[1], p[0]), sub(p[2], p[0]))
            if dot(normal, normal) < 1e-19:
                continue
            n = (unit(normal),) * 3 if normals is None else tuple(normals[j] for j in indices)
            self.faces[self.group, tile].append((p, tuple(uv[j] for j in indices), n))

    def panel(self, tile, c, w, h, right=X, up=Y, r=0, steps=3):
        outline = rounded(w, h, r, steps)
        self.face(
            tile, [point(c, right, x, up, y) for x, y in outline], [(x / w + 0.5, y / h + 0.5) for x, y in outline]
        )

    def box(self, tile, c, size, r=0, steps=2, front=None, back=None, right=X, up=Y):
        """A centred solid with the rounded corners, if any, in its XY plane."""
        w, h, d = size
        angle = cross(right, up)
        outline = rounded(w, h, r, steps)
        uv = [(x / w + 0.5, y / h + 0.5) for x, y in outline]
        a, b = [[point(add(c, scale(angle, f * d / 2)), right, x, up, y) for x, y in outline] for f in (-1, 1)]
        self.face(front or tile, b, uv)
        self.face(back or tile, a[::-1], [(1 - u, v) for u, v in uv[::-1]])
        for i in range(len(a)):
            self.face(tile, [a[i - 1], a[i], b[i], b[i - 1]])

    def pipe(self, tile, path, radius=0.016, sides=6, caps=True):
        """Miter continuous rings at each bend, so there are no gaps at elbows."""
        dirs = [unit(sub(b, a)) for a, b in itertools.pairwise(path)]
        tangents = [dirs[0]] + [unit(add(a, b)) for a, b in itertools.pairwise(dirs)] + [dirs[-1]]
        axis = min((X, Y, Z), key=lambda v: abs(dot(v, dirs[0])))
        prev, pn = None, None
        for k, (p, t) in enumerate(zip(path, tangents)):
            b = unit(cross(t, axis))
            axis = cross(b, t)
            normals = [add(scale(axis, cos(i * tau / sides)), scale(b, sin(i * tau / sides))) for i in range(sides)]
            ring = [add(p, scale(n, radius)) for n in normals]
            if k:
                for i in range(sides):
                    self.face(
                        tile,
                        [prev[i - 1], prev[i], ring[i], ring[i - 1]],
                        normals=[pn[i - 1], pn[i], normals[i], normals[i - 1]],
                    )
            if caps and k in (0, len(path) - 1):
                self.face(tile, ring, reverse=not k)
            prev, pn = ring, normals

    def place(self, other, origin, right=X, up=Y, front=Z, group=None):
        """Reuse a part in an orthonormal frame. Supports mirrored placements."""

        def rotate(v):
            return add(add(scale(right, v[0]), scale(up, v[1])), scale(front, v[2]))

        order = -1 if dot(cross(right, up), front) < 0 else 1
        for (name, material), tris in other.faces.items():
            dest = self.faces[group or name, material]
            dest.extend(
                (tuple(add(origin, rotate(q)) for q in p[::order]), uv[::order], tuple(rotate(q) for q in n[::order]))
                for p, uv, n in tris
            )

    @classmethod
    def read(cls, path):
        mesh = cls()
        data = {"v": [], "vt": [], "vn": []}
        for line in path.read_text(encoding="utf-8").splitlines():
            if not line or line[0] == "#":
                continue
            op, *values = line.split()
            if op in data:
                data[op].append(tuple(map(float, values)))
            elif op == "g":
                group = values[0]
            elif op == "usemtl":
                material = values[0]
            elif op == "f":
                corners = [tuple(int(c) - 1 for c in item.split("/")) for item in values]
                assert len(corners) >= 3 and all(len(c) == 3 for c in corners)
                for j in range(2, len(corners)):
                    tri = (corners[0], corners[j - 1], corners[j])
                    mesh.faces[group, material].append(
                        tuple(tuple(data[key][c[i]] for c in tri) for i, key in enumerate(data))
                    )
        return mesh

    def write(self, path, library, lift=LIFT):
        def fmt(x):
            return f"{x:.7f}".rstrip("0").rstrip(".") if abs(x) >= 0.00000005 else "0"

        def index(d, key):
            return d.setdefault(key, len(d) + 1)

        v, vt, vn, lines = {}, {}, {}, []
        last = None
        for (group, material), tris in sorted(self.faces.items()):
            if not tris:
                continue
            if last != group:
                lines.append(f"g {group}")
                last = group
            lines.append(f"usemtl {material}")
            for p, t, n in tris:
                lines.append(
                    "f " + " ".join(f"{index(v, q)}/{index(vt, uv)}/{index(vn, k)}" for q, uv, k in zip(p, t, n))
                )
        with path.open("w", encoding="utf-8", newline="\n") as f:
            f.write(f"# VicTrains HCMT | metres | MTR default rail\nmtllib {library}.mtl\n")
            for x, y, z in v:
                f.write(f"v {fmt(x)} {fmt(y + lift)} {fmt(z)}\n")
            for key, entries in (("vt", vt), ("vn", vn)):
                for q in entries:
                    f.write(key + " " + " ".join(map(fmt, q)) + "\n")
            f.write("\n".join(lines) + "\n")
        print(f"{path.name:26s} {len(v):6d} vertices {sum(map(len, self.faces.values())):6d} triangles")


def lift_only(path):
    """Lift running gear without changing any wheel vertex horizontally."""
    lines = path.read_text().splitlines(True)
    if path.name.startswith("bogie_"):
        # Both wheelbase plates in the supplied mesh map U along positive Z.
        # Flip only the UV indices of the +X plate quad, never the wheels.
        uv = [tuple(map(float, line.split()[1:])) for line in lines if line.startswith("vt ")]
        normals = [float(line.split()[1]) for line in lines if line.startswith("vn ")]
        plate = {
            i + 1: uv.index((round(1.625 - u, 6), v)) + 1
            for i, (u, v) in enumerate(uv)
            if 0.75 < u < 0.875 and 0.50 < v < 0.75
        }
        for i, line in enumerate(lines):
            if line.startswith("f "):
                face = [tuple(map(int, p.split("/"))) for p in line.split()[1:]]
                if all(t in plate and normals[n - 1] > 0.99 for v, t, n in face):
                    lines[i] = "f " + " ".join(f"{v}/{plate[t]}/{n}" for v, t, n in face) + "\n"

    def lifted(line):
        if not line.startswith("v "):
            return line
        _, x, y, z = line.split()
        return f"v {x} {float(y) + LIFT:.9f} {z}\n"

    path.write_text("".join(lifted(line) for line in lines), encoding="utf-8", newline="\n")
