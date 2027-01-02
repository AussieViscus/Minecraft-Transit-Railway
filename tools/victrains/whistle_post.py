"""Build the normal Victorian whistle board. Run at the repo root with Pillow."""
import json
from pathlib import Path

from PIL import Image, ImageDraw

ASSETS = Path("fabric/src/main/resources/assets/mtr")
NAME = "vr_whistle_post"


def save(path, data):
    path.write_text(json.dumps(data, indent="\t") + "\n", encoding="utf-8")


def cross(back=False):
    image = Image.new("RGBA", (64, 64))
    # Square-cut ends, a rolled painted edge, two fixings and a steel back plate.
    for x in range(64):
        for y in range(64):
            along = abs(x - 31.5) + abs(y - 31.5)
            across = abs(abs(x - 31.5) - abs(y - 31.5))
            if along > 51 or across > 9:
                continue
            edge = across == 9 or along == 51
            tone = (48 if edge else 26) if back else (174 if edge else 247)
            tone += (x * 11 + y * 31) % 7 - 3
            image.putpixel((x, y), (tone - 1, tone, tone + 3, 255))
    d = ImageDraw.Draw(image)
    if back:
        d.rounded_rectangle((26, 23, 37, 40), 2, "#555c62", "#2f3539")
    for row in (27, 36):
        d.ellipse((30, row - 1, 33, row + 2), "#585f64")
        d.line((31, row - 1, 32, row - 1), "#cdd1d5")
    return image


def cuboid(start, end, key):
    return {"from": start, "to": end, "faces": {
        side: {"texture": "#" + key} for side in ("up", "down", "east", "west", "north", "south")
    }}


def build():
    front = cross()
    for suffix, texture in (("face", front), ("back", cross(True))):
        texture.save(ASSETS / f"textures/block/{NAME}_{suffix}.png")
    icon = Image.new("RGBA", (64, 64))
    draw = ImageDraw.Draw(icon)
    draw.rectangle((29, 20, 34, 61), "#d8dcdf", "#83888b")
    draw.rectangle((27, 58, 36, 62), "#92999f", "#52595e")
    icon.alpha_composite(front.resize((44, 44), Image.Resampling.LANCZOS), (10, 0))
    icon.save(ASSETS / f"textures/item/{NAME}.png")
    save(ASSETS / f"models/item/{NAME}.json", {"parent": "item/generated", "textures": {"layer0": f"mtr:item/{NAME}"}})

    textures = {"particle": "minecraft:block/white_concrete", "post": "minecraft:block/quartz_block_bottom",
                "steel": "mtr:block/metal", "face": f"mtr:block/{NAME}_face", "back": f"mtr:block/{NAME}_back"}
    lower = [cuboid([6, 0, 6], [10, 1.5, 10], "steel"), cuboid([6.7, 1.5, 6.7], [9.3, 2.2, 9.3], "steel"),
             cuboid([7.15, 2.2, 7.15], [8.85, 16, 8.85], "post")]
    save(ASSETS / f"models/block/{NAME}.json", {"parent": "block/block", "textures": textures, "elements": lower})
    variants = {"half=lower": {"model": f"mtr:block/{NAME}"}}
    for step in (0, 1, 2, -1):
        model = f"{NAME}_top_{step % 4}"
        upper = [cuboid([7.15, 0, 7.15], [8.85, 8.8, 8.85], "post"),
                 cuboid([6.94, 6.45, 6.94], [9.06, 7.03, 9.06], "steel"),
                 cuboid([6.94, 8.6, 6.94], [9.06, 9.1, 9.06], "steel")]
        # Separate front and back, with a thin dark layer at the edges.
        for z, texture in ((6.12, "face"), (6.38, "back"), (6.64, "back")):
            element = {"from": [0, 0, z], "to": [16, 16, z], "faces": {
                face: {"texture": "#" + texture, "uv": [0, 0, 16, 16]} for face in ("north", "south")}}
            if step:
                element["rotation"] = {"angle": -step * 22.5, "axis": "y", "origin": [8, 8, 8]}
            upper.append(element)
        save(ASSETS / f"models/block/{model}.json", {"parent": "block/block", "textures": textures, "elements": upper})
        for quarter in range(4):
            variants[f"half=upper,rotation={(step + 4 * quarter) % 16}"] = {"model": f"mtr:block/{model}", "y": quarter * 90}
    save(ASSETS / f"blockstates/{NAME}.json", {"variants": variants})


if __name__ == "__main__":
    build()
