"""Checks on the actual suburban edition. Set METRO_PACK to test a candidate."""

import itertools
import json
import os
import re
import unittest
from collections import defaultdict
from hashlib import sha256
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

import build_metro as build
import numpy as np
from hcmt.mesh import LIFT
from metro import body, cab, nose, running, saloon, seats
from metro.stock import TRAINS, Car
from PIL import Image

PACK = Path(os.environ.get("METRO_PACK", build.OUTPUT))
FLEET_IDS = tuple(f"mtr_custom_train_melbourne_{s.key}_" for s in TRAINS)
SUFFIXES = ("front_cab_1", "carriage_trailer", "back_cab_2")
CHANGING_FIELDS = {
    "description",
    "models",
    "bogie1Models",
    "bogie2Models",
    "legacyRiderOffset",
    "width",
    "tags",
    "name",
}


def resource(path):
    ns, name = path.split(":")
    return f"assets/{ns}/{name}"


def array(text, key, width):
    rows = re.findall(b"^" + key + b" (.+)$", text, re.MULTILINE)
    return np.fromstring(b" ".join(rows), sep=" ").reshape(-1, width)


def parse_faces(text):
    rows = re.findall(b"^f (.+)$", text, re.MULTILINE)
    indices = np.fromstring(b" ".join(rows).replace(b"/", b" "), sep=" ", dtype=np.int32)
    return indices.reshape(len(rows), 3, 3) - 1


def group_names(bb):
    items = {e["uuid"]: e for e in bb["elements"]}
    return {g["name"]: [items[i] for i in g["children"]] for g in bb["outliner"]}


def footprint(row):
    points = np.array(
        [
            np.array((row.x, row.z)) + np.array((row.dx, row.dz)) * d + np.array((row.dz, -row.dx)) * x
            for d in (-0.04, 0.197 if row.folded else 0.48)
            for x in (-row.pitch * row.count / 2, row.pitch * row.count / 2)
        ]
    )
    return points.min(axis=0), points.max(axis=0)


