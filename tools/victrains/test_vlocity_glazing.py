"""Regression checks for signal lights viewed through VLocity glazing.

Run with Python 3 and a JDK (javap on PATH). VLOCITY_PACK can override the
default distributable ZIP. These tests inspect every actual glass face and the
pinned renderer bytecode; a final in-game sightline check remains necessary.
"""

import collections
import json
import os
import re
import shutil
import struct
import subprocess
import unittest
import zlib
from pathlib import Path

from validate_pack import Pack, REGISTRY, Resources, VLOCITY_IDS, relative_resource, wavefront_tokens


REPO = Path(__file__).resolve().parents[2]
PACK = Path(os.environ.get("VLOCITY_PACK", REPO / "resourcepacksforgpt/MTR_VicTrains_RP.zip"))
ASSETS = "assets/mtr/vline_vlocity/"


def glass_faces(pack, obj_name):
    """Find glazing by material texture, not by convenient OBJ group names."""
    tokens = [wavefront_tokens(line) for line in pack.read(obj_name).decode().splitlines()]
    glass = set()
    for row in tokens:
        if row and row[0] == "mtllib":
            for library in row[1:]:
                material = None
                for line in pack.read(relative_resource(obj_name, library)).decode().splitlines():
                    values = wavefront_tokens(line)
                    if values and values[0] == "newmtl":
                        material = values[1]
                    elif values and values[0] == "map_Kd" and Path(values[-1]).name == "glass.png":
                        glass.add(material)
    faces = collections.Counter()
    all_materials = collections.defaultdict(set)
    groups, material = (), None
    for row in tokens:
        if not row:
            continue
        if row[0] in ("g", "o"):
            groups = tuple(row[1:])
        elif row[0] == "usemtl":
            material = row[1]
        elif row[0] == "f":
            for group in groups:
                all_materials[group].add(material)
            if material in glass:
                assert groups, f"Ungrouped glazing in {obj_name}"
                for group in groups:
                    faces[group] += 1
    return faces, glass, all_materials


def assert_glass_stages(test, faces, properties, label):
    for group in faces:
        stages = [part.get("renderStage") for part in properties["parts"] if group in part.get("names", [])]
        test.assertEqual(stages, ["ALWAYS_ON_LIGHT"], f"{label}: glass faces in {group} must not write depth")


def method_body(bytecode, signature):
    start = bytecode.index(signature)
    match = re.search(r"\n  (?:public|private|protected|static) ", bytecode[start + len(signature):])
    return bytecode[start:] if match is None else bytecode[start:start + len(signature) + match.start()]


def switch_branch(bytecode, case):
    """Read javap's symbolic switch target without hard-coding byte offsets."""
    table = re.search(r"(?:table|lookup)switch\s+\{(.*?)\}", bytecode, re.S).group(1)
    target = int(re.search(rf"^\s*{case}:\s*(\d+)", table, re.M).group(1))
    start = re.search(rf"^\s*{target}:\s+\w", bytecode, re.M).start()
    end = re.search(r"^\s*\d+:\s+(?:goto|return|areturn)\b", bytecode[start:], re.M)
    return bytecode[start:start + end.end()]


