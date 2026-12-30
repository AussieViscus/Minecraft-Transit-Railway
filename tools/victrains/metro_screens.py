"""Generate the original VR Metro Tunnel platform, glass and slider artwork.

Run from the repository root with the same dependencies as platforms.py.
Dimensions in JSON are in sixteenths. Each 128 px of door art spans a metre.
"""
import json
from statistics import median

from PIL import Image, ImageDraw

from platforms import A, MAIN, MODELS, SKINS, FACING, measure, rotated, save, surface

INK = (25, 29, 32)
RUBBER = (15, 17, 20)
STEEL = (172, 175, 174)
GOLD = (243, 189, 44)
GLASS = (63, 89, 101, 38)
LOOT = MAIN / "loot_table_templates/mtr"


def paving():
    for name in ("vr_tunnel_platform", "vr_tunnel_edge"):
        tile = surface((187, 184, 176), 6, 810)
        d = ImageDraw.Draw(tile)
        for i in (0, 64):
            d.line((i, 0, i, 127), (119, 118, 114))
            d.line((i+1, 0, i+1, 127), (206, 203, 196))
        d.line((0, 0, 127, 0), (119, 118, 114))
        if name.endswith("edge"):
            d.rectangle((0, 0, 127, 19), (105, 111, 114))
            for y in (2, 6, 10, 14):
                d.line((0, y, 127, y), STEEL)
            # Directional stainless-steel tactile bars beside the glazing.
            for x in range(0, 128, 32):
                for y in range(104, 126, 6):
                    d.rounded_rectangle((x+1, y, x+30, y+3), 1, (83, 85, 84))
                    d.line((x+2, y, x+29, y), (158, 160, 155))
        tile.save(SKINS / f"{name}.png")
        base = "vr_platform_metro" if name.endswith("edge") else "vr_platform"
        states = json.loads((A / f"blockstates/{base}.json").read_text().replace(base, name))
        save(A / f"blockstates/{name}.json", states)
        for part in ("lower", "upper"):
            save(MODELS / f"{name}_{part}.json", {"parent": f"mtr:block/{base}_{part}", "textures": {"deck": "mtr:block/" + name}})
        save(A / f"models/item/{name}.json", {"parent": f"mtr:item/{base}", "textures": {"deck": "mtr:block/" + name}})
        save(LOOT / f"{name}.json", json.loads((LOOT / "vr_platform.json").read_text().replace("vr_platform", name)))


def glazing(d, start, leaf):
    d.rectangle((start, 0, start+127, 319), GLASS)
    for n in range(3):
        d.line((start+90+n*8, 6, start+18+n*8, 163), (185, 210, 220, 31), 3 if n == 0 else 1)
    for y in range(186, 199, 3):
        d.line((start, y, start+127, y), (12, 15, 22, 182))
    for lo, hi in ((0, 6), (156, 161), (304, 319)):
        d.rectangle((start, lo, start+127, hi), INK)
        d.line((start, lo, start+127, lo), (72, 76, 78))
    if leaf:
        d.rectangle((start, 162, start+127, 303), (14, 21, 27, 112))
        for x in range(start+6, start+128, 11):
            d.rectangle((x, 141, x+4, 144), (231, 237, 234, 216))
        for x in (start, start+124):
            d.rectangle((x, 0, x+3, 319), RUBBER)
        x = start + (115 if start == 0 else 12)
        d.ellipse((x-2, 124, x+2, 128), STEEL)
    else:
        for x in (start, start+124):
            d.rectangle((x, 0, x+3, 319), INK)
            d.line((x+1, 0, x+1, 319), (63, 68, 71))


def slider_art():
    # Three glass sections, a brushed steel jamb and the indicator swatch.
    atlas = Image.new("RGBA", (512, 512))
    d = ImageDraw.Draw(atlas)
    for col in range(3):
        glazing(d, col*128, col < 2)
    for x in range(64):
        v = 145 + int(48*(1-abs(x/32-1))) + x % 5
        d.line((384+x, 0, 384+x, 319), (v, v+1, v+2))
    for x in (384, 447):
        d.line((x, 0, x, 319), INK, 4)
    d.rectangle((406, 192, 426, 200), (100, 103, 107))
    d.rectangle((411, 194, 421, 198), INK)
    d.rectangle((448, 0, 511, 319), "white")
    # A brushed metal sill with the blue door stripe, and an alighting
    # arrow pointing away from the train between the two jamb lines.
    for y in range(321, 371):
        value = 132 + y % 7 * 4
        d.line((29, y, 482, y), (value, value+1, value+3))
    for y in (323, 328, 344, 345, 367, 370):
        d.line((29, y, 482, y), (68, 70, 74))
    d.polygon([(202, 378), (310, 378), (256, 426)], (61, 61, 62))
    for x in (31, 471):
        d.rectangle((x, 357, x+10, 476), (85, 85, 84))
    for x in range(42, 466, 14):
        d.rectangle((x, 352, x+13, 362), (25, 38, 61) if x % 28 else (101, 138, 190))
    d.rectangle((0, 493, 511, 500), (78, 77, 74))
    for x in range(0, 512, 16):
        d.polygon([(x,493), (x+7,493), (x+14,500), (x+7,500)], GOLD)
    atlas.save(SKINS / "vr_metro_sliders.png")
    glass = Image.new("RGBA", (512, 512))
    glazing(ImageDraw.Draw(glass), 0, False)
    # Square textures in the block atlas avoid animated-sprite interpretation.
    glass.save(SKINS / "vr_metro_window.png")
    header = surface((30, 34, 38), 2, 17)
    d = ImageDraw.Draw(header)
    d.rectangle((0, 1, 127, 7), (45, 51, 58))
    d.rectangle((0, 9, 127, 11), (14, 16, 18))
    d.rectangle((0, 18, 127, 82), (19, 22, 26))
    for y in range(22, 82, 4):
        d.line((0, y, 127, y), (37, 40, 44))
    d.line((0, 0, 0, 122), (8, 9, 9))
    d.line((0, 94, 127, 94), (87, 94, 97))
    d.rectangle((0, 114, 127, 118), (197, 201, 198))
    d.rectangle((0, 120, 127, 127), RUBBER)
    header.save(SKINS / "vr_metro_header.png")


