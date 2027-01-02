"""Build the Victorian PID cases, hangers and steel supports for both mod loaders.

Run with Python 3.10+ from anywhere in the checkout. Coordinates use sixteenths
of a block. The support's local -Z axis follows the top beam from the first post.
"""
import json
from pathlib import Path

MAIN = Path(__file__).resolve().parents[2] / "fabric/src/main"
ASSETS = MAIN / "resources/assets/mtr"
LOOT = MAIN / "loot_table_templates/mtr"
RECIPES = MAIN / "resources/data/mtr/recipes"
FACING = ("north", "east", "south", "west")
SURFACES = "north east south west up down"
CASE = {"particle": "minecraft:block/black_concrete", "body": "minecraft:block/black_concrete",
        "edge": "minecraft:block/gray_concrete", "glass": "mtr:block/black",
        "metal": "mtr:block/metal", "bolt": "minecraft:block/light_gray_concrete"}
SUPPORT = {"particle": "minecraft:block/gray_concrete", "body": CASE["body"], "atlas": "mtr:block/vr_overhead"}
# The same painted steel, galvanised fittings and grout as the overhead structures.
TILES = {"zinc": 0, "fastener": 1, "rim": 2, "plate": 3, "grout": 4, "graphite": 6, "steel": 10}
# Same order as BlockMetroPidMount.FEET. The last entry follows BlockVictorianPlatform.HEIGHT.
FOOTINGS = {"foot": 0, "foot_slab": -8, "foot_platform": (1.42878 - 2) * 16}
ITEM_TRANSFORMS = {
    "gui": {"rotation": [12, 202, 0], "scale": [0.96] * 3},
    "ground": {"scale": [0.5] * 3},
    "firstperson_righthand": {"rotation": [0, 165, 0], "scale": [0.55] * 3},
    "thirdperson_righthand": {"scale": [0.5] * 3},
}


def write(path, data):
    path.write_text(json.dumps(data, indent="\t") + "\n", encoding="utf8", newline="\n")


def model(name, textures, elements, display=None):
    """Keep individual cuboids on one line, like the other generated Victoria models."""
    lines = ['{', '\t"ambientocclusion": false,', '\t"textures": ' + json.dumps(textures) + ',']
    if display:
        lines.append('\t"display": ' + json.dumps(display) + ',')
    lines.append('\t"elements": [')
    lines.append(',\n'.join('\t\t' + json.dumps(element, separators=(',', ':')) for element in elements))
    lines.extend(['\t]', '}', ''])
    (ASSETS / "models" / (name + ".json")).write_text("\n".join(lines), encoding="utf8", newline="\n")


def box(start, end, material, faces=SURFACES, *, upright=False):
    assert all(-16 <= low < high <= 32 for low, high in zip(start, end)), (start, end)
    uv = [0, 0, 16, 16]
    if material in TILES:
        tile = TILES[material]
        u, v = tile % 4 * 4, tile // 4 * 4
        uv = [u + 0.08, v + 0.08, u + 3.92, v + 3.92]
        material = "atlas"
    result = {}
    for side in faces.split():
        result[side] = {"uv": uv, "texture": "#" + material}
        if upright and side in FACING:
            result[side]["rotation"] = 90
    return {"from": start, "to": end, "faces": result}


def rotated(variants, condition, name, yaw=0):
    for i, direction in enumerate(FACING):
        variants[f"facing={direction},{condition}"] = {"model": "mtr:block/" + name, "y": (90 * i + yaw) % 360}


def oriented(parts, name, **conditions):
    for i, direction in enumerate(FACING):
        parts.append({"when": {"facing": direction, **conditions}, "apply": {"model": "mtr:block/" + name, "y": 90 * i}})


def register(name, states):
    write(ASSETS / "blockstates" / (name + ".json"), states)
    write(LOOT / (name + ".json"), {
        "type": "minecraft:block", "pools": [{
            "rolls": 1, "entries": [{"type": "minecraft:item", "name": "mtr:" + name}],
            "conditions": [{"condition": "minecraft:survives_explosion"}],
        }],
    })


