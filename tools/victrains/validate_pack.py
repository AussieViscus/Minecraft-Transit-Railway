#!/usr/bin/env python3
"""Validate a VLocity resource-pack directory or ZIP without modifying it.

Checks MTR resource resolution, OBJ materials/groups, Blockbench interactions,
diesel sound selection, display configuration, carriage geometry and repeated
three-car formations. With --base, also checks existing registrations and the
precise bogie-only geometry changes against the original Victorian pack.
"""

from __future__ import annotations

import argparse
import json
import math
import posixpath
import shlex
import sys
from pathlib import Path
from zipfile import ZipFile

from standardize_bogies import MODELS as ORIGINAL_BOGIES, convert as convert_bogie


REGISTRY = "assets/mtr/mtr_custom_resources.json"
VLOCITY_IDS = ("vline_vlocity_front", "vline_vlocity_middle", "vline_vlocity_rear")
EXPECTED_GANGWAYS = ((False, True), (True, True), (True, False))
DIMENSION_FIELDS = ("length", "width", "bogie1Position", "bogie2Position", "couplingPadding1", "couplingPadding2")


class ValidationError(ValueError):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValidationError(message)


class Pack:
    def __init__(self, path: Path):
        self.path = path
        self.archive = None
        if path.is_dir():
            self.names = {item.relative_to(path).as_posix() for item in path.rglob("*") if item.is_file()}
        else:
            require(path.is_file(), f"Pack does not exist: {path}")
            self.archive = ZipFile(path)
            entries = [entry.filename for entry in self.archive.infolist() if not entry.is_dir()]
            require(len(entries) == len(set(entries)), "Pack ZIP contains duplicate file names")
            self.names = set(entries)
        for name in self.names:
            require(not name.startswith("/") and ".." not in name.split("/"), f"Unsafe pack path: {name}")

    def read(self, name: str) -> bytes:
        require(name in self.names, f"Missing pack file: {name}")
        return self.archive.read(name) if self.archive else (self.path / name).read_bytes()

    def close(self) -> None:
        if self.archive:
            self.archive.close()


class Resources:
    def __init__(self, pack: Pack, repo: Path):
        self.pack = pack
        self.builtins = repo / "fabric/src/main/resources"
        self.builtin_names = {item.relative_to(self.builtins).as_posix() for item in self.builtins.rglob("*") if item.is_file()}
        self.resolved = set()

    def read(self, name: str) -> bytes:
        if name in self.pack.names:
            data = self.pack.read(name)
        elif name in self.builtin_names:
            data = (self.builtins / name).read_bytes()
        else:
            raise ValidationError(f"Missing resource: {name}")
        self.resolved.add(name)
        return data

    @staticmethod
    def identifier(value: str, texture: bool = False) -> str:
        require(isinstance(value, str) and ":" in value, f"Invalid resource identifier: {value!r}")
        namespace, path = value.split(":", 1)
        require(bool(namespace) and bool(path) and not path.startswith("/") and ".." not in path.split("/"), f"Invalid resource identifier: {value}")
        if texture and not Path(path).suffix:
            path += ".png"
        return f"assets/{namespace}/{path}"

    def resource(self, identifier: str, texture: bool = False) -> tuple[str, bytes]:
        name = self.identifier(identifier, texture)
        return name, self.read(name)


def read_json(data: bytes, name: str) -> dict:
    try:
        result = json.loads(data)
    except (ValueError, UnicodeError) as error:
        raise ValidationError(f"Invalid JSON in {name}: {error}") from error
    require(isinstance(result, dict), f"Expected a JSON object in {name}")
    return result


def relative_resource(parent: str, relative: str) -> str:
    require(not relative.startswith(("/", "\\")) and ":" not in relative, f"Invalid material path: {relative}")
    path = posixpath.normpath(posixpath.join(posixpath.dirname(parent), relative.replace("\\", "/")))
    require(path.startswith("assets/") and ".." not in path.split("/"), f"Material path escapes assets: {relative}")
    return path


def wavefront_tokens(line: str) -> list[str]:
    """Keep MTR material tags such as glass#translucent intact.

    A comment starts at a whitespace-delimited # outside quotes. shlex's
    comments=True would incorrectly truncate the renderer tag in a name.
    """
    quote = None
    escaped = False
    for index, character in enumerate(line):
        if escaped:
            escaped = False
            continue
        if character == "\\":
            escaped = True
            continue
        if quote:
            if character == quote:
                quote = None
        elif character in ("'", '"'):
            quote = character
        elif character == "#" and (index == 0 or line[index - 1].isspace()):
            line = line[:index]
            break
    return shlex.split(line, comments=False)


