"""Check the shipped PID models, including the contact surfaces between block cells."""
import json
import unittest

from metro_pid_models import ASSETS, FACING, FOOTINGS, LOOT, RECIPES


def read(path):
    return json.loads(path.read_text(encoding="utf8"))


def model(name):
    return read(ASSETS / f"models/block/metro_pid_{name}.json")["elements"]


def bindings(name):
    return read(ASSETS / f"blockstates/metro_pid_{name}.json")["variants"]


def resolve(parts, **state):
    return [part["apply"] for part in parts
            if all(state[key] in options.split("|") for key, options in part["when"].items())]


class MetroPidModelsTest(unittest.TestCase):
    def test_cases_match_the_glass_and_touch_the_hangers(self):
        for size, bottom, top in (("tall", 5.5, 32), ("short", 0.5, 16)):
            for suffix in ("", "_double"):
                ordinary = model(size + suffix)
                suspended = model(size + suffix + "_suspended")
                for elements in (ordinary, suspended):
                    case = elements[0]
                    self.assertEqual((-15, 31), (case["from"][0], case["to"][0]))
                    self.assertEqual((bottom, top - 0.5), (case["from"][1], case["to"][1]))
                self.assertEqual(5, suspended[1]["from"][2])
                self.assertEqual(5 if suffix else 10, ordinary[1]["from"][2])
                plates = [element for element in suspended if element["to"][1] == top]
                self.assertEqual([(-6, 8), (22, 8)], [self.centre(plate) for plate in plates])
                for plate in plates:
                    self.assertTrue(plate["from"][1] <= top - 0.33)
                # The second clamp is the same piece rotated through 180 degrees.
                for hanger in ("hanger", "tip"):
                    pad, = [el for el in model(hanger) if el["from"][1] == 0]
                    x, z = self.centre(pad)
                    self.assertEqual(8, x)
                    self.assertEqual(14, 16 + z - 8)

    @staticmethod
    def centre(element):
        return tuple((element["from"][i] + element["to"][i]) / 2 for i in (0, 2))

    def test_footings_reach_the_surface_and_meet_the_post(self):
        for foot, surface in zip(FOOTINGS, (0, -8, (1.42878 - 2) * 16)):
            elements = model(foot)
            self.assertAlmostEqual(surface, min(element["from"][1] for element in elements))
            self.assertEqual(16, max(element["to"][1] for element in elements))
            for element in elements:
                self.assertTrue(all(-16 <= lo < hi <= 32 for lo, hi in zip(element["from"], element["to"])))

    def test_rotations_and_hanger_pairs(self):
        for name in ("pole", "frame"):
            variants = bindings(name)
            for i, facing in enumerate(FACING):
                for part in range(4, 9 if name == "frame" else 8):
                    variant = variants[f"facing={facing},part={part}"]
                    self.assertEqual((90 * i + (180 if part >= 7 else 0)) % 360, variant["y"])
                    if part in (5, 7):
                        tip = part == 7 and name == "pole"
                        self.assertEqual("mtr:block/metro_pid_" + ("tip" if tip else "hanger"), variant["model"])
                for part in ((0, 12) if name == "frame" else (0,)):
                    for k, foot in enumerate(FOOTINGS):
                        key = f"facing={facing},part={part},footing={k}"
                        self.assertEqual("mtr:block/metro_pid_" + foot, variants[key]["model"])

    def test_single_post_with_opposed_arms_and_wall_plate(self):
        for support, start, names, turned in (
            ("frame", 13, ["tip", "beam", "hanger", "junction", "hanger", "beam", "tip"], {15, 19}),
            ("wall_arm", 0, ["wall_plate", "hanger", "beam", "tip"], {3}),
        ):
            states = bindings(support)
            for i, facing in enumerate(FACING):
                for part, name in enumerate(names, start):
                    bound = states[f"facing={facing},part={part}"]
                    self.assertEqual("mtr:block/metro_pid_" + name, bound["model"])
                    self.assertEqual((90 * i + (180 if part in turned else 0)) % 360, bound["y"])
                    if name in ("tip", "hanger"):
                        pad, = [el for el in model(name) if el["from"][1] == 0]
                        z = self.centre(pad)[1]
                        # Local -Z points out along the beam. Each pin must be
                        # exactly 14 units from the screen centre on its side.
                        shift = part - (2 if support == "wall_arm" else 14 if part < 16 else 18)
                        self.assertEqual(14 * shift, 16 * shift + (z - 8 if part in turned else 8 - z))
        self.assertTrue(any(e["to"][2] == 16 for e in model("wall_plate")))
        self.assertEqual([0, 16], [model("junction")[0][side][2] for side in ("from", "to")])
        self.assertEqual(1, sum(e["from"][1] < 1 for e in read(ASSETS / "models/item/metro_pid_frame.json")["elements"]))

    def test_ceiling_shoes_stay_over_the_correct_cell_and_clear_the_glass(self):
        for size, top, bottom, glass_top in (("short", 16, 0.5, 14.25), ("tall", 32, 2.5, 26.5)):
            for suffix in ("", "_double"):
                case = model(size + suffix + "_ceiling")
                self.assertEqual((-15, bottom, 5.25), tuple(case[0]["from"]))
                self.assertEqual((31, bottom + (15 if size == "short" else 26), 10.75), tuple(case[0]["to"]))
                self.assertEqual(5, case[1]["from"][2])
                for clip, x in (("left", -6), ("centre", 8), ("right", 22)):
                    pieces = model(size + "_clip_" + clip)
                    self.assertEqual((x, 8), self.centre(pieces[0]))
                    self.assertEqual(top, max(e["to"][1] for e in pieces))
                    self.assertLessEqual(min(e["from"][1] for e in pieces), case[3]["to"][1])
                    for piece in pieces:
                        self.assertGreater(piece["from"][1], glass_top)
                        self.assertTrue(x - 7 <= piece["from"][0] < piece["to"][0] <= x + 7)

    def test_standard_boards_keep_the_original_model_below_the_shoe(self):
        for name in ("pids_1", "pids_2", "pids_3", "pids_4", "pids_single_arrival_1"):
            parts = read(ASSETS / f"blockstates/{name}.json")["multipart"]
            vertical = name in ("pids_4", "pids_single_arrival_1")
            for facing in FACING:
                for half in ("lower", "upper"):
                    for bolted in ("true", "false"):
                        active = resolve(parts, facing=facing, half=half, bolted=bolted)
                        base = ("pids_4_top" if half == "upper" else "pids_4_bottom") if vertical else name
                        self.assertEqual("mtr:block/" + base, active[0]["model"])
                        self.assertEqual(1 + (bolted == "true" and (not vertical or half == "upper")), len(active))
                        for bound in active:
                            self.assertEqual(90 * FACING.index(facing), bound["y"])

    def test_all_board_and_support_items_have_models_recipes_and_drops(self):
        for path in (ASSETS / "blockstates").glob("metro_pid_*.json"):
            name = path.stem
            self.assertTrue((ASSETS / f"models/item/{path.name}").exists())
            self.assertEqual("mtr:" + name, read(RECIPES / path.name)["result"]["item"])
            self.assertEqual("mtr:" + name, read(LOOT / path.name)["pools"][0]["entries"][0]["name"])
            if name in ("metro_pid_frame", "metro_pid_pole", "metro_pid_wall_arm"):
                continue
            parts = read(path)["multipart"]
            for facing in FACING:
                for mode in ("true", "false"):
                    for ceiling, clips in (("none", []), ("centre", ["centre"]), ("left", ["left"]),
                                           ("right", ["right"]), ("pair", ["left", "right"])):
                        state = dict(facing=facing, suspended=mode, ceiling=ceiling)
                        active = resolve(parts, part="1", **state)
                        case = active[0]["model"]
                        self.assertEqual(bool(clips), case.endswith("_ceiling"))
                        self.assertEqual(mode == "true" and not clips, case.endswith("_suspended"))
                        self.assertEqual(clips, [p["model"].split("_clip_")[-1] for p in active[1:]])
                        for bound in active:
                            self.assertEqual(90 * FACING.index(facing), bound["y"])
                            self.assertTrue((ASSETS / ("models/" + bound["model"][4:] + ".json")).exists())
                        for part in "02345":
                            self.assertEqual([{"model": "mtr:block/metro_pid_part"}], resolve(parts, part=part, **state))


if __name__ == "__main__":
    unittest.main()