def screen_models():
    sill = round((median(measure().values()) - 2)*16, 6)
    # Reuse one fixed glass drawing from the finished floor to the pelmet.
    split = round(10 * 15.04 / (31.04 - sill), 6)
    particle = {"particle": "mtr:block/vr_metro_header"}
    for half, low, high, v1, v2 in (("lower", sill, 16, split, 10), ("middle", 0, 15.04, 0, split)):
        faces = {f: {"texture": "#pane", "uv": [0, v1, 4, v2]} for f in ("north", "south")}
        for f in ("east", "west"):
            faces[f] = {"texture": "#particle", "uv": [0, 0, 1, 16]}
        save(MODELS / f"vr_metro_{half}.json", {"parent": "block/block", "textures": {**particle, "pane": "mtr:block/vr_metro_window"},
             "elements": [{"from": [0, low, 6], "to": [16, high, 6.65], "faces": faces}]})
    # Recessed top grille meets the fitted station soffit at rail Y + 5.62
    # without placing a block in the tunnel roof's own cell.
    save(MODELS / "vr_metro_upper.json", {"parent": "block/block", "textures": particle, "elements": [
        {"from": [0, -0.96, 3.5], "to": [16, 16, 7.4], "faces": {f: {"texture": "#particle", "uv": [0, 0, 16, 16]}
         for f in FACING + ["up", "down"]}},
        {"from": [0, 16, 4], "to": [16, 25.92, 7], "faces": {f: {"texture": "#particle", "uv": [0, 0, 16, 11]}
         for f in FACING + ["up", "down"]}}]})
    save(MODELS / "vr_metro_opening.json", {"parent": "block/block", "textures": particle, "elements": []})
    parts = []
    for i, facing in enumerate(FACING):
        for row in ("lower", "middle", "upper"):
            cond = {"facing": facing, "third": row}
            if row != "upper":
                cond["side"] = "single"
            parts.append({"when": cond, "apply": rotated("vr_metro_" + row, 90*i)})
    parts.append({"when": {"third": "lower|middle", "side": "left|middle|right"}, "apply": rotated("vr_metro_opening", 0)})
    save(A / "blockstates/vr_metro_glass.json", {"multipart": parts})
    save(A / "blockstates/vr_metro_door.json", {"variants": {"": rotated("vr_metro_opening", 0)}})
    for kind in ("door", "glass"):
        name = f"vr_metro_{kind}"
        loot = json.loads((LOOT / "vr_platform.json").read_text().replace("vr_platform", name))
        entry = loot["pools"][0]["entries"][0]
        if kind == "glass":
            entry["conditions"][0]["properties"] = {"third": "lower", "side": "single"}
        else:
            del entry["conditions"]
        save(LOOT / (name + ".json"), loot)


def icons():
    for kind in ("builder", "builder_selected", "door", "glass"):
        name = "vr_" + ("platform_" if "builder" in kind else "metro_") + kind
        icon = Image.new("RGBA", (32, 32))
        d = ImageDraw.Draw(icon)
        if "builder" in kind:
            d.polygon([(1, 10), (20, 3), (30, 10), (30, 19), (11, 27), (1, 20)], RUBBER)
            d.polygon([(2, 11), (20, 4), (29, 10), (11, 17)], (81, 89, 103))
            d.polygon([(2, 13), (10, 18), (10, 25), (2, 20)], (77, 81, 86))
            d.polygon([(11, 18), (29, 11), (29, 18), (11, 25)], (153, 156, 159))
            d.line((11, 18, 29, 11), "white", 2)
            d.line((8, 15, 26, 8), (244, 106, 27), 3)
            d.line((8, 15, 26, 8), GOLD)
            for x, y in ((5, 10), (26, 13)):
                d.rectangle((x-3, y-6, x+2, y-1), INK)
                d.rectangle((x-2, y-5, x+1, y-2), GOLD if "selected" in kind else (79, 221, 237))
                d.point((x-2, y-5), "white")
            if "selected" in kind:
                d.line((13, 23, 29, 17), GOLD, 2)
        else:
            start = 3 if kind == "door" else 8
            d.rectangle((start, 1, 31-start, 30), INK)
            d.rectangle((start+2, 7, 29-start, 28), (130, 182, 194, 191))
            d.line((start+3, 14, start+8, 9), (202, 224, 226, 194), 2)
            d.line((start, 18, 31-start, 18), INK)
            if kind == "door":
                d.rectangle((5, 19, 26, 28), (53, 71, 85))
                d.rectangle((15, 7, 16, 28), RUBBER)
                d.rectangle((12, 4, 19, 5), GOLD)
                for x in (4, 27):
                    d.line((x, 7, x, 28), STEEL)
        icon.save(A / f"textures/item/{name}.png")
        model = {"parent": "item/generated", "textures": {"layer0": "mtr:item/" + name}}
        if kind == "builder":
            model["overrides"] = [{"predicate": {"mtr:selected": 1}, "model": "mtr:item/vr_platform_builder_selected"}]
        save(A / f"models/item/{name}.json", model)


if __name__ == "__main__":
    paving()
    slider_art()
    screen_models()
    icons()
