#!/usr/bin/env python3
"""Align the Victorian pack's existing bogies with MTR's standard rail.

Only bogie vertex X coordinates and their inverse-transpose normals change.
The wheel contact band is measured from connected wheel/flange geometry,
not from the suspension frame width. Input can be the original or an already
converted pack; running the conversion again does not narrow it twice.

Python 3.10+, standard library only. Example:
  python tools/victrains/standardize_bogies.py --source resourcepacksforgpt/MTR_VicTrains_RP.zip \
    --output build/vlocity/pack --report build/vlocity/bogie-gauge.json
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
from zipfile import ZipFile


# Measured from assets/mtr/models/rail/rail.obj, top running surface.
RAIL_INNER_X = 0.717500
RAIL_OUTER_X = 0.785883
RAIL_CENTRE_X = (RAIL_INNER_X + RAIL_OUTER_X) / 2

MODELS = {
    **{
        f"assets/mtr/melbourne_{family}/{stem}_{car}.obj":
        ("m_dt71" if car == "m" else "dt71", 8)
        for family, stem in (("comeng", "comeng"), ("siemens", "siemens"), ("xtrapolis", "xtrapolis"))
        for car in ("m", "mc", "mc_back")
    },
    "assets/mtr/melbourne_hcmt/bogie_motor.obj": ("bogie", 4),
    "assets/mtr/melbourne_hcmt/bogie_trailer.obj": ("bogie", 4),
}


@dataclass
class Face:
    group: str
    vertices: list[int]
    normals: list[int]


class Obj:
    def __init__(self, data: bytes):
        self.lines = data.decode("utf-8").splitlines(keepends=True)
        self.vertices: list[tuple[float, float, float]] = []
        self.normals: list[tuple[float, float, float]] = []
        self.vertex_lines: list[int] = []
        self.normal_lines: list[int] = []
        self.faces: list[Face] = []
        group = ""
        for line_number, line in enumerate(self.lines):
            fields = line.split()
            if not fields:
                continue
            if fields[0] == "v":
                self.vertex_lines.append(line_number)
                self.vertices.append(tuple(map(float, fields[1:4])))
            elif fields[0] == "vn":
                self.normal_lines.append(line_number)
                self.normals.append(tuple(map(float, fields[1:4])))
            elif fields[0] in ("g", "o"):
                group = " ".join(fields[1:])
            elif fields[0] == "f":
                vertices, normals = [], []
                for field in fields[1:]:
                    indices = field.split("/")
                    vertices.append(self.index(indices[0], len(self.vertices)))
                    if len(indices) > 2 and indices[2]:
                        normals.append(self.index(indices[2], len(self.normals)))
                self.faces.append(Face(group, vertices, normals))

    @staticmethod
    def index(value: str, count: int) -> int:
        index = int(value)
        return index - 1 if index > 0 else count + index

    def selected(self, group: str) -> tuple[set[int], set[int]]:
        selected_vertices, selected_normals = set(), set()
        other_vertices, other_normals = set(), set()
        for face in self.faces:
            vertices, normals = (selected_vertices, selected_normals) if face.group == group else (other_vertices, other_normals)
            vertices.update(face.vertices)
            normals.update(face.normals)
        if not selected_vertices:
            raise ValueError(f"Missing bogie group: {group}")
        if selected_vertices & other_vertices or selected_normals & other_normals:
            raise ValueError(f"Bogie {group} shares vertices/normals with another group; refusing to alter the body")
        return selected_vertices, selected_normals

    def components(self, group: str) -> list[set[int]]:
        selected, _ = self.selected(group)
        parent = {index: index for index in selected}

        def find(index: int) -> int:
            while parent[index] != index:
                parent[index] = parent[parent[index]]
                index = parent[index]
            return index

        for face in self.faces:
            if face.group == group:
                root = find(face.vertices[0])
                for index in face.vertices[1:]:
                    parent[find(index)] = root
        components = defaultdict(set)
        for index in selected:
            components[find(index)].add(index)
        return list(components.values())


def wheel_treads(obj: Obj, group: str, expected_wheels: int) -> tuple[float, list[dict]]:
    """Measure each wheel's exposed running band outside its larger flange.

    Wheel and flange meshes are recognized by their circular Y/Z extents.
    The largest-radius rings identify the flange; its outboard edge bounds
    the tread on the inside. The tyre's outboard edge bounds the outside.
    Connected tyre/flange pieces with the same axle position are combined.
    """
    wheel_components = []
    for component in obj.components(group):
        points = [obj.vertices[index] for index in component]
        low = [min(point[axis] for point in points) for axis in range(3)]
        high = [max(point[axis] for point in points) for axis in range(3)]
        width, height, length = [high[axis] - low[axis] for axis in range(3)]
        if len(component) >= 40 and 0.005 < width < 0.3 and 0.75 < height < 1.2 and abs(height - length) < 0.002:
            wheel_components.append((component, low, high))
    if not wheel_components:
        raise ValueError("Cannot identify circular wheel geometry")
    centre_x = (min(low[0] for _, low, _ in wheel_components) + max(high[0] for _, _, high in wheel_components)) / 2
    wheels = defaultdict(set)
    for component, low, high in wheel_components:
        side = 1 if (low[0] + high[0]) / 2 > centre_x else -1
        axle_z = round((low[2] + high[2]) / 2, 3)
        wheels[(side, axle_z)].update(component)
    if len(wheels) != expected_wheels:
        raise ValueError(f"Expected {expected_wheels} wheels, identified {len(wheels)}")
    treads = []
    for (side, axle_z), indices in sorted(wheels.items()):
        points = [obj.vertices[index] for index in indices]
        axle_y = (min(point[1] for point in points) + max(point[1] for point in points)) / 2
        exact_axle_z = (min(point[2] for point in points) + max(point[2] for point in points)) / 2
        rings = defaultdict(float)
        for x, y, z in points:
            distance = round(abs(x - centre_x), 9)
            rings[distance] = max(rings[distance], math.hypot(y - axle_y, z - exact_axle_z))
        maximum_radius = max(rings.values())
        flange_outer = max(distance for distance, radius in rings.items() if maximum_radius - radius < 0.0001)
        tyre_outer = max(rings)
        if not 0.02 < tyre_outer - flange_outer < 0.2:
            raise ValueError(f"Unrecognized wheel tread profile at axle {axle_z}: {rings}")
        treads.append({
            "side": side, "axle_z": axle_z, "axle_y": axle_y,
            "inner": flange_outer, "outer": tyre_outer,
            "contact": (flange_outer + tyre_outer) / 2,
            "diameter_including_flange": maximum_radius * 2,
        })
    contacts = [tread["contact"] for tread in treads]
    if max(contacts) - min(contacts) > 0.00001:
        raise ValueError(f"Wheel contact centres differ within {group}: {contacts}")
    return centre_x, treads


def transformed_normal(normal: tuple[float, float, float], scale: float) -> tuple[float, float, float]:
    x, y, z = normal
    values = (x / scale, y, z)
    length = math.sqrt(sum(value * value for value in values))
    if length == 0:
        raise ValueError("Zero-length OBJ normal")
    return tuple(value / length for value in values)


def number(value: float) -> str:
    result = f"{value:.9f}".rstrip("0").rstrip(".")
    return "0" if result in ("", "-0") else result


def convert(data: bytes, group: str, expected_wheels: int) -> tuple[bytes, dict]:
    original = Obj(data)
    selected_vertices, selected_normals = original.selected(group)
    centre_x, treads = wheel_treads(original, group, expected_wheels)
    contact = sum(tread["contact"] for tread in treads) / len(treads)
    scale = RAIL_CENTRE_X / contact
    already_standard = abs(contact - RAIL_CENTRE_X) < 0.000001 and abs(centre_x) < 0.0000001
    lines = original.lines.copy()
    if not already_standard:
        for index in selected_vertices:
            line_index = original.vertex_lines[index]
            line = lines[line_index]
            fields = line.split()
            fields[1] = number((original.vertices[index][0] - centre_x) * scale)
            newline = "\r\n" if line.endswith("\r\n") else "\n" if line.endswith("\n") else ""
            lines[line_index] = " ".join(fields) + newline
        for index in selected_normals:
            line_index = original.normal_lines[index]
            line = lines[line_index]
            newline = "\r\n" if line.endswith("\r\n") else "\n" if line.endswith("\n") else ""
            lines[line_index] = "vn " + " ".join(number(value) for value in transformed_normal(original.normals[index], scale)) + newline
    result = "".join(lines).encode("utf-8")
    converted = Obj(result)
    target_centre, target_treads = wheel_treads(converted, group, expected_wheels)
    allowed_lines = {original.vertex_lines[index] for index in selected_vertices} | {original.normal_lines[index] for index in selected_normals}
    if len(original.lines) != len(converted.lines):
        raise AssertionError("OBJ line count changed")
    for index, (before, after) in enumerate(zip(original.lines, converted.lines)):
        if index not in allowed_lines and before != after:
            raise AssertionError(f"Non-bogie data changed at OBJ line {index + 1}")
    for index, (before, after) in enumerate(zip(original.vertices, converted.vertices)):
        if before[1:] != after[1:] or (index not in selected_vertices and before != after):
            raise AssertionError("Body, wheel diameter, height or wheelbase changed")
    for tread in target_treads:
        if abs(tread["contact"] - RAIL_CENTRE_X) > 0.000001:
            raise AssertionError("Wheel tread is not centred on the standard rail head")
        if not tread["inner"] < RAIL_CENTRE_X < tread["outer"]:
            raise AssertionError("Rail centre falls outside the running tread")
    if abs(target_centre) > 0.000001:
        raise AssertionError("Bogie is not centred on the track")
    return result, {
        "group": group, "wheel_count": expected_wheels,
        "source_centre_x": centre_x, "source_contact_half_spacing": contact,
        "lateral_scale": 1.0 if already_standard else scale,
        "target_contact_half_spacing": RAIL_CENTRE_X,
        "tread_inner": target_treads[0]["inner"], "tread_outer": target_treads[0]["outer"],
        "vertices": len(selected_vertices), "normals": len(selected_normals),
        "source_sha256": hashlib.sha256(data).hexdigest(),
        "output_sha256": hashlib.sha256(result).hexdigest(),
        "body_uv_faces_y_z_unchanged": True,
        "already_standard": already_standard,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True, help="Original or converted Victorian resource-pack ZIP")
    parser.add_argument("--output", type=Path, required=True, help="Unpacked output pack directory")
    parser.add_argument("--report", type=Path, help="Optional measurement/validation JSON")
    parser.add_argument("--check", action="store_true", help="Validate output files without writing them")
    args = parser.parse_args()
    report = {"rail_inner_x": RAIL_INNER_X, "rail_outer_x": RAIL_OUTER_X, "models": {}}
    with ZipFile(args.source) as archive:
        for name, (group, count) in MODELS.items():
            converted, model_report = convert(archive.read(name), group, count)
            # Check idempotency against the converted bytes, not just repeat
            # execution with a pristine input archive.
            repeated, _ = convert(converted, group, count)
            if repeated != converted:
                raise AssertionError(f"Conversion is not idempotent: {name}")
            destination = args.output / name
            if args.check:
                if destination.read_bytes() != converted:
                    raise AssertionError(f"Converted output differs: {name}")
            else:
                destination.parent.mkdir(parents=True, exist_ok=True)
                destination.write_bytes(converted)
            report["models"][name] = model_report
    if args.report and not args.check:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"validated_models": len(MODELS), "target_contact_half_spacing": RAIL_CENTRE_X, "check_only": args.check}))


if __name__ == "__main__":
    main()
