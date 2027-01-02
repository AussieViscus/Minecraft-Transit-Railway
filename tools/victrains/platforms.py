"""Measure passenger planes in the VicTrains pack and build the platform/landing assets.

Run from the repository root with Python 3, Pillow and NumPy. Artwork is procedural.
"""
from collections import defaultdict
from contextlib import nullcontext
import json
from pathlib import Path
from statistics import median_low
from zipfile import ZipFile

import numpy as np
from PIL import Image, ImageDraw

MAIN = Path("fabric/src/main")
A = MAIN / "resources/assets/mtr"
MODELS = A / "models/block"
SKINS = A / "textures/block"
PACK = Path("resourcepacksforgpt/MTR_VicTrains_RP-Balance")
FACING = ["north", "east", "south", "west"]


def measure(pack=PACK):
    """One vote per family regardless of consist length, door count or reversal."""
    heights = defaultdict(set)
    pack = Path(pack)
    with nullcontext() if pack.is_dir() else ZipFile(pack) as archive:
        def resource(name):
            path = name.replace("mtr:", "assets/mtr/")
            return json.loads(archive.read(path) if archive else (pack / path).read_bytes())

        for vehicle in resource("mtr:mtr_custom_resources.json")["vehicles"]:
            for spec in vehicle["models"]:
                name = spec["modelResource"]
                if "/interaction_" not in name:
                    continue
                props = resource(spec["modelPropertiesResource"])["parts"]
                parts = [p for p in props if p.get("type") == "DOORWAY"]
                poses = resource(spec["positionDefinitionsResource"])["positionDefinitions"]
                model = resource(name)
                groups = {g["name"]: g["children"] for g in model["outliner"]}
                for part in parts:
                    for pose in part["positionDefinitions"]:
                        definition = next(d for d in poses if d["name"] == pose)
                        assert (definition.get("positions") or definition.get("positionsFlipped")) == [{}]
                    for group in part["names"]:
                        boxes = [e for e in model["elements"] if e["uuid"] in groups[group]]
                        assert boxes and all(e["from"][1] == e["to"][1] for e in boxes)
                        heights[name.split("/")[0].split("_")[-1]].update(e["to"][1] / 16 for e in boxes)
    families = {"comeng", "xtrapolis", "siemens", "hcmt", "vlocity"}
    assert set(heights) in (families, families | {"xt2"})
    assert all(len(values) == 1 for values in heights.values())
    return {name: next(iter(values)) for name, values in heights.items()}


def deck_height(planes):
    """Use the lower median to retain the existing HCMT threshold with six fleets."""
    return median_low(planes.values())