def display_case(name, compact, double, suspended, ceiling=False):
    top, bottom = (16, 0.5) if compact else (32, 5.5)
    if ceiling and not compact:
        top, bottom = top - 3, bottom - 3
    centre = (top - 0.5 + bottom) / 2
    front, back = (5, 11) if double or suspended else (10, 13)
    pieces = [
        box([-15, bottom, front + 0.25], [31, top - 0.5, back - 0.25], "body"),
        box([-14.8, bottom + 0.2, front], [30.8, top - 0.7, front + 0.25], "glass"),
        box([-14.75, bottom - 0.16, front + 0.55], [30.75, bottom + 0.02, back - 0.55], "edge"),
        box([-14.75, top - 0.5, front + 0.55], [30.75, top - 0.33, back - 0.55], "edge"),
    ]
    if double:
        pieces.append(box([-14.8, bottom + 0.2, back - 0.25], [30.8, top - 0.7, back], "glass"))
    if suspended:
        if not ceiling:
            # Hanger centres are 14 units either side of the display centre.
            for x in (-6, 22):
                pieces.append(box([x - 1.8, top - 0.48, 6.25], [x + 1.8, top, 9.75], "rim"))
        if not double:
            # Recessed service cover and ventilation slots on the unlit side.
            pieces.append(box([-10, centre - 4, 10.72], [26, centre + 4, 10.85], "steel"))
            for x in (-8, 17):
                for y in (-2, -1, 0, 1, 2):
                    pieces.append(box([x, centre + y, 10.85], [x + 7, centre + y + 0.4, 10.96], "body"))
            for x in (-9.6, 25.2):
                for y in (-3.5, 3.2):
                    pieces.append(box([x, centre + y, 10.85], [x + 0.32, centre + y + 0.32, 10.95], "fastener"))
    elif double:
        for x in (-16, 31):
            plate = x if x < 0 else x + 0.75
            pieces.extend([
                box([x, centre - 0.8, 7.2], [x + 1, centre + 0.8, 8.8], "metal"),
                box([plate, centre - 2, 6.5], [plate + 0.25, centre + 2, 9.5], "edge"),
            ])
        for x in (-6, 22):
            pieces.append(box([x - 0.75, top - 0.45, 7.25], [x + 0.75, top, 8.75], "metal"))
    else:
        pieces.extend([
            box([-6, centre - 1.5, 15.5], [22, centre + 1.5, 16], "edge"),
            box([-1, centre - 0.65, 12.75], [17, centre + 0.65, 15.5], "metal"),
        ])
        for x in (-1, 17):
            pieces.append(box([x - 0.6, centre - 2.5, 12.75], [x + 0.6, centre + 2.5, 14.5], "edge"))
    for x in (-14.55, 30.25):
        for y in (bottom + 0.5, top - 1.3):
            pieces.append(box([x, y, front - 0.05], [x + 0.3, y + 0.3, front], "bolt", "north"))
            if double:
                pieces.append(box([x, y, back], [x + 0.3, y + 0.3, back + 0.05], "bolt", "south"))
    textures = {**CASE, "atlas": SUPPORT["atlas"]} if suspended else CASE
    model("block/" + name, textures, pieces)


def display_item(name, compact, double):
    textures = {**CASE, "display": "minecraft:block/white_concrete", "text": "mtr:block/black",
                "line": "minecraft:block/yellow_concrete"}
    y = 5.6 if compact else 3.5
    z = 6 if double else 7
    icon = [box([0, y, z], [16, 16 - y, 16 - z], "body"),
            box([0.55, y + 0.5, z - 0.05], [15.45, 15.5 - y, z], "display", "north")]
    if double:
        icon.append(box([0.55, y + 0.5, 16 - z], [15.45, 15.5 - y, 16 - z + 0.05], "display", "south"))
        for x in (3, 12):
            icon.append(box([x, 16 - y, 7.6], [x + 0.65, 18 - y, 8.4], "metal"))
    else:
        icon.append(box([3, 7, 9], [13, 9, 10.5], "edge"))
    for i in range(2 if compact else 4):
        line = 14.1 - y - i * (1.6 if compact else 1.92)
        icon.extend([
            box([1, line, z - 0.1], [1.36, line + 0.98, z - 0.06], "line", "north"),
            box([2, line + 0.22, z - 0.1], [8 + i % 2 * 2, line + 0.76, z - 0.06], "text", "north"),
            box([12, line, z - 0.1], [14.8, line + 0.98, z - 0.06], "text", "north"),
        ])
    model("item/" + name, textures, icon, ITEM_TRANSFORMS)


