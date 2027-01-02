"""Check the shipped VicTrains geometry and its source data. Run from the repository root."""

import json
import re
import unittest

from PIL import Image

import platforms
import structure_art


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def variants(name):
    return read(platforms.A / "blockstates" / f"{name}.json")["variants"]


def model(variant):
    return read(platforms.MODELS / f"{variant['model'].split('/')[-1]}.json")


class InfrastructureTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.heights = platforms.measure()
        cls.height = platforms.deck_height(cls.heights)

    def test_each_fleet_has_one_vote_at_the_train_node(self):
        self.assertEqual(set(self.heights), {"xtrapolis", "xt2", "siemens", "comeng", "vlocity", "hcmt"})
        self.assertAlmostEqual(self.heights["hcmt"], self.height)
        self.assertAlmostEqual(self.heights["xt2"] - self.height, 0.0055)
        self.assertEqual(self.height, platforms.deck_height({k: v for k, v in self.heights.items() if k != "xt2"}))
        source = (platforms.MAIN / "java/org/mtr/mod/block/BlockVictorianPlatform.java").read_text(encoding="utf-8")
        self.assertAlmostEqual(float(re.search(r"double HEIGHT = ([0-9.]+)", source)[1]), self.height)

    def test_two_halves_have_matching_heights_setbacks_and_single_drop(self):
        for name in ("vr_platform", "vr_platform_regional", "vr_platform_metro"):
            edge = name != "vr_platform"
            states = variants(name)
            self.assertEqual(len(states), 8)
            for i, face in enumerate(platforms.FACING):
                a = states[f"facing={face},half=lower"]
                b = states[f"facing={face},half=upper"]
                for state in (a, b):
                    self.assertEqual(state.get("y", 0), i * 90 if edge else 0)
                self.assertEqual(model(a)["elements"][0]["to"][1], 16)
                self.assertEqual(model(a)["elements"][0]["from"][2], 5 if edge else 0)
                coping = model(b)["elements"][-1]
                self.assertAlmostEqual(1 + coping["to"][1] / 16, self.height)
                self.assertEqual(coping["from"][2], 3 if edge else 0)
                self.assertEqual(coping["faces"]["up"]["texture"], "#deck")
            item = read(platforms.A / f"models/item/{name}.json")
            self.assertAlmostEqual(max(e["to"][1] for e in item["elements"]) / 16, self.height)
            loot = read(platforms.MAIN / f"loot_table_templates/mtr/{name}.json")
            drops = loot["pools"][0]["entries"]
            self.assertEqual(len(drops), 1)
            self.assertEqual(drops[0]["name"], "mtr:" + name)
            self.assertEqual(drops[0]["conditions"][0]["properties"]["half"], "lower")

    def test_tactile_rows_run_from_the_coping_towards_the_asphalt(self):
        for suffix, sequence in [("metro", "OOOYYYOOOOOO"), ("regional", "YYOOOOOOOOOO")]:
            with Image.open(platforms.SKINS / f"vr_platform_{suffix}.png") as texture:
                rows = "".join("Y" if texture.getpixel((3, 53 + 6*i))[1] > 150 else "O" for i in range(12))
                self.assertEqual(rows, sequence)

    def test_upper_and_lower_combs_meet_the_paving_in_both_directions(self):
        for level in ("high", "low"):
            for i, facing in enumerate(platforms.FACING):
                for end in ("top", "bottom"):
                    for hand in ("left", "right"):
                        key = f"facing={facing},orientation={level}_{end},side={hand}"
                        comb = []
                        for part in ("side", "step"):
                            state = variants("escalator_" + part)[key]
                            self.assertEqual(state.get("y", 0), (90*i + (90 if end == "bottom" else 270)) % 360)
                            for e in model(state)["elements"]:
                                if e["faces"].get("up", {}).get("texture") == "#comb":
                                    self.assertEqual(part, "side" if level == "high" else "step")
                                    comb.append(e)
                        self.assertEqual(len(comb), 4)
                        heights = [t["to"][1] / 16 for t in sorted(comb, key=lambda e: -e["from"][0])]
                        self.assertAlmostEqual(1 + heights[0], self.height)
                        self.assertLessEqual(abs(heights[-1] - (0 if level == "high" else 1)), 0.01)
                        self.assertTrue(all(abs(a-b) < 0.2 for a, b in zip(heights, heights[1:])))

    def test_mesh_atlas_matches_the_code_and_tool_selection_has_an_icon(self):
        source = (platforms.MAIN / "java/org/mtr/mod/structure/StructureMesh.java").read_text(encoding="utf-8")
        names = re.findall(r"[A-Z_]+", source.split("enum Material {")[1].split("}")[0])
        self.assertEqual(len(names), len(structure_art.PALETTE))
        self.assertLessEqual(len(names), 64)
        with Image.open(platforms.SKINS / "vr_infrastructure.png") as atlas:
            self.assertEqual(atlas.size, (1024, 1024))
            for i, name in enumerate(names):
                x, y = i % 8 * 128, i // 8 * 128
                pixel_range = atlas.crop((x, y, x + 128, y + 128)).getextrema()
                self.assertTrue(any(high > low for low, high in pixel_range), name)
        for suffix in ("", "_selected"):
            name = "vr_structure_tool" + suffix
            icon = read(platforms.A / f"models/item/{name}.json")
            self.assertEqual(icon["textures"]["layer0"], "mtr:item/" + name)
            self.assertTrue((platforms.A / f"textures/item/{name}.png").is_file())
            if not suffix:
                self.assertEqual(icon["overrides"][0]["predicate"], {"mtr:selected": 1})


if __name__ == "__main__":
    unittest.main()
