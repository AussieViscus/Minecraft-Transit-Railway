"""Exercise the native OBJ bake AND dynamic door transform on registered assets.

The older geometry checks covered final physical bounds only. These checks also
apply the baked pose followed by renderNormal's pose, reproducing the rear-car
double-flip that moved animated leaves to the opposite side and end.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

from integrate_vlocity import reverse_obj
from test_vlocity_doors import bounds, closest_doorway, native_doorway, pose, sampled_cells
from validate_pack import Pack, REGISTRY, Resources, VLOCITY_IDS


ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "resourcepacksforgpt/MTR_VicTrains_RP.zip"
PREFIX = "assets/mtr/vline_vlocity/"


def door_vertices(text):
    groups = {}
    group = None
    for line in text.splitlines():
        values = line.split()
        if values and values[0] == "g":
            group = values[1] if values[1].startswith(("door_", "window_door_")) else None
        elif values and values[0] == "v" and group:
            groups.setdefault(group, []).append(tuple(map(float, values[1:4])))
    return groups


def smooth(start, end, first, last, time):
    t = min(1, max(0, (time - first) / (last - first)))
    return start + (end - start) * (1 - math.cos(math.pi * t)) / 2


def animation(part, flipped, time, opening=True):
    """DoorAnimationType.PLUG_SLOW, in native rendering coordinates."""
    def signed(value, multiplier):
        return math.copysign(value, multiplier * (-1 if flipped else 1)) if multiplier else 0
    mx, mz = part["doorXMultiplier"], part["doorZMultiplier"]
    x = signed(smooth(.05, abs(mx) + .05, 0, .1, time), mx)
    if opening:
        z = smooth(0, abs(mz), .05, .5, time)
    elif time > .5:
        z = smooth(2, abs(mz), .5, 1, time)
    elif time < .3:
        z = smooth(0, 2, .05, .3, time)
    else:
        z = 2
    return x / 16, 0, signed(z, mz) / 16


def loaded(point):
    # OptimizedModel.ObjModel.lambda$loadModel$2: rotate X=180 BEFORE bounds.
    return point[0], -point[1], -point[2]


def vehicle_basis(point):
    # RenderVehicles.getStoredMatrixTransformations: RY(pi) * RX(pi).
    return -point[0], -point[1], point[2]


def add(a, b):
    return tuple(x + y for x, y in zip(a, b))


def baked_point(point, part, flipped):
    # addObjModelPosition -> ObjModel.addTransformation translates THEN flips.
    return pose(add(loaded(point), animation(part, flipped, 0, False)), flipped)


def rendered(point, part, flipped, time=None, opening=True):
    baked = baked_point(point, part, flipped)
    if time is not None:
        # renderNormal translates and rotates the already-baked optimized mesh.
        baked = add(pose(baked, flipped), animation(part, flipped, time, opening))
    return vehicle_basis(baked)


def native_part_bounds(points, flipped):
    # writeCache's negateXYZ, then addBox's unflipped negateZ or flipped negateX.
    negated = [tuple(-v for v in loaded(point)) for point in points]
    return bounds([((-p[0] if flipped else p[0]), p[1], (p[2] if flipped else -p[2])) for p in negated])


def pose_flag(pack, model):
    definitions = json.loads(pack.read(Resources.identifier(model["positionDefinitionsResource"])))
    positions = definitions["positionDefinitions"]
    assert len(positions) == 1
    entry = positions[0]
    flipped = bool(entry.get("positionsFlipped"))
    assert entry.get("positionsFlipped" if flipped else "positions") == [{}]
    return flipped


class NativeObjDoorsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.pack = Pack(PACK)
        cls.registry = {v["id"]: v for v in json.loads(cls.pack.read(REGISTRY))["vehicles"]}
        cls.report = json.loads(cls.pack.read(PREFIX + "export-report.json"))

    @classmethod
    def tearDownClass(cls):
        cls.pack.close()

    def cases(self):
        for vehicle_id in VLOCITY_IDS:
            vehicle = self.registry[vehicle_id]
            visual = next(m for m in vehicle["models"] if m["modelResource"].endswith(".obj"))
            interaction = next(m for m in vehicle["models"] if m["modelResource"].endswith(".bbmodel"))
            points = door_vertices(self.pack.read(Resources.identifier(visual["modelResource"])).decode())
            properties = json.loads(self.pack.read(Resources.identifier(visual["modelPropertiesResource"])))
            parts = {name: part for part in properties["parts"] for name in part["names"]}
            elements = json.loads(self.pack.read(Resources.identifier(interaction["modelResource"])))
            doorways = {e["name"].removesuffix(" boarding zone"): native_doorway(e, pose_flag(self.pack, interaction))
                        for e in elements["elements"] if e["name"].endswith(" boarding zone")}
            yield vehicle_id, points, parts, pose_flag(self.pack, visual), doorways

    def test_switching_from_baked_to_animated_does_not_teleport_any_leaf(self):
        for vehicle, groups, parts, flipped, _ in self.cases():
            for name, vertices in groups.items():
                with self.subTest(vehicle=vehicle, group=name):
                    for point in vertices:
                        closed = rendered(point, parts[name], flipped)
                        dynamic_closed = rendered(point, parts[name], flipped, 0)
                        # Native plug animation adds a 0.05/16-block baseline.
                        self.assertLess(math.dist(closed, dynamic_closed), .0032)

    def test_every_platform_gate_opens_only_its_own_physical_side_and_end(self):
        for vehicle, groups, parts, flipped, doorways in self.cases():
            for target, doorway in doorways.items():
                mid = tuple((a + b) / 2 for a, b in zip(*doorway))
                platform = (math.floor(math.copysign(2, mid[0]) + .5), 0, math.floor(mid[2] + .5))
                opened = {name for name, zone in doorways.items() if platform in sampled_cells(zone)}
                self.assertIn(target, opened)
                for name, vertices in groups.items():
                    with self.subTest(vehicle=vehicle, platform=target, group=name):
                        mapped = closest_doorway(native_part_bounds(vertices, flipped), doorways)
                        self.assertEqual(mapped, name.removeprefix("window_"))
                        can_open = mapped in opened
                        actual = bounds([rendered(p, parts[name], flipped, 1 if can_open else 0) for p in vertices])
                        initial = bounds([rendered(p, parts[name], flipped) for p in vertices])
                        center = tuple((a + b) / 2 for a, b in zip(*actual))
                        if can_open:
                            self.assertGreater(center[0] * mid[0], 0, "Platform-gated mesh appeared on the opposite side")
                            self.assertLess(abs(center[2] - mid[2]), 1.2, "Mesh moved to another door or beyond a carriage end")
                        else:
                            self.assertLess(math.dist(initial[0], actual[0]), .0032)

    def test_partial_full_and_closing_motion_stay_local_and_glazing_follows(self):
        for vehicle, groups, parts, flipped, _ in self.cases():
            for name, vertices in groups.items():
                if not name.startswith("door_"):
                    continue
                panel, glass = vertices[0], groups["window_" + name][0]
                initial = rendered(panel, parts[name], flipped)
                initial_glass = rendered(glass, parts["window_" + name], flipped)
                for opening in (False, True):
                    for time in (0, .05, .1, .25, .5, .75, 1):
                        with self.subTest(vehicle=vehicle, group=name, time=time, opening=opening):
                            actual = rendered(panel, parts[name], flipped, time, opening)
                            actual_glass = rendered(glass, parts["window_" + name], flipped, time, opening)
                            delta = tuple(a - b for a, b in zip(actual, initial))
                            glass_delta = tuple(a - b for a, b in zip(actual_glass, initial_glass))
                            self.assertLess(math.dist(delta, glass_delta), 1e-6)
                            self.assertAlmostEqual(delta[1], 0)
                            self.assertLessEqual(abs(delta[2]), 1.10001)
                            self.assertGreaterEqual(delta[0] * initial[0], 0, "Plug motion must point outward")
                            self.assertLessEqual(delta[2] * initial[2], 0, "Leaves must slide toward the car interior")

    def test_old_reverse_pose_reproduces_the_reported_wrong_side_and_end(self):
        groups = door_vertices(self.pack.read(PREFIX + "cab.obj").decode())
        properties = json.loads(self.pack.read(PREFIX + "cab.json"))
        part = next(p for p in properties["parts"] if p["names"] == ["door_left_a"])
        point = groups["door_left_a"][0]
        expected = rendered(point, part, True)
        buggy = rendered(point, part, True, 0)
        self.assertLess(expected[0] * buggy[0], 0)
        self.assertGreater(abs(expected[2] - buggy[2]), 15)

    def test_reverse_obj_is_exact_rotation_with_unchanged_uvs_faces_materials(self):
        original = self.pack.read(PREFIX + "cab.obj").decode().splitlines()
        reversed_lines = self.pack.read(PREFIX + "cab_reverse.obj").decode().splitlines()
        self.assertEqual(len(original), len(reversed_lines))
        for before, after in zip(original, reversed_lines):
            values = before.split()
            if values and values[0] in ("v", "vn"):
                x, y, z = map(float, values[1:4])
                self.assertEqual(tuple(map(float, after.split()[1:4])), (-x, y, -z))
            else:
                self.assertEqual(before, after)
        with tempfile.TemporaryDirectory() as directory:
            a, b = Path(directory) / "a.obj", Path(directory) / "b.obj"
            a.write_text("\n".join(original) + "\n", encoding="utf-8")
            reverse_obj(a, b)
            first = b.read_bytes()
            reverse_obj(a, b)
            self.assertEqual(first, b.read_bytes(), "Repeated integration must not accumulate rotations")

    def test_pinned_loader_rotates_vertices_before_measuring_bounds(self):
        javap = shutil.which("javap")
        if javap is None:
            self.skipTest("Native loader bytecode contract requires javap on PATH")
        for loader in ("fabric", "forge"):
            for version in ("1.20.1", "1.20.4"):
                with self.subTest(loader=loader, version=version):
                    jar = ROOT / f"libs/Minecraft-Mappings-{loader}-{version}-0.0.1-dev.jar"
                    result = subprocess.run([javap, "-p", "-c", "-classpath", str(jar),
                                             "org.mtr.mapping.mapper.OptimizedModel$ObjModel"],
                                            capture_output=True, text=True, check=True).stdout
                    body = result.split("private static void lambda$loadModel$2(", 1)[1].split("private static void", 1)[0]
                    self.assertIn("float 180.0f", body)
                    self.assertLess(body.index("RawMesh.applyRotation:"), body.index("RawMesh.vertices:"))
                    transform = result.split("private void lambda$addTransformation$4(", 1)[1].split("private static void", 1)[0]
                    self.assertLess(transform.index("RawMesh.applyTranslation:"), transform.index("RawMesh.applyRotation:"))
                    self.assertLess(transform.index("RawMesh.applyRotation:"), transform.index("RawModel.append:"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--pack", type=Path, default=PACK)
    arguments, remaining = parser.parse_known_args()
    PACK = arguments.pack
    unittest.main(argv=[sys.argv[0], *remaining])
