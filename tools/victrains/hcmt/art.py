"""UV tiles for the hand-built vehicle parts. No photographs enter the pack."""

from functools import cache
from pathlib import Path

import numpy as np
from PIL import Image, ImageColor, ImageFont

from .mesh import Tile

# Heights shared by the exterior reflection and the physical roller blind.
GLASS_LOW, GLASS_HIGH = 2.064, 3.094
BLIND_BOTTOM, BLIND_RAIL = 3.040, 3.050

# Keep colour swatches and printed lettering in one atlas to minimise draw calls.
INK = {
    "void": "0b1018",
    "rubber": "20252c",
    "seal": "313a44",
    "anodised": "4c555e",
    "bluegrey": "5c6b79",
    "steel": "87939f",
    "silver": "bcc7cf",
    "chrome": "e2ecf4",
    "pearl": "f0f1f4",
    "sky": "52afe3",
    "marine": "007ac1",
    "petrol": "005396",
    "navy": "133760",
    "lemon": "ffda2d",
    "ochre": "dfa327",
    "red": "e43332",
    "light": "fffdf3",
    "day": "fff9df",
    "marker": "ff3826",
    "reflector": "ffc4a4",
    "rim": "7c2429",
    "panel": "dadeda",
    "wall": "ebede9",
    "shell": "c6cecf",
    "shadow": "939e9f",
    "ceiling": "eff1ef",
    "rail": "ffcb24",
    "blue": "0063a6",
    "orange": "f2883a",
    "emerald": "039b6a",
    "aqua": "00c1d9",
    "sill": "aaafb0",
    "seat": "044470",
    "arm": "1d354b",
    "fold": "a6b2b8",
    "black": "15191f",
    "linen": "d4d6cf",
    "carpet": "2e4153",
    "console": "404956",
    "grey": "677480",
    "off": "172534",
    "socket": "303742",
    "grip": "262a31",
    "cab": "b8bec2",
    "teal": "178abc",
    "belt": "47799e",
    "film": "1e293b",
    "lamp": "ffefb3",
    "spray": "074a89",
    "flare": "badbfa",
    "pilot": "333b46",
    "ice": "e9f8fe",
    "gasket": "1a2228",
    "amber": "ff940d",
    "tealgrey": "768d9a",
    "sun": "ffbf00",
    "fire": "a82021",
}


def rgb(hex_colour):
    return ImageColor.getrgb("#" + INK.get(hex_colour, hex_colour).lstrip("#"))


@cache
def font(size, bold=True):
    for name in (("arialbd.ttf" if bold else "arial.ttf"), ("DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf")):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            pass
    return ImageFont.load_default(size=size)


def label(draw, x, y, words, size, fill="white", bold=True, anchor="mm", limit=None):
    while limit and size > 5 and draw.textlength(words, font=font(size, bold)) > limit:
        size -= 1
    draw.text((x, y), words, font=font(size, bold), fill=fill, anchor=anchor)


def ramp(values, stops):
    """RGB colour through arbitrary stops. Broadcast over the input shape."""
    return np.stack(
        [np.interp(values, [row[0] for row in stops], [rgb(col)[i] for _, col in stops]) for i in range(3)], axis=-1
    ).astype(np.float32)


def bitmap(data):
    return Image.fromarray(np.clip(data + 0.5, 0, 255).astype(np.uint8))


def gradient(size, stops, horizontal=False):
    x, y = size
    v = np.linspace(0, 1, x if horizontal else y)
    data = ramp(v, stops)
    return bitmap(data[None, :, :] if horizontal else data[:, None, :]).resize(size)


class Atlas:
    """Allocate non-overlapping atlas regions with borders to suppress colour bleed."""

    def __init__(self, name, size=2048, alpha=False):
        self.name = name
        self.size = size
        self.image = Image.new("RGBA" if alpha else "RGB", (size, size))
        self.items = {}
        self.x = self.y = self.height = 0

    def put(self, key, im, solid=False):
        w, h = im.size
        assert key not in self.items
        if self.x + w + 4 > self.size:
            self.y += self.height
            self.x = self.height = 0
        x, y = self.x + 2, self.y + 2
        if y + h + 2 > self.size or w + 4 > self.size:
            raise ValueError(f"Out of space in {self.name} atlas allocating {key}")
        self.image.paste(im, (x, y))
        self.height = max(self.height, h + 4)
        self.x += w + 4
        a = self.size
        if solid:
            tile = Tile(self.name, (x + w / 2) / a, 1 - (y + h / 2) / a, 0, 0)
        else:
            tile = Tile(self.name, (x + 0.75) / a, 1 - (y + h - 0.75) / a, (w - 1.5) / a, (h - 1.5) / a)
        self.items[key] = tile
        return tile

    def save(self, folder: Path):
        self.image.save(folder / (self.name + ".png"), compress_level=8)

    def __getitem__(self, key):
        return self.items[key]


def colours():
    atlas = Atlas("detail")
    for key, colour in INK.items():
        atlas.put(key, Image.new("RGB", (12, 12), rgb(colour)), True)
    return atlas


def glass(folder):
    """Restrained tint seen from inside, sky and horizon reflections on the outside."""
    atlas = Atlas("glass", 1024, True)
    for key, alpha in [
        ("windscreen", 186),
        ("window", 116),
        ("cabside", 159),
        ("clear", 24),
        ("screen", 40),
        ("inside", 38),
    ]:
        x, y = np.meshgrid(np.linspace(0, 1, 320), np.linspace(0, 1, 300))
        wind = key == "windscreen"
        outside = key in ("window", "windscreen", "cabside")
        tone = ramp(
            y,
            [(0, "274563"), (0.18, "415e81"), (0.46, "2f4970"), (0.54, "233b66"), (0.73, "172e4e"), (1, "0b1934")]
            if wind
            else [
                (0, "2c4560"),
                (0.05, "6887a6"),
                (0.24, "536e8b"),
                (0.47, "395776"),
                (0.52, "1b3451"),
                (0.82, "172839"),
                (1, "273e50"),
            ],
        )
        if outside:
            tone += (6 * np.sin(12 * x + 1) + 13 * np.exp(-(((x - 0.18 * y - 0.22) / 0.04) ** 2)))[:, :, None]
            dist = np.minimum(np.minimum(x, 1 - x) * 1.55, np.minimum(y, 1 - y))
            opacity = alpha + 45 * np.exp(-dist * 25) + 12 * np.sin(y * 5)
            if wind:
                # Seen from the platform, the roller blind and its aluminium lower rail
                # are reflected in the laminated glass. The inside uses a separate UV.
                height = GLASS_HIGH - y * (GLASS_HIGH - GLASS_LOW)
                shade = (height > BLIND_RAIL) & (abs(x - 0.5) < 0.45)
                tone[shade] = ramp(x[shade], [(0, "506072"), (0.52, "70849a"), (1, "47596e")])
                opacity[shade] = 228
                rail = (height <= BLIND_RAIL) & (height > BLIND_BOTTOM) & (abs(x - 0.5) < 0.45)
                tone[rail] = rgb("d0d5d8")
                opacity[rail] = 236
                tone += (9 * np.exp(-np.square((x - 0.47 * y - 0.301) / 0.124)))[:, :, None]
        else:
            tone = ramp(y, [(0, "81a8bf"), (0.68, "315773"), (1, "59859c")])
            opacity = alpha + 4 * np.sin(y * 8)
        atlas.put(key, bitmap(np.dstack((tone, opacity))))
    atlas.save(folder)
    return atlas
