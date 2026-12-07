#!/usr/bin/env python3
"""Generate VLocity MTR registration, interaction planes and animation bindings.

Coordinates in this file are metres in the *authoring* frame: +Y up, cab nose
at -Z. Visual OBJ export must rotate X/Z by 180 degrees about Y, as with HCMT.
Blockbench coordinates match this frame at 16 units/metre. Source measurements
are shared with vlocity_cab_conversion.py. Run without --register to leave the pack's
shared manifest untouched while rebuilding the individual assets.
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import re
import sys
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parent))
from vlocity_cab_conversion import (LENGTHS, FLOOR, DOORS, DOOR_WIDTHS, BOGIE_POSITIONS,
    PIVOTS, SIDE_PID_Y, SIDE_PID_X, SALOON_PIDS, SPEEDO, SPEED_PITCH,
    side_pid_centres, floors, cab_floors, write_controls)

ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / "resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318"
ASSETS = PACK / "assets/mtr/vline_vlocity"
RESOURCE = "mtr:vline_vlocity/"
WIDTH = 2.92


def write_json(path: Path, value: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def unique(name: str) -> str:
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "mtr:vline_vlocity/" + name))


class Interaction:
    def __init__(self, car: str):
        self.car = car
        self.elements: list[dict] = []
        self.groups: dict[str, list[str]] = {}

    def cube(self, group: str, name: str, start, end, rotation=None, origin=None):
        element = {"name": name, "uuid": unique(self.car + "/" + name), "type": "cube", "box_uv": True,
                   "from": [round(v * 16, 6) for v in start], "to": [round(v * 16, 6) for v in end]}
        if rotation is not None:
            element["rotation"] = rotation
            element["origin"] = [round(v * 16, 6) for v in origin]
        self.elements.append(element)
        self.groups.setdefault(group, []).append(element["uuid"])

    def floor(self, group: str, name: str, x1: float, x2: float, z1: float, z2: float):
        self.cube(group, name, (x1, FLOOR, z1), (x2, FLOOR, z2))

    def display(self, group: str, name: str, centre, width: float, height: float, yaw: int, pitch=0):
        x, y, z = centre
        self.cube(group, name, (x - width / 2, y - height / 2, z), (x + width / 2, y + height / 2, z),
                  [pitch, yaw, 0], centre)

    def save(self):
        write_json(ASSETS / f"interaction_{self.car}.bbmodel", {
            "meta": {"format_version": "4.10", "model_format": "modded_entity", "box_uv": True},
            "name": f"VLocity {self.car.upper()} boarding, floors and live displays",
            "resolution": {"width": 16, "height": 16}, "elements": self.elements,
            "outliner": [{"name": name, "origin": [0, 0, 0], "uuid": unique(self.car + "/group/" + name),
                          "children": children} for name, children in self.groups.items()],
        })


def part(names, **kwargs):
    return {"names": [names] if isinstance(names, str) else names, "positionDefinitions": ["pose"], **kwargs}


def display_part(name, display_type, cab=False):
    return part(name, type="CAB_DISPLAY" if cab else "DISPLAY", displayType=display_type,
                displayColor="F0F4DE" if cab else "FF9F22", displayColorCjk="F0F4DE" if cab else "FF9F22",
                displayOptions=["SINGLE_LINE"] if cab else ["SCROLL_NORMAL"],
                displayDefaultText="0" if cab else "V/Line", displayXPadding=.12, displayYPadding=.08,
                renderStage="INTERIOR" if cab or name == "saloon_pid" else "EXTERIOR")


def make_interaction(car):
    model = Interaction(car)
    cab = car != "tm"
    # Measured donor floor, aisle and vestibules. The source cab door remains
    # visually closed but walk-through, matching the requested HCMT behavior.
    for rect in floors(car):
        model.floor("floors", **rect)
    if cab:
        for rect in cab_floors():
            model.floor("cab_floor", **rect)
    for index, z in enumerate(DOORS[car], 1):
        model.floor("floors", f"vestibule {index}", -1.326, 1.326, z - DOOR_WIDTHS[car]/2, z + DOOR_WIDTHS[car]/2)
        for side in (-1, 1):
            xs = sorted((side * 1.30, side * 1.98))
            model.floor("doorways", f"platform doorway {index} side {side}", *xs, z - DOOR_WIDTHS[car] / 2, z + DOOR_WIDTHS[car] / 2)
    for index, centre in enumerate(side_pid_centres(car)):
        model.display("side_pid", f"side destination {index + 1}", centre, 1.0, .125, -90 if centre[0] > 0 else 90)
    x, y, z = SALOON_PIDS[car]
    model.display("saloon_pid", "saloon next station rear face", (x, y, z + .026), .6875, .0625, 180)
    model.display("saloon_pid", "saloon next station front face", (x, y, z - .026), .6875, .0625, 0)
    if cab:
        model.display("cab_speed", "live digital speedometer kmh", SPEEDO, .1875, .125, 180, SPEED_PITCH)
    model.save()
    parts = [part("floors", type="FLOOR"), part("doorways", type="DOORWAY"),
             display_part("side_pid", "DESTINATION"), display_part("saloon_pid", "NEXT_STATION")]
    if cab:
        parts.extend([part("cab_floor", type="FLOOR"), display_part("cab_speed", "SPEED_KMH", True)])
    props = {"modelYOffset": 0, "parts": parts, "gangwayWidth": .95, "gangwayHeight": 2.05,
             "gangwayYOffset": FLOOR, "gangwayZOffset": .13}
    for side in ("InnerSide", "InnerTop", "InnerBottom", "OuterSide", "OuterTop", "OuterBottom"):
        props[f"gangway{side}Resource"] = RESOURCE + ("floor.png" if side == "InnerBottom" else "gangway.png")
    write_json(ASSETS / f"interaction_{car}.json", props)


def make_positions():
    for reverse in (False, True):
        key = "positionsFlipped" if reverse else "positions"
        positions = [{"name": "pose", key: [{}]}, {"name": "fixed", "positions": [{}]}]
        for name, (x, y, z) in PIVOTS.items():
            # OBJ exporter turns authoring X/Z; its loader then turns Y/Z.
            # CabControl's dedicated path compensates its flipped pivot X.
            # ATSB RO-2020-007, Fig18: VLocity power is pulled BACK. Its lever
            # mesh has an extra local Y180 rotation and the opposite instance
            # flip, preserving neutral pose while reversing the pitch axis.
            flipped = not reverse if name == "power_brake_lever" else reverse
            pivot_z = -z if reverse else z
            positions.append({"name": name, "positionsFlipped" if flipped else "positions": [
                {"x": round((x if reverse else -x) * 16, 6), "y": round(-y * 16, 6),
                 "z": round((-pivot_z if flipped else pivot_z) * 16, 6)}]})
        write_json(ASSETS / ("reverse.json" if reverse else "forward.json"), {"positionDefinitions": positions})


def make_properties(car):
    reverse = car == "dm"
    parts = [part("shell", renderStage="EXTERIOR"), part("interior_lights", renderStage="ALWAYS_ON_LIGHT")]
    if car != "tm":
        front, rear = ("BACKWARDS", "FORWARDS") if reverse else ("FORWARDS", "BACKWARDS")
        parts += [part("head_lights", condition="ON_ROUTE_" + front, renderStage="ALWAYS_ON_LIGHT"),
                  part("tail_lights", condition="ON_ROUTE_" + rear, renderStage="ALWAYS_ON_LIGHT"),
                  part("tail_lights", condition="AT_DEPOT", renderStage="ALWAYS_ON_LIGHT")]
    for side, side_name in [(-1, "n"), (1, "p")]:
        for index in (1, 2):
            # Both faces of one leaf share the SAME animation. Group names use
            # authoring-side signs. Reverse leaves are pre-rotated OBJ groups,
            # avoiding the generic OBJ door path's second flip at render time.
            prefix = "reverse_" if reverse else ""
            for inside in (False, True):
                name = f"{prefix}door_{'inside_' if inside else ''}x{side_name}_{index}"
                p = part(name, renderStage="INTERIOR" if inside else "EXTERIOR", doorAnimationType="PLUG_SLOW",
                         doorXMultiplier=round(-side * (1 if not reverse else -1) * 1.5, 6),
                         doorZMultiplier=round((1 if index == 1 else -1) * (1 if not reverse else -1) * (DOOR_WIDTHS[car] + .10) * 16, 6))
                p["positionDefinitions"] = ["fixed"]
                parts.append(p)
    write_json(ASSETS / f"exterior_{car}.json", {"modelYOffset": 0, "parts": parts})


def model(mesh, texture, properties, reverse=False):
    return {"modelResource": RESOURCE + mesh, "textureResource": RESOURCE + texture,
            "modelPropertiesResource": RESOURCE + properties,
            "positionDefinitionsResource": RESOURCE + ("reverse.json" if reverse else "forward.json"),
            "flipTextureV": not mesh.endswith(".bbmodel")}


def vehicle(car):
    reverse = car == "dm"
    suffix = {"dmd": "cab_1", "tm": "trailer", "dm": "cab_2"}[car]
    names = {"dmd": "Front driving motor · DMD", "tm": "Middle motor · TM", "dm": "Rear driving motor · DM"}
    models = [model(f"interaction_{car}.bbmodel", "palette.png", f"interaction_{car}.json", reverse),
              model(f"exterior_{car}.obj", "palette.png", f"exterior_{car}.json", reverse),
              model(f"saloon_{car}.obj", "palette.png", "saloon.json", reverse),
              model(f"display_housings_{car}.obj", "palette.png", "display_housings.json", reverse)]
    if car != "tm":
        models += [model("cab_overlay.obj", "palette.png", "cab_overlay.json", reverse),
                   model("cab_controls.obj", "palette.png", "cab_controls.json", reverse)]
    return {"id": f"vline_vlocity_{car}_{suffix}", "name": "VLocity · " + names[car], "color": "7C267B",
            "transportMode": "TRAIN", "length": LENGTHS[car], "width": WIDTH,
            "bogie1Position": BOGIE_POSITIONS[car][0], "bogie2Position": BOGIE_POSITIONS[car][1],
            "couplingPadding1": 0, "couplingPadding2": 0,
            "description": f"V/Line VLocity · current purple PTV livery · {car.upper()} · repeat DMD + TM + DM for coupled sets",
            "wikipediaArticle": "V/Line_VLocity", "tags": ["family:vlocity", "iso_3166:AU", "doors:2", "type:" + suffix],
            "models": models,
            "bogie1Models": [model("bogie.obj", "palette.png", "bogie.json")],
            "bogie2Models": [model("bogie.obj", "palette.png", "bogie.json")],
            "hasGangway1": car != "dmd", "hasGangway2": car != "dm", "hasBarrier1": False, "hasBarrier2": False,
            # Exact built-in Class 802 TPE DIESEL sound profile, including
            # traction/coast/braking/idle/doors. No duplicated audio assets.
            "bveSoundBaseResource": "iet_diesel"}


def register_vehicles(manifest: Path):
    """Replace only this train's entries, preserving unrelated object formatting."""
    text = manifest.read_text(encoding="utf-8-sig")
    match = re.search(r'"vehicles"\s*:\s*\[', text)
    if match is None:
        raise ValueError("No vehicles array in resource manifest")
    decoder = json.JSONDecoder()
    cursor = match.end()
    kept = []
    while True:
        while cursor < len(text) and text[cursor] in " \t\r\n,":
            cursor += 1
        if text[cursor] == "]":
            break
        start = cursor
        item, cursor = decoder.raw_decode(text, cursor)
        if not item["id"].startswith("vline_vlocity_"):
            kept.append(text[start:cursor])
    kept.extend(json.dumps(vehicle(car), indent=2, ensure_ascii=False) for car in LENGTHS)
    updated = text[:match.end()] + ",\n".join(kept) + "\n" + text[cursor:]
    json.loads(updated)  # Fail before writing if the preserved envelope is malformed.
    manifest.write_text(updated, encoding="utf-8")