@unittest.skipUnless(PACK.exists() and build.BASE.exists(), "Build VicTrains Metro first")
class MetroReleaseTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.zip = ZipFile(PACK)
        cls.src = ZipFile(build.BASE)
        cls.addClassCleanup(cls.zip.close)
        cls.addClassCleanup(cls.src.close)
        cls.registry = json.loads(cls.zip.read(build.REG))
        cls.cars = {x["id"]: x for x in cls.registry["vehicles"] if x["id"].startswith(FLEET_IDS)}
        cls.files = set(cls.zip.namelist())

    def read(self, path):
        return json.loads(self.zip.read(path))

    def variants(self):
        for v, base, folder in zip(TRAINS, FLEET_IDS, build.PREFIXES):
            for i, (suffix, number) in enumerate(zip(SUFFIXES, v.fleet)):
                yield v, Car(v, i != 1), folder, number, i == 2, self.cars[base + suffix]

    def test_scope_and_integrity(self):
        self.assertNotEqual(build.BASE.resolve(), PACK.resolve())
        self.assertEqual(sha256(build.BASE.read_bytes()).hexdigest(), build.SOURCE_SHA)
        self.assertIsNone(self.zip.testzip())
        self.assertEqual(len(self.files), len(self.zip.namelist()))
        self.assertEqual(self.read("metro-build.json")["sourceSha256"], build.SOURCE_SHA)

        def untouched(names):
            return {name for name in names if not name.startswith(build.PREFIXES)} - {
                build.REG,
                "pack.mcmeta",
                "metro-build.json",
            }

        self.assertEqual(untouched(self.files), untouched(self.src.namelist()))
        for name in untouched(self.files):
            self.assertEqual(sha256(self.zip.read(name)).digest(), sha256(self.src.read(name)).digest(), name)
        header = json.loads(self.src.read("pack.mcmeta"))
        header["pack"]["description"] = self.read("pack.mcmeta")["pack"]["description"]
        self.assertEqual(header, self.read("pack.mcmeta"))

    def test_placement_and_old_fleets(self):
        old = json.loads(self.src.read(build.REG))
        self.assertEqual(len(self.cars), 9)
        self.assertEqual(len(self.registry["vehicles"]), len(old["vehicles"]))
        for original, current in zip(old["vehicles"], self.registry["vehicles"]):
            self.assertEqual(original["id"], current["id"])
            if original["id"] not in self.cars:
                self.assertEqual(original, current)
                continue
            for key in original.keys() | current.keys():
                if key not in CHANGING_FIELDS:
                    self.assertEqual(original.get(key), current.get(key), key)
            name = original["name"].replace("X'Trapolis ", "X'Trapolis 100 ")
            self.assertEqual(current["name"], name)
        old["vehicles"] = self.registry["vehicles"]
        self.assertEqual(old, self.registry)
        for v, car, folder, number, reverse, vehicle in self.variants():
            self.assertIn(number, vehicle["description"])
            self.assertEqual(vehicle["length"], car.length)
            self.assertEqual(vehicle["width"], 2 * v.half_width)
            self.assertEqual((vehicle["bogie1Position"], vehicle["bogie2Position"]), (-car.pivot, car.pivot))
            self.assertEqual((vehicle["hasGangway1"], vehicle["hasGangway2"]), (reverse or not car.cab, not reverse))

    def test_end_walls_do_not_cover_the_side_livery(self):
        # A boxed gangway wall ends in a coplanar strip over the body wrap.
        # It shows up on a curve under changing light as a flashing vertical bar.
        for v, folder in zip(TRAINS, build.PREFIXES):
            for car in ("motor", "trailer"):
                file = folder + "saloon_" + car + ".obj"
                obj = self.zip.read(file)
                x = array(obj, b"v", 3)[parse_faces(obj)[:, :, 0], 0]
                self.assertLessEqual(np.abs(x).max(), v.half_width + 1e-6, file)
                for side in (-1, 1):
                    on_skin = np.isclose(x, side * v.half_width, atol=1e-6, rtol=0)
                    self.assertFalse(np.any(np.all(on_skin, axis=1)), file)

    def test_materials_and_textures(self):
        for prefix in build.PREFIXES:
            library = (self.zip.read(prefix + "vehicle.mtl")).decode()
            declared = set(re.findall(r"^newmtl (\w+)$", library, re.MULTILINE))
            maps = set(re.findall(r"^map_Kd (\w+)\.png$", library, re.MULTILINE))
            used = set()
            for name in self.files:
                if not name.startswith(prefix):
                    continue
                if name.endswith(".obj"):
                    obj = self.zip.read(name).decode()
                    self.assertEqual(re.findall(r"^mtllib (.+)$", obj, re.MULTILINE), ["vehicle.mtl"])
                    used.update(re.findall(r"^usemtl (.+)$", obj, re.MULTILINE))
                if name.endswith(".png"):
                    with Image.open(BytesIO(self.zip.read(name))) as im:
                        im.load()
                        self.assertLessEqual(max(im.size), 4096)
                        self.assertEqual(im.format, "PNG")
                        self.assertIsNotNone(im.getbbox(), name)
                        if name.endswith("glass.png"):
                            self.assertTrue(0 < im.getextrema()[-1][1] < 255)
            self.assertEqual(declared, used)
            self.assertEqual(declared, maps)
            self.assertLessEqual({prefix + n + ".png" for n in declared}, self.files)

    def test_obj_topology_and_normals(self):
        objects = [name for name in self.files if name.startswith(build.PREFIXES) and name.endswith(".obj")]
        self.assertEqual(len(objects), 21)
        for name in sorted(objects):
            with self.subTest(obj=name):
                data = self.zip.read(name)
                v = array(data, b"v", 3)
                uv = array(data, b"vt", 2)
                n = array(data, b"vn", 3)
                faces = parse_faces(data)
                self.assertTrue(np.isfinite(v).all())
                self.assertTrue(np.logical_and(uv >= 0, uv <= 1).all())
                np.testing.assert_allclose(np.linalg.norm(n, axis=1), 1, atol=1e-6)
                self.assertGreaterEqual(faces.min(), 0)
                self.assertTrue(np.all(faces.max(axis=(0, 1)) < [len(v), len(uv), len(n)]))
                tri = v[faces[:, :, 0]]
                normals = np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0])
                self.assertGreater(np.linalg.norm(normals, axis=1).min(), 1e-10)
                self.assertGreater(np.einsum("ij,ij->i", normals, n[faces[:, :, 2]].mean(axis=1)).min(), 0)
                # A window can have an inward and outward surface. No group
                # should repeat the same triangle with the same winding.
                for group in data.split(b"\ng ")[1:]:
                    indices = parse_faces(group)[:, :, 0]
                    order = (indices.argmin(axis=1)[:, None] + np.arange(3)) % 3
                    triangles = np.take_along_axis(indices, order, axis=1)
                    self.assertEqual(len(triangles), len(np.unique(triangles, axis=0)), group.splitlines()[0])

    def test_hcmt_wheel_edges_and_motor_or_trailer_wheelbase(self):
        for v, folder in zip(TRAINS, build.PREFIXES):
            for code in ("motor", "trailer"):
                obj = "bogie_" + code + ".obj"
                reference = array(self.src.read("assets/mtr/melbourne_hcmt/" + obj), b"v", 3)
                wheel = array(self.zip.read(folder + obj), b"v", 3)
                self.assertLessEqual(abs(wheel[:, 0]).max(), 1.15)
                for sign in (-1, 1):

                    def section(verts, sign=sign):
                        return verts[
                            (verts[:, 0] * sign > 0)
                            & (np.isclose(verts[:, 1], LIFT) | np.isclose(verts[:, 1], LIFT + 0.011))
                        ]

                    edges = section(wheel)
                    expected = np.unique(section(reference)[:, :2], axis=0)
                    self.assertEqual(expected.shape, (2, 2))
                    self.assertEqual(edges.shape, (4, 3))
                    for d in (-1, 1):
                        actual = edges[edges[:, 2] * d > 0]
                        np.testing.assert_allclose(np.unique(actual[:, :2], axis=0), expected, atol=1e-7)
                        np.testing.assert_allclose(actual[:, 2], d * v.wheelbase / 2, atol=1e-7)
                        self.assertAlmostEqual(actual[:, 1].mean(), 0.26428, 7)
                    self.assertLess(abs(edges[:, 0]).min(), 0.7175)
                    self.assertGreater(abs(edges[:, 0]).max(), 0.785883)
                    self.assertLess(running.FLANGE_EDGE, 0.7175)

    def test_registered_assets_and_groups(self):
        used = defaultdict(set)
        available = {}
        for v, car, folder, number, reverse, vehicle in self.variants():
            self.assertEqual(vehicle["bogie1Models"], vehicle["bogie2Models"])
            self.assertEqual(len(vehicle["models"]), 4 if car.cab else 3)
            for model in vehicle["models"] + vehicle["bogie1Models"]:
                paths = {
                    key: resource(model[key])
                    for key in (
                        "modelResource",
                        "textureResource",
                        "modelPropertiesResource",
                        "positionDefinitionsResource",
                    )
                }
                for name in paths.values():
                    self.assertIn(name, self.files)
                    self.assertTrue(name.startswith(folder))
                poses = self.read(paths["positionDefinitionsResource"])["positionDefinitions"]
                self.assertEqual(len({pose["name"] for pose in poses}), len(poses))
                model_path = paths["modelResource"]
                props = self.read(paths["modelPropertiesResource"])
                if model_path.endswith(".obj"):
                    self.assertTrue(model["flipTextureV"])
                    available[model_path] = set(
                        re.findall(r"^g (.+)$", self.zip.read(model_path).decode(), re.MULTILINE)
                    )
                else:
                    self.assertFalse(model["flipTextureV"])
                    available[model_path] = set(group_names(self.read(model_path)))
                for part in props["parts"]:
                    self.assertTrue(part["names"])
                    used[model_path].update(part["names"])
                    self.assertLessEqual(set(part["names"]), available[model_path])
                    self.assertLessEqual(set(part["positionDefinitions"]), {pose["name"] for pose in poses})
                for k, val in props.items():
                    if k.endswith("Resource"):
                        self.assertIn(resource(val), self.files)
                if model_path.endswith("body_" + car.code + ".obj"):
                    self.assertIn("number_" + number, props["parts"][0]["names"])
        self.assertEqual(
            set(available),
            {k for k in self.files if k.startswith(build.PREFIXES) and k.endswith((".obj", ".bbmodel"))},
        )
        for name, groups in available.items():
            self.assertEqual(groups, used[name], name)

    def test_door_travel_and_platform_alignment(self):
        for v, car, folder, number, reverse, vehicle in self.variants():
            direction = -1 if reverse else 1
            parts = self.read(folder + "body_" + number.lower() + ".json")["parts"]
            doors = {p["names"][0]: p for p in parts if "doorAnimationType" in p}
            self.assertEqual(len(doors), len(car.doors) * 12)
            blocks = group_names(self.read(folder + f"interaction_{car.code}.bbmodel"))
            planes = blocks["doorways"]
            self.assertEqual(len(planes), len(car.doors) * 2)
            for i, z in enumerate(car.doors):
                for side in (-1, 1):
                    plane = next(b for b in planes if b["name"] == f"platform {i} side {side}")
                    np.testing.assert_allclose(
                        [-plane["to"][2] / 16, -plane["from"][2] / 16], [z - v.door_width / 2, z + v.door_width / 2]
                    )
                    for leaf in (-1, 1):
                        for layer in ("", "glass_", "in_"):
                            part = doors[("reverse_" if reverse else "") + layer + body.door_group(side, i, leaf)]
                            self.assertEqual(part["positionDefinitions"], ["fixed"])
                            self.assertEqual(part["doorAnimationType"], "PLUG_FAST" if v.s else "STANDARD")
                            self.assertAlmostEqual(
                                part["doorZMultiplier"] / 16, -leaf * direction * (v.door_width / 2 + 0.008)
                            )
                            self.assertAlmostEqual(part["doorXMultiplier"], side * direction * 2.27 if v.s else 0)

    def test_seating_and_aisle(self):
        for v, expected, folded in zip(TRAINS, [(68, 80), (66, 78), (68, 80)], [12, 7, 0]):
            for motor, n in zip([True, False], expected):
                car = Car(v, motor)
                rows = seats.layout(car)
                self.assertEqual(sum(row.count for row in rows), n)
                self.assertEqual(sum(row.count for row in rows if row.folded), folded if motor else 0)
                self.assertTrue(any(row.priority for row in rows))
                bb = self.read(f"assets/mtr/melbourne_{v.key}/interaction_{car.code}.bbmodel")
                aisle = next(e for e in bb["elements"] if e["name"] == "aisle")
                start, end = -aisle["to"][0] / 16, -aisle["from"][0] / 16
                self.assertGreater(end - start, 0.6)
                bounds = list(map(footprint, rows))
                for low, high in bounds:
                    self.assertGreater(low[1], car.rear)
                    self.assertLess(high[1], car.salon)
                    self.assertLess(max(abs(low[0]), abs(high[0])), v.half_width - body.depth(v))
                    self.assertTrue(high[0] <= start or low[0] >= end)
                    for z in car.doors:
                        self.assertGreater(max(low[1] - z, z - high[1]) - v.door_width / 2, 0.12)
                for (a, b), (c, d) in itertools.combinations(bounds, 2):
                    self.assertFalse(np.all(np.minimum(b, d) > np.maximum(a, c)))

    def test_opt_in_pids_and_end_lighting(self):
        for v, car, folder, number, reverse, vehicle in self.variants():
            interaction = self.read(folder + f"interaction_{car.code}.json")
            mesh = group_names(self.read(folder + f"interaction_{car.code}.bbmodel"))
            parts = {p["names"][0]: p for p in interaction["parts"]}
            displays = {key for key, p in parts.items() if p.get("type") == "DISPLAY"}
            self.assertEqual(displays, {"saloon_pid", "end_pid"} if car.cab else {"saloon_pid"})
            self.assertEqual(parts["saloon_pid"]["displayType"], "NEXT_STATION")
            self.assertEqual(parts["saloon_pid"]["condition"], "NORMAL")
            self.assertEqual(len(mesh["saloon_pid"]), 2)

            def check_display(cube, p, w, h, yaw=0, pitch=0):
                x, y, z = p
                np.testing.assert_allclose(cube["origin"], (-16 * x, 16 * (y + LIFT), -16 * z), atol=1e-6)
                np.testing.assert_allclose(cube["rotation"], (pitch, yaw, 0), atol=1e-6)
                np.testing.assert_allclose(np.array(cube["to"]) - cube["from"], (w, h, 0))

            for cube, (p, w, h, yaw) in zip(mesh["saloon_pid"], saloon.screens(car)):
                check_display(cube, p, w, h, yaw)
            for key in displays:
                self.assertEqual(parts[key]["displayOptions"], ["SINGLE_LINE", v.pid])
            if car.cab:
                self.assertEqual(parts["end_pid"]["displayType"], "DESTINATION")
                self.assertEqual(parts["end_pid"]["condition"], "OUTER_CAR")
                centre, w, h, pitch = nose.sign(v)
                check_display(mesh["end_pid"][0], centre, w, h, pitch=pitch)
                self.assertEqual(parts["cab_speed"]["displayType"], "SPEED_KMH")
                check_display(mesh["cab_speed"][0], *cab.speed_display(v), yaw=180)
                lights = {
                    p["names"][0]: p["condition"]
                    for p in self.read(folder + "body_" + number.lower() + ".json")["parts"]
                    if "condition" in p
                }
                self.assertEqual(lights, {"head_lights": "LEADING_CAB", "tail_lights": "TRAILING_CAB"})

    def test_cab_controls_are_individually_pivoted_and_mirrored(self):
        for v, folder in zip(TRAINS, build.PREFIXES):
            controls = self.read(folder + "controls.json")["parts"]
            expected = {
                "needle": ("SPEEDOMETER_160", cab.speed_pivot(v)),
                "emergency_button": ("EMERGENCY_BRAKE_BUTTON", cab.emergency(v)),
            }
            if v.c:
                expected.update(
                    power_handle=("COMENG_POWER_HANDLE", cab.comeng(v, True)),
                    brake_handle=("COMENG_BRAKE_HANDLE", cab.comeng(v, False)),
                )
            else:
                expected["power_brake_lever"] = ("POWER_BRAKE_LEVER", cab.controller(v))
            self.assertEqual(
                {p["names"][0]: p["cabControl"] for p in controls}, {n: c for n, (c, pos) in expected.items()}
            )
            for filename, flag, sign in (("forward", "positions", 1), ("reverse", "positionsFlipped", -1)):
                poses = {i["name"]: i for i in self.read(folder + filename + ".json")["positionDefinitions"]}
                for part in controls:
                    name = part["names"][0]
                    self.assertEqual(part["positionDefinitions"], [name])
                    position = poses[name][flag][0]
                    x, y, z = expected[name][1]
                    np.testing.assert_allclose(
                        [position[k] for k in "xyz"], (16 * sign * x, -16 * (y + LIFT), -16 * z), atol=1e-6
                    )

    def test_physical_desk_clearance(self):
        for v in TRAINS:
            emergency = np.array(cab.emergency(v))
            lever = np.array(cab.comeng(v, False) if v.c else cab.controller(v))
            for notch in range(-8, 8):
                if v.c:
                    angle = np.radians(57 * min(0, notch) / 8)
                    travel = np.array([[-0.061, 0, -z] for z in np.linspace(0.064, 0.193, 21)])
                    rotation = np.array(
                        [[np.cos(angle), 0, np.sin(angle)], [0, 1, 0], [-np.sin(angle), 0, np.cos(angle)]]
                    )
                    grip = lever + travel @ rotation
                else:
                    angle = np.radians(25 * notch / 5)
                    grip = lever + np.array(
                        [[x, 0.141 * np.cos(angle), 0.141 * np.sin(angle)] for x in (-0.079, 0, 0.084)]
                    )
                distance = np.linalg.norm((grip - emergency)[:, [0, 2]], axis=1)
                self.assertGreater(distance.min(), 0.086)


if __name__ == "__main__":
    unittest.main()