class VLocityGlazingTest(unittest.TestCase):
    def test_every_pack_glass_face_uses_no_depth_stage(self):
        pack = Pack(PACK)
        self.addCleanup(pack.close)
        by_obj = {}
        for name in sorted(pack.names):
            if name.startswith(ASSETS) and name.endswith(".obj"):
                faces, materials, all_materials = glass_faces(pack, name)
                if faces:
                    self.assertTrue(all("#" not in material for material in materials), name)
                    for group in faces:
                        self.assertLessEqual(all_materials[group], materials, f"Opaque faces share glass stage: {name}/{group}")
                    by_obj[name] = faces
        self.assertTrue(by_obj, "No glass geometry was checked")
        registry = json.loads(pack.read(REGISTRY))
        checked_vehicles, checked_objects = set(), set()
        for vehicle in registry["vehicles"]:
            if vehicle["id"] not in VLOCITY_IDS:
                continue
            for model in vehicle["models"]:
                obj_name = Resources.identifier(model["modelResource"])
                if obj_name in by_obj:
                    properties = json.loads(pack.read(Resources.identifier(model["modelPropertiesResource"])))
                    assert_glass_stages(self, by_obj[obj_name], properties, vehicle["id"])
                    checked_vehicles.add(vehicle["id"])
                    checked_objects.add(obj_name)
        self.assertEqual(checked_vehicles, set(VLOCITY_IDS))
        self.assertEqual(checked_objects, set(by_obj), "Unregistered glass OBJ escaped stage checks")

    def test_glazing_keeps_subtle_transparent_tint(self):
        pack = Pack(PACK)
        self.addCleanup(pack.close)
        data = pack.read(ASSETS + "glass.png")
        self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n")
        self.assertEqual(struct.unpack(">IIBBBBB", data[16:29]), (1, 1, 8, 6, 0, 0, 0))
        compressed, offset = bytearray(), 8
        while offset < len(data):
            length = struct.unpack(">I", data[offset:offset + 4])[0]
            if data[offset + 4:offset + 8] == b"IDAT":
                compressed.extend(data[offset + 8:offset + 8 + length])
            offset += length + 12
        row = zlib.decompress(compressed)
        # Every legal PNG filter has the same result for this single RGBA pixel.
        self.assertIn(row[0], range(5))
        self.assertEqual(tuple(row[1:]), (80, 112, 125, 40))

    def test_misrouted_glass_is_rejected_regardless_of_group_name(self):
        # A rename cannot accidentally exempt a pane from the test above.
        with self.assertRaises(AssertionError):
            assert_glass_stages(self, {"unexpected_group": 2}, {"parts": [
                {"names": ["unexpected_group"], "renderStage": "INTERIOR_TRANSLUCENT"}
            ]}, "regression fixture")

    def test_pinned_renderers_preserve_alpha_blend_and_opaque_occlusion(self):
        javap = shutil.which("javap")
        if javap is None:
            self.skipTest("Renderer contract requires a JDK with javap on PATH; pack checks still run")
        source = (REPO / "fabric/src/main/java/org/mtr/mod/resource/RenderStage.java").read_text()
        self.assertRegex(source, r"ALWAYS_ON_LIGHT\s*\(OptimizedModel\.ShaderType\.TRANSLUCENT_GLOWING\)")
        for loader, version in ((loader, version) for loader in ("fabric", "forge") for version in ("1.20.1", "1.20.4")):
            with self.subTest(loader=loader, version=version):
                jar = REPO / f"libs/Minecraft-Mappings-{loader}-{version}-0.0.1-dev.jar"
                def disassemble(class_name):
                    return subprocess.run([javap, "-p", "-c", "-classpath", str(jar), class_name],
                                          check=True, capture_output=True, text=True).stdout
                mapping = disassemble("org.mtr.mapping.render.batch.MaterialProperties$1")
                case = re.search(r"ShaderType\.TRANSLUCENT_GLOWING:.*?iconst_(\d)", mapping, re.S).group(1)
                bytecode = disassemble("org.mtr.mapping.render.batch.MaterialProperties")
                constructor = method_body(bytecode, "public org.mtr.mapping.render.batch.MaterialProperties(")
                branch = switch_branch(constructor, case)
                self.assertRegex(branch, r"iconst_1\s+\d+: putfield[^\n]+Field translucent:Z")
                self.assertRegex(branch, r"iconst_0\s+\d+: putfield[^\n]+Field writeDepthBuf:Z")
                self.assertRegex(branch, r"iconst_0\s+\d+: putfield[^\n]+Field cutoutHack:Z")
                setup = method_body(bytecode, "public void setupCompositeState();")
                factors = re.findall(r"Field [^\n]*GlStateManager\$(?:Src|Dst|Source|Dest)Factor\.([A-Z_]+):", setup)
                self.assertEqual(factors, ["SRC_ALPHA", "ONE_MINUS_SRC_ALPHA", "ONE", "ONE_MINUS_SRC_ALPHA"])
                self.assertIn("RenderSystem.enableDepthTest:", setup)
                self.assertRegex(setup, r"sipush\s+515\s+\d+: invokestatic[^\n]+RenderSystem.depthFunc:")
                self.assertRegex(setup, r"Field writeDepthBuf:Z\s+\d+: invokestatic[^\n]+RenderSystem.depthMask:")
                # Shader-pack fallback must use the translucent beacon layer.
                fallback = switch_branch(method_body(bytecode, "public org.mtr.mapping.holder.RenderLayer getBlazeRenderType();"), case)
                self.assertIn("Field BEACON_BEAM:", fallback)
                self.assertIn("Field translucent:Z", fallback)


if __name__ == "__main__":
    unittest.main()
