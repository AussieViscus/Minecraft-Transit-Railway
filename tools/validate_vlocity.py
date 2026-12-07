#!/usr/bin/env python3
"""Static integration checks against MTR's actual model/resource conventions.

Checks the packaged files, not just the generator's intended output. This does
not replace a Minecraft render/boarding/sound test; use it before that test to
catch broken resource links, missing mesh groups and backwards door animation.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
import subprocess
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from vlocity_integration import ASSETS, PACK, ROOT, DOORS, DOOR_WIDTHS, FLOOR, LENGTHS, PIVOTS, SALOON_PIDS, SPEED_PITCH, BOGIE_POSITIONS


def load(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def resource_path(resource):
    namespace, relative = resource.split(":", 1)
    options = [PACK / "assets" / namespace / relative,
               ROOT / "fabric/src/main/resources/assets" / namespace / relative]
    for path in options:
        if path.is_file():
            return path
    raise AssertionError(f"Missing resource: {resource}")


def obj_groups(path):
    vertices, texcoords, normals = [], [], []
    groups: dict[str, list[tuple[float, float, float]]] = {}
    current = ""
    materials = []
    for line in path.read_text(encoding="utf-8").splitlines():
        words = line.split()
        if not words:
            continue
        if words[0] == "v":
            value = tuple(map(float, words[1:4]))
            assert len(value) == 3 and all(math.isfinite(x) for x in value), f"Invalid vertex in {path.name}"
            vertices.append(value)
        elif words[0] == "vt":
            texcoords.append(tuple(map(float, words[1:3])))
        elif words[0] == "vn":
            normals.append(tuple(map(float, words[1:4])))
        elif words[0] == "g":
            current = words[1]
        elif words[0] == "mtllib":
            materials.extend(words[1:])
        elif words[0] == "f":
            assert current, f"Ungrouped face in {path.name}"
            assert len(words) >= 4, f"Degenerate face in {path.name}"
            for vertex in words[1:]:
                parts = vertex.split("/")
                index = int(parts[0])
                assert index != 0 and -len(vertices) <= index <= len(vertices), f"Invalid face index in {path.name}"
                groups.setdefault(current, []).append(vertices[index - 1 if index > 0 else index])
                if len(parts) > 1 and parts[1]:
                    uv = int(parts[1])
                    assert uv != 0 and -len(texcoords) <= uv <= len(texcoords), f"Missing UV in {path.name}"
                if len(parts) > 2 and parts[2]:
                    normal = int(parts[2])
                    assert normal != 0 and -len(normals) <= normal <= len(normals), f"Missing normal in {path.name}"
    for material in materials:
        mtl = path.parent / material
        assert mtl.is_file(), f"Missing material {mtl}"
        for line in mtl.read_text(encoding="utf-8").splitlines():
            if line.startswith("map_Kd "):
                texture = line.split(maxsplit=1)[1]
                if texture != "default.png":
                    assert (mtl.parent / texture).is_file(), f"Missing texture: {texture}"
    return groups


def midpoint(points, axis):
    vals = [p[axis] for p in points]
    return (min(vals) + max(vals)) / 2


def close(a, b, tolerance=.025):
    return abs(a - b) <= tolerance


def validate(runtime_only=False):
    manifest = load(PACK / "assets/mtr/mtr_custom_resources.json")
    all_ids = [v["id"] for v in manifest["vehicles"]]
    assert len(all_ids) == len(set(all_ids)), "Duplicate vehicle IDs"
    vehicles = {v["id"].split("_")[2]: v for v in manifest["vehicles"] if v["id"].startswith("vline_vlocity_")}
    assert set(vehicles) == {"dmd", "tm", "dm"}, "Expected three separate VLocity carriages"

    # Regression check: resource additions must not alter any existing train.
    relative = "resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318/assets/mtr/mtr_custom_resources.json"
    original = json.loads(subprocess.check_output(["git", "show", "HEAD:" + relative], cwd=ROOT, encoding="utf-8"))
    originals = {v["id"]: v for v in original["vehicles"] if not v["id"].startswith("vline_vlocity_")}
    existing = {v["id"]: v for v in manifest["vehicles"] if not v["id"].startswith("vline_vlocity_")}
    assert originals == existing, "An unrelated vehicle registration changed"
    assert {k: v for k, v in original.items() if k != "vehicles"} == {k: v for k, v in manifest.items() if k != "vehicles"}, "Other resource sections changed"

    template = load(ROOT / "fabric/src/main/vehicle_templates/12_class_802.json")
    diesel_vehicles = [v for v in template["vehicles"] if v.get("bveSoundBaseResource") == "iet_diesel"]
    assert diesel_vehicles, "Built-in Class 802 diesel sound profile not found"
    for car, v in vehicles.items():
        assert v["bveSoundBaseResource"] == "iet_diesel", f"Wrong diesel profile: {car}"
        assert not v.get("legacySpeedSoundBaseResource"), f"Legacy sound override: {car}"
        assert v["length"] == LENGTHS[car] and v["width"] == 2.92, f"Wrong body dimensions: {car}"
        assert [v['bogie1Position'], v['bogie2Position']] == list(BOGIE_POSITIONS[car]), f"Bogies do not match donor wheel arches: {car}"
        if not runtime_only:
            donor = load(ASSETS / 'geometry_manifest.json')
            assert close(FLOOR, donor['floor'], 1e-5), 'Interaction floor differs from measured donor floor'
            assert all(close(a, b, .003) for a, b in zip(DOORS[car], donor['cars'][car]['doors'])), f"Doorways differ from measured donor: {car}"
        assert v["hasGangway1"] == (car != "dmd") and v["hasGangway2"] == (car != "dm"), f"Nose gangway: {car}"
        assert not any("limit" in key.lower() or "consist" in key.lower() for key in v), f"Unexpected consist constraint: {car}"
        for m in v["models"] + v["bogie1Models"] + v["bogie2Models"]:
            props = load(resource_path(m["modelPropertiesResource"]))
            positions = load(resource_path(m["positionDefinitionsResource"]))
            position_names = {p["name"] for p in positions["positionDefinitions"]}
            if m["modelResource"].endswith(".bbmodel"):
                bb = load(resource_path(m["modelResource"]))
                group_names = {g["name"] for g in bb["outliner"]}
                element_ids = {e["uuid"] for e in bb["elements"]}
                for g in bb["outliner"]:
                    assert set(g["children"]) <= element_ids, f"Missing BB element in {car}/{g['name']}"
            elif not runtime_only:
                group_names = set(obj_groups(resource_path(m["modelResource"])))
            else:
                group_names = {n for p in props["parts"] for n in p["names"]}
            for p in props["parts"]:
                assert set(p["names"]) <= group_names, f"Missing mesh group in {m['modelResource']}: {p['names']}"
                assert set(p["positionDefinitions"]) <= position_names, f"Missing position definition in {car}"
                if p.get("type") in ("DISPLAY", "CAB_DISPLAY", "FLOOR", "DOORWAY"):
                    assert m["modelResource"].endswith(".bbmodel"), "Interactive parts cannot be OBJ"
            if not runtime_only:
                resource_path(m["textureResource"])
                for key, val in props.items():
                    if key.startswith("gangway") and key.endswith("Resource"):
                        resource_path(val)

        bb = load(ASSETS / f"interaction_{car}.bbmodel")
        props = load(ASSETS / f"interaction_{car}.json")
        groups = {g["name"]: [e for e in bb["elements"] if e["uuid"] in g["children"]] for g in bb["outliner"]}
        assert len(groups["doorways"]) == 4, f"Wrong boarding doorway count: {car}"
        assert len(groups["side_pid"]) == 4 and len(groups["saloon_pid"]) == 2, f"Wrong PID count: {car}"
        if not runtime_only:
            housings = {g: [(-x, y, -z) for x, y, z in ps] for g, ps in obj_groups(ASSETS / f'display_housings_{car}.obj').items()}
            if car != 'tm':
                housings['cab_overlay'] = [(-x, y, -z) for x, y, z in obj_groups(ASSETS / 'cab_overlay.obj')['cab_overlay']]
        # IDrawing's quads face local -Z. Blockbench rotations negate Y yaw,
        # while the authoring/render conversion negates X/Y. Check the actual
        # outward normal, rather than relying on group names or UV convention.
        for e in groups["side_pid"] + groups["saloon_pid"] + groups.get("cab_speed", []):
            pitch, yaw = [math.radians(v) for v in e.get("rotation", [0, 0, 0])[:2]]
            normal = (-math.sin(yaw) * math.cos(pitch), math.sin(pitch), -math.cos(yaw) * math.cos(pitch))
            centre = [n / 16 for n in e["origin"]]
            if e in groups["side_pid"]:
                assert normal[0] * centre[0] > 1, f"Side PID faces into train: {car}"
                expected_normal = (math.copysign(1, centre[0]), 0, 0)
            elif e in groups["saloon_pid"]:
                sign = math.copysign(1, centre[2] - SALOON_PIDS[car][2])
                assert normal[2] * sign > .99, f"Saloon PID face points inside housing: {car}"
                expected_normal = (0, 0, sign)
            else:
                assert normal[2] > .90 and normal[1] > .3, f"Speedometer does not follow sloped donor desk: {car}"
                expected_normal = (0, math.sin(math.radians(SPEED_PITCH)), math.cos(math.radians(SPEED_PITCH)))
            if not runtime_only:
                if e in groups['side_pid']:
                    points = [p for p in housings['side_housings'] if abs(p[2] - centre[2]) < .65 and p[0]*centre[0] > 0]
                else:
                    points = housings['saloon_housing' if e in groups['saloon_pid'] else 'cab_overlay']
                text_depth = sum(a*b for a,b in zip(centre, normal))
                backing_depth = max(sum(a*b for a,b in zip(p, normal)) for p in points)
                assert text_depth - backing_depth > .0005, f"Live text is behind its physical black housing: {car}/{e['name']}"
            if car == "dm":
                normal = (-normal[0], normal[1], -normal[2])
                expected_normal = (-expected_normal[0], expected_normal[1], -expected_normal[2])
            assert sum(a * b for a, b in zip(normal, expected_normal)) > .99, "Reversed PID face normal mismatch"
        for p in props["parts"]:
            if p.get("type") == "DISPLAY":
                assert p["displayColor"] == "FF9F22" and p["displayOptions"] == ["SCROLL_NORMAL"], "Wrong PID style"
        if car != "tm":
            assert len(groups["cab_speed"]) == 1 and groups["cab_floor"], "Missing cab speed/floor"
            speed = next(p for p in props["parts"] if "cab_speed" in p["names"])
            assert speed["type"] == "CAB_DISPLAY" and speed["displayType"] == "SPEED_KMH", "Static speedometer"
        for e in groups["doorways"]:
            assert close(e["from"][1] / 16, FLOOR) and close(e["to"][1] / 16, FLOOR), "Doorway height differs from floor"
            assert close((e["to"][2] - e["from"][2]) / 16, DOOR_WIDTHS[car]), "Doorway width differs from door"
        ex = load(ASSETS / f"exterior_{car}.json")
        door_parts = {p["names"][0]: p for p in ex["parts"] if p.get("doorZMultiplier")}
        assert len(door_parts) == 8, f"Door inner/outer bindings missing: {car}"
        actual_groups = {} if runtime_only else obj_groups(ASSETS / f"exterior_{car}.obj")
        reverse = car == "dm"
        for side, label in [(-1, "n"), (1, "p")]:
            for index, z in enumerate(DOORS[car], 1):
                prefix = "reverse_" if reverse else ""
                outside = door_parts[f"{prefix}door_x{label}_{index}"]
                inside = door_parts[f"{prefix}door_inside_x{label}_{index}"]
                for key in ("doorXMultiplier", "doorZMultiplier", "positionDefinitions"):
                    assert outside[key] == inside[key], f"Inside/outside door animation diverges: {car}/{index}"
                expected_side = -side if reverse else side
                expected_z = -z if reverse else z
                # Renderer X is opposite the authoring X; Z is unchanged.
                assert math.copysign(1, -outside["doorXMultiplier"]) == expected_side, "Door plugs into saloon"
                assert abs(outside["doorZMultiplier"]) / 16 > DOOR_WIDTHS[car], "Door does not clear doorway"
                assert outside["positionDefinitions"] == ["fixed"], "Door is transformed twice"
                if not runtime_only:
                    points = [(-x, y, -zv) for x, y, zv in actual_groups[outside["names"][0]]]
                    assert close(midpoint(points, 0), expected_side * 1.46, .15), f"Door on wrong side: {car}/{label}/{index}"
                    assert close(midpoint(points, 2), expected_z, .08), f"Door misses doorway: {car}/{label}/{index}"
                    assert min(p[1] for p in points) <= FLOOR + .05, "Door bottom leaves a gap"
                    # Inspect packaged housings and actual leaf vertices. A
                    # fixed PID must stay visible through the entire plug/
                    # slide cycle, not only while the doors are closed.
                    display_centres = [tuple(n / 16 for n in e['origin']) for e in groups['side_pid']]
                    if reverse:
                        display_centres = [(-x, y, -pz) for x, y, pz in display_centres]
                    centre = min((p for p in display_centres if p[0] * expected_side > 0), key=lambda p: abs(p[2] - expected_z))
                    housing_points = [(-x, y, -pz) if reverse else (x, y, pz) for x, y, pz in housings['side_housings']]
                    housing_points = [p for p in housing_points if p[0] * expected_side > 0 and abs(p[2] - centre[2]) < .65]
                    stroke = outside['doorZMultiplier'] / 16
                    sweep_min = min(p[2] for p in points) + min(0, stroke)
                    sweep_max = max(p[2] for p in points) + max(0, stroke)
                    housing_min = min(p[2] for p in housing_points)
                    housing_max = max(p[2] for p in housing_points)
                    gap = max(housing_min - sweep_max, sweep_min - housing_max)
                    assert gap > .075, f"Side PID intersects opening door sweep: {car}/{label}/{index}"

    controls = load(ASSETS / "cab_controls.json")["parts"]
    assert {p["cabControl"] for p in controls} == {"POWER_BRAKE_LEVER", "EMERGENCY_BRAKE_BUTTON"}
    for reverse in (False, True):
        definitions = load(ASSETS / ("reverse.json" if reverse else "forward.json"))["positionDefinitions"]
        for name, (x, y, z) in PIVOTS.items():
            definition = next(d for d in definitions if d["name"] == name)
            flipped = "positionsFlipped" in definition
            p = definition["positionsFlipped" if flipped else "positions"][0]
            # Reproduce the dedicated cab-control pivot transform in ModelPropertiesPart.
            iterated_x = -p["x"] if flipped else p["x"]
            runtime = ((-iterated_x if flipped else iterated_x) / 16, p["y"] / 16,
                       (-p["z"] if flipped else p["z"]) / 16)
            expected = (x if reverse else -x, -y, -z if reverse else z)
            assert all(close(a, b, 1e-6) for a, b in zip(runtime, expected)), "Cab control pivot mismatch"
            if name == "power_brake_lever" and not runtime_only:
                points = obj_groups(ASSETS / "cab_controls.obj")[name]
                top = max(y for _, y, _ in points)
                grip = [p for p in points if p[1] > top - .02]
                # Mesh import applies X180 before CabControl.apply rotates X.
                ry = -sum(p[1] for p in grip) / len(grip)
                rz = -sum(p[2] for p in grip) / len(grip)
                neutral_z = -rz if flipped else rz
                for angle, direction in [(25, 1), (-25, -1), (-40, -1)]:
                    theta = math.radians(angle)
                    rotated_z = ry * math.sin(theta) + rz * math.cos(theta)
                    if flipped:
                        rotated_z = -rotated_z
                    toward_saloon = (rotated_z - neutral_z) * (-1 if reverse else 1)
                    assert toward_saloon * direction > .01, "VLocity PBC must pull back for power and push forward for brake/emergency"

    print("PASS: 3 diesel carriages; unchanged existing registrations; 12 boarding doors; 12 side and 6 interior PID faces; cab speed/control bindings; resource and geometry alignment" + (" (runtime-only, visual assets not checked)." if runtime_only else "; power-pullback/brake-pushforward in both cabs."))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime-only", action="store_true", help="check interaction/registration before visual assets are generated")
    validate(parser.parse_args().runtime_only)
