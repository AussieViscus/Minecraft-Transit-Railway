"""Check VLocity geometry against MTR's native OBJ/Blockbench coordinate contract.

Run with Python's standard library only:
    python tools/victrains/test_integrate_vlocity.py
    python tools/victrains/test_integrate_vlocity.py --pack build/vlocity/pack

The fixture exercises the actual exporter and integration code without Blender.
--pack also checks the real exported train, including each door and display.
"""
from __future__ import annotations

import argparse
import ast
import importlib.util
import json
import math
from pathlib import Path
import tempfile
import unittest
import zipfile


HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("integrate_vlocity", HERE / "integrate_vlocity.py")
INTEGRATION = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(INTEGRATION)

# The writer itself has no Blender dependency. Extract its real implementation,
# rather than reimplementing its axis conversion in the test fixture.
EXPORT_TREE = ast.parse((HERE / "export_vlocity.py").read_text(encoding="utf-8"))
WRITER_TREE = ast.Module(body=[node for node in EXPORT_TREE.body
                              if isinstance(node, ast.FunctionDef) and node.name == "write_obj"], type_ignores=[])
WRITER_NAMESPACE = {}
exec(compile(WRITER_TREE, "export_vlocity.py:write_obj", "exec"), WRITER_NAMESPACE)
WRITE_OBJ = WRITER_NAMESPACE["write_obj"]


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def bounds(points):
    return tuple(tuple(function(p[axis] for p in points) for axis in range(3))
                 for function in (min, max))


def center(points):
    low, high = bounds(points)
    return tuple((a + b) / 2 for a, b in zip(low, high))


def pose(point, flipped=False):
    x, y, z = point
    return (-x, y, -z) if flipped else (x, y, z)


def native_obj_point(raw, flipped=False):
    # OptimizedModel.ObjModel.lambda$loadModel$2 rotates X by 180 degrees.
    # RenderVehicles adds Y=180 and X=180 at zero vehicle yaw/pitch.
    x, y, z = raw
    loaded = (x, -y, -z)
    x, y, z = pose(loaded, flipped)
    return (-x, -y, z)


def obj_groups(path, flipped=False):
    groups = {}
    normals = []
    current = None
    for line in path.read_text(encoding="utf-8").splitlines():
        fields = line.split()
        if not fields:
            continue
        if fields[0] == "g":
            current = groups.setdefault(fields[1], [])
        elif fields[0] == "v":
            current.append(native_obj_point(tuple(map(float, fields[1:4])), flipped))
        elif fields[0] == "vn":
            normals.append(native_obj_point(tuple(map(float, fields[1:4])), flipped))
    return groups, normals


def bb_point(point, element, flipped=False):
    # BlockbenchElement/GroupTransformations negate X/Y and rotation Y;
    # RenderVehicles cancels X/Y. The resulting physical rotation is +Y.
    origin = element.get("origin", [0, 0, 0])
    angle = math.radians(element.get("rotation", [0, 0, 0])[1])
    x, y, z = ((point[i] - origin[i]) / 16 for i in range(3))
    rotated = (x * math.cos(angle) + z * math.sin(angle), y,
               -x * math.sin(angle) + z * math.cos(angle))
    return pose(tuple(rotated[i] + origin[i] / 16 for i in range(3)), flipped)


def bb_center(element, flipped=False):
    return bb_point([(a + b) / 2 for a, b in zip(element["from"], element["to"])], element, flipped)


def fixture_box(group, middle, dimensions):
    points = [tuple(middle[i] + sign[i] * dimensions[i] / 2 for i in range(3))
              for sign in ((-1, -1, -1), (1, -1, -1), (1, 1, -1), (-1, 1, -1),
                           (-1, -1, 1), (1, -1, 1), (1, 1, 1), (-1, 1, 1))]
    return {"group": group, "positions": points,
            "faces": [("black", [(index, (.5, .5), (0, 0, -1)) for index in (0, 2, 1)])]}


