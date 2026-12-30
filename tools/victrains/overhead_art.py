"""Generate the VR overhead block resources and original pixel textures shared by both loaders."""

import json
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2] / "fabric/src/main/resources"
ART = ROOT / "assets/mtr"
LOOT = ROOT.parent / "loot_table_templates/mtr"
SKINS = [
    "left", "right", "centre", "gantry", "regional", "gantry_3", "gantry_4",
    "regional_3", "regional_4", "gantry_4_wide", "regional_4_wide", "section",
]
PREFIX = "vr_overhead_"


def write(path, data):
    path.write_text(json.dumps(data, indent="\t", ensure_ascii=False) + "\n", encoding="utf8", newline="\n")


def atlas():
    # Tiles are in OverheadMesh order. Do not bake the world's lighting into the steel.
    colours = [
        "c6cace", "89949d", "48515c", "7c8187",
        "b4afa3", "442e29", "353737", "55412f",
        "71533b", "624339", "292c32", "626463",
        "20252a", "10151a", "d7d7d0", "9c8a6f",
    ]
    rng = random.Random(1500)
    sheet = Image.new("RGB", (256, 256))
    for index, value in enumerate(colours):
        base = bytes.fromhex(value)
        patina = [rng.uniform(-1.6, 1.6) for _ in range(64)]
        grains = [rng.uniform(-3, 3) for _ in range(16 * 16)]
        tile = Image.new("RGB", (64, 64))
        for y in range(64):
            for x in range(64):
                v = rng.gauss(0, 3.5) + patina[x] + grains[(x // 4) + 16 * (y // 4)]
                v += 5 if x in (1, 2, 61) else -8 if x in (3, 62, 63) else 0
                if index == 4:
                    v = v * 2.4 - y / 6
                if index in (5, 6, 7, 9, 10):
                    v = v / 3 + 8 * math.sin(0.17 * y) + (23 if 9 <= y <= 14 else 0)
                tile.putpixel((x, y), tuple(max(0, min(255, int(channel + v))) for channel in base))
        pen = ImageDraw.Draw(tile)
        if index == 12:
            pen.rounded_rectangle((2, 2, 61, 61), 3, fill="#eceadf")
            pen.polygon([(32, 4), (4, 55), (60, 55)], "#1d2023")
            pen.polygon([(32, 10), (9, 52), (55, 52)], "#ffbf24")
            pen.polygon([(34, 16), (24, 36), (32, 33), (29, 48), (41, 27), (32, 30), (38, 16)], "#171c1f")
        if index == 13:
            pen.rectangle((2, 2, 61, 61), outline="#e7e7e4", width=3)
            font = ImageFont.load_default(size=24)
            pen.text((31, 30), "1500", fill="#e8f5fe", font=font, anchor="mm")
        sheet.paste(tile, ((index % 4) * 64, (index // 4) * 64))
    sheet.save(ART / "textures/block/vr_overhead.png")


def item(kind, selected=False):
    image = Image.new("RGBA", (32, 32))
    d = ImageDraw.Draw(image)
    edge, deep, zinc, steel, lead = "#151e2c", "#35435a", "#e7eff2", "#aab9ca", "#61788c"
    gold, copper, aqua = "#ffbd37", "#c36b30", "#59e4ff"

    def line(points, colour, width=1):
        d.line(points, fill=colour, width=width)

    def post(x, y):
        d.rectangle((x - 2, y, x + 1, 29), edge)
        line([(x, y + 1), (x, 27)], lead)
        line([(x - 1, y + 1), (x - 1, 27)], zinc)
        d.rectangle((x - 3, 27, x + 2, 30), edge)
        d.rectangle((x - 2, 28, x + 1, 29), "#c3bbac")
        if not kind.startswith("regional"):
            d.rectangle((x - 1, 21, x, 23), gold)

    def arm(x, k, reach, y):
        end = x + k * reach
        line([(x, y + 6), (end - 3 * k, y)], deep, 2)
        line([(x, y + 5), (end - 3 * k, y)], steel)
        line([(x, y), (end + k, y)], edge, 3)
        line([(x, y), (end + k, y)], zinc)
        line([(end, y), (end, y + 8)], edge, 2)
        line([(x, y + 7), (end + k, y + 7)], deep, 2)
        line([(x, y + 7), (end + k, y + 7)], steel)
        for z in (y + 2, y + 4):
            line([(end - 1, z), (end + 1, z)], copper)
        line([(end - 1, y + 8), (end + 1, y + 8)], gold)

    if kind == "connector":
        # Copper reel, ceramic collar and blue insulated hook.
        for w, col in [(5, edge), (3, gold if selected else aqua)]:
            line([(11, 10), (13, 5), (19, 3), (24, 4), (28, 8), (28, 14), (24, 17)], col, w)
        line([(13, 5), (19, 3), (23, 4)], zinc)
        d.ellipse((1, 8, 24, 30), edge)
        d.ellipse((3, 10, 22, 28), lead)
        d.ellipse((4, 10, 21, 26), edge)
        for i in range(3):
            d.arc((5 + i, 11 + i, 20 - i, 25 - i), -150, 198, fill=[gold, copper, gold][i], width=1)
        d.ellipse((9, 15, 16, 22), steel)
        d.ellipse((11, 17, 14, 20), deep)
        line([(18, 24), (22, 25), (27, 21)], edge, 4)
        line([(17, 23), (22, 24), (27, 20)], gold, 2)
        for i in range(3):
            line([(20 + i * 2, 17 - i * 2), (25 + i * 2, 22 - i * 2)], edge, 3)
            line([(20 + i * 2, 17 - i * 2), (25 + i * 2, 22 - i * 2)], zinc)
        if selected:
            line([(16, 12), (22, 18), (30, 9)], edge, 6)
            line([(16, 12), (22, 18), (30, 9)], "#76ff91", 3)
    elif kind.endswith(("_3", "_4", "_4_wide")):
        # A compact truss and the number of roads, legible at 16 px in the inventory.
        count = int(kind.split("_")[1])
        wide = kind.endswith("_wide")
        regional = kind.startswith("regional")
        post(3, 5)
        post(29, 5)
        d.rectangle((0, 2, 31, 8), edge)
        for i in range(1, 30, 6):
            line([(i, 7), (i + 3, 3), (i + 6, 7)], steel)
        for y in (3, 7):
            line([(1, y), (30, y)], zinc)
        if regional:
            for x, side in ((4, 1), (27, -1)):
                for off in (-1, 0, 1):
                    line([(x, 13 + off), (x + side * 5, 8 + off)], edge if off else steel)
        else:
            for x in ((7, 15, 23) if count == 3 else (6, 11, 20, 25) if wide else (6, 12, 19, 25)):
                line([(x, 8), (x, 16)], deep, 2)
                line([(x, 9), (x, 14)], steel)
                for y in (11, 13):
                    line([(x - 1, y), (x + 1, y)], copper)
                line([(x - 2, 16), (x + 2, 16)], gold, 2)
        # Outward arrows distinguish the extra centre block at inventory scale.
        if wide:
            for x, side in ((8, -1), (22, 1)):
                line([(x, 20), (x + side * 4, 24), (x, 28)], zinc if regional else gold, 2)
        d.rectangle((9, 18, 21, 31), edge)
        for y, row in enumerate(("111", "001", "111", "001", "111") if count == 3 else ("101", "101", "111", "001", "001")):
            for x, bit in enumerate(row):
                if bit == "1":
                    d.rectangle((11 + 3 * x, 20 + 2 * y, 13 + 3 * x, 21 + 2 * y), zinc if regional else gold)
    elif kind in ("gantry", "regional"):
        regional = kind == "regional"
        if regional:
            # Show the steel knee braces and leave the full span clear.
            for x, side in ((5, 1), (26, -1)):
                for offset in (-1, 0, 1):
                    points = [(x, 13 + offset), (x + side * 5, 8 + offset)]
                    line(points, edge if offset else steel)
        post(4, 4)
        post(28 if regional else 27, 4)
        d.rectangle((1, 2, 30, 8), edge)
        for i in range(3, 27 if regional else 28, 6):
            line([(i, 7), (i + 3, 3), (i + 6, 7)], steel)
        for y in (3, 7):
            line([(2, y), (29, y)], zinc)
        if not regional:
            line([(15, 8), (15, 20)], deep, 3)
            line([(15, 8), (15, 20)], steel)
            arm(15, -1, 6, 10)
            arm(15, 1, 6, 10)
    else:
        centre = kind == "centre"
        x = 16 if centre else 6 if kind == "left" else 25
        k = -1 if kind == "right" else 1
        post(x, 1)
        arm(x, k, 11 if centre else 18, 5)
        if centre:
            arm(x, -k, 11, 5)
        else:
            line([(x, 4), (x - 4 * k, 4), (x - 4 * k, 8)], deep, 2)
            line([(x - 4 * k, 5), (x - 4 * k, 6)], copper, 2)
    filename = PREFIX + kind + ("_selected" if selected else "")
    image.save(ART / "textures/item" / (filename + ".png"))
    model = {"parent": "item/generated", "textures": {"layer0": "mtr:item/" + filename}}
    if kind == "connector" and not selected:
        model["overrides"] = [{"predicate": {"mtr:selected": 1}, "model": "mtr:item/" + filename + "_selected"}]
    write(ART / "models/item" / (filename + ".json"), model)


def mounting_plate(top):
    elements = []
    for width, y1, y2 in [(9, 0, 1.25), (5, 1.25, 2)]:
        elements.append(
            {
                "from": [8 - width / 2, 16 - y2 if top else y1, 8 - width / 2],
                "to": [8 + width / 2, 16 - y1 if top else y2, 8 + width / 2],
                "faces": {side: {"texture": "#particle"} for side in ["up", "down", "north", "east", "south", "west"]},
            }
        )
    return {"parent": "block/block", "textures": {"particle": "mtr:block/metal"}, "elements": elements}


def blocks():
    blank = {"parent": "block/block", "textures": {"particle": "mtr:block/metal"}}
    write(ART / "models/block/vr_overhead.json", blank)
    for side in ("top", "bottom"):
        write(ART / "models/block" / f"vr_overhead_{side}.json", mounting_plate(side == "top"))
    hook = {"model": "mtr:block/vr_overhead"}
    for kind in SKINS:
        name = PREFIX + kind
        loot = {"type": "minecraft:block", "pools": []}
        if kind == "section":
            state = {"multipart": [{"apply": hook}]}
            for side in ("top", "bottom"):
                state["multipart"].append(
                    {"when": {side: "true"}, "apply": {"model": "mtr:block/vr_overhead_" + side}}
                )
        else:
            item(kind)
            state = {"variants": {"": hook}}
            loot["pools"].append(
                {
                    "rolls": 1,
                    "entries": [{"type": "minecraft:item", "name": "mtr:" + name}],
                    "conditions": [{"condition": "minecraft:survives_explosion"}],
                }
            )
        write(LOOT / (name + ".json"), loot)
        write(ART / "blockstates" / (name + ".json"), state)


if __name__ == "__main__":
    atlas()
    blocks()
    item("connector")
    item("connector", selected=True)
