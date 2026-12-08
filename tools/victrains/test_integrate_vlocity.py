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


def obj_triangles(path, flipped=False):
    """Read physical triangles, retaining glass materials and fixed/moving groups."""
    vertices, triangles = [], []
    group = material = None
    for line in path.read_text(encoding="utf-8").splitlines():
        fields = line.split()
        if not fields:
            continue
        if fields[0] == "v":
            vertices.append(native_obj_point(tuple(map(float, fields[1:4])), flipped))
        elif fields[0] == "g":
            group = fields[1]
        elif fields[0] == "usemtl":
            material = fields[1]
        elif fields[0] == "f":
            polygon = [vertices[int(corner.split("/", 1)[0]) - 1] for corner in fields[1:]]
            triangles.extend((group, material, (polygon[0], polygon[index], polygon[index + 1]))
                             for index in range(1, len(polygon) - 1))
    return triangles


def outward_surface_hits(triangles, point, side, distance=.2):
    """Intersect a short X ray with triangles using their projected Y/Z barycentrics."""
    hits = []
    for group, material, (a, b, c) in triangles:
        by, bz = b[1] - a[1], b[2] - a[2]
        cy, cz = c[1] - a[1], c[2] - a[2]
        determinant = by * cz - bz * cy
        if abs(determinant) < 1e-12:
            continue
        py, pz = point[1] - a[1], point[2] - a[2]
        u, v = (py * cz - pz * cy) / determinant, (by * pz - bz * py) / determinant
        if min(u, v, 1 - u - v) < -1e-6:
            continue
        x = a[0] + u * (b[0] - a[0]) + v * (c[0] - a[0])
        gap = (x - point[0]) * side
        if 1e-5 < gap <= distance:
            hits.append((gap, group, material))
    return hits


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