def save(file, obj):
    file.write_text(json.dumps(obj, indent="\t", ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")


def surface(colour, grain, seed, size=128):
    rng = np.random.default_rng(seed)
    noise = rng.normal(0, grain, (size, size, 1))
    for scale in (4, 16):
        coarse = rng.normal(0, grain * .28, (size // scale, size // scale, 1))
        noise += coarse.repeat(scale, 0).repeat(scale, 1)
    return Image.fromarray(np.clip(noise + np.array(colour), 0, 255).astype("uint8"))


def textures():
    asphalt = surface((61, 60, 61), 10, 88)
    asphalt.save(SKINS / "vr_asphalt.png")
    wall = surface((150, 148, 139), 5, 54)
    d = ImageDraw.Draw(wall)
    for x in (0, 127):
        d.line((x, 0, x, 127), (95, 95, 91))
    for x in (14, 113):
        for y in (18, 109):
            d.ellipse((x - 2, y - 2, x + 2, y + 2), (177, 175, 161))
            d.ellipse((x - 2, y - 2, x + 1, y + 1), (106, 105, 98))
    wall.save(SKINS / "vr_fascia.png")
    for name in ("metro", "regional"):
        deck = asphalt.copy()
        deck.paste(surface((221, 220, 213), 4, 20).crop((0, 0, 128, 41)), (0, 0))
        d = ImageDraw.Draw(deck)
        d.line((0, 0, 127, 0), (245, 245, 238))
        d.line((0, 0, 0, 40), (168, 166, 159))
        for row in range(12):
            yellow = (3 <= row < 6) if name == "metro" else row < 2
            cap = (255, 209, 34) if yellow else (225, 101, 40)
            for x in range(3, 128, 5):
                y = 53 + row * 6
                d.ellipse((x-2, y-2, x+2, y+3), (27, 26, 27))
                d.ellipse((x-2, y-2, x+1, y+2), cap)
                d.line((x-1, y-2, x, y-2), (255, 240, 137) if yellow else (255, 177, 96))
        deck.save(SKINS / f"vr_platform_{name}.png")
    comb = surface((130, 135, 133), 3, 93, 64)
    d = ImageDraw.Draw(comb)
    for x in range(0, 64, 4):
        d.line((x, 0, x, 63), (53, 61, 66))
        d.line((x + 1, 0, x + 1, 63), (195, 200, 197))
    d.rectangle((0, 0, 63, 6), (239, 179, 32))
    comb.save(SKINS / "vr_comb.png")


def box(start, end, face="wall", top=None, bottom=None, rotation=0):
    faces = {key: {"texture": "#" + face, "uv": [0, 0, 16, 16]} for key in FACING}
    if top:
        faces["up"] = {"texture": "#" + top, "uv": [0, 0, 16, 16], "rotation": rotation}
    if bottom:
        faces["down"] = {"texture": "#" + bottom, "uv": [0, 0, 16, 16]}
    return {"from": start, "to": end, "faces": faces}


def rotated(name, angle):
    return {"model": "mtr:block/" + name, **({"y": angle % 360} if angle % 360 else {})}


def platforms(top):
    for suffix in ("", "_metro", "_regional"):
        name = "vr_platform" + suffix
        edge = bool(suffix)
        variants = {}
        textures = {"particle": "mtr:block/vr_fascia", "wall": "mtr:block/vr_fascia",
                    "deck": "mtr:block/" + (name if edge else "vr_asphalt"),
                    "lip": "minecraft:block/light_gray_concrete"}
        lower = [box([0, 0, 5 if edge else 0], [16, 16, 16], bottom="wall")]
        upper = ([box([0, 0, 5], [16, top-3, 16]), box([0, top-3, 3], [16, top, 16], "lip", "deck", "wall")]
                 if edge else [box([0, 0, 0], [16, top, 16], "wall", "deck")])
        for half, elements in [("upper", upper), ("lower", lower)]:
            model = name + "_" + half
            save(MODELS / (model + ".json"), {"parent": "block/block", "textures": textures, "elements": elements})
            for i, f in enumerate(FACING):
                variants[f"facing={f},half={half}"] = rotated(model, 90*i if edge else 0)
        save(A / f"blockstates/{name}.json", {"variants": variants})
        item = lower + [{**e, "from": [e["from"][0], e["from"][1]+16, e["from"][2]],
                         "to": [16, e["to"][1]+16, 16]} for e in upper]
        save(A / f"models/item/{name}.json", {"parent": "block/block", "textures": textures, "elements": item,
             "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, -1.3, 0], "scale": [.5, .5, .5]}}})
        template = MAIN / "loot_table_templates/mtr/ticket_machine.json"
        save(template.with_name(name + ".json"), json.loads(template.read_text().replace("ticket_machine", name)))


def landings(top):
    # Landing models in MTR have the open end pointing east. The horizontal
    # comb treads are the only change to the existing return and guide.
    for component in ("step", "side"):
        file = A / f"blockstates/escalator_{component}.json"
        states = json.loads(file.read_text())["variants"]
        for level in ("high", "low"):
            raised = level == "high"
            plates = []
            for i in range(4):
                h = round(top + ((0 if raised else 16) - top) * i / 3, 6)
                plates.append(box([12-4*i, 0, 0], [16-4*i, max(.15, h), 16], "edge", "comb", "edge", 90))
            for hand in ("left", "right"):
                name = f"vr_landing_{level}_{hand}" if component == "side" else "vr_landing_low"
                if component == "step" and raised:
                    name = "escalator_step_landing"
                else:
                    model = {"parent": "block/block", "textures": {"particle": "mtr:block/escalator"}, "elements": []}
                    if component == "side":
                        model = json.loads((MODELS / f"escalator_side_landing_{hand}.json").read_text())
                        model["elements"] = [e for e in model["elements"] if e.get("__comment") in ("handrail", "guide")]
                        if not raised:
                            z = 12 if hand == "left" else 1
                            for i in (1, 2, 3):
                                depth = round((16-top) * i/3, 6)
                                model["elements"].append(box([i*4, -depth, z], [i*4+4, 1.2, z+3], "edge", "edge"))
                    model["textures"].update(comb="mtr:block/vr_comb", edge="minecraft:block/polished_andesite")
                    if raised == (component == "side"):
                        model["elements"].extend(plates)
                    save(MODELS / (name + ".json"), model)
                for end in ("bottom", "top"):
                    side = hand if end == "bottom" else ("right" if hand == "left" else "left")
                    for i, f in enumerate(FACING):
                        states[f"facing={f},orientation={level}_{end},side={side}"] = rotated(name, 90*i + (90 if end == "bottom" else 270))
        save(file, {"variants": states})


if __name__ == "__main__":
    planes = measure()
    height = deck_height(planes)
    print(planes, "Deck height", height)
    assert f"HEIGHT = {height};" in (MAIN / "java/org/mtr/mod/block/BlockVictorianPlatform.java").read_text()
    textures()
    top = round((height - 1)*16, 6)
    platforms(top)
    landings(top)