def obj_groups(resources: Resources, name: str, data: bytes) -> set[str]:
    groups, used_materials, libraries = set(), set(), []
    counts = {"v": 0, "vt": 0, "vn": 0}
    faces = 0
    for line_number, line in enumerate(data.decode("utf-8").splitlines(), 1):
        fields = line.split()
        if not fields or fields[0].startswith("#"):
            continue
        token = fields[0]
        if token in ("g", "o", "mtllib", "usemtl"):
            fields = wavefront_tokens(line)
        if token in counts:
            counts[token] += 1
            require(all(math.isfinite(float(value)) for value in fields[1:]), f"Non-finite OBJ coordinate: {name}:{line_number}")
        elif token in ("g", "o"):
            groups.add(" ".join(fields[1:]))
        elif token == "mtllib":
            libraries.extend(fields[1:])
        elif token == "usemtl":
            used_materials.add(" ".join(fields[1:]))
        elif token == "f":
            faces += 1
            require(len(fields) >= 4, f"OBJ face has fewer than three vertices: {name}:{line_number}")
            for field in fields[1:]:
                for kind, index in zip(("v", "vt", "vn"), field.split("/")):
                    if index:
                        value = int(index)
                        require(value != 0 and -counts[kind] <= value <= counts[kind], f"Invalid OBJ {kind} index: {name}:{line_number}")
    require(counts["v"] > 0 and faces > 0, f"Empty OBJ: {name}")
    declared_materials = set()
    for library in libraries:
        mtl_name = relative_resource(name, library)
        for line in resources.read(mtl_name).decode("utf-8").splitlines():
            fields = wavefront_tokens(line)
            if not fields:
                continue
            if fields[0] == "newmtl":
                declared_materials.add(" ".join(fields[1:]))
            elif fields[0].startswith("map_") or fields[0].lower() in ("bump", "disp", "decal"):
                # Texture-map options precede the file name. Exported maps
                # use plain or quoted file names, including spaces.
                require(len(fields) >= 2, f"Missing texture-map filename in {mtl_name}")
                resources.read(relative_resource(mtl_name, fields[-1]))
    require(not used_materials or bool(libraries), f"OBJ uses materials but has no mtllib: {name}")
    require(used_materials <= declared_materials, f"Undefined OBJ material(s) in {name}: {sorted(used_materials - declared_materials)}")
    return groups


def blockbench_groups(name: str, data: bytes) -> set[str]:
    model = read_json(data, name)
    elements = model.get("elements", [])
    ids = {element.get("uuid") for element in elements}
    require(None not in ids and len(ids) == len(elements), f"Missing or duplicate Blockbench element UUID in {name}")
    for element in elements:
        for key in ("from", "to"):
            values = element.get(key)
            require(isinstance(values, list) and len(values) == 3 and all(isinstance(value, (int, float)) and math.isfinite(value) for value in values), f"Invalid Blockbench {key} in {name}")

    def check_children(children: list) -> None:
        for child in children:
            if isinstance(child, str):
                require(child in ids, f"Missing Blockbench element {child} in {name}")
            elif isinstance(child, dict):
                check_children(child.get("children", []))
            else:
                raise ValidationError(f"Invalid Blockbench outline child in {name}")

    outlines = model.get("outliner", [])
    require(bool(outlines), f"Empty Blockbench outliner in {name}")
    check_children(outlines)
    # MTR exposes the top-level groups as model property parts.
    return {outline["name"] for outline in outlines if isinstance(outline, dict) and "name" in outline}