def create_fixture(pack):
    assets = pack / "assets/mtr/vline_vlocity"
    assets.mkdir(parents=True)
    report = {"cars": {}}
    for kind, length in (("cab", 23.4), ("middle", 22.8)):
        car = {"length": length, "width": 2.8, "floor_y": 1.1,
               "bogie_positions": [-7.4, 8.1], "doors": [], "displays": [], "groups": []}
        parts = []
        for side in (-1, 1):
            for end, z in (("a", -8.2), ("b", 10.2)):
                group = f"door_{side}_{end}"
                part = fixture_box(group, (side * 1.32, 2.1, z), (.12, 2, .98))
                low, high = bounds(part["positions"])
                car["doors"].append({"group": group, "min": low, "max": high, "center": center(part["positions"])})
                parts.extend((part, fixture_box("window_" + group, (side * 1.33, 2.45, z), (.01, .6, .5))))
        for name, point, yaw, role in (
                ("destination_side_left", (-1.32, 3.265, -8.2), 90, "DESTINATION"),
                ("destination_side_right", (1.32, 3.265, -8.2), -90, "DESTINATION"),
                ("station_1", (0, 3.04, -7.1), 180, "NEXT_STATION_VLINE"),
                ("station_2", (0, 3.04, 9.1), 0, "NEXT_STATION_VLINE"),
                *(([("destination_front", (0, 2.995, -10.8), 0, "DESTINATION")]) if kind == "cab" else [])):
            normal = (-math.sin(math.radians(yaw)), 0, -math.cos(math.radians(yaw)))
            car["displays"].append({"name": name, "center": [point[i] + normal[i] * .0185 for i in range(3)],
                                    "width": .94, "height": .18, "yaw": yaw, "role": role})
            group = "station_board_backings" if role == "NEXT_STATION_VLINE" else "destination_board_backings"
            dimensions = (.98, .21, .035) if yaw in (0, 180) else (.035, .21, .98)
            parts.append(fixture_box(group, point, dimensions))
        car["groups"] = [{"name": part["group"], "stage": "EXTERIOR"} for part in parts]
        report["cars"][kind] = car
        WRITE_OBJ(assets / (kind + ".obj"), parts)
    (assets / "export-report.json").write_text(json.dumps(report), encoding="utf-8")
    (pack / "assets/mtr/mtr_custom_resources.json").write_text('{"vehicles": []}', encoding="utf-8")
    (pack / "readme.txt").write_text("Test fixture\n", encoding="utf-8")
    INTEGRATION.integrate(pack)


class ExportCoordinateTest(unittest.TestCase):
    def test_asymmetric_points_and_normals_survive_native_loader(self):
        # This fails when the exporter forgets its additional X/Z half-turn.
        points = [(1.3, 2.1, -8.2), (-.6, 1.1, 10.3), (.2, 3.7, -.4)]
        normal = (.6, 0, -.8)
        part = {"group": "asymmetric", "positions": points,
                "faces": [("black", [(i, (0, 0), normal) for i in range(3)])]}
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "points.obj"
            WRITE_OBJ(path, [part])
            groups, normals = obj_groups(path)
            self.assertEqual(groups["asymmetric"], points)
            self.assertEqual(normals, [normal])


