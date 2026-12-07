"""Regression checks for MTR's platform-gated VLocity door animation.

The doorway's top is a boarding plane, not the top of the visible door. These
checks exercise the RenderVehicleHelper/DoorwayCache sampling contract against
the packaged geometry and newly generated interaction definitions. No Blender
or running Minecraft instance is required.
"""
from __future__ import annotations

import copy
import importlib.util
import itertools
import json
import math
from pathlib import Path
import re
import tempfile
import unittest
import zipfile


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
SPEC = importlib.util.spec_from_file_location("integrate_vlocity_doors", HERE / "integrate_vlocity.py")
INTEGRATION = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(INTEGRATION)
HELPER = (ROOT / "fabric/src/main/java/org/mtr/mod/render/RenderVehicleHelper.java").read_text(encoding="utf-8")
RADIUS_XZ = int(re.search(r"CHECK_DOOR_RADIUS_XZ = (\d+)", HELPER).group(1))
RADIUS_Y = int(re.search(r"CHECK_DOOR_RADIUS_Y = (\d+)", HELPER).group(1))


def bounds(points):
    return tuple(tuple(function(p[axis] for p in points) for axis in range(3))
                 for function in (min, max))


def pose(point, flipped=False):
    x, y, z = point
    return (-x, y, -z) if flipped else (x, y, z)


def native_doorway(element, flipped=False):
    # BlockbenchElement rounds each cube dimension to a whole model pixel.
    # Its X/Y negation, followed by ModelPropertiesPart.addBox's Z negation,
    # leaves the authored physical axes at zero rotations/modelYOffset.
    low, high = element["from"], element["to"]
    size = [math.floor(high[i] - low[i] + .5) for i in range(3)]
    corners = [(high[0] / 16, high[1] / 16, low[2] / 16),
               ((high[0] - size[0]) / 16, (high[1] - size[1]) / 16, (low[2] + size[2]) / 16)]
    return bounds([pose(point, flipped) for point in corners])


def world_point(point, yaw, origin):
    x, y, z = point
    return (origin[0] + x * math.cos(yaw) + z * math.sin(yaw), origin[1] + y,
            origin[2] - x * math.sin(yaw) + z * math.cos(yaw))


def sampled_cells(doorway, yaw=0, origin=(.5, 0, .5)):
    # RenderVehicleHelper.getBounds uses MAX Y for every corner, then expands
    # the top face by radius XZ=1/Y=2. DoorwayCache increments doubles by one
    # BEFORE flooring; a range(floor(min), ceil(max)) would be a different scan.
    low, high = doorway
    corners = [world_point((x, high[1], z), yaw, origin)
               for x in (low[0], high[0]) for z in (low[2], high[2])]
    minimum, maximum = bounds(corners)
    cells = []
    for axis, radius in enumerate((RADIUS_XZ, RADIUS_Y, RADIUS_XZ)):
        value = minimum[axis] - radius
        axis_cells = []
        while value <= maximum[axis] + radius:
            axis_cells.append(math.floor(value))
            value += 1
        cells.append(axis_cells)
    return set(itertools.product(*cells))


def platform_block(door, flipped=False, yaw=0, origin=(.5, 0, .5)):
    x, _, z = pose(door["center"], flipped)
    # A normal platform is one block tall, beside the train: its block is at
    # rail Y and its walking surface is rail Y+1 (near floor_y=1.07817).
    point = world_point((math.copysign(2, x), 0, z), yaw, origin)
    return tuple(math.floor(value) for value in point)


def obj_bounds(text, flipped=False):
    groups = {}
    group = None
    for line in text.splitlines():
        fields = line.split()
        if fields and fields[0] == "g":
            group = groups.setdefault(fields[1], [])
        elif fields and fields[0] == "v":
            x, y, z = map(float, fields[1:4])
            # Native OBJ loader X=180, then vehicle Y=180/X=180.
            group.append(pose((-x, y, -z), flipped))
    return {name: bounds(points) for name, points in groups.items()}


def closest_doorway(part, doorways):
    # The actual mapDoors comparator sums minimum endpoint distances on XYZ.
    def distance(doorway):
        return sum(min(abs(part[a][axis] - doorway[b][axis]) for a in (0, 1) for b in (0, 1))
                   for axis in range(3))
    return min(doorways, key=lambda name: distance(doorways[name]))


class VLocityDoorTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with zipfile.ZipFile(ROOT / "resourcepacksforgpt/MTR_VicTrains_RP.zip") as archive:
            prefix = "assets/mtr/vline_vlocity/"
            cls.report = json.loads(archive.read(prefix + "export-report.json"))
            cls.obj = {kind: archive.read(prefix + kind + ".obj").decode("utf-8") for kind in cls.report["cars"]}
        cls.directory = tempfile.TemporaryDirectory()
        cls.assets = Path(cls.directory.name)
        cls.elements = {}
        for kind, car in cls.report["cars"].items():
            INTEGRATION.interaction(cls.assets, kind, car)
            INTEGRATION.visual_properties(cls.assets, kind, car)
            data = json.loads((cls.assets / f"interaction_{kind}.bbmodel").read_text(encoding="utf-8"))
            cls.elements[kind] = {e["name"]: e for e in data["elements"]}

    @classmethod
    def tearDownClass(cls):
        cls.directory.cleanup()

    def cases(self):
        for kind, car in self.report["cars"].items():
            for flipped in (False, True) if kind == "cab" else (False,):
                yield kind, car, flipped

    def test_each_door_detects_normal_platform_at_track_height(self):
        for kind, car, flipped in self.cases():
            for door in car["doors"]:
                doorway = native_doorway(self.elements[kind][door["group"] + " boarding zone"], flipped)
                for yaw, origin in itertools.product((0, math.pi / 2, math.pi, -math.pi / 2), ((.5, 0, .5), (12.5, 64, -23.5))):
                    with self.subTest(kind=kind, flipped=flipped, door=door["group"], yaw=yaw, origin=origin):
                        self.assertIn(platform_block(door, flipped, yaw, origin), sampled_cells(doorway, yaw, origin))

    def test_original_full_height_doorway_reproduces_closed_door_failure(self):
        for kind, car, flipped in self.cases():
            for door in car["doors"]:
                with self.subTest(kind=kind, flipped=flipped, door=door["group"]):
                    element = copy.deepcopy(self.elements[kind][door["group"] + " boarding zone"])
                    element["to"][1] = element["from"][1] + 2.05 * 16
                    old_cells = sampled_cells(native_doorway(element, flipped))
                    self.assertNotIn(platform_block(door, flipped), old_cells)
                    self.assertGreater(min(y for _, y, _ in old_cells), 0)

    def test_boarding_plane_joins_floor_and_retains_native_door_mapping(self):
        for kind, car, flipped in self.cases():
            parts = obj_bounds(self.obj[kind], flipped)
            doorways = {door["group"]: native_doorway(self.elements[kind][door["group"] + " boarding zone"], flipped)
                        for door in car["doors"]}
            for door in car["doors"]:
                with self.subTest(kind=kind, flipped=flipped, door=door["group"]):
                    low, high = doorways[door["group"]]
                    self.assertAlmostEqual(low[1], car["floor_y"], delta=1e-6)
                    self.assertAlmostEqual(high[1], car["floor_y"], delta=1e-6)
                    for part_name in (door["group"], "window_" + door["group"]):
                        self.assertEqual(closest_doorway(parts[part_name], doorways), door["group"])

    def test_platform_gate_enables_only_matching_side_visual_doors(self):
        for kind, car, flipped in self.cases():
            properties = json.loads((self.assets / f"{kind}.json").read_text(encoding="utf-8"))
            properties = {name: part for part in properties["parts"] for name in part["names"]}
            parts = obj_bounds(self.obj[kind], flipped)
            doorways = {door["group"]: native_doorway(self.elements[kind][door["group"] + " boarding zone"], flipped)
                        for door in car["doors"]}
            target = car["doors"][0]
            platform = platform_block(target, flipped)
            # RenderVehicles populates openDoorways only after the platform scan.
            opened = {name for name, doorway in doorways.items() if platform in sampled_cells(doorway)}
            self.assertIn(target["group"], opened)
            for door in car["doors"]:
                with self.subTest(kind=kind, flipped=flipped, door=door["group"]):
                    part = properties[door["group"]]
                    self.assertEqual(part.get("type", "NORMAL"), "NORMAL")
                    self.assertNotEqual(part["doorZMultiplier"], 0)
                    self.assertEqual(part["doorAnimationType"], "PLUG_SLOW")
                    mapped = closest_doorway(parts[door["group"]], doorways)
                    can_open = mapped in opened
                    if door["center"][0] * target["center"][0] < 0:
                        self.assertFalse(can_open, "opposite-side leaves must stay shut")
                    # At t=1 PLUG_SLOW reaches its full Z multiplier; t=0 is 0.
                    # The renderer gates this animation with the mapped doorway.
                    open_displacement = abs(part["doorZMultiplier"]) / 16 if can_open else 0
                    if door is target:
                        self.assertGreater(open_displacement, door["max"][2] - door["min"][2])
                    glazing = properties["window_" + door["group"]]
                    self.assertEqual(glazing["doorZMultiplier"], part["doorZMultiplier"])


if __name__ == "__main__":
    unittest.main()
