"""Regression checks on the actual HCMT release archive.

Run with python -B tools/victrains/test_hcmt.py -v.
Set HCMT_PACK to check an alternate build before release.
"""

import json
import os
import unittest
from hashlib import sha256
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

import numpy as np
from build_hcmt import BASE, CARS, PACK, PREFIX, ROOT, detail_atlas
from hcmt.mesh import LIFT
from PIL import Image

CANDIDATE = Path(os.environ.get("HCMT_PACK", PACK))


def arrays(lines, key):
    return np.array([row.split()[1:] for row in lines if row.startswith(key + " ")], dtype=float)


def faces(lines):
    group = material = None
    for line in lines:
        if line.startswith("g "):
            group = line[2:]
        elif line.startswith("usemtl "):
            material = line[7:]
        elif line.startswith("f "):
            corners = [tuple(map(int, corner.split("/"))) for corner in line[2:].split()]
            yield group, material, corners


@unittest.skipUnless(CANDIDATE.exists() and BASE.exists(), "Build the HCMT edition first")
class HcmtReleaseTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.src = ZipFile(BASE)
        cls.pack = ZipFile(CANDIDATE)
        cls.addClassCleanup(cls.src.close)
        cls.addClassCleanup(cls.pack.close)
        registry = json.loads(cls.pack.read("assets/mtr/mtr_custom_resources.json"))
        cls.cars = {v["id"].split("_")[2]: v for v in registry["vehicles"] if v["id"].startswith("melbourne_hcmt_")}
        cls.names = {n[len(PREFIX) :] for n in cls.pack.namelist() if n.startswith(PREFIX)}

    def read(self, name, old=False):
        return (self.src if old else self.pack).read(PREFIX + name)

    def obj(self, name, old=False):
        return self.read(name, old).decode().splitlines()

    def doc(self, name, old=False):
        return json.loads(self.read(name, old))

    def test_original_and_other_fleets(self):
        self.assertNotEqual(BASE.resolve(), CANDIDATE.resolve())
        self.assertIsNone(self.pack.testzip())
        self.assertEqual(len(self.pack.namelist()), len(set(self.pack.namelist())))
        self.assertEqual(
            json.loads(self.pack.read("hcmt-build.json"))["sourceSha256"], sha256(BASE.read_bytes()).hexdigest()
        )
        self.assertFalse(set(self.src.namelist()) - set(self.pack.namelist()))
        for n in self.pack.namelist():
            if not n.startswith(PREFIX) and n not in ("pack.mcmeta", "hcmt-build.json"):
                self.assertTrue(self.src.read(n) == self.pack.read(n), n)
        original = json.loads(self.src.read("pack.mcmeta"))
        updated = json.loads(self.pack.read("pack.mcmeta"))
        updated["pack"]["description"] = original["pack"]["description"]
        self.assertEqual(updated, original)

    def test_consist_and_model_references(self):
        self.assertEqual(sorted(self.cars), list(CARS))
        self.assertAlmostEqual(sum(car["length"] for car in self.cars.values()), 160.196)
        for car_id, kind in CARS.items():
            v = self.cars[car_id]
            self.assertEqual(v["length"], 24.648 if kind == "tc" else 22.18)
            self.assertEqual(v["width"], 3.04)
            self.assertIn(f"mtr:melbourne_hcmt/saloon_{kind}.obj", {m["modelResource"] for m in v["models"]})
            for m in v["models"] + v["bogie1Models"] + v["bogie2Models"]:
                model = m["modelResource"].split("/")[-1]
                namespace, ref = m["textureResource"].split(":")
                resource = f"assets/{namespace}/{ref}"
                self.assertTrue(
                    resource in self.pack.namelist() or (ROOT / "fabric/src/main/resources" / resource).is_file(),
                    resource,
                )
                config = self.doc(m["modelPropertiesResource"].split("/")[-1])
                poses = self.doc(m["positionDefinitionsResource"].split("/")[-1])["positionDefinitions"]
                if model.endswith(".obj"):
                    groups = {s[2:] for s in self.obj(model) if s.startswith("g ")}
                else:
                    groups = {s["name"] for s in self.doc(model)["outliner"]}
                for part in config["parts"]:
                    self.assertFalse(set(part["names"]) - groups, (car_id, model, part))
                    self.assertFalse(set(part["positionDefinitions"]) - {p["name"] for p in poses})
                for key, value in config.items():
                    if key.endswith("Resource"):
                        self.assertIn(value.split("/")[-1], self.names)

    def test_default_rail_wheel_spacing_and_contact(self):
        for name in ("bogie_trailer.obj", "bogie_motor.obj"):
            old, new = self.obj(name, True), self.obj(name)

            # Match textual X/Z as well as the numeric coordinates of every vertex.
            def xz(rows):
                return [tuple(row.split()[1::2]) for row in rows if row.startswith("v ")]

            self.assertEqual(xz(old), xz(new))
            v = arrays(new, "v")
            np.testing.assert_allclose(v - arrays(old, "v"), np.tile([0, LIFT, 0], (len(v), 1)), atol=1e-9)
            for sign in (-1, 1):
                # Only the two running-surface edges. The flange extends below
                # them and has a bevel almost level with the outer tread.
                tread = v[(v[:, 0] * sign > 0) & (np.isclose(v[:, 1], LIFT) | np.isclose(v[:, 1], LIFT + 0.011))]
                edges = np.unique(tread[:, :2], axis=0)
                self.assertEqual(len(edges), 2)
                self.assertAlmostEqual(edges[:, 0].mean() * sign, 0.7460101, 6)
                self.assertAlmostEqual(edges[:, 1].mean(), 0.264280, 7)
            # One plate was mirrored. Only that quad's texture indices may change.
            a, b = list(faces(old)), list(faces(new))
            self.assertEqual(len(a), len(b))
            self.assertEqual(sum(u != w for u, w in zip(a, b)), 1)
            for (_, _, src), (_, _, dst) in zip(a, b):
                self.assertEqual([v[::2] for v in src], [v[::2] for v in dst])
                if src != dst:
                    uv = arrays(new, "vt")
                    pts = v[np.array(dst)[:, 0] - 1]
                    self.assertLess(np.corrcoef(pts[:, 2], uv[np.array(dst)[:, 1] - 1, 0])[0, 1], -0.99)

    def test_materials_uv_normals_and_geometry(self):
        for name in self.names:
            if name.endswith(".png"):
                with Image.open(BytesIO(self.read(name))) as texture:
                    texture.verify()
            if not name.endswith(".obj"):
                continue
            rows = self.obj(name)
            material_files = [row[7:] for row in rows if row.startswith("mtllib ")]
            self.assertTrue(material_files, name)
            materials = {}
            for library in material_files:
                for row in self.obj(library):
                    if row.startswith("newmtl "):
                        material = row[7:]
                    if row.startswith("map_Kd "):
                        self.assertIn(row[7:], self.names)
                        materials[material] = row[7:]
            v, t, n = (arrays(rows, k) for k in ("v", "vt", "vn"))
            for data in (v, t, n):
                self.assertTrue(np.isfinite(data).all(), name)
            self.assertGreaterEqual(t.min(), -1.0e-6, name)
            self.assertLessEqual(t.max(), 1.000001, name)
            triangles = []
            for group, material, f in faces(rows):
                self.assertTrue(group)
                self.assertIn(material, materials, name)
                self.assertIn(len(f), (3, 4))
                triangles.extend((f[0], f[i - 1], f[i]) for i in range(2, len(f)))
            index = np.array(triangles) - 1
            self.assertGreaterEqual(index.min(), 0)
            self.assertTrue((index.max(axis=(0, 1)) < [len(v), len(t), len(n)]).all())
            pts = v[index[:, :, 0]]
            norm = n[index[:, :, 2]].mean(axis=1)
            area = np.cross(pts[:, 1] - pts[:, 0], pts[:, 2] - pts[:, 0])
            self.assertGreater(np.linalg.norm(area, axis=1).min(), 1.0e-10, name)
            self.assertGreaterEqual((area * norm).sum(1).min(), -1.0e-9, name)

    def test_display_capabilities_and_boarding(self):
        for kind in ("tc", "dmp", "middle"):
            key = "interaction_" + kind + ".json"
            doc = self.doc(key)
            old = self.doc(key, True)
            self.assertAlmostEqual(doc["gangwayYOffset"], 1.17 + LIFT)
            self.assertEqual(len(doc["parts"]), len(old["parts"]))
            for a, b in zip(old["parts"], doc["parts"]):
                name = a["names"][0]
                if name == "cab_led":
                    a["displayOptions"].append("ALTERNATE_ROUTE_TEXT")
                elif name in ("side_led", "side_lcd"):
                    a["displayOptions"].append("ROUTE_TERMINUS")
                self.assertEqual(a, b)
            key = "interaction_" + ("cab" if kind == "tc" else "saloon") + ".bbmodel"
            doc = self.doc(key)
            groups = {g["name"]: len(g["children"]) for g in doc["outliner"]}
            self.assertEqual(groups["doorways"], 6)
            self.assertEqual(groups["side_led"], 4)
            self.assertEqual(groups["side_lcd"], 4)
            self.assertEqual(groups.get("cab_led", 0), int(kind == "tc"))
            for orig, elem in zip(self.doc(key, True)["elements"], doc["elements"]):
                if elem["name"] == "cab destination":
                    self.assertGreater(elem["rotation"][0], 20)
                    continue
                for prop in ("from", "to", "origin"):
                    if prop in orig:
                        np.testing.assert_allclose(np.subtract(elem[prop], orig[prop]), [0, LIFT * 16, 0], atol=1e-6)
                if elem["name"].startswith("platform doorway"):
                    self.assertLess(abs(elem["from"][1] / 16 - 1), 0.75)

    def test_door_glazing_and_direction(self):
        for car_id in CARS:
            key = f"exterior_{car_id}.json"
            parts = self.doc(key)["parts"]
            panes = {p["names"][0]: p for p in parts if p["names"][0].startswith("glass_")}
            leaves = {p["names"][0]: p for p in parts if "doorXMultiplier" in p and p["renderStage"] == "EXTERIOR"}
            self.assertEqual((len(panes), len(leaves)), (12, 12))
            for orig in self.doc(key, True)["parts"]:
                if "doorXMultiplier" not in orig:
                    continue
                name = orig["names"][0]
                orig["doorXMultiplier"] = float(np.sign(orig["doorXMultiplier"]) * 2.32)
                self.assertEqual(orig, leaves[name])
                self.assertEqual(
                    dict(orig, names=["glass_" + name], renderStage="ALWAYS_ON_LIGHT"), panes["glass_" + name]
                )
                self.assertEqual(orig["doorAnimationType"], "PLUG_SLOW")
                self.assertEqual(abs(orig["doorZMultiplier"]), 12.3)

    def test_roof_appliances_and_contact_wire(self):
        fan = detail_atlas()["condenser"]
        for kind in ("tc", "dmp", "mp", "dt"):
            name = f"gear_{kind}.obj"
            rows = self.obj(name)
            uv = arrays(rows, "vt")
            selected = [face for group, mat, face in faces(rows) if group == "gear" and mat == "detail"]
            centers = uv[np.array(selected)[:, :, 1] - 1].mean(1)
            rotors = (
                (centers[:, 0] > fan.u)
                & (centers[:, 0] < fan.u + fan.w)
                & (centers[:, 1] > fan.v)
                & (centers[:, 1] < fan.v + fan.h)
            )
            # Two double units. Only the driving cars have the extra small single.
            self.assertEqual(rotors.sum(), 30 * (5 if kind == "tc" else 4), kind)
            points = arrays(rows, "v")
            points[:, 1] -= LIFT
            if kind in ("mp", "dmp"):
                original = arrays(self.obj(name, True), "v")

                def contact(points):
                    return sorted(map(tuple, points[points[:, 1] > 4.95].round(6)))

                self.assertGreater(len(contact(points)), 0)
                self.assertEqual(contact(points), contact(original))
            else:
                self.assertAlmostEqual(points[:, 1].max(), 4.186, 6)

    def test_nose_and_drivers_sightline(self):
        rows = self.obj("exterior_tc.obj")
        points = arrays(rows, "v")
        points[:, 1] -= LIFT
        shell = [f for g, m, f in faces(rows) if g == "shell" and m == "cab_mask"]
        skin = points[np.array(shell)[:, :, 0] - 1]
        self.assertAlmostEqual(skin[:, :, 2].max(), 24.648 / 2)
        # Check the stepped-in brow above the guard, allowing the rolled shoulders.
        self.assertLess(skin[skin[:, :, 1] > 3.50][:, 2].max(), 11.35)
        # Ray tests against the exported opaque cab body, with the wiper
        # and glass left out. Both near track and horizon must be visible.
        for x in (-0.18, 0.12):
            for pitch in (-0.145, 0, 0.049):
                v0 = skin[:, 0]
                edge1, edge2 = skin[:, 1] - v0, skin[:, 2] - v0
                p = np.cross((0, pitch, 1), edge2)

                def dot(a, b):
                    return np.sum(a * b, axis=1)

                det = dot(edge1, p)
                valid = abs(det) > 1.0e-10
                inv = np.divide(1, det, out=np.zeros_like(det), where=valid)
                delta = np.array((x, 2.70, 10.20)) - v0
                q = np.cross(delta, edge1)
                u = dot(delta, p) * inv
                v = dot((0, pitch, 1), q) * inv
                distance = dot(edge2, q) * inv
                self.assertFalse((valid & (u >= 0) & (v >= 0) & (u + v <= 1) & (distance > 0)).any(), (x, pitch))

    def test_seats_from_exported_upholstery(self):
        # Count complete seat backs, independently of the generator's seat counters.
        atlas = detail_atlas()
        totals = {}
        for kind, expected in (("tc", 62), ("dmp", 70), ("mp", 80), ("dt", 78)):
            rows = self.obj("saloon_" + kind + ".obj")
            uv = arrays(rows, "vt")
            coords = [f for g, m, f in faces(rows) if g == "saloon" and m == "detail"]
            middles = uv[np.array(coords)[:, :, 1] - 1].mean(axis=1)

            def triangles(key, points=middles):
                tile = atlas[key]
                return int(
                    np.sum(
                        (points[:, 0] > tile.u)
                        & (points[:, 0] < tile.u + tile.w)
                        & (points[:, 1] > tile.v)
                        & (points[:, 1] < tile.v + tile.h)
                    )
                )

            # Each transverse shell has twelve triangles. A folded base has ten.
            transverse = 36 if kind in ("tc", "dmp") else 56
            count, rem = divmod(triangles("shell_back") - transverse * 12, 10)
            self.assertEqual(rem, 0, kind)
            self.assertEqual(count, {"tc": 20, "dmp": 21, "mp": 10, "dt": 9}[kind])
            # Cloth covers 66 triangles on each transverse seat, 20 on
            # each stowed cushion and 54 on an extended longitudinal seat.
            cloth = triangles("moquette") + triangles("priority")
            lengthwise, rem = divmod(cloth - transverse * 66 - count * 20, 54)
            self.assertEqual(rem, 0, kind)
            totals[kind] = transverse + count + lengthwise
            self.assertEqual(totals[kind], expected)
        self.assertEqual(sum(totals[k] for k in CARS.values()), 502)


if __name__ == "__main__":
    if not CANDIDATE.is_file():
        raise SystemExit(f"Missing {CANDIDATE}")
    unittest.main()
