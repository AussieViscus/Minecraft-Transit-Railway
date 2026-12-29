"""Build the VR works tool icons and original tile atlas from geometric primitives.

Python 3.10+, Pillow and NumPy. See StructureMesh.Material for the tile order.
No photographed or third-party textures are used.
"""
from pathlib import Path
import math
import re
from random import Random

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from platforms import save, surface

MAIN = Path(__file__).resolve().parents[2] / "fabric/src/main"
A = MAIN / "resources/assets/mtr"
ID = "vr_structure_tool"
PALETTE = """
b7b3a9 b2b1ac bdbbb0 47494a 555458 b5b0a1 949390 d1d0c5
58646b 768087 c1c5c4 393937 554e48 323133 845a43 959a9d
777164 b1afa9 53524e 45423e 878b8a 232429 ac4736 727c83
d0aa52 efffff fff4cc 2c3132 4d4943 8f948e a4a29c b8b8b1
d6b647 13568b 038071 f7af25 69747e 879097 bc4337 f2ce67
817f7a 9c9b95 276788 a29d92 616a6f d1cfc4 181c20 888681
404647 6b6f6f b0aca1 393c3c e2b12d 8d897d 636158 c1c9cd
""".split()


def ballast(tile, rng):
    """Angular, overlapping chips with an upper facet and a shaded fracture."""
    d = ImageDraw.Draw(tile)
    for i in range(930):
        x, y = rng.randrange(-4, 133), rng.randrange(-4, 133)
        r = rng.uniform(2.8, 6.4)
        value = rng.randrange(54, 145)
        brown = rng.choice([0, 0, 0, 5, 10, -2])
        c = (value + brown, value + brown // 2, value + 1 - brown)
        phase = rng.uniform(0, math.pi)
        v = [(x + math.cos(phase + j * math.tau / 5) * r * rng.uniform(.7, 1.2),
              y + math.sin(phase + j * math.tau / 5) * r * rng.uniform(.6, 1.1)) for j in range(5)]
        d.polygon(v, fill=tuple(int(k*.68) for k in c), outline=(46, 44, 45))
        d.polygon([v[0], v[1], v[2], (x, y), v[4]], fill=c)
        d.polygon([v[3], v[4], (x, y)], fill=tuple(int(k*1.26) for k in c))


def sign(label, colour, ink):
    tex = Image.new("RGB", (448, 100), colour)
    d = ImageDraw.Draw(tex)
    d.rounded_rectangle([9, 9, 438, 90], 8, width=4, outline=ink)
    font = ImageFont.load_default(size=49)
    d.text((224, 51), label, font=font, fill=ink, anchor="mm", stroke_width=1)
    return tex.resize((128, 128), Image.Resampling.LANCZOS)


def tile(index, name):
    begin = tuple(bytes.fromhex(PALETTE[index]))
    rng = Random(855 + index)
    coarse = name in "CONCRETE FORM BOX BALLAST SLAB FOOTING WEATHER TAPER METRO LOOP SOOT WALL".split()
    t = surface(begin, 5 if coarse else 2.4, 115 + index)
    if coarse:
        # fine formwork grain, patchy weather staining and mould seams
        array = np.asarray(t).astype("float64")
        for x in range(128):
            array[:, x, :] += rng.gauss(0, 1.6)
        for _ in range(48):
            x = rng.randrange(124)
            size = rng.randrange(18, 115)
            y = rng.randrange(128 - size)
            array[y:y+size, x:x+rng.randrange(1, 4), :] -= rng.random() * 10
        t = Image.fromarray(np.clip(array, 0, 255).astype("uint8"))
    d = ImageDraw.Draw(t)
    if name == "BALLAST":
        ballast(t, rng)
    elif name in ("LOOP_SIGN", "METRO_SIGN"):
        return sign("CITY LOOP" if name == "LOOP_SIGN" else "METRO TUNNEL", begin, "#272623" if name == "LOOP_SIGN" else "#f8f8f3")
    elif name == "EXIT":
        d.rectangle((5, 8, 122, 119), outline="#ddfff9", width=5)
        d.polygon([(13, 63), (42, 25), (42, 49), (78, 49), (78, 78), (42, 78), (42, 101)], "#f3fff5")
        d.rectangle((90, 27, 110, 98), fill="#f8fff2")
    elif name in ("METRO", "LOOP", "WALL", "FORM", "SLAB", "TRACK", "TAPER", "WEATHER", "CONCRETE", "SOOT", "BOX", "HOOD"):
        shade = tuple(int(k * .56) for k in begin)
        highlight = tuple(int(k * 1.1) for k in begin)
        if name in ("METRO", "LOOP", "FORM", "SLAB", "WALL", "SOOT", "WEATHER", "HOOD"):
            d.rectangle((2, 2, 125, 125), outline=shade, width=2 if name in ("METRO", "LOOP") else 1)
            d.line((4, 4, 4, 123, 123, 123), highlight, 1)
        if name in ("FORM", "CONCRETE", "HOOD", "WALL", "WEATHER", "BOX", "METRO"):
            for x in (15, 111):
                for y in (16, 110):
                    r = 3 if name == "METRO" else 1
                    d.ellipse((x-r-1, y-r, x+r, y+r+2), fill=highlight)
                    d.ellipse((x-r, y-r, x+r, y+r), fill=shade)
                    if name == "METRO":
                        d.ellipse((x-2, y-2, x+2, y+2), fill="#514f4a")
            if name == "METRO":
                for y in (6, 116):
                    d.polygon([(58, y), (69, y), (67, y+6), (61, y+6)], shade)
                d.rectangle((75, 114, 90, 120), outline="#8e8a83")
        if name in ("LOOP", "SOOT", "WEATHER"):
            for i in range(28):
                x = rng.randrange(4, 123)
                h = rng.randint(7, 72)
                d.line((x, 4, x, h), tuple(int(k*rng.uniform(.83, 1)) for k in begin))
            d.line((4, 5, 123, 5), shade, 2)
    elif name in ("STEEL", "BOLTS", "PLATE", "WEB", "BEARING", "TRUSS", "RUST", "ZINC", "RIB", "CLAMP"):
        d.rectangle((2, 2, 125, 125), outline=tuple(int(k*0.85) for k in begin))
        for y, factor in ((4, 1.21), (5, 1.1), (122, .8), (123, .76)):
            d.line((3, y, 124, y), tuple(min(255, int(k*factor)) for k in begin))
        if name in ("WEB", "BOLTS", "PLATE"):
            for x in (12, 115):
                for y in range(9, 124, 15):
                    d.ellipse((x-3, y-3, x+3, y+4), "#30363b")
                    d.ellipse((x-3, y-3, x+2, y+2), "#949da2")
                    d.line((x-2, y-2, x, y-2), "#d0d0cb", 1)
    elif name in ("STRIPE", "WARNING"):
        for x in range(-128, 190, 64):
            d.polygon([(x, 128), (x+29, 128), (x+157, 0), (x+128, 0)], "#202731")
    elif name == "TREAD":
        for y in range(0, 132, 8):
            for x in range((y//8 % 2)*8 - 2, 132, 16):
                stripe = (x, y, x+5, y+(5 if y%16 else -5))
                d.line([n+1 for n in stripe], "#535a5a", 2)
                d.line(stripe, "#c1c5c4", 2)
    elif name in ("CABLE", "PIPE", "FIRE", "RAIL", "CONDUIT", "RED"):
        for y in range(128):
            v = 1 + .26*math.sin(y*math.pi/69) + .16*math.exp(-((y-30)/6)**2)
            d.line((0, y, 127, y), tuple(int(k*v) for k in begin))
    elif name in ("TRAY", "GRATE", "MESH", "FENCE"):
        for y in range(8, 125, 14):
            for x in range(5, 126, 17):
                d.rounded_rectangle((x, y, x+11, y+6), 2, fill="#27292a")
                d.line((x+1, y+7, x+9, y+7), "#babcb9", 1)
    elif name == "DRAIN":
        for y in range(0, 128, 32):
            d.rounded_rectangle((8, y+5, 119, y+27), 10, "#262724", outline="#88867c", width=3)
    elif name == "CHANNEL":
        for x in (5, 11, 117, 123):
            d.line((x, 0, x, 127), "#575850", 3)
        d.line((13, 3, 114, 3), "#585858", 2)
    elif name == "WALK":
        d.line((0, 3, 128, 3), "#5d6060", 2)
        d.line((0, 5, 128, 5), "#c3c3bd", 1)
    return t


def icon(selected):
    t = Image.new("RGBA", (32, 32))
    d = ImageDraw.Draw(t)
    a, b, c = "#13202a", "#5d7079", "#cdd4d1"
    d.polygon([(2, 27), (2, 13), (5, 6), (11, 3), (21, 3), (27, 6), (30, 13), (30, 27)], a)
    d.polygon([(4, 26), (4, 13), (7, 7), (12, 5), (20, 5), (26, 8), (28, 13), (28, 26)], c)
    d.polygon([(8, 26), (8, 14), (11, 10), (14, 9), (19, 9), (23, 12), (24, 14), (24, 26)], a)
    d.rectangle((14, 4, 18, 8), fill="#efb136")
    d.rectangle((4, 14, 7, 15), b)
    d.rectangle((24, 14, 27, 15), b)
    for i in range(4):
        d.line((12-i, 17+3*i, 20+i, 17+3*i), b, 2)
    for sign in (-1, 1):
        d.line((16+sign*2, 15, 16+sign*8, 29), "#ffca51" if selected else "#70e9ef", 2)
    d.rectangle((1, 23, 30, 26), a)
    d.rectangle((2, 24, 29, 25), "#eeb63e" if selected else "#7fa2ad")
    for x in (5, 26):
        d.rectangle((x-2, 26, x+1, 30), a)
        d.rectangle((x-1, 26, x, 29), c)
    if selected:
        d.rectangle((23, 1, 30, 8), a)
        d.rectangle((25, 3, 28, 6), "#ffe37c")
    return t


if __name__ == "__main__":
    labels = (MAIN / "java/org/mtr/mod/structure/StructureMesh.java").read_text().split("enum Material {")[1].split("}")[0]
    names = re.findall("[A-Z_]+", labels)
    assert len(names) == len(PALETTE) <= 64
    atlas = Image.new("RGB", (1024, 1024), "#72726f")
    for i, name in enumerate(names):
        atlas.paste(tile(i, name), ((i%8)*128, (i//8)*128))
    atlas.save(A / "textures/block/vr_infrastructure.png", optimize=True)
    for suffix in ("", "_selected"):
        icon(bool(suffix)).save(A / f"textures/item/{ID}{suffix}.png")
        model = {"parent": "item/generated", "textures": {"layer0": f"mtr:item/{ID}{suffix}"}}
        if not suffix:
            model["overrides"] = [{"predicate": {"mtr:selected": 1}, "model": f"mtr:item/{ID}_selected"}]
        save(A / f"models/item/{ID}{suffix}.json", model)
    save(A / "models/block/vr_structure.json", {"parent": "block/block", "textures": {"particle": "mtr:block/vr_fascia"}})
    for block in ("vr_structure", "vr_structure_part"):
        save(A / f"blockstates/{block}.json", {"variants": {"": {"model": "mtr:block/vr_structure"}}})
        save(MAIN / f"loot_table_templates/mtr/{block}.json", {"type": "minecraft:block", "pools": []})