def validate_model(resources: Resources, model: dict, vehicle_id: str) -> list[dict]:
    model_name, data = resources.resource(model.get("modelResource", ""))
    texture_name, texture = resources.resource(model.get("textureResource", ""), texture=True)
    require(bool(texture), f"Empty texture: {texture_name}")
    props_name, props_data = resources.resource(model.get("modelPropertiesResource", ""))
    definition_name, definition_data = resources.resource(model.get("positionDefinitionsResource", ""))
    props = read_json(props_data, props_name)
    definitions = read_json(definition_data, definition_name)
    position_names = {definition.get("name") for definition in definitions.get("positionDefinitions", [])}
    if model_name.endswith(".obj"):
        groups = obj_groups(resources, model_name, data)
    elif model_name.endswith(".bbmodel"):
        groups = blockbench_groups(model_name, data)
    else:
        raise ValidationError(f"Unsupported VLocity model format: {model_name}")
    for key, value in props.items():
        if key.endswith("Resource") and value:
            resources.resource(value, texture=True)
    parts = props.get("parts", [])
    require(bool(parts), f"No model property parts: {props_name}")
    for part in parts:
        names = part.get("names", [])
        require(bool(names), f"Empty property group list: {props_name}")
        require(set(names) <= groups, f"Unknown model group(s) in {props_name}: {sorted(set(names) - groups)}")
        for position in part.get("positionDefinitions", []):
            require(not position or position in position_names, f"Unknown position definition {position!r} in {props_name}")
        part_type = part.get("type", "NORMAL")
        if part_type in ("FLOOR", "DOORWAY", "DISPLAY", "CAB_DISPLAY"):
            require(model_name.endswith(".bbmodel"), f"{part_type} must use a Blockbench interaction model: {vehicle_id}")
        if part_type == "DISPLAY" and part.get("displayType") in ("CURRENT_ROUTE_DESTINATION", "NEXT_STATION_VLINE"):
            color = str(part.get("displayColor", "")).lstrip("#").upper()
            cjk_color = str(part.get("displayColorCjk", "")).lstrip("#").upper()
            require(color == "FF9900" and cjk_color in ("", "FF9900"), f"VLocity display must use orange FF9900: {props_name}")
            require(part.get("displayDefaultText") == "Not in service", f"Incorrect out-of-service display text: {props_name}")
            if part.get("displayType") == "NEXT_STATION_VLINE":
                require(part.get("renderStage") == "INTERIOR", f"Next-station display must be interior: {props_name}")
                require("SCROLL_NORMAL" in part.get("displayOptions", []), f"Next-station display must enable normal scrolling: {props_name}")
            else:
                require(not any(option.startswith("SCROLL_") for option in part.get("displayOptions", [])),
                        f"Exterior destination must remain static: {props_name}")
    return parts


def finite_number(vehicle: dict, key: str) -> float:
    value = vehicle.get(key)
    require(isinstance(value, (float, int)) and not isinstance(value, bool) and math.isfinite(value), f"Invalid {key} for {vehicle.get('id')}")
    return float(value)


def formation_report(cars: list[dict]) -> dict:
    result = {}
    for sets in (1, 2, 3, 4, 5):
        sequence = cars * sets
        for index, (first, second) in enumerate(zip(sequence, sequence[1:])):
            expected = index % 3 != 2
            require(first["hasGangway2"] is expected and second["hasGangway1"] is expected, f"Incorrect gangway/cab coupling in {sets * 3}-car formation at join {index + 1}")
        # Mirrors core VehicleCar.getTotalLength(firstCar, lastCar).
        total = sum(car["length"] + (car.get("couplingPadding1", 0) if index else 0) + (car.get("couplingPadding2", 0) if index != len(sequence) - 1 else 0) for index, car in enumerate(sequence))
        unit = sum(car["length"] for car in cars) + cars[0].get("couplingPadding2", 0) + cars[1].get("couplingPadding1", 0) + cars[1].get("couplingPadding2", 0) + cars[2].get("couplingPadding1", 0)
        expected_total = sets * unit + (sets - 1) * (cars[2].get("couplingPadding2", 0) + cars[0].get("couplingPadding1", 0))
        require(math.isclose(total, expected_total, abs_tol=0.000001), "Formation length is not additive")
        result[str(sets * 3)] = {"vehicle_ids": [car["id"] for car in sequence], "length_blocks": round(total, 6), "three_car_units": sets}
    return result


