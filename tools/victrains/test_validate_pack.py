"""Independent failure-case tests for resource-pack validation."""

import copy
import json
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from validate_pack import REGISTRY, VLOCITY_IDS, ValidationError, validate_pack, wavefront_tokens


class ValidatePackTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.pack = self.root / "pack"
        self.repo = self.root / "repo"
        self.assets = self.pack / "assets/mtr/vline_vlocity"
        self.assets.mkdir(parents=True)
        sound = self.repo / "fabric/src/main/resources/assets/mtr/sounds/iet_diesel/sound.cfg"
        sound.parent.mkdir(parents=True)
        sound.write_text("[Motor]\n", encoding="utf-8")
        self.write("pack.mcmeta", {"pack": {"pack_format": 15, "description": "Test"}})
        self.write("assets/mtr/vline_vlocity/pose.json", {"positionDefinitions": [{"name": "pose", "positions": [{}]}]})
        self.write("assets/mtr/vline_vlocity/shell.json", {"parts": [{"names": ["shell"], "positionDefinitions": ["pose"]}]})
        (self.assets / "body.png").write_bytes(b"texture fixture")
        (self.assets / "body.mtl").write_text("newmtl body\nmap_Kd body.png\n", encoding="utf-8")
        (self.assets / "body.obj").write_text("mtllib body.mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\ng shell\nusemtl body\nf 1 2 3\n", encoding="utf-8")
        groups = ("floors", "doorways", "next", "destination")
        self.write("assets/mtr/vline_vlocity/interaction.bbmodel", {
            "elements": [{"uuid": group, "from": [0, 0, 0], "to": [1, 1, 0]} for group in groups],
            "outliner": [{"name": group, "children": [group]} for group in groups],
        })
        parts = [
            {"names": ["floors"], "positionDefinitions": ["pose"], "type": "FLOOR"},
            {"names": ["doorways"], "positionDefinitions": ["pose"], "type": "DOORWAY"},
            {"names": ["next"], "positionDefinitions": ["pose"], "type": "DISPLAY", "displayType": "NEXT_STATION_VLINE", "displayColor": "FF9900", "displayDefaultText": "Not in service", "displayOptions": ["SCROLL_NORMAL"], "renderStage": "INTERIOR"},
            {"names": ["destination"], "positionDefinitions": ["pose"], "type": "DISPLAY", "displayType": "CURRENT_ROUTE_DESTINATION", "displayColor": "FF9900", "displayDefaultText": "Not in service", "renderStage": "EXTERIOR"},
        ]
        self.write("assets/mtr/vline_vlocity/interaction.json", {"parts": parts})
        shell = {"modelResource": "mtr:vline_vlocity/body.obj", "textureResource": "mtr:vline_vlocity/body.png", "modelPropertiesResource": "mtr:vline_vlocity/shell.json", "positionDefinitionsResource": "mtr:vline_vlocity/pose.json"}
        interaction = {**shell, "modelResource": "mtr:vline_vlocity/interaction.bbmodel", "modelPropertiesResource": "mtr:vline_vlocity/interaction.json"}
        self.vehicles = []
        for index, vehicle_id in enumerate(VLOCITY_IDS):
            self.vehicles.append({
                "id": vehicle_id, "name": vehicle_id, "transportMode": "TRAIN", "length": 23 if index == 1 else 24, "width": 2.773,
                "bogie1Position": -8, "bogie2Position": 8, "couplingPadding1": 0.2 if index == 0 else 0,
                "couplingPadding2": 0.2 if index == 2 else 0, "bveSoundBaseResource": "iet_diesel",
                "hasGangway1": index != 0, "hasGangway2": index != 2,
                "models": [interaction, shell], "bogie1Models": [shell], "bogie2Models": [shell],
            })
        self.save_vehicles()

    def tearDown(self):
        self.temp.cleanup()

    def write(self, name, data):
        path = self.pack / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(data), encoding="utf-8")

    def save_vehicles(self):
        self.write(REGISTRY, {"vehicles": self.vehicles})

    def validate(self):
        return validate_pack(self.pack, self.repo)

    def test_valid_pack_and_fifteen_car_formation(self):
        result = self.validate()
        self.assertTrue(result["valid"])
        self.assertEqual(set(result["formations"]), {"3", "6", "9", "12", "15"})
        self.assertEqual(result["formations"]["15"]["vehicle_ids"], list(VLOCITY_IDS) * 5)
        self.assertAlmostEqual(result["formations"]["3"]["length_blocks"], 71)
        self.assertAlmostEqual(result["formations"]["15"]["length_blocks"], 356.6)

    def test_zip_and_directory_validate_identically(self):
        archive_path = self.root / "pack.zip"
        with ZipFile(archive_path, "w") as archive:
            for path in self.pack.rglob("*"):
                if path.is_file():
                    archive.write(path, path.relative_to(self.pack).as_posix())
        self.assertEqual(self.validate(), validate_pack(archive_path, self.repo))

    def test_missing_material_texture_is_rejected(self):
        (self.assets / "body.mtl").write_text("newmtl body\nmap_Kd absent.png\n", encoding="utf-8")
        with self.assertRaisesRegex(ValidationError, "Missing resource.*absent.png"):
            self.validate()

    def test_renderer_tagged_material_is_preserved(self):
        material = self.assets / "body.mtl"
        material.write_text("# shader suffix is part of the name\nnewmtl glass#translucent # glass pass\nmap_Kd body.png # diffuse texture\n", encoding="utf-8")
        model = self.assets / "body.obj"
        model.write_text(model.read_text().replace("usemtl body", "usemtl glass#translucent # glass pass"), encoding="utf-8")
        self.assertTrue(self.validate()["valid"])

    def test_quoted_hash_is_not_a_comment(self):
        self.assertEqual(wavefront_tokens('map_Kd "body # diffuse.png" # trailing comment'), ["map_Kd", "body # diffuse.png"])
        self.assertEqual(wavefront_tokens('newmtl glass#translucent'), ["newmtl", "glass#translucent"])

    def test_unknown_obj_group_is_rejected(self):
        self.write("assets/mtr/vline_vlocity/shell.json", {"parts": [{"names": ["typo"], "positionDefinitions": ["pose"]}]})
        with self.assertRaisesRegex(ValidationError, "Unknown model group.*typo"):
            self.validate()

    def test_electric_sound_profile_is_rejected(self):
        self.vehicles[1]["bveSoundBaseResource"] = "iet_electric"
        self.save_vehicles()
        with self.assertRaisesRegex(ValidationError, "Incorrect diesel sound"):
            self.validate()

    def test_gangway_at_unit_nose_is_rejected(self):
        self.vehicles[2]["hasGangway2"] = True
        self.save_vehicles()
        with self.assertRaisesRegex(ValidationError, "Incorrect gangway flags"):
            self.validate()

    def test_missing_next_station_role_is_rejected(self):
        path = self.assets / "interaction.json"
        props = json.loads(path.read_text())
        props["parts"][2]["displayType"] = "NEXT_STATION"
        path.write_text(json.dumps(props), encoding="utf-8")
        with self.assertRaisesRegex(ValidationError, "Missing destination/next-station board roles"):
            self.validate()

    def test_scrolling_exterior_destination_is_rejected(self):
        path = self.assets / "interaction.json"
        props = json.loads(path.read_text())
        props["parts"][3]["displayOptions"] = ["SCROLL_NORMAL"]
        path.write_text(json.dumps(props), encoding="utf-8")
        with self.assertRaisesRegex(ValidationError, "Exterior destination must remain static"):
            self.validate()

    def test_bogie_outside_body_is_rejected(self):
        self.vehicles[0]["bogie2Position"] = 100
        self.save_vehicles()
        with self.assertRaisesRegex(ValidationError, "Bogie positions outside"):
            self.validate()

    def test_existing_body_dimension_change_is_rejected(self):
        old = copy.deepcopy(self.vehicles[0])
        old["id"] = "existing_train"
        self.vehicles.append({**old, "width": old["width"] / 2})
        self.save_vehicles()
        base = self.root / "base.zip"
        with ZipFile(base, "w") as archive:
            archive.writestr(REGISTRY, json.dumps({"vehicles": [old]}))
        with self.assertRaisesRegex(ValidationError, "Existing width changed"):
            validate_pack(self.pack, self.repo, base)


if __name__ == "__main__":
    unittest.main()
