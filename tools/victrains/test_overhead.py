"""Validate the delivered Overhead ZIP, including the untouched contact and wheel data."""

import json
import os
import re
import unittest
from pathlib import Path
from zipfile import ZipFile

import build_overhead as build

PACK = Path(os.environ.get("OVERHEAD_PACK", build.OUTPUT))


class OverheadTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.old = ZipFile(build.BASE)
        cls.new = ZipFile(PACK)

    @classmethod
    def tearDownClass(cls):
        cls.old.close()
        cls.new.close()

    def read(self, path, old=False):
        return json.loads((self.old if old else self.new).read(build.PREFIX + path))

    def test_only_the_hcmt_interior_displays_and_metadata_change(self):
        self.assertIsNone(self.new.testzip())
        self.assertEqual(len(self.new.namelist()), len(set(self.new.namelist())))
        self.assertEqual(set(self.old.namelist()) | {"overhead-build.json"}, set(self.new.namelist()))
        changed = {f for f in self.old.namelist() if self.old.read(f) != self.new.read(f)}
        expected = {
            "interaction_tc.json",
            "interaction_dmp.json",
            "interaction_middle.json",
            "interaction_cab.bbmodel",
            "interaction_saloon.bbmodel",
            "interior.json",
        }
        self.assertEqual(changed, {"pack.mcmeta"} | {build.PREFIX + f for f in expected})

    def test_all_collectors_touch_the_same_wire(self):
        vehicles = set()
        for filename in self.new.namelist():
            if not filename.endswith(".obj") or not re.search("melbourne_(hcmt|siemens|comeng|xtrapolis)/", filename):
                continue
            vertices = (line.split()[1:] for line in self.new.read(filename).splitlines() if line.startswith(b"v "))
            roof = [(float(x), float(y), float(z)) for x, y, z in vertices if float(y) >= 4.95]
            if not roof:
                continue
            vehicles.add(filename.split("/")[-2])
            self.assertAlmostEqual(max(v[1] for v in roof), 5.268263, places=6)
            contact = [v for v in roof if v[1] > 5.267]
            self.assertGreater(max(v[0] for v in contact), 0.45)
            self.assertLess(min(v[0] for v in contact), -0.45)
        self.assertEqual(vehicles, {f"melbourne_{v}" for v in ("hcmt", "siemens", "comeng", "xtrapolis")})

    def test_outside_boards_and_cab_behaviour_are_identical(self):
        for name in ("tc", "dmp", "middle"):
            filename = f"interaction_{name}.json"

            def exclude_lcd(old):
                doc = self.read(filename, old)
                doc["parts"] = [
                    part for part in doc["parts"] if part["names"][0].removesuffix("_opposite") not in build.SCREENS
                ]
                return doc

            self.assertEqual(exclude_lcd(True), exclude_lcd(False))
            parts = {part["names"][0]: part for part in self.read(filename)["parts"]}
            for group, option in build.SCREENS.items():
                for suffix in ("", "_opposite"):
                    options = parts[group + suffix]["displayOptions"]
                    self.assertIn(option, options)
                    self.assertEqual("HCMT_OPPOSITE" in options, bool(suffix))

    def test_screen_dimensions_orientation_and_mounts(self):
        for name in ("cab", "saloon"):
            filename = f"interaction_{name}.bbmodel"
            doc = self.read(filename)
            before = {v["uuid"]: v for v in self.read(filename, True)["elements"]}
            after = {v["uuid"]: v for v in doc["elements"]}
            self.assertEqual(set(before), set(after))
            seen = set()
            for group in doc["outliner"]:
                tag = group["name"]
                strip = tag.startswith("side_lcd")
                lcd = strip or tag.startswith("saloon_station")
                if lcd:
                    self.assertEqual(len(group["children"]), 2 if strip else 3)
                for key in group["children"]:
                    self.assertNotIn(key, seen)
                    seen.add(key)
                    e = after[key]
                    if not lcd:
                        self.assertEqual(e, before[key])
                        continue
                    self.assertEqual(e["rotation"][1] == (90 if strip else 180), tag.endswith("_opposite"))
                    for index, size in enumerate([26, 3, 0] if strip else [17, 5, 0]):
                        self.assertAlmostEqual(e["to"][index] - e["from"][index], size)
                        self.assertAlmostEqual(e["to"][index] + e["from"][index], 2 * e["origin"][index])
            self.assertEqual(seen, set(after))


if __name__ == "__main__":
    unittest.main()