def validate_pack(pack_path: Path, repo: Path, base_path: Path | None = None) -> dict:
    pack = Pack(pack_path)
    base = Pack(base_path) if base_path else None
    try:
        require("pack.mcmeta" in pack.names, "pack.mcmeta is not at the pack root")
        read_json(pack.read("pack.mcmeta"), "pack.mcmeta")
        resources = Resources(pack, repo)
        registry = read_json(pack.read(REGISTRY), REGISTRY)
        all_vehicles = registry.get("vehicles", [])
        vehicles = {vehicle.get("id"): vehicle for vehicle in all_vehicles}
        require(None not in vehicles and len(vehicles) == len(all_vehicles), "Missing or duplicate vehicle ID")
        require(set(VLOCITY_IDS) <= set(vehicles), f"Missing VLocity registrations: {sorted(set(VLOCITY_IDS) - set(vehicles))}")
        diesel = "victrains_vlocity" if "junctions-build.json" in pack.names else "iet_diesel"
        resources.read(f"assets/mtr/sounds/{diesel}/sound.cfg")
        cars, model_count = [], 0
        for vehicle_id, gangways in zip(VLOCITY_IDS, EXPECTED_GANGWAYS):
            vehicle = vehicles[vehicle_id]
            require(vehicle.get("transportMode") == "TRAIN", f"VLocity is not registered as TRAIN: {vehicle_id}")
            require(vehicle.get("bveSoundBaseResource") == diesel, f"Incorrect diesel sound profile for {vehicle_id}, expected {diesel}")
            require((vehicle.get("hasGangway1"), vehicle.get("hasGangway2")) == gangways, f"Incorrect gangway flags for {vehicle_id}")
            length, width = finite_number(vehicle, "length"), finite_number(vehicle, "width")
            require(length > 0 and width > 0, f"Non-positive carriage dimensions: {vehicle_id}")
            bogie1, bogie2 = finite_number(vehicle, "bogie1Position"), finite_number(vehicle, "bogie2Position")
            require(-length / 2 < bogie1 < bogie2 < length / 2, f"Bogie positions outside carriage or reversed: {vehicle_id}")
            for key in ("couplingPadding1", "couplingPadding2"):
                require(finite_number(vehicle, key) >= 0, f"Negative coupling padding: {vehicle_id}")
            parts = []
            for key in ("models", "bogie1Models", "bogie2Models"):
                models = vehicle.get(key, [])
                require(bool(models), f"Missing {key} for {vehicle_id}")
                for model in models:
                    parts.extend(validate_model(resources, model, vehicle_id))
                    model_count += 1
            part_types = {part.get("type", "NORMAL") for part in parts}
            require({"FLOOR", "DOORWAY", "DISPLAY"} <= part_types, f"Missing floor, doorway or display interactions for {vehicle_id}")
            display_types = {part.get("displayType") for part in parts if part.get("type") == "DISPLAY"}
            require({"NEXT_STATION_VLINE", "CURRENT_ROUTE_DESTINATION"} <= display_types, f"Missing destination/next-station board roles for {vehicle_id}")
            require(any(part.get("type") == "DISPLAY" and part.get("displayType") == "CURRENT_ROUTE_DESTINATION" and part.get("renderStage", "EXTERIOR") == "EXTERIOR" for part in parts), f"No exterior destination board for {vehicle_id}")
            cars.append(vehicle)
        front, _, rear = cars
        for first, second in (("length", "length"), ("width", "width"), ("couplingPadding1", "couplingPadding2"), ("couplingPadding2", "couplingPadding1")):
            require(math.isclose(front[first], rear[second], abs_tol=0.000001), f"Front/rear {first}/{second} symmetry mismatch")
        for first, second in (("bogie1Position", "bogie2Position"), ("bogie2Position", "bogie1Position")):
            require(math.isclose(front[first], -rear[second], abs_tol=0.000001), f"Front/rear bogie symmetry mismatch: {first}")
        preserved = 0
        checked_bogies = 0
        if base:
            old_registry = read_json(base.read(REGISTRY), REGISTRY)
            for old in old_registry.get("vehicles", []):
                if old.get("id") in VLOCITY_IDS:
                    continue
                require(old["id"] in vehicles, f"Existing vehicle ID was removed: {old['id']}")
                current = vehicles[old["id"]]
                for field in DIMENSION_FIELDS:
                    require(old.get(field, 0) == current.get(field, 0), f"Existing {field} changed: {old['id']}")
                preserved += 1
            for name, (group, wheels) in ORIGINAL_BOGIES.items():
                expected, _ = convert_bogie(base.read(name), group, wheels)
                require(pack.read(name) == expected, f"Existing model differs from the verified bogie-only conversion: {name}")
                checked_bogies += 1
        return {"valid": True, "vlocity_ids": list(VLOCITY_IDS), "model_references_checked": model_count,
                "resources_resolved": len(resources.resolved), "existing_registrations_preserved": preserved,
                "original_bogie_models_checked": checked_bogies, "base_compared": base is not None,
                "formations": formation_report(cars)}
    finally:
        pack.close()
        if base:
            base.close()


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, required=True)
    parser.add_argument("--base", type=Path)
    parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    try:
        report = validate_pack(args.pack, args.repo, args.base)
    except (ValidationError, OSError, ValueError, KeyError) as error:
        report = {"valid": False, "error": str(error)}
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))
    sys.exit(0 if report["valid"] else 1)


if __name__ == "__main__":
    main()