def ceiling_clip(compact, x):
    # One wide central shoe with two hangers, or independent outer shoes.
    radius = 7 if x == 8 else 3.5
    pins = (4, 12) if x == 8 else (x,)
    top = 16 if compact else 32
    lip = top - (0.37 if compact else 0.55)
    pieces = [box([x - radius, lip, 4.5], [x + radius, top, 11.5], "steel", "north south east west down")]
    for bx in (x - radius + 0.65, x + radius - 0.65):
        for z in (5.23, 10.77):
            pieces.append(box([bx - 0.34, lip - 0.34, z - 0.34], [bx + 0.34, lip, z + 0.34], "fastener"))
    for pin in pins:
        if compact:
            # Fold over the top bezel. Both sides leave the illuminated glass clear.
            for front, back, outer in ((4.68, 5.28, 4.5), (10.72, 11.32, 11.5)):
                pieces.extend([
                    box([pin - 1.38, 14.48, front], [pin + 1.38, lip, back], "graphite"),
                    box([pin - 0.3, 14.76, min(front, outer)], [pin + 0.3, 15.34, max(back, outer)], "zinc"),
                ])
        else:
            pieces.extend([
                box([pin - 1.45, 30.94, 6.55], [pin + 1.45, lip, 9.45], "graphite"),
                box([pin - 0.79, 29.38, 7.21], [pin + 0.79, 30.94, 8.79], "rim", upright=True),
                box([pin - 1.05, 29.11, 6.95], [pin + 1.05, 29.58, 9.05], "body"),
                box([pin - 1.88, 28.64, 6.3], [pin + 1.88, 29.11, 9.7], "steel"),
            ])
    return pieces


def standard_pids():
    # A shoe over each existing stem on the horizontal displays, and small
    # angle brackets over the thin top edge of the two vertical displays.
    horizontal = [box([5.4, 15.5, 11], [10.6, 16, 15], "steel"),
                  box([7.1, 14.86, 12.1], [8.9, 15.5, 13.9], "graphite")]
    for x in (6.2, 9.8):
        horizontal.append(box([x - 0.34, 15.08, 12.66], [x + 0.34, 15.5, 13.34], "fastener"))
    vertical = []
    for x in (3, 13):
        vertical.extend([box([x - 1.6, 15.58, 1], [x + 1.6, 16, 4.5], "steel"),
                         box([x - 1.6, 15.02, 1], [x + 1.6, 15.58, 1.42], "graphite"),
                         box([x - 0.4, 15.17, 3.05], [x + 0.4, 15.58, 3.85], "fastener")])
    model("block/pids_ceiling_horizontal", SUPPORT, horizontal)
    model("block/pids_ceiling_vertical", SUPPORT, vertical)
    for name in ("pids_1", "pids_2", "pids_3", "pids_4", "pids_single_arrival_1"):
        parts = []
        if name in ("pids_4", "pids_single_arrival_1"):
            oriented(parts, "pids_4_bottom", half="lower")
            oriented(parts, "pids_4_top", half="upper")
            oriented(parts, "pids_ceiling_vertical", half="upper", bolted="true")
        else:
            oriented(parts, name)
            oriented(parts, "pids_ceiling_horizontal", bolted="true")
        write(ASSETS / "blockstates" / (name + ".json"), {"multipart": parts})


