"""Connect exported VLocity geometry to native MTR vehicles and interaction parts."""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
import uuid

PREFIX = "mtr:vline_vlocity/"
IDS = ("vline_vlocity_front", "vline_vlocity_middle", "vline_vlocity_rear")


def rounded(value):
    if isinstance(value, float):
        return round(value, 6)
    if isinstance(value, list):
        return [rounded(item) for item in value]
    if isinstance(value, dict):
        return {key: rounded(item) for key, item in value.items()}
    return value


def write_json(path, value):
    path.write_text(json.dumps(rounded(value), indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def reverse_obj(source, destination):
    """Bake the rear car's half-turn once, preserving UVs, faces and groups.

    Native OBJ doors receive a pose both when baked and when animated. Using a
    flipped pose for the rear car therefore flips its opening doors twice. An
    already rotated OBJ can use the identity visual pose in both render paths.
    """
    lines = []
    for line in source.read_text(encoding="utf-8").splitlines():
        fields = line.split()
        if fields and fields[0] in ("v", "vn"):
            x, y, z = map(float, fields[1:4])
            fields[1:4] = [f"{-x:.6f}", f"{y:.6f}", f"{-z:.6f}"]
            line = " ".join(fields)
        lines.append(line)
    destination.write_text("\n".join(lines) + "\n", encoding="utf-8")


class InteractionModel:
    def __init__(self, name):
        self.name = name
        self.elements = []
        self.groups = {}

    def identity(self, name):
        return str(uuid.uuid5(uuid.NAMESPACE_URL, "mtr:vline_vlocity/" + self.name + "/" + name))

    def cube(self, group, name, minimum, maximum, center=None, rotation=None):
        element = {"name": name, "uuid": self.identity(name), "type": "cube", "box_uv": True,
                   "from": [v * 16 for v in minimum], "to": [v * 16 for v in maximum]}
        if center is not None:
            element["origin"] = [v * 16 for v in center]
            element["rotation"] = rotation or [0, 0, 0]
        self.elements.append(element)
        self.groups.setdefault(group, []).append(element["uuid"])

    def data(self):
        return {"meta": {"format_version": "4.10", "model_format": "modded_entity", "box_uv": True},
                "name": "VLocity " + self.name + " boarding and displays", "resolution": {"width": 16, "height": 16},
                "elements": self.elements,
                "outliner": [{"name": group, "origin": [0, 0, 0], "uuid": self.identity("group/" + group), "children": children}
                             for group, children in self.groups.items()]}


def interaction(asset_dir, kind, car):
    model = InteractionModel(kind)
    y = car["floor_y"]
    scale = car.get("body_scale", {})
    scale_x, scale_y = scale.get("x", 1), scale.get("y", 1)
    half = car["length"] / 2
    width = car["width"] / 2
    # Floor planes form one connected aisle, with full-width boarding vestibules.
    # The authored cab partition stays closed visually; no wall collision is added.
    aisle_start = -half + (1.0 if kind == "cab" else 0.03)
    model.cube("floors", "continuous aisle", [-0.38 * scale_x, y, aisle_start], [0.38 * scale_x, y, half - 0.03])
    if kind == "cab":
        model.cube("floors", "cab floor and crew boarding", [-width + 0.18 * scale_x, y, -half + 0.8],
                   [width - 0.18 * scale_x, y, min(door["center"][2] for door in car["doors"]) + 0.3])
    else:
        model.cube("floors", "front gangway landing", [-0.55 * scale_x, y, -half], [0.55 * scale_x, y, -half + 1.3])
    model.cube("floors", "rear gangway landing", [-0.55 * scale_x, y, half - 1.3], [0.55 * scale_x, y, half])
    for door in car["doors"]:
        center = door["center"]
        z1, z2 = door["min"][2], door["max"][2]
        model.cube("floors", door["group"] + " vestibule", [-width + 0.08 * scale_x, y, z1 - 0.1], [width - 0.08 * scale_x, y, z2 + 0.1])
        # MTR uses a doorway's top face as its boarding plane and searches for
        # platforms around that Y. A full-height door box searches above normal
        # platforms, leaving its visual door permanently in the closed mesh.
        model.cube("doorways", door["group"] + " boarding zone", [center[0] - 0.13 * scale_x, y, z1], [center[0] + 0.13 * scale_x, y, z2])
    for display in car["displays"]:
        cx, cy, cz = display["center"]
        # MTR rounds Blockbench dimensions to pixels. Keep the text inside its bezel.
        w = max(1, math.floor(display["width"] * 16)) / 16
        h = max(1, math.floor(display["height"] * 16)) / 16
        group = {"NEXT_STATION_VLINE": "station_displays", "SPEED_KMH": "cab_speed"}.get(display["role"], "destination_displays")
        model.cube(group, display["name"], [cx - w / 2, cy - h / 2, cz], [cx + w / 2, cy + h / 2, cz],
                   display["center"], [0, display["yaw"], 0])
    write_json(asset_dir / f"interaction_{kind}.bbmodel", model.data())
    parts = [{"names": [name], "positionDefinitions": ["pose"], "type": part_type}
             for name, part_type in (("floors", "FLOOR"), ("doorways", "DOORWAY"))]
    for group, display_type in (("destination_displays", "CURRENT_ROUTE_DESTINATION"), ("station_displays", "NEXT_STATION_VLINE")):
        parts.append({"names": [group], "positionDefinitions": ["pose"], "type": "DISPLAY", "displayType": display_type,
                      "displayColor": "FF9900", "displayColorCjk": "FF9900", "displayDefaultText": "Not in service",
                      "displayOptions": ["SCROLL_NORMAL"] if group == "station_displays" else ["SINGLE_LINE"], "displayXPadding": 0.1, "displayYPadding": 0.05,
                      "renderStage": "INTERIOR" if group == "station_displays" else "EXTERIOR"})
    if "cab_speed" in model.groups:
        parts.append({"names": ["cab_speed"], "positionDefinitions": ["pose"], "type": "CAB_DISPLAY",
                      "displayType": "SPEED_KMH", "displayColor": "E7F4F7", "displayColorCjk": "E7F4F7",
                      "displayOptions": ["SINGLE_LINE"], "displayXPadding": 0, "displayYPadding": 0,
                      "renderStage": "INTERIOR"})
    properties = {"parts": parts, "modelYOffset": 0, "gangwayWidth": 1.1 * scale_x, "gangwayHeight": 2.05 * scale_y,
                  "gangwayYOffset": y, "gangwayZOffset": 0.08,
                  "gangwayInnerSideResource": "mtr:melbourne_hcmt/gangway_side.png",
                  "gangwayInnerTopResource": "mtr:melbourne_hcmt/gangway_ceiling.png",
                  "gangwayInnerBottomResource": "mtr:melbourne_hcmt/gangway_floor.png",
                  "gangwayOuterSideResource": "mtr:melbourne_hcmt/gangway_outer.png",
                  "gangwayOuterTopResource": "mtr:melbourne_hcmt/gangway_outer.png",
                  "gangwayOuterBottomResource": "mtr:melbourne_hcmt/gangway_outer.png"}
    write_json(asset_dir / f"interaction_{kind}.json", properties)


def visual_properties(asset_dir, kind, car, reversed_car=False):
    parts = []
    seen = set()
    for group in car["groups"]:
        name = group["name"]
        if name in seen:
            continue
        seen.add(name)
        part = {"names": [name], "positionDefinitions": ["pose"], "renderStage": group["stage"]}
        # Door glazing moves with the door rather than floating across its opening.
        door_name = name.removeprefix("window_")
        door = next((entry for entry in car["doors"] if entry["group"] == door_name), None)
        if door:
            # The rear OBJ is pre-rotated, with an identity runtime pose. Its
            # sliding/plug signs must follow its actual, reversed coordinates.
            direction = -1 if reversed_car else 1
            sign_x = 1 if door["center"][0] * direction > 0 else -1
            # Both end vestibules slide inward, away from the car-end bulkheads.
            # OBJ renderer coordinates invert X and Y; door multipliers use that frame.
            sign_z = -1 if door["center"][2] * direction > 0 else 1
            part.update(doorAnimationType="PLUG_SLOW", doorXMultiplier=-sign_x * 1.3,
                        doorZMultiplier=sign_z * 17.6)
        if name in ("head_lights", "tail_lights"):
            forward = (name == "head_lights") != reversed_car
            part.update(condition="ON_ROUTE_FORWARDS" if forward else "ON_ROUTE_BACKWARDS", renderStage="ALWAYS_ON_LIGHT")
        parts.append(part)
    write_json(asset_dir / ("cab_reverse.json" if reversed_car else f"{kind}.json"), {"parts": parts, "modelYOffset": 0})


def model(model_file, properties, pose, texture="exterior.png"):
    return {"modelResource": PREFIX + model_file, "textureResource": PREFIX + texture,
            "modelPropertiesResource": PREFIX + properties, "positionDefinitionsResource": PREFIX + pose,
            "flipTextureV": model_file.endswith(".obj")}


def cab_control_resources(asset_dir, controls):
    """Place pivot-relative control meshes using the native HCMT animation path.

    The rear body is pre-rotated for its doors. These separate control meshes
    retain their local axes and receive exactly one native flipped pose instead.
    """
    write_json(asset_dir / "cab_controls.json", {"modelYOffset": 0, "parts": [
        {"names": [control["name"]], "positionDefinitions": [control["name"]],
         "cabControl": control["cab_control"], "renderStage": "INTERIOR"}
        for control in controls
    ]})
    for reverse in (False, True):
        key = "positionsFlipped" if reverse else "positions"
        definitions = []
        for control in controls:
            x, y, z = control["pivot"]
            definitions.append({"name": control["name"], key: [{"x": x * 16 * (1 if reverse else -1),
                                                               "y": -y * 16, "z": z * 16}]})
        write_json(asset_dir / ("controls_reverse.json" if reverse else "controls_forward.json"),
                   {"positionDefinitions": definitions})


def integrate(pack):
    asset_dir = pack / "assets/mtr/vline_vlocity"
    report = json.loads((asset_dir / "export-report.json").read_text(encoding="utf-8"))
    reverse_obj(asset_dir / "cab.obj", asset_dir / "cab_reverse.obj")
    for pose in ("forward", "reverse"):
        key = "positionsFlipped" if pose == "reverse" else "positions"
        write_json(asset_dir / f"{pose}.json", {"positionDefinitions": [{"name": "pose", key: [{}]}]})
    write_json(asset_dir / "bogie.json", {"parts": [{"names": ["bogie"], "positionDefinitions": ["pose"], "renderStage": "EXTERIOR"}], "modelYOffset": 0})
    for kind, car in report["cars"].items():
        interaction(asset_dir, kind, car)
        visual_properties(asset_dir, kind, car)
    visual_properties(asset_dir, "cab", report["cars"]["cab"], True)
    controls = report["cars"]["cab"].get("cab_controls", [])
    if controls:
        cab_control_resources(asset_dir, controls)
    vehicles = []
    for index, label in enumerate(("Front", "Middle", "Rear")):
        kind = "middle" if index == 1 else "cab"
        car = report["cars"][kind]
        reverse = index == 2
        pose = "reverse.json" if reverse else "forward.json"
        bogies = sorted(-value for value in car["bogie_positions"]) if reverse else car["bogie_positions"]
        vehicles.append({"id": IDS[index], "name": "VLocity — " + label, "description": "V/Line VLocity DMU · repeat Front, Middle, Rear for coupled three-car units",
                         "color": "7F3F98", "transportMode": "TRAIN", "length": car["length"], "width": car["width"],
                         "bogie1Position": bogies[0], "bogie2Position": bogies[1],
                         "couplingPadding1": 0 if index == 0 else 0.1, "couplingPadding2": 0 if index == 2 else 0.1,
                         "tags": ["family:vlocity", "iso_3166:AU", "doors:2", "type:" + ("cab_1" if index == 0 else "cab_2" if reverse else "trailer")],
                         "wikipediaArticle": "V/Line_VLocity",
                         "models": [model(f"interaction_{kind}.bbmodel", f"interaction_{kind}.json", pose, "black.png"),
                                    model("cab_reverse.obj" if reverse else f"{kind}.obj",
                                          "cab_reverse.json" if reverse else f"{kind}.json", "forward.json")],
                         "bogie1Models": [model("bogie.obj", "bogie.json", "forward.json")],
                         "bogie2Models": [model("bogie.obj", "bogie.json", "forward.json")],
                         "hasGangway1": index != 0, "hasGangway2": index != 2,
                         "hasBarrier1": False, "hasBarrier2": False, "bveSoundBaseResource": "iet_diesel"})
        if kind == "cab" and controls:
            vehicles[-1]["models"].append(model("cab_controls.obj", "cab_controls.json",
                                               "controls_reverse.json" if reverse else "controls_forward.json"))
    resources = pack / "assets/mtr/mtr_custom_resources.json"
    registry = json.loads(resources.read_text(encoding="utf-8"))
    registry["vehicles"] = [vehicle for vehicle in registry["vehicles"] if vehicle["id"] not in IDS] + rounded(vehicles)
    # Preserve every pre-existing vehicle's field values exactly.
    resources.write_text(json.dumps(registry, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    readme_path = pack / "readme.txt"
    readme = readme_path.read_text(encoding="utf-8")
    marker = "\nVLocity three-car units\n"
    unit_length = sum(vehicle["length"] + vehicle["couplingPadding1"] + vehicle["couplingPadding2"] for vehicle in vehicles)
    readme = readme.split(marker)[0].rstrip() + "\n" + marker + f"""Search for VLocity in the siding vehicle selector and add Front, Middle, Rear.
Repeat that complete sequence for 6, 9, 12, 15 or more cars. Only the existing
siding-length limits apply. Each unit is approximately {unit_length:.3f} m long.
The nose coupling heads meet between units; there is no passenger gangway
through the coupled driver cabs. Interior gangways connect each three-car unit.

All three cars use MTR's built-in Class 802 TPE diesel sound profile (iet_diesel).
One black/orange destination PID per side sits behind the first fixed saloon
window near the forward vestibule (the cab end on both end cars). It shows only
the current route's destination without scrolling, or Not in service off-route.
Cab noses have no display. Interior boards scroll
The next station is StationName between stations, and display StationName
without scrolling at a station, including after doors close until departure.
The CURRENT_ROUTE_DESTINATION and NEXT_STATION_VLINE display modes require
the accompanying updated MTR fork.
Interior PIDs reuse the original model's roof-mounted units, with wider, shorter
screens on both sides. Slim roof brackets keep them clear of the ceiling lights.
Restart Minecraft after
replacing an earlier pack so cached display sizes refresh on existing trains.
Carriage bodies and interiors are 7.5% wider and taller, with the same length.
The whole VLocity is raised 0.252391 blocks to place its wheel treads on the
default 3D rail heads and leave a small gap beneath the body. Floors, doors,
gangways and displays follow the lift. Wheel size and bogie spacing are unchanged.

Hold the matching depot driver key on a manual-enabled service, or the creative
driver key, to board the cab. The desk is fully rebuilt with enclosed front and
back faces, side supports and a knee recess. Existing instrument panels are
aligned to the new console, with a 2048 x 2048 instrument atlas, detailed labelled
buttons and switches, and a live digital speedometer. This desk revision uses the same Fabric 1.20.1 JAR
as the preceding cab-controls update. Use the same driving keys as HCMT: Up for power,
Down for braking; Down past B7 selects emergency braking, and Up releases it
back to service braking. The lever pulls back for power, and the red emergency
button depresses at E. Controls follow keyboard inputs, not mouse clicks.
Other switches and pressure gauges are decorative. The supplied cabin and its
closed partition door remain; the floor permits walking through the partition.

VLocity geometry and livery come from the user-supplied Vline Sketchfab.blend and
associated textures. The desk shell, dashboard artwork and controls are generated by the pack
tools; the cabin, seats, telephone and bulkhead remain. Export and build
provenance is recorded in victrains-build.json.
The existing authorship and attribution of this pack remains unchanged.

Comeng, Siemens Nexas, X'Trapolis, HCMT and VLocity wheel tread spacing matches
the default MTR rails. Train body widths and the existing fleet's wheel diameters,
longitudinal bogie positions and vertical geometry are preserved.
"""
    readme_path.write_text(readme, encoding="utf-8")
    print("Registered three VLocity carriages with native diesel sound, doors, boarding and displays")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, required=True)
    integrate(parser.parse_args().pack)