def build(register=False):
    write_controls(ASSETS)
    make_positions()
    for car in LENGTHS:
        make_interaction(car)
        make_properties(car)
    for name in ("saloon", "cab_overlay", "bogie"):
        write_json(ASSETS / f"{name}.json", {"modelYOffset": 0,
            "parts": [part(name, renderStage="INTERIOR" if name in ("saloon", "cab_overlay") else "EXTERIOR")]})
    write_json(ASSETS / "display_housings.json", {"modelYOffset": 0, "parts": [
        part("side_housings", renderStage="EXTERIOR"), part("saloon_housing", renderStage="INTERIOR")]})
    control_parts = []
    for name, binding in [("power_brake_lever", "POWER_BRAKE_LEVER"), ("emergency_button", "EMERGENCY_BRAKE_BUTTON")]:
        p = part(name, cabControl=binding, renderStage="INTERIOR")
        p["positionDefinitions"] = [name]
        control_parts.append(p)
    write_json(ASSETS / "cab_controls.json", {"modelYOffset": 0, "parts": control_parts})
    if register:
        register_vehicles(PACK / "assets/mtr/mtr_custom_resources.json")
    return [vehicle(car) for car in LENGTHS]


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--register", action="store_true", help="also update the resource pack's shared manifest")
    args = parser.parse_args()
    build(args.register)
    print("Generated VLocity interaction and runtime properties" + (" and registered three carriages." if args.register else "."))