def displays():
    write(ASSETS / "models/block/metro_pid_part.json", {"textures": {"particle": CASE["particle"]}, "elements": []})
    for compact in (True, False):
        size = "metro_pid_" + ("short" if compact else "tall")
        clips = {"left": -6, "centre": 8, "right": 22}
        for position, x in clips.items():
            model("block/" + size + "_clip_" + position, SUPPORT, ceiling_clip(compact, x))
        for double in (True, False):
            suffix = "_double" if double else ""
            name = size + suffix
            display_case(name, compact, double, False)
            display_case(name + "_suspended", compact, double, True)
            display_case(name + "_ceiling", compact, double, True, True)
            display_item(name, compact, double)
            parts = [{"when": {"part": "0|2|3|4|5"}, "apply": {"model": "mtr:block/metro_pid_part"}}]
            oriented(parts, name, part="1", suspended="false", ceiling="none")
            oriented(parts, name + "_suspended", part="1", suspended="true", ceiling="none")
            oriented(parts, name + "_ceiling", part="1", ceiling="centre|left|right|pair")
            for clip in clips:
                oriented(parts, size + "_clip_" + clip, part="1", ceiling=clip if clip == "centre" else clip + "|pair")
            styles = ("limited", "legacy_limited") if compact else ("platform", "station", "legacy_platform")
            for style in styles:
                item = "metro_pid_" + style + suffix
                register(item, {"multipart": parts})
                parent = {"parent": "mtr:item/" + name}
                if style.startswith("legacy"):
                    parent["textures"] = {"display": "mtr:block/black", "text": "minecraft:block/white_concrete",
                                          "line": "minecraft:block/light_blue_concrete"}
                elif style == "station":
                    parent["textures"] = {"line": "minecraft:block/purple_concrete"}
                write(ASSETS / "models/item" / (item + ".json"), parent)


def mast(bottom=0, top=16):
    # Long faces continue through block boundaries without repeated end caps.
    return box([6.55, bottom, 6.55], [9.45, top, 9.45], "steel", "north east south west", upright=True)


def foot(y_offset):
    pieces = [
        box([4, 0, 4], [12, 0.38, 12], "grout"),
        box([4.35, 0.38, 4.35], [11.65, 1, 11.65], "rim"),
        box([5.95, 1, 5.95], [10.05, 1.5, 10.05], "body"),
        box([6.25, 1.5, 6.25], [9.75, 4.1, 9.75], "graphite", upright=True),
        box([6.13, 4.1, 6.13], [9.87, 4.48, 9.87], "rim"),
        mast(4.48),
    ]
    for x in (5.25, 10.75):
        for z in (5.25, 10.75):
            pieces.extend([
                box([x - 0.48, 1, z - 0.48], [x + 0.48, 1.15, z + 0.48], "plate"),
                box([x - 0.34, 1.15, z - 0.34], [x + 0.34, 1.65, z + 0.34], "fastener"),
                box([x - 0.18, 1.65, z - 0.18], [x + 0.18, 1.87, z + 0.18], "zinc"),
            ])
    # A small screwed cable access cover faces out from the post.
    pieces.extend([box([6.92, 6.8, 9.45], [9.08, 13.5, 9.6], "body"),
                   box([7.06, 7, 9.6], [8.94, 13.3, 9.7], "rim", upright=True)])
    for y in (7.25, 12.8):
        pieces.append(box([7.87, y, 9.7], [8.13, y + 0.26, 9.8], "fastener"))
    for piece in pieces:
        for point in (piece["from"], piece["to"]):
            if point[1] != 16:  # Hold the top of the post at the cell boundary.
                point[1] = round(point[1] + y_offset, 5)
    return pieces


def beam(end=16):
    return [
        box([6.65, 3.65, 0], [9.35, 6.35, end], "steel", "east west up down"),
        box([6.6, 6.08, 0], [9.4, 6.31, end], "rim", "east west"),
        box([6.73, 3.53, 0], [9.27, 3.65, end], "body", "east west down"),
    ]