def native_text_point(element, u, v, flipped=False):
    """A text pixel through BlockbenchElement, its group, and RenderVehicles.

    Pixel U runs right and V runs down in IDrawing. Keeping these signs
    separate from authored BB points catches backwards text on a rear face.
    """
    origin = element.get("origin", [0, 0, 0])
    ox, oy, oz = -origin[0] / 16, -origin[1] / 16, origin[2] / 16
    width, height = [math.floor(element["to"][i] - element["from"][i] + .5) / 16 for i in (0, 1)]
    x = -element["to"][0] / 16 - ox + u * width
    y = -element["to"][1] / 16 - oy + v * height
    z = element["from"][2] / 16 - oz
    angle = math.radians(-element.get("rotation", [0, 0, 0])[1])
    x, y, z = pose((ox + x * math.cos(angle) + z * math.sin(angle), oy + y,
                    oz - x * math.sin(angle) + z * math.cos(angle)), flipped)
    return -x, -y, z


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
                ("destination_side_right", (1.32, 3.265, -8.2), -90, "DESTINATION")):
            normal = (-math.sin(math.radians(yaw)), 0, -math.cos(math.radians(yaw)))
            car["displays"].append({"name": name, "center": [point[i] + normal[i] * .0185 for i in range(3)],
                                    "width": .94, "height": .18, "yaw": yaw, "role": role})
            group = "destination_board_backings"
            dimensions = (.98, .21, .035) if yaw in (0, 180) else (.035, .21, .98)
            parts.append(fixture_box(group, point, dimensions))
        for index, z in enumerate((-.1,) if kind == "cab" else (.2,), 1):
            group = f"interior_pid_{index}"
            housing = fixture_box(group, (0, 3.15, z), (1.1, .3, .09))
            housing_bounds = bounds(housing["positions"])
            source = fixture_box(group, (0, 3.2525, z), (.73, .095, .09))
            parts.append(housing)
            for yaw in (0, 180):
                car["displays"].append({"name": f"station_{index}_{yaw}", "center": [0, 3.15, z + (-.046 if yaw == 0 else .046)],
                                        "width": 1.0, "height": .25, "yaw": yaw, "role": "NEXT_STATION_VLINE",
                                        "housing_group": group, "housing_bounds": housing_bounds,
                                        "source_object": "interior" if kind == "cab" else "interior.001",
                                        "source_component_seed": index, "source_vertex_indices": list(range(8)), "source_bounds": bounds(source["positions"]),
                                        "roof_anchor_y": 3.3, "scale": [1.1 / .73, .3 / .095, 1]})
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

    def resource_path(self, identifier):
        namespace, name = identifier.split(":", 1)
        return self.pack / "assets" / namespace / name

    def model_flipped(self, model):
        definitions = read_json(self.resource_path(model["positionDefinitionsResource"]))["positionDefinitions"]
        self.assertEqual(len(definitions), 1)
        return bool(definitions[0].get("positionsFlipped"))

    def visual_model(self, label):
        models = [model for model in self.vehicles["vline_vlocity_" + label]["models"]
                  if model["modelResource"].endswith(".obj") and not model["modelResource"].endswith("cab_controls.obj")]
        self.assertEqual(len(models), 1)
        return models[0]

    def visual_groups(self, label):
        model = self.visual_model(label)
        return obj_groups(self.resource_path(model["modelResource"]), self.model_flipped(model))[0]

    def test_each_obj_door_matches_boarding_zone_and_floor(self):
        for label, kind, flipped, car in self.cases():
            groups = self.visual_groups(label)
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
            groups = self.visual_groups(label)
            elements = {element["name"]: element for element in read_json(self.assets / f"interaction_{kind}.bbmodel")["elements"]}
            for display in car["displays"]:
                if display["role"] == "SPEED_KMH":
                    continue  # Cab instrument geometry is covered by test_vlocity_cab.
                with self.subTest(car=label, display=display["name"]):
                    element = elements[display["name"]]
                    surface = bb_center(element, flipped)
                    self.assertPointClose(surface, pose(display["center"], flipped))
                    yaw = math.radians(element["rotation"][1])
                    normal = pose((-math.sin(yaw), 0, -math.cos(yaw)), flipped)
                    if display["role"] == "NEXT_STATION_VLINE":
                        group = display["housing_group"]
                        low, high = bounds(groups[group][:len(display["source_vertex_indices"])])
                        reported = bounds([pose(p, flipped) for p in display["housing_bounds"]])
                        self.assertPointClose(low, reported[0])
                        self.assertPointClose(high, reported[1])
                        distances = [sum((surface[i] - p[i]) * normal[i] for i in range(3)) for p in groups[group]]
                        self.assertGreater(min(distances), 0, "Text must sit outside its original PID face")
                        self.assertLess(min(distances), .02, "Text must remain attached to its original PID face")
                        self.assertGreaterEqual(surface[1] - display["height"] / 2, low[1] - 1e-6)
                        self.assertLessEqual(surface[1] + display["height"] / 2, high[1] + 1e-6)
                        self.assertGreaterEqual(surface[0] - display["width"] / 2, low[0] - 1e-6)
                        self.assertLessEqual(surface[0] + display["width"] / 2, high[0] + 1e-6)
                        continue
                    group = "destination_board_backings"
                    # Each separate housing has eight vertices. Select the housing
                    # physically nearest this text, not another screen on the car.
                    nearest = sorted(groups[group], key=lambda p: sum((p[i] - surface[i]) ** 2 for i in range(3)))[:8]
                    housing = center(nearest)
                    scale = car.get("body_scale", {})
                    axes = (scale.get("x", 1), scale.get("y", 1), scale.get("z", 1))
                    self.assertPointClose(tuple(surface[i] - housing[i] for i in range(3)),
                                          tuple(normal[i] * .0185 * axes[i] for i in range(3)))
                    distances = [sum((surface[i] - p[i]) * normal[i] for i in range(3)) for p in nearest]
                    self.assertAlmostEqual(min(distances), .001 * sum(normal[i] ** 2 * axes[i] for i in range(3)), delta=2e-6)
                    self.assertLess(element["to"][0] - element["from"][0], (display["width"] + .04) * 16)

    def test_each_original_pid_has_two_opposite_faces_and_no_manual_housing(self):
        for label, kind, flipped, car in self.cases():
            groups = self.visual_groups(label)
            self.assertNotIn("station_board_backings", groups)
            faces = {}
            for display in car["displays"]:
                if display["role"] == "NEXT_STATION_VLINE":
                    faces.setdefault(display["housing_group"], []).append(display)
            self.assertEqual(len(faces), 1)
            for name, pair in faces.items():
                with self.subTest(car=label, housing=name):
                    self.assertEqual(len(pair), 2)
                    self.assertEqual({face["yaw"] % 360 for face in pair}, {0, 180})
                    self.assertEqual(pair[0]["housing_bounds"], pair[1]["housing_bounds"])
                    self.assertEqual(pair[0]["source_component_seed"], pair[1]["source_component_seed"])
                    for axis in (0, 1):
                        self.assertAlmostEqual(pair[0]["center"][axis], pair[1]["center"][axis], delta=1e-6)

    def test_text_reads_right_way_up_on_both_faces_including_rear_car(self):
        for label, kind, flipped, car in self.cases():
            elements = {element["name"]: element for element in read_json(self.assets / f"interaction_{kind}.bbmodel")["elements"]}
            for display in car["displays"]:
                with self.subTest(car=label, display=display["name"]):
                    element = elements[display["name"]]
                    middle = native_text_point(element, .5, .5, flipped)
                    right_pixel = native_text_point(element, 1, .5, flipped)
                    lower_pixel = native_text_point(element, .5, 1, flipped)
                    self.assertPointClose(middle, pose(display["center"], flipped))
                    yaw = math.radians(display["yaw"])
                    normal = pose((-math.sin(yaw), 0, -math.cos(yaw)), flipped)
                    viewer_right = (normal[2], 0, -normal[0])
                    right = tuple(right_pixel[i] - middle[i] for i in range(3))
                    down = tuple(lower_pixel[i] - middle[i] for i in range(3))
                    self.assertGreater(sum(right[i] * viewer_right[i] for i in range(3)), 0,
                                       "Increasing text U must move to the observer's right")
                    self.assertLess(down[1], 0, "Increasing text V must move down, including on the rear face")
                    self.assertAlmostEqual(sum(right[i] * normal[i] for i in range(3)), 0, delta=1e-6)

    def test_open_doors_plug_outward_and_clear_the_opening_toward_car_center(self):
        for label, kind, flipped, car in self.cases():
            model = self.visual_model(label)
            parts = {name: part for part in read_json(self.resource_path(model["modelPropertiesResource"]))["parts"] for name in part["names"]}
            visual_flipped = self.model_flipped(model)
            groups = self.visual_groups(label)
            for door in car["doors"]:
                with self.subTest(car=label, door=door["group"]):
                    part = parts[door["group"]]
                    self.assertEqual(part["doorAnimationType"], "PLUG_SLOW")
                    # DoorAnimationType at t=0/1: X=.05 / abs(multiplier)+.05;
                    # Z=0 / abs(multiplier). Both signs reverse for flipped parts.
                    flip_sign = -1 if visual_flipped else 1
                    dx = -part["doorXMultiplier"] * flip_sign / 16
                    dz = part["doorZMultiplier"] * flip_sign / 16
                    closed = center(groups[door["group"]])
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
                    if model["modelResource"].endswith("cab_controls.obj"):
                        continue  # Independent pivot poses are covered by test_vlocity_cab.
                    # Rear visual geometry is pre-rotated to avoid the native
                    # OBJ bake/dynamic-door double flip. BB overlays still flip.
                    model_flipped = flipped and model["modelResource"].endswith(".bbmodel")
                    definition = read_json(self.resource_path(model["positionDefinitionsResource"]))["positionDefinitions"][0]
                    self.assertEqual(definition.get("positionsFlipped" if model_flipped else "positions"), [{}])
                    self.assertFalse(definition.get("positions" if model_flipped else "positionsFlipped"))
                self.assertTrue(self.visual_model(label)["modelResource"].endswith("cab_reverse.obj" if label == "rear" else f"{kind}.obj"))
                self.assertEqual(vehicle["hasGangway1"], label != "front")
                self.assertEqual(vehicle["hasGangway2"], label != "rear")
                self.assertEqual(vehicle["bveSoundBaseResource"], "iet_diesel")
                self.assertEqual({d["name"] for d in car["displays"] if d["role"] == "DESTINATION"},
                                 {"destination_side_left", "destination_side_right"},
                                 "Only the side destination boards remain; neither cab nose has one")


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

            def test_side_destinations_are_inside_fixed_forward_windows(self):
                for label, kind, flipped, car in self.cases():
                    model = self.visual_model(label)
                    triangles = obj_triangles(self.resource_path(model["modelResource"]), self.model_flipped(model))
                    displays = [display for display in car["displays"] if display["role"] == "DESTINATION"]
                    self.assertEqual(len(displays), 2, "One exterior PID belongs on each side of every carriage")
                    self.assertEqual({math.copysign(1, display["center"][0]) for display in displays}, {-1, 1})
                    elements = {element["name"]: element for element in read_json(self.assets / f"interaction_{kind}.bbmodel")["elements"]}
                    for display in displays:
                        with self.subTest(car=label, display=display["name"]):
                            # The rear cab rotates as a whole, keeping its PID near
                            # that cab end rather than moving it to the gangway.
                            self.assertLess(display["center"][2], -car["length"] / 6)
                            element = elements[display["name"]]
                            face = bb_center(element, flipped)
                            side = math.copysign(1, face[0])
                            # Only nearby faces can intersect this viewport. This
                            # keeps the actual high-detail model check inexpensive.
                            nearby = [(group, material, points) for group, material, points in triangles
                                      if min(p[1] for p in points) <= face[1] + display["height"] / 2
                                      and max(p[1] for p in points) >= face[1] - display["height"] / 2
                                      and min(p[2] for p in points) <= face[2] + display["width"] / 2
                                      and max(p[2] for p in points) >= face[2] - display["width"] / 2
                                      and max((p[0] - face[0]) * side for p in points) > 0]
                            for u in (0, .5, 1):
                                for v in (0, .5, 1):
                                    point = native_text_point(element, u, v, flipped)
                                    hits = outward_surface_hits(nearby, point, side)
                                    self.assertTrue(any(group == "glass" and material == "glass" for _, group, material in hits),
                                                    f"Text sample {u, v} must sit behind the fixed window pane")
                                    self.assertFalse([(group, material) for _, group, material in hits if material != "glass"],
                                                     f"Text sample {u, v} is hidden by an opaque frame or body panel")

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
