"""Check packaged VLocity cab controls through MTR's native OBJ transforms.

Use --pack for an exported directory or ZIP; ordinary discovery checks the
distributed resource pack. Native core input/traction tests live in Java.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
import unittest

from test_integrate_vlocity import bb_center, native_obj_point, pose
from validate_pack import Pack, REGISTRY, Resources


ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "resourcepacksforgpt/MTR_VicTrains_RP.zip"
PREFIX = "assets/mtr/vline_vlocity/"


def groups(text):
    result = {}
    current = None
    for line in text.splitlines():
        values = line.split()
        if values and values[0] == "g":
            current = result.setdefault(values[1], [])
        elif values and values[0] == "v":
            current.append(tuple(map(float, values[1:4])))
    return result


def rendered(point, definition, control, notch=0):
    """OBJ loader -> native cab animation -> car's renderer coordinate frame."""
    flipped = bool(definition.get("positionsFlipped"))
    position = definition["positionsFlipped" if flipped else "positions"][0]
    x, y, z = point[0], -point[1], -point[2]
    if control == "POWER_BRAKE_LEVER_REVERSED":
        angle = math.radians(-5 * max(-8, min(7, notch)))
        y, z = y * math.cos(angle) - z * math.sin(angle), y * math.sin(angle) + z * math.cos(angle)
    elif control == "EMERGENCY_BRAKE_BUTTON" and notch < -7:
        y += .024
    if flipped:
        x, z = -x, -z
    # iteratePositions first negates the flipped X; the OBJ cab-control path
    # cancels it, and negates the flipped Z exactly once for the pivot.
    x += position.get("x", 0) / 16
    y += position.get("y", 0) / 16
    z += position.get("z", 0) / 16 * (-1 if flipped else 1)
    return -x, -y, z


class VLocityCabTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.pack = Pack(PACK)
        cls.vehicles = {vehicle["id"]: vehicle for vehicle in json.loads(cls.pack.read(REGISTRY))["vehicles"]}
        cls.report = json.loads(cls.pack.read(PREFIX + "export-report.json"))
        cls.car = cls.report["cars"]["cab"]
        cls.controls = {control["name"]: control for control in cls.car["cab_controls"]}
        cls.mesh = groups(cls.pack.read(PREFIX + "cab_controls.obj").decode())
        cls.properties = {name: part for part in json.loads(cls.pack.read(PREFIX + "cab_controls.json"))["parts"] for name in part["names"]}

    @classmethod
    def tearDownClass(cls):
        cls.pack.close()

    def definitions(self, label):
        model = next(model for model in self.vehicles["vline_vlocity_" + label]["models"] if model["modelResource"].endswith("cab_controls.obj"))
        return {definition["name"]: definition for definition in json.loads(self.pack.read(Resources.identifier(model["positionDefinitionsResource"])))["positionDefinitions"]}

    def assert_point_close(self, actual, expected):
        for value, target in zip(actual, expected):
            self.assertAlmostEqual(value, target, delta=2e-6)

    def test_only_end_cabs_register_one_dynamic_instance_per_control(self):
        self.assertEqual({control["cab_control"] for control in self.controls.values()},
                         {"POWER_BRAKE_LEVER_REVERSED", "EMERGENCY_BRAKE_BUTTON"})
        self.assertEqual(set(self.controls), set(self.mesh))
        self.assertEqual(set(self.controls), set(self.properties))
        for label in ("front", "middle", "rear"):
            control_models = [model for model in self.vehicles["vline_vlocity_" + label]["models"] if model["modelResource"].endswith("cab_controls.obj")]
            self.assertEqual(len(control_models), 0 if label == "middle" else 1)
        for body in ("cab.obj", "cab_reverse.obj", "middle.obj"):
            self.assertTrue(set(self.controls).isdisjoint(groups(self.pack.read(PREFIX + body).decode())),
                            "A stationary duplicate must not remain in the closed body mesh")
        for name, control in self.controls.items():
            part = self.properties[name]
            self.assertEqual(part["cabControl"], control["cab_control"])
            self.assertEqual(part.get("type", "NORMAL"), "NORMAL")
            self.assertEqual(part["positionDefinitions"], [name])
            self.assertEqual(part.get("doorXMultiplier", 0), 0)
            self.assertEqual(part.get("doorZMultiplier", 0), 0)

    def test_native_pivots_place_both_cabs_without_a_second_reversal(self):
        for label, flipped in (("front", False), ("rear", True)):
            definitions = self.definitions(label)
            for name, control in self.controls.items():
                definition = definitions[name]
                self.assertEqual(len(definition["positionsFlipped" if flipped else "positions"]), 1)
                self.assertFalse(definition.get("positions" if flipped else "positionsFlipped"))
                pivot = control["pivot"]
                self.assertGreater(pivot[1], self.car["floor_y"])
                self.assertLess(pivot[2], -self.car["length"] / 3)
                for raw in self.mesh[name]:
                    local = native_obj_point(raw)
                    expected = pose(tuple(pivot[i] + local[i] for i in range(3)), flipped)
                    self.assert_point_close(rendered(raw, definition, control["cab_control"]), expected)

    def test_power_pulls_toward_driver_and_emergency_button_depresses(self):
        forward, rear = self.definitions("front"), self.definitions("rear")
        for name, control in self.controls.items():
            kind = control["cab_control"]
            for raw in self.mesh[name]:
                for notch in (-8, -7, -1, 0, 1, 5, 7):
                    self.assert_point_close(rendered(raw, rear[name], kind, notch), pose(rendered(raw, forward[name], kind, notch), True))
            if kind == "POWER_BRAKE_LEVER_REVERSED":
                grip = max(self.mesh[name], key=lambda point: point[1])
                neutral = rendered(grip, forward[name], kind)
                power = rendered(grip, forward[name], kind, 7)
                braking = rendered(grip, forward[name], kind, -8)
                self.assertGreater(power[2], neutral[2], "VLocity power must pull the handle toward the driver")
                self.assertLess(braking[2], neutral[2], "Braking must push the handle away from the driver")
                self.assertAlmostEqual(math.dist(power, control["pivot"]), math.dist(neutral, control["pivot"]), delta=2e-6)
            else:
                for raw in self.mesh[name]:
                    neutral = rendered(raw, forward[name], kind)
                    self.assert_point_close(rendered(raw, forward[name], kind, -7), neutral)
                    emergency = rendered(raw, forward[name], kind, -8)
                    self.assert_point_close(emergency, (neutral[0], neutral[1] - .024, neutral[2]))

    def test_live_speed_display_is_fixed_inside_each_cab_and_faces_driver(self):
        speed = [display for display in self.car["displays"] if display["role"] == "SPEED_KMH"]
        self.assertEqual(len(speed), 1)
        display = speed[0]
        self.assertLess(display["center"][2], -self.car["length"] / 3)
        self.assertEqual(display["yaw"] % 360, 180)
        self.assertFalse(any(display["role"] == "SPEED_KMH" for display in self.report["cars"]["middle"]["displays"]))
        data = json.loads(self.pack.read(PREFIX + "interaction_cab.bbmodel"))
        element = next(element for element in data["elements"] if element["name"] == display["name"])
        parts = json.loads(self.pack.read(PREFIX + "interaction_cab.json"))["parts"]
        part = next(part for part in parts if "cab_speed" in part["names"])
        self.assertEqual(part["type"], "CAB_DISPLAY")
        self.assertEqual(part["displayType"], "SPEED_KMH")
        self.assertNotIn("SCROLL_NORMAL", part["displayOptions"])
        self.assertNotIn("SCROLL_LIGHT_RAIL", part["displayOptions"])
        self.assertGreaterEqual(element["to"][0] - element["from"][0], 3)
        self.assertGreaterEqual(element["to"][1] - element["from"][1], 1)
        for flipped in (False, True):
            self.assert_point_close(bb_center(element, flipped), pose(display["center"], flipped))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, default=PACK)
    args, remaining = parser.parse_known_args()
    PACK = args.pack
    unittest.main(argv=[__file__, *remaining])