def elbow():
    pieces = beam(11.6) + [
        mast(top=2.85),
        box([6.33, 2.6, 6.33], [9.67, 3.03, 9.67], "rim"),
        box([5.8, 3.03, 4.6], [10.2, 3.55, 10.65], "graphite"),
        box([6.55, 3.52, 11.6], [9.45, 6.45, 12], "rim"),
        box([6.75, 3.73, 12], [9.25, 6.25, 12.1], "body"),
    ]
    # Two short gussets join the mast to the underside of the arm.
    for x in (6.83, 8.77):
        brace = box([x, 1.41, 3.95], [x + 0.4, 2.09, 7.85], "graphite")
        brace["rotation"] = {"origin": [8, 1.75, 5.9], "axis": "x", "angle": 45}
        pieces.append(brace)
    for x in (6.08, 9.57):
        for z in (5.06, 9.7):
            pieces.append(box([x, 2.69, z], [x + 0.35, 3.03, z + 0.45], "fastener"))
    return pieces


def hanger(capped=False):
    # Rotating the second hanger 180 degrees places its centre at local z=10.
    pieces = beam(15.6 if capped else 16)
    if capped:
        pieces.append(box([6.55, 3.52, 15.6], [9.45, 6.45, 16], "rim"))
    pieces.extend([
        box([6.46, 3.26, 5.23], [9.54, 6.52, 6.77], "graphite"),
        box([6.37, 3.07, 4.95], [9.63, 3.51, 7.05], "rim"),
        box([7.12, 2.67, 5.12], [8.88, 3.07, 6.88], "body"),
        box([7.37, 0.71, 5.37], [8.63, 2.67, 6.63], "rim", upright=True),
        box([7.1, 0.46, 5.1], [8.9, 0.93, 6.9], "graphite"),
        box([6.52, 0, 4.81], [9.48, 0.46, 7.19], "steel"),
    ])
    for x in (6.32, 9.54):
        pieces.append(box([x, 4.62, 5.73], [x + 0.14, 5.16, 6.27], "fastener"))
    return pieces


def junction():
    # A continuous arm with gussets either side of the mast.
    pieces = beam() + [
        mast(top=2.85),
        box([6.33, 2.6, 6.33], [9.67, 3.03, 9.67], "rim"),
        box([5.8, 3.03, 4.6], [10.2, 3.55, 11.4], "graphite"),
    ]
    for x in (6.83, 8.77):
        for z, angle in ((5.9, 45), (10.1, -45)):
            brace = box([x, 1.41, z - 1.95], [x + 0.4, 2.09, z + 1.95], "graphite")
            brace["rotation"] = {"origin": [8, 1.75, z], "axis": "x", "angle": angle}
            pieces.append(brace)
    for x in (6.08, 9.57):
        for z in (5.06, 10.49):
            pieces.append(box([x, 2.69, z], [x + 0.35, 3.03, z + 0.45], "fastener"))
    return pieces


def wall_plate():
    # Flush backplate, four through bolts, welded collar and a pair of braces.
    pieces = beam(15.1) + [
        box([4, 0.05, 15.66], [12, 9.95, 16], "body", "north east west up down"),
        box([4.16, 0.21, 15.1], [11.84, 9.79, 15.66], "rim", upright=True),
        box([6.18, 3.18, 14.44], [9.82, 6.82, 15.1], "graphite"),
        box([6.41, 3.41, 14.1], [9.59, 6.59, 14.44], "steel"),
    ]
    for x in (5.3, 10.7):
        for y in (1.5, 8.5):
            pieces.extend([
                box([x - 0.6, y - 0.6, 14.91], [x + 0.6, y + 0.6, 15.1], "plate"),
                box([x - 0.43, y - 0.43, 14.46], [x + 0.43, y + 0.43, 14.91], "fastener"),
                box([x - 0.23, y - 0.23, 14.31], [x + 0.23, y + 0.23, 14.46], "zinc"),
            ])
    for x in (6.79, 8.76):
        brace = box([x, 1.81, 11.15], [x + 0.45, 2.49, 15.65], "graphite")
        brace["rotation"] = {"origin": [8, 2.15, 13.4], "axis": "x", "angle": 45}
        pieces.append(brace)
    return pieces


