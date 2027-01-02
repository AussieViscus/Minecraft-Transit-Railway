"""Check the exported six-car set in Balance without any historical release ZIPs."""

import configparser
import json
import re
import unittest
from collections import Counter, defaultdict

import numpy as np
import soundfile as sf
from build_xt2 import BALANCE
from hcmt.mesh import LIFT
from PIL import Image
from test_metro import array, group_names, parse_faces
from xt2 import cab, seats
from xt2.stock import BASE, CARS, FLEET, ROOT, car_id

ASSETS = BALANCE / "assets/mtr"
MODEL = ASSETS / ROOT
SOUNDS = ASSETS / "sounds"
RAIL = 0.26428


def read(path):
    return json.loads(path.read_bytes())


def obj(file):
    return array(file.read_bytes(), b"v", 3)


def bank(base):
    cfg = configparser.ConfigParser()
    with (SOUNDS / base / "sound.cfg").open(encoding="utf8") as f:
        next(f)
        cfg.read_file(f)
    return [v.removesuffix(".wav") for v in cfg["Motor"].values()]


def table(base, suffix):
    return np.loadtxt(SOUNDS / base / (suffix + ".csv"), skiprows=2, delimiter=",").T


class XTrapolis200Test(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.vehicles = [
            v for v in read(ASSETS / "mtr_custom_resources.json")["vehicles"] if v["id"].startswith(ROOT + "_")
        ]

    def test_fixed_formation_and_preload(self):
        ids = [car_id(n) for n in FLEET]
        self.assertEqual([v["id"] for v in self.vehicles], ids)
        for i, (number, vehicle) in enumerate(zip(FLEET, self.vehicles), start=1):
            self.assertTrue(vehicle["name"].startswith(f"XT2 {number} · {i}/6 "))
            self.assertIn("X'Trapolis 2.0 (200)", vehicle["description"])
        self.assertIn("Front cab", self.vehicles[0]["name"])
        self.assertIn("Rear cab", self.vehicles[-1]["name"])
        queue = read(ASSETS / "vehicle_preload.json")
        self.assertEqual([vid for vid in queue["vehicles"] if vid in ids], ids)
        self.assertEqual(
            {p for p in queue["textures"] if p.startswith("mtr:" + ROOT + "/")},
            {f"mtr:{ROOT}/{p.name}" for p in MODEL.glob("*.png")},
        )
        self.assertAlmostEqual(sum(v["length"] for v in self.vehicles), 144.35)
        for i, v in enumerate(self.vehicles):
            self.assertEqual(v["width"], 2.998)
            self.assertEqual(v["length"], 24.935 if i in (0, 5) else 23.62)
            self.assertEqual(v["hasGangway1"], i > 0)
            self.assertEqual(v["hasGangway2"], i < 5)
            self.assertEqual(v["bveSoundBaseResource"], BASE + ("_tp" if i in (1, 4) else ""))
            self.assertEqual(v["bogie1Models"], v["bogie2Models"])
            self.assertAlmostEqual(v["bogie2Position"] - v["bogie1Position"], 16.4)
            other = self.vehicles[5 - i]
            self.assertEqual(v["bogie1Position"], -other["bogie2Position"])
            self.assertTrue(
                v["bogie1Models"][0]["modelResource"].endswith("trailer.obj" if i in (1, 4) else "motor.obj")
            )

    def test_meshes_materials_and_model_groups(self):
        materials = set()
        groups = defaultdict(set)
        for v in self.vehicles:
            for model in v["models"] + v["bogie1Models"]:
                for key in (
                    "modelResource",
                    "modelPropertiesResource",
                    "textureResource",
                    "positionDefinitionsResource",
                ):
                    self.assertTrue((ASSETS / model[key][4:]).is_file(), model[key])
                obj_path = ASSETS / model["modelResource"][4:]
                props = read(ASSETS / model["modelPropertiesResource"][4:])
                poses = read(ASSETS / model["positionDefinitionsResource"][4:])["positionDefinitions"]
                for part in props["parts"]:
                    self.assertLessEqual(set(part["positionDefinitions"]), {p["name"] for p in poses})
                    groups[obj_path].update(part["names"])
        for path, names in groups.items():
            with self.subTest(file=path.name):
                if path.suffix == ".bbmodel":
                    self.assertEqual(names, set(group_names(read(path))))
                    continue
                data = path.read_bytes()
                self.assertEqual(names, {s.decode().strip() for s in re.findall(b"^g (.+)$", data, re.MULTILINE)})
                materials.update(s.decode().strip() for s in re.findall(b"^usemtl (.+)$", data, re.MULTILINE))
                v, uv, n = array(data, b"v", 3), array(data, b"vt", 2), array(data, b"vn", 3)
                t = parse_faces(data)
                self.assertTrue(np.isfinite(v).all())
                self.assertTrue(((uv >= 0) & (uv <= 1)).all())
                np.testing.assert_allclose(np.linalg.norm(n, axis=1), 1, atol=1e-6)
                self.assertGreaterEqual(t.min(), 0)
                self.assertTrue(np.all(t.max(axis=(0, 1)) < [len(v), len(uv), len(n)]))
                tri = v[t[:, :, 0]]
                normal = np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0])
                self.assertGreater(np.einsum("ij,ij->i", normal, n[t[:, :, 2]].mean(axis=1)).min(), 1e-10)
                for group in data.split(b"\ng ")[1:]:
                    ids = parse_faces(group)[:, :, 0]
                    cyclic = (ids.argmin(axis=1)[:, None] + np.arange(3)) % 3
                    oriented = np.take_along_axis(ids, cyclic, axis=1)
                    self.assertEqual(len(np.unique(oriented, axis=0)), len(ids), group.splitlines()[0])
        mtl = (MODEL / "vehicle.mtl").read_text()
        self.assertEqual(materials, set(re.findall(r"^newmtl (.+)$", mtl, re.MULTILINE)))
        self.assertEqual({m + ".png" for m in materials}, set(re.findall(r"^map_Kd (.+)$", mtl, re.MULTILINE)))
        for name in materials:
            with Image.open(MODEL / (name + ".png")) as image:
                self.assertLessEqual(max(image.size), 4096)
                self.assertIsNotNone(image.getbbox())

    def test_standard_mtr_wheel_spacing_on_every_axle(self):
        def edges(v):
            return v[np.isclose(v[:, 1], LIFT) | np.isclose(v[:, 1], LIFT + 0.011)]

        for kind in ("motor", "trailer"):
            file = f"bogie_{kind}.obj"
            points = edges(obj(MODEL / file))
            self.assertEqual(points.shape, (8, 3))
            for other in ("melbourne_xtrapolis", "melbourne_siemens", "melbourne_hcmt"):
                reference = np.unique(edges(obj(ASSETS / other / file))[:, :2], axis=0)
                for z in (-1.175, 1.175):
                    axle = points[np.isclose(points[:, 2], z)]
                    np.testing.assert_allclose(np.unique(axle[:, :2], axis=0), reference, atol=1e-7)
                    self.assertAlmostEqual(axle[:, 1].mean(), RAIL, 7)
                    self.assertLess(abs(axle[:, 0]).min(), 0.7175)
                    self.assertGreater(abs(axle[:, 0]).max(), 0.785883)

    def test_heights_and_vr_contact(self):
        for car in CARS:
            v = obj(MODEL / f"body_{car.code}.obj")
            self.assertTrue(np.any(np.isclose(v[:, 1], RAIL + 3.70)))
            self.assertTrue(np.any(np.isclose(v[:, 1], RAIL + 4.163)))
            if not car.pantograph:
                self.assertAlmostEqual(v[:, 1].max(), RAIL + 4.163, 6)
            else:
                # Both carbon strips straddle the bogie pivot on the wire.
                self.assertAlmostEqual(v[:, 1].max(), 5.268263, 6)
                top = v[np.isclose(v[:, 1], v[:, 1].max())]
                np.testing.assert_allclose(np.unique(top[:, 0]), [-0.473, 0.473])
                np.testing.assert_allclose(
                    np.unique(top[:, 2]) - car.pivots[1], [-0.2415, -0.1865, 0.1865, 0.2415], atol=1e-6
                )
            props = read(MODEL / f"interaction_{car.code}.json")
            self.assertAlmostEqual(props["gangwayYOffset"] - RAIL, 1.17, 6)
            groups = group_names(read(MODEL / f"interaction_{car.code}.bbmodel"))
            for area in ("doorways", "floors", "cab_floor"):
                for box in groups.get(area, []):
                    for end in ("from", "to"):
                        self.assertAlmostEqual(box[end][1] / 16 - RAIL, 1.17, 6)

    def test_layout_and_clear_openings(self):
        total = spaces = 0
        for car, count, rows, folds, bikes in zip(CARS, (58, 74, 76), (40, 52, 56), (18, 12, 0), (0, 5, 10)):
            plan = list(seats.layout(car))
            self.assertEqual(len(plan), count)
            self.assertEqual(len({(p.x, p.z) for p in plan}), count)
            kinds = Counter(p.kind for p in plan)
            self.assertEqual((kinds["row"], kinds["fold"], kinds["bike"], kinds["bench"]), (rows, folds, bikes, bikes))
            self.assertTrue(all(p.x * p.z < 0 for p in plan if p.kind == "bike"))
            self.assertTrue(all(p.x * p.z > 0 for p in plan if p.kind == "bench"))
            self.assertEqual(sum(p.priority for p in plan), {"mc": 11, "tp": 17, "m": 12}[car.code])
            self.assertTrue(all(abs(p.x) > 0.64 and min(abs(p.z - z) for z in car.doors) > 1.34 for p in plan))
            self.assertTrue(all(n == 4 for n in Counter(p.z for p in plan if p.kind == "row").values()))
            total += 2 * len(plan)
            spaces += 4 * car.accessible
            parts = group_names(read(MODEL / f"interaction_{car.code}.bbmodel"))
            self.assertEqual(len(parts["doorways"]), 6)
            for sign in (-1, 1):
                openings = [b for b in parts["doorways"] if b["from"][0] * sign > 0]
                self.assertEqual(len(openings), 3)
                for b in openings:
                    self.assertAlmostEqual((b["to"][2] - b["from"][2]) / 16, 1.80, 6)
                    self.assertAlmostEqual(abs(b["to"][0] + b["from"][0]) / 32, 1.625, 6)
            self.assertEqual(len(parts["ceiling"] + parts["ceiling_opposite"]), 6)
            self.assertEqual(len(parts["strip"] + parts["strip_opposite"]), 4)
        self.assertEqual((total, spaces), (416, 20))

    def test_three_gangway_surfaces_and_moving_links(self):
        for i, v in enumerate(self.vehicles):
            passage, skirt, hood = (read(ASSETS / m["modelPropertiesResource"][4:]) for m in v["models"][:3])
            self.assertLess(passage["gangwayWidth"], hood["gangwayWidth"])
            self.assertLess(hood["gangwayWidth"], skirt["gangwayWidth"])
            self.assertLess(skirt["gangwayWidth"], v["width"])
            self.assertLess(hood["gangwayYOffset"], skirt["gangwayYOffset"] + skirt["gangwayHeight"])
            self.assertLess(passage["gangwayYOffset"] + passage["gangwayHeight"], hood["gangwayYOffset"])
            for surface in (passage, skirt, hood):
                for k, value in surface.items():
                    if k.startswith("gangway") and k.endswith("Resource"):
                        self.assertTrue((ASSETS / value[4:]).is_file(), value)
            condition = {name: p["condition"] for p in skirt["parts"] for name in p["names"] if name.endswith("_link")}
            self.assertEqual(condition["rear_link"], "COUPLED_END_2" if i < 3 else "COUPLED_END_1")
            if i == 0 or i == 5:
                self.assertNotIn("front_link", condition)
            else:
                self.assertEqual(condition["front_link"], "COUPLED_END_1" if i < 3 else "COUPLED_END_2")

    def test_driving_ends(self):
        controls = read(MODEL / "controls.json")["parts"]
        self.assertEqual(
            {p["names"][0]: p["cabControl"] for p in controls},
            {
                "needle": "SPEEDOMETER_160",
                "emergency_button": "XT2_EMERGENCY_BUTTON",
                "power_brake_lever": "POWER_BRAKE_LEVER_REVERSED",
            },
        )
        for name, field, sign in (("forward", "positions", 1), ("reverse", "positionsFlipped", -1)):
            poses = {
                p["name"]: p[field][0] for p in read(MODEL / (name + ".json"))["positionDefinitions"] if field in p
            }
            for key, (x, y, z) in zip(
                ("needle", "emergency_button", "power_brake_lever"), (cab.DIAL, cab.STOP, cab.DRIVE)
            ):
                np.testing.assert_allclose(
                    [poses[key][k] for k in "xyz"], (16 * sign * x, -16 * (y + LIFT), -16 * z), atol=1e-6
                )
        props = read(MODEL / "interaction_mc.json")["parts"]
        self.assertEqual(
            {p["displayType"] for p in props if p["type"] == "CAB_DISPLAY"}, {"ACCELERATION_MPS2", "SPEED_KMH"}
        )
        self.assertTrue(all("METRO_XTRAPOLIS_200" in p["displayOptions"] for p in props if p["type"] == "DISPLAY"))
        for number in ("8105", "8605"):
            parts = read(MODEL / f"saloon_{number}.json")["parts"]
            status = next(p for p in parts if "door_status" in p["names"])
            self.assertEqual((status["renderStage"], status["condition"]), ("LIGHT", "DOORS_OPENED"))

    def test_coupler_covers_and_draft_faces(self):
        for end, number in enumerate(("8105", "8605"), 1):
            parts = read(MODEL / f"body_{number}.json")["parts"]
            assignment = {name: p.get("condition") for p in parts for name in p["names"]}
            self.assertEqual(assignment["coupler_cover"], f"FREE_END_{end}")
            self.assertEqual(assignment["coupler"], f"COUPLED_END_{end}")
            self.assertEqual(assignment["visor"], "LEADING_CAB")
            self.assertEqual(assignment["sunblind"], "TRAILING_CAB")
        body = MODEL / "body_mc.obj"
        v = obj(body)
        meshes = {
            g.splitlines()[0]: v[parse_faces(g)[:, :, 0]].reshape(-1, 3) for g in body.read_bytes().split(b"\ng ")[1:]
        }
        cover = meshes[b"coupler_cover"]
        face = CARS[0].length / 2
        self.assertLess(cover[:, 2].max(), face)
        self.assertGreater(cover[:, 1].max(), RAIL + 1.46)
        shell = meshes[b"shell"]
        self.assertLess(shell[(abs(shell[:, 0]) < 0.65) & (shell[:, 1] < RAIL + 1.4), 2].max(), face - 0.51)
        gear = meshes[b"coupler"]
        # Only the guide cone can project meaningfully beyond the contact
        # plate. It engages the socket on the other side of the opposing cab.
        guide = gear[gear[:, 2] > face + 0.005]
        self.assertGreater(len(guide), 0)
        self.assertLess(guide[:, 0].max(), 0)
        self.assertLess(guide[:, 2].max() - face, 0.105)
        self.assertLess(np.hypot(guide[:, 0] + 0.133, guide[:, 1] - LIFT - 0.783).max(), 0.112)

    def test_traction_tables(self):
        events = read(ASSETS / "sounds.json")
        for base, n in ((BASE, 16), (BASE + "_tp", 4)):
            keys = bank(base)
            self.assertEqual(len(set(keys)), n)
            self.assertEqual(keys[:4], ["idle", "track", "wind", "shoe"])
            for key in keys + ["dooropn", "doorcls", "start", "stop", "apply"]:
                (sound,) = events[base + "_" + key]["sounds"]
                self.assertEqual(sound["name"], "mtr:" + BASE + "/" + key)
                self.assertTrue((SOUNDS / BASE / (key + ".ogg")).is_file())
            for state in ("brake", "coast", "power"):
                for name in ("vol", "freq"):
                    t = table(base, state + name)
                    self.assertEqual(len(t), 1 + n)
                    self.assertEqual(t[0, 0], 0)
                    self.assertTrue((np.diff(t[0]) > 0).all())
                    lo, hi = (0, 1) if name == "vol" else (0.5, 2)
                    self.assertTrue(((t[1:] >= lo) & (t[1:] <= hi)).all())
        keys = bank(BASE)

        def levels(state, speed, col="vol"):
            t = table(BASE, state + col)
            return {k: np.interp(speed, t[0], r) for k, r in zip(keys, t[1:])}

        # Observe the carrier change and each successive pulse ratio. The
        # trailer must not acquire inverter or gearbox layers.
        for speed, key in (
            (6, "launch"),
            (13, "async_up"),
            (27, "pulse21"),
            (40, "pulse15"),
            (55, "pulse9"),
            (70, "pulse7"),
            (100, "pulse3"),
        ):
            power = levels("power", speed)
            self.assertEqual(max(keys[5:], key=power.get), key)
            self.assertTrue(all(levels("coast", speed)[k] == 0 for k in keys[5:]))
        self.assertGreater(levels("brake", 5)["async_up"], 0.1)
        self.assertEqual(levels("brake", 5)["launch"], 0)
        for mode in ("brake", "power"):
            offsets = levels(mode, 15, "freq")
            self.assertLess(offsets["async_down"], 1)
            self.assertGreater(offsets["async_up"], 1)
            self.assertAlmostEqual(offsets["async_down"] + offsets["async_up"], 2, 5)
        # As in the other Balance trains, motor-only RMS at idle and
        # powered 55 km/h should be within 1.25 dB.
        energies = {k: (self.sample(k) ** 2).mean() for k in keys if k not in ("track", "wind", "shoe")}

        def energy(state, speed):
            mix = levels(state, speed)
            return sum(p * mix[k] ** 2 for k, p in energies.items())

        self.assertLess(abs(10 * np.log10(energy("coast", 0) / energy("power", 55))), 1.25)

    def sample(self, key):
        wave, rate = sf.read(SOUNDS / BASE / (key + ".ogg"))
        self.assertEqual((wave.ndim, rate), (1, 48000))
        self.assertLess(np.abs(wave).max(), 0.99)
        self.assertGreater(np.std(wave), 0.001)
        return wave

    def test_pitches_and_warnings(self):
        for name, target in (
            ("dooropn", 1881),
            ("doorcls", 1906.5),
            ("idle", 148.5),
            ("launch", 300),
            ("async_up", 800),
        ):
            signal = self.sample(name)
            spectrum = abs(np.fft.rfft(signal * np.hanning(len(signal))))
            self.assertAlmostEqual(np.argmax(spectrum) * 48000 / len(signal), target, delta=1)
        close = self.sample("doorcls")
        self.assertGreater(len(close), 3.2 * 48000)
        # The warning pulses during the pause and continues as the leaves move.
        env = np.mean(close[: 3 * 48000].reshape(-1, 240) ** 2, axis=1)
        pulses = abs(np.fft.rfft((env - env.mean()) * np.hanning(len(env)), n=4000))
        self.assertAlmostEqual((np.argmax(pulses[95:150]) + 95) / 20, 6.17, delta=0.25)
        for tone, pitch, cycles, order in (("low", 385.23, 25, 1), ("high", 666.67, 45, 2)):
            sample = self.sample("horn_" + tone)
            for v in (self.vehicles[0], self.vehicles[5]):
                prefix = "horn" + tone.title()
                self.assertEqual(v[prefix + "SoundResource"], "mtr:" + BASE + "_horn_" + tone)
                a, b = map(int, v[prefix + "Loop"].split(":"))
                self.assertAlmostEqual(cycles * 48000 / (b - a), pitch, delta=0.05)
                spectrum = abs(np.fft.rfft(sample[a:b]))
                self.assertEqual(spectrum.argmax(), order * cycles)
                self.assertGreater(spectrum[cycles], spectrum.max() * 0.5)
                self.assertLess(np.std(sample[a:b] - sample[b : 2 * b - a]), 0.01)