class GeometryContract:
    def setUp(self):
        self.assets = self.pack / "assets/mtr/vline_vlocity"
        self.report = read_json(self.assets / "export-report.json")
        self.vehicles = {vehicle["id"]: vehicle for vehicle in read_json(self.pack / "assets/mtr/mtr_custom_resources.json")["vehicles"]}

    def assertPointClose(self, actual, expected, tolerance=2e-6):
        for a, b in zip(actual, expected):
            self.assertAlmostEqual(a, b, delta=tolerance)

    def cases(self):
        for suffix, kind, flipped in (("front", "cab", False), ("middle", "middle", False), ("rear", "cab", True)):
            yield suffix, kind, flipped, self.report["cars"][kind]

    def test_each_obj_door_matches_boarding_zone_and_floor(self):
        for label, kind, flipped, car in self.cases():
            groups, _ = obj_groups(self.assets / (kind + ".obj"), flipped)
            elements = {element["name"]: element for element in read_json(self.assets / f"interaction_{kind}.bbmodel")["elements"]}
            for door in car["doors"]:
                with self.subTest(car=label, door=door["group"]):
                    physical = groups[door["group"]]
                    self.assertPointClose(center(physical), pose(door["center"], flipped))
                    doorway = elements[door["group"] + " boarding zone"]
                    boarding = bb_center(doorway, flipped)
                    self.assertPointClose((boarding[0], boarding[2]), (center(physical)[0], center(physical)[2]))
                    self.assertAlmostEqual(doorway["from"][1] / 16, car["floor_y"], delta=1e-6)
                    vestibule = elements[door["group"] + " vestibule"]
                    low, high = bounds([bb_point(vestibule[corner], vestibule, flipped) for corner in ("from", "to")])
                    door_low, door_high = bounds(physical)
                    self.assertLessEqual(low[2], door_low[2])
                    self.assertGreaterEqual(high[2], door_high[2])
                    boarding_low, boarding_high = bounds([bb_point(doorway[corner], doorway, flipped) for corner in ("from", "to")])
                    self.assertLess(low[0], boarding_high[0])
                    self.assertGreater(high[0], boarding_low[0])
                    self.assertAlmostEqual(low[1], car["floor_y"], delta=1e-6)

    def test_displays_face_out_from_actual_obj_backings(self):
        for label, kind, flipped, car in self.cases():
            groups, _ = obj_groups(self.assets / (kind + ".obj"), flipped)
            elements = {element["name"]: element for element in read_json(self.assets / f"interaction_{kind}.bbmodel")["elements"]}
            for display in car["displays"]:
                with self.subTest(car=label, display=display["name"]):
                    element = elements[display["name"]]
                    surface = bb_center(element, flipped)
                    self.assertPointClose(surface, pose(display["center"], flipped))
                    yaw = math.radians(element["rotation"][1])
                    normal = pose((-math.sin(yaw), 0, -math.cos(yaw)), flipped)
                    group = "station_board_backings" if display["role"] == "NEXT_STATION_VLINE" else "destination_board_backings"
                    # Each separate housing has eight vertices. Select the housing
                    # physically nearest this text, not another screen on the car.
                    nearest = sorted(groups[group], key=lambda p: sum((p[i] - surface[i]) ** 2 for i in range(3)))[:8]
                    housing = center(nearest)
                    self.assertPointClose(tuple(surface[i] - housing[i] for i in range(3)), tuple(n * .0185 for n in normal))
                    distances = [sum((surface[i] - p[i]) * normal[i] for i in range(3)) for p in nearest]
                    self.assertAlmostEqual(min(distances), .001, delta=2e-6)
                    self.assertLess(element["to"][0] - element["from"][0], (display["width"] + .04) * 16)

    def test_open_doors_plug_outward_and_clear_the_opening_toward_car_center(self):
        for label, kind, flipped, car in self.cases():
            filename = "cab_reverse.json" if flipped else kind + ".json"
            parts = {name: part for part in read_json(self.assets / filename)["parts"] for name in part["names"]}
            for door in car["doors"]:
                with self.subTest(car=label, door=door["group"]):
                    part = parts[door["group"]]
                    self.assertEqual(part["doorAnimationType"], "PLUG_SLOW")
                    # DoorAnimationType at t=0/1: X=.05 / abs(multiplier)+.05;
                    # Z=0 / abs(multiplier). Both signs reverse for flipped parts.
                    flip_sign = -1 if flipped else 1
                    dx = -part["doorXMultiplier"] * flip_sign / 16
                    dz = part["doorZMultiplier"] * flip_sign / 16
                    closed = pose(door["center"], flipped)
                    self.assertGreater(closed[0] * dx, 0, "door must plug away from the body")
                    self.assertLess(closed[2] * dz, 0, "door must slide toward the middle")
                    self.assertGreater(abs(dz), door["max"][2] - door["min"][2] + .02, "leaf must clear the boarding opening")
                    glazing = parts["window_" + door["group"]]
                    for key in ("doorAnimationType", "doorXMultiplier", "doorZMultiplier"):
                        self.assertEqual(glazing[key], part[key], "glazing must move with its leaf")

    def test_rear_pose_bogies_and_gangways_agree(self):
        for label, kind, flipped, car in self.cases():
            with self.subTest(car=label):
                vehicle = self.vehicles["vline_vlocity_" + label]
                expected = sorted(-p if flipped else p for p in car["bogie_positions"])
                self.assertPointClose((vehicle["bogie1Position"], vehicle["bogie2Position"]), expected)
                for model in vehicle["models"]:
                    path = model["positionDefinitionsResource"].split(":", 1)[1]
                    definition = read_json(self.pack / "assets/mtr" / path)["positionDefinitions"][0]
                    self.assertEqual(definition.get("positionsFlipped" if flipped else "positions"), [{}])
                    self.assertFalse(definition.get("positions" if flipped else "positionsFlipped"))
                self.assertEqual(vehicle["hasGangway1"], label != "front")
                self.assertEqual(vehicle["hasGangway2"], label != "rear")
                self.assertEqual(vehicle["bveSoundBaseResource"], "iet_diesel")
                if kind == "cab":
                    front = next(d for d in car["displays"] if d["name"] == "destination_front")
                    self.assertLess(pose(front["center"], flipped)[2] * (-1 if flipped else 1), -.4 * car["length"])


class FixtureGeometryTest(GeometryContract, unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.directory = tempfile.TemporaryDirectory()
        cls.pack = Path(cls.directory.name)
        create_fixture(cls.pack)

    @classmethod
    def tearDownClass(cls):
        cls.directory.cleanup()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, help="Also verify an actual exported resource pack directory or ZIP")
    args, remaining = parser.parse_known_args()
    if args.pack:
        class ExportedGeometryTest(GeometryContract, unittest.TestCase):
            pack = args.pack.resolve()

            @classmethod
            def setUpClass(cls):
                if cls.pack.is_file():
                    cls.directory = tempfile.TemporaryDirectory()
                    with zipfile.ZipFile(cls.pack) as archive:
                        for name in archive.namelist():
                            marker = "assets/mtr/"
                            if marker not in name or name.endswith("/"):
                                continue
                            relative = name[name.index(marker):]
                            if relative != "assets/mtr/mtr_custom_resources.json" and not relative.startswith("assets/mtr/vline_vlocity/"):
                                continue
                            if ".." in Path(relative).parts:
                                raise ValueError("Unexpected parent directory in resource path")
                            target = Path(cls.directory.name) / relative
                            target.parent.mkdir(parents=True, exist_ok=True)
                            target.write_bytes(archive.read(name))
                    cls.pack = Path(cls.directory.name)

            @classmethod
            def tearDownClass(cls):
                if hasattr(cls, "directory"):
                    cls.directory.cleanup()
    unittest.main(argv=[__file__, *remaining])
