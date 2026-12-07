#!/usr/bin/env python3
"""Fit only the Victorian pack's bogie meshes to MTR's default rail heads.

Run with --apply to convert the original assets, or without arguments to check
the converted assets. Conversion is idempotent. Python standard library only.
Body vertices, wheel diameter, wheelbase, UVs and face winding are preserved.
"""

from __future__ import annotations

import argparse
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / "resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318/assets/mtr"
# Measured from the upper rail-head vertices in the built-in rail.obj. The
# nominal 1435 mm dimension is between inner faces, not the tread centres.
RAIL_INNER = 0.717500
RAIL_OUTER = 0.785883
TREAD_CENTRE = (RAIL_INNER + RAIL_OUTER) / 2


class Obj:
    def __init__(self, text: str, selected_groups: set[str]):
        self.lines = text.splitlines(keepends=True)
        self.vertices = []
        self.normals = []
        self.vertex_lines = []
        self.normal_lines = []
        self.selected_vertices = set()
        self.other_vertices = set()
        self.selected_normals = set()
        self.other_normals = set()
        group = ""
        for index, line in enumerate(self.lines):
            tokens = line.split()
            if not tokens:
                continue
            if tokens[0] == "v":
                self.vertex_lines.append(index)
                self.vertices.append(tuple(map(float, tokens[1:4])))
            elif tokens[0] == "vn":
                self.normal_lines.append(index)
                self.normals.append(tuple(map(float, tokens[1:4])))
            elif tokens[0] == "g":
                group = tokens[1]
            elif tokens[0] == "f":
                selected = group in selected_groups
                vertex_set = self.selected_vertices if selected else self.other_vertices
                normal_set = self.selected_normals if selected else self.other_normals
                for token in tokens[1:]:
                    parts = token.split("/")
                    v = int(parts[0])
                    assert v > 0, "Expected positive, absolute OBJ vertex indices"
                    vertex_set.add(v - 1)
                    if len(parts) > 2 and parts[2]:
                        n = int(parts[2])
                        assert n > 0, "Expected positive OBJ normal indices"
                        normal_set.add(n - 1)
        assert self.selected_vertices, "Bogie group was not found"
        assert not self.selected_vertices & self.other_vertices, "Bogie shares body vertices"
        assert not self.selected_normals & self.other_normals, "Bogie shares body normals"

    def tread_centres(self, tread_bottom: tuple[float, ...]) -> tuple[float, float]:
        # In these meshes the bottom of each tread is a sampled circle vertex.
        # HCMT's deeper flange is deliberately excluded by its separate Y value.
        x_values = [self.vertices[i][0] for i in self.selected_vertices
                    if any(abs(self.vertices[i][1] - y) < 0.000002 for y in tread_bottom)]
        sides = ([x for x in x_values if x < 0], [x for x in x_values if x > 0])
        assert all(sides), "Could not identify both wheel treads"
        return tuple((min(side) + max(side)) / 2 for side in sides)

    def scale_x(self, factor: float) -> str:
        lines = self.lines.copy()
        for vertex in self.selected_vertices:
            index = self.vertex_lines[vertex]
            old = lines[index]
            tokens = old.split()
            # Preserve the Y/Z coordinate strings exactly, including precision.
            x = self.vertices[vertex][0] * factor
            tokens[1] = format(x, ".9f").rstrip("0").rstrip(".") or "0"
            lines[index] = " ".join(tokens) + ("\r\n" if old.endswith("\r\n") else "\n")
        for normal in self.selected_normals:
            index = self.normal_lines[normal]
            old = lines[index]
            x, y, z = self.normals[normal]
            # Normals use the inverse transpose of the nonuniform scale.
            x /= factor
            length = math.sqrt(x*x + y*y + z*z)
            values = (x / length, y / length, z / length)
            lines[index] = "vn " + " ".join(format(v, ".9f").rstrip("0").rstrip(".") or "0"
                                             for v in values)
            lines[index] += "\r\n" if old.endswith("\r\n") else "\n"
        changed = {self.vertex_lines[i] for i in self.selected_vertices}
        changed.update(self.normal_lines[i] for i in self.selected_normals)
        assert all(a == b for i, (a, b) in enumerate(zip(self.lines, lines)) if i not in changed)
        return "".join(lines)


def targets():
    for train in ("comeng", "siemens", "xtrapolis"):
        for path in sorted((PACK / ("melbourne_" + train)).glob("*.obj")):
            # The lower ring at -0.780193 is the inboard flange; the running
            # tread is at -0.737038 and spans |X|=0.803517..0.873517 on average.
            yield path, {"dt71", "m_dt71"}, (-0.737038,), 0.838517
    for path in sorted((PACK / "melbourne_hcmt").glob("bogie_*.obj")):
        # HCMT has a conical tread: its two sides have different radii.
        yield path, {"bogie"}, (0.0, 0.011), 0.853500


def check_rail_reference():
    rail = ROOT / "fabric/src/main/resources/assets/mtr/models/rail/rail.obj"
    heads = []
    for line in rail.read_text().splitlines():
        if line.startswith("v "):
            x, y, _ = map(float, line.split()[1:])
            if abs(y - 0.264280) < 1e-8 and x > 0:
                heads.append(x)
    assert abs(min(heads) - RAIL_INNER) < 1e-7
    assert abs(max(heads) - RAIL_OUTER) < 1e-7


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="convert originals in place; safe to repeat")
    args = parser.parse_args()
    check_rail_reference()
    count = 0
    for path, groups, bottom, original_centre in targets():
        with path.open(encoding="utf-8", newline="") as stream:
            original = stream.read()
        mesh = Obj(original, groups)
        left, right = mesh.tread_centres(bottom)
        measured = (right - left) / 2
        if abs(measured - TREAD_CENTRE) < 0.000002:
            action = "checked"
        else:
            assert abs(measured - original_centre) < 0.000002, (path, "unexpected gauge", measured)
            assert args.apply, f"{path.name} still has broad-gauge bogies; run with --apply"
            converted = mesh.scale_x(TREAD_CENTRE / measured)
            result = Obj(converted, groups)
            for i, before in enumerate(mesh.vertices):
                after = result.vertices[i]
                assert before[1:] == after[1:], "Wheel diameter/wheelbase changed"
                if i not in mesh.selected_vertices:
                    assert before == after, "Body geometry changed"
            left, right = result.tread_centres(bottom)
            assert abs((right - left) / 2 - TREAD_CENTRE) < 0.000002
            # The tiny 0.027 mm inherited asymmetry in the legacy OBJ is retained.
            assert abs((right + left) / 2) < 0.00003
            with path.open("w", encoding="utf-8", newline="") as stream:
                stream.write(converted)
            action = "converted"
        count += 1
        print(f"{action}: {path.parent.name}/{path.name}: tread centres {left:.6f}, {right:.6f} m")
    assert count == 11, f"Expected all 9 legacy car meshes and 2 HCMT bogies, found {count}"
    print(f"PASS: {count} assets; default MTR rail-head centre ±{TREAD_CENTRE:.7f} m")


if __name__ == "__main__":
    main()