def mount_item(name, kind):
    # Enlarge the sections and highlights to keep each silhouette clear in inventory.
    y = 9.65 if kind == "wall_arm" else 13.55
    icon = [box([0.7, y, 7.25], [15.3, y + 1.4, 8.75], "rim"),
            box([0.72, y + 1.04, 7.2], [15.28, y + 1.39, 7.25], "fastener")]
    if kind == "wall_arm":
        icon.extend([box([0.38, 4.65, 5.2], [1.55, 13.05, 10.8], "plate"),
                     box([1.55, 9.21, 6.84], [2.25, 11.49, 9.16], "graphite")])
        brace = box([1.1, 7.42, 7.51], [6.6, 8.31, 8.49], "rim")
        brace["rotation"] = {"origin": [3.85, 7.85, 8], "axis": "z", "angle": 45}
        icon.append(brace)
    else:
        x = 8 if kind == "frame" else 2
        icon.extend([
            box([x - 1.38, 0.55, 6.62], [x + 1.38, 1.44, 9.38], "plate"),
            box([x - 0.69, 1.44, 7.31], [x + 0.69, 13.55, 8.69], "rim", upright=True),
            box([x - 0.68, 1.44, 7.24], [x - 0.35, 13.55, 7.31], "fastener"),
            box([x - 0.86, 12.63, 7.13], [x + 0.86, 13.55, 8.87], "graphite"),
        ])
    for x in ((1.86, 5.82, 10.18, 14.14) if kind == "frame" else (6.2, 12.7)):
        icon.extend([
            box([x - 0.39, y - 2.23, 7.61], [x + 0.39, y, 8.39], "fastener"),
            box([x - 0.9, y - 2.77, 7.16], [x + 0.9, y - 2.23, 8.84], "plate"),
        ])
    model("item/" + name, SUPPORT, icon, ITEM_TRANSFORMS)


def mounts():
    for name, height in FOOTINGS.items():
        model("block/metro_pid_" + name, SUPPORT, foot(height))
    for part, pieces in {
        "mast": [mast()], "elbow": elbow(), "beam": beam(), "junction": junction(),
        "hanger": hanger(), "tip": hanger(True), "wall_plate": wall_plate(),
    }.items():
        model("block/metro_pid_" + part, SUPPORT, pieces)
    post = ["foot", "mast", "mast", "mast", "elbow", "hanger", "beam"]
    old_frame = post + ["hanger", "elbow", "mast", "mast", "mast", "foot"]
    # Index = saved part number. Retain the original 0..12 for previously placed frames.
    island = old_frame + ["tip", "beam", "hanger", "junction", "hanger", "beam", "tip"]
    ingredients = {"I": "iron_ingot", "B": "iron_bars", "C": "gray_concrete"}
    for kind, parts, reversed_parts, pattern in (
        ("pole", post + ["tip"], (7,), ["III", "B  ", "C  "]),
        ("frame", island, (7, 8, 12, 15, 19), ["III", "IBI", " C "]),
        ("wall_arm", ["wall_plate", "hanger", "beam", "tip"], (3,), ["III", "B  "]),
    ):
        name = "metro_pid_" + kind
        variants = {}
        for i, part in enumerate(parts):
            yaw = 180 if i in reversed_parts else 0
            if part == "foot":
                for k, footing in enumerate(FOOTINGS):
                    rotated(variants, f"part={i},footing={k}", "metro_pid_" + footing, yaw)
            elif part == "mast":
                variants[f"part={i}"] = {"model": "mtr:block/metro_pid_mast"}
            else:
                rotated(variants, f"part={i}", "metro_pid_" + part, yaw)
        for i in range(len(parts), 20):
            variants[f"part={i}"] = {"model": "mtr:block/metro_pid_part"}
        register(name, {"variants": variants})
        mount_item(name, kind)
        write(RECIPES / (name + ".json"), {
            "type": "minecraft:crafting_shaped", "pattern": pattern,
            "key": {k: {"item": "minecraft:" + v} for k, v in ingredients.items() if k in "".join(pattern)},
            "result": {"item": "mtr:" + name},
        })


if __name__ == "__main__":
    displays()
    standard_pids()
    mounts()
