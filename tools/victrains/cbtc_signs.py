"""Build the two fixed Victorian CBTC boards. Run from the repo root with Pillow."""
import json
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw

ASSETS = Path("fabric/src/main/resources/assets/mtr")
INK = "#111316"


def save(path, data):
    path.write_text(json.dumps(data, indent="\t") + "\n", encoding="utf-8", newline="\n")


def lettering():
    # Design the strokes directly in board coordinates. Preserve the red
    # diagonal through both counters of the B and the openings of the Cs.
    mask = Image.new("L", (512, 256))
    pen = ImageDraw.Draw(mask)

    def arc(cx, rx, ry, angle):
        return [(cx + rx * math.cos(math.radians(a)), 128 + ry * math.sin(math.radians(a)))
                for a in range(angle, 361 - angle, 2)]

    for cx in (101, 425):
        pen.polygon(arc(cx, 54, 76, 36) + arc(cx, 32, 54, 36)[::-1], 255)
    for top, bottom, rx in [(54, 131, 258), (118, 202, 264)]:
        pen.rounded_rectangle((166, top, rx, bottom), (bottom - top) // 2, 255)
        pen.rectangle((166, top, 213, bottom), 255)
    for top, bottom, right in [(75, 114, 235), (135, 181, 241)]:
        pen.rounded_rectangle((189, top, right, bottom), (bottom - top) // 2, 0)
        pen.rectangle((189, top, 213, bottom), 0)
    pen.rectangle((274, 54, 363, 75), 255)
    pen.rectangle((307, 72, 330, 202), 255)
    return mask


def board(end, back=False):
    image = Image.new("RGBA", (512, 256))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((0, 0, 511, 255), 25, "#35383b")
    draw.rounded_rectangle((2, 2, 509, 253), 23, "#899096" if back else INK)
    if back:
        for y in range(4, 253, 4):
            draw.line((25, y, 486, y), "#8e959b")
        for y in (63, 184):
            draw.rounded_rectangle((81, y - 11, 430, y + 11), 3, "#5a6269", "#42494e")
            draw.line((83, y - 10, 428, y - 10), "#c6cbd0", 2)
    else:
        # Reflective sheeting inside a rounded frame. Start and End differ
        # only by the diagonal cancellation bars behind the legend.
        # Irregular grain avoids moiré on an angled sign at a distance.
        noise = random.Random(1992)
        for y in range(20, 236):
            for x in range(20, 492):
                if max(29 - x, x - 482, 0) ** 2 + max(29 - y, y - 226, 0) ** 2 > 81:
                    continue
                cross = end and abs(abs(y - 127.5) - 0.44 * abs(x - 255.5)) < 22
                rgb = (212, 34, 39) if cross else (243, 244, 242)
                grain = noise.randrange(-6, 7)
                image.putpixel((x, y), tuple(channel + grain for channel in rgb) + (255,))
        image.paste(INK, mask=lettering())
    for x, y in ((43, 128), (187, 128), (324, 128), (468, 128)) if not back else ((91, 63), (420, 63), (91, 184), (420, 184)):
        draw.ellipse((x - 3, y - 3, x + 3, y + 3), "#72787c", "#43494e")
        draw.line((x - 1, y - 2, x + 1, y - 2), "#d3dae0")
    return image


def cube(start, end, key):
    return {"from": start, "to": end, "faces": {
        side: {"texture": "#" + key, "uv": [0, 0, 16, 16]}
        for side in ("up", "down", "east", "west", "north", "south")
    }}


def build():
    textures = {"particle": "mtr:block/metal", "post": "mtr:block/vr_speed_route_sign_post",
                "back": "mtr:block/cbtc_sign_back", "edge": "minecraft:block/black_concrete"}
    lower = [cube([6, 0, 6], [10, 1, 10], "particle"),
             cube([6.7, 1, 6.7], [9.3, 1.5, 9.3], "particle"),
             cube([7.2, 1.5, 7.2], [8.8, 16, 8.8], "post")]
    save(ASSETS / "models/block/cbtc_sign_post.json", {"parent": "block/block", "textures": textures, "elements": lower})
    board(False, True).save(ASSETS / "textures/block/cbtc_sign_back.png")
    for end in (False, True):
        name = "cbtc_end_sign" if end else "cbtc_start_sign"
        front = board(end)
        front.save(ASSETS / f"textures/block/{name}.png")
        icon = Image.new("RGBA", (128, 128))
        pen = ImageDraw.Draw(icon)
        pen.rectangle((59, 52, 68, 122), "#9da5ab", "#535c60")
        pen.rectangle((61, 53, 63, 122), "#c3c9cf")
        pen.rectangle((51, 117, 76, 124), "#7c858a", "#4d5358")
        icon.alpha_composite(front.resize((120, 60), Image.Resampling.LANCZOS), (4, 3))
        icon.save(ASSETS / f"textures/item/{name}.png")
        save(ASSETS / f"models/item/{name}.json", {"parent": "item/generated", "textures": {"layer0": f"mtr:item/{name}"}})
        variants = {"half=lower": {"model": "mtr:block/cbtc_sign_post"}}
        for step in (0, 1, 2, -1):
            model = f"{name}_{step % 4}"
            if end:
                data = {"parent": f"mtr:block/cbtc_start_sign_{step % 4}", "textures": {"face": f"mtr:block/{name}"}}
            else:
                post = cube([7.2, 0, 7.2], [8.8, 14, 8.8], "post")
                parts = [cube([6.9, y, 6.98], [9.1, y + .46, 9.1], "particle") for y in (10.4, 13.7)]
                # Thin metal plate with inset edges so the transparent rounded corners stay open.
                parts += [cube([1.6, 8.8, 6.46], [14.4, 15.7, 7], "edge"),
                          cube([1.02, 9.35, 6.47], [14.98, 15.15, 6.99], "edge")]
                parts.append({"from": [1, 8.75, 6.44], "to": [15, 15.75, 7.01], "faces": {
                    side: {"texture": "#" + key, "uv": [0, 0, 16, 16]} for side, key in (("north", "face"), ("south", "back"))}})
                if step:
                    for part in parts:
                        part["rotation"] = {"angle": -step * 22.5, "axis": "y", "origin": [8, 8, 8]}
                data = {"parent": "block/block", "textures": {**textures, "face": f"mtr:block/{name}"}, "elements": [post] + parts}
            save(ASSETS / f"models/block/{model}.json", data)
            for quarter in range(4):
                variants[f"half=upper,rotation={(step + 4 * quarter) % 16}"] = {"model": f"mtr:block/{model}", "y": quarter * 90}
        save(ASSETS / f"blockstates/{name}.json", {"variants": variants})


if __name__ == "__main__":
    build()
