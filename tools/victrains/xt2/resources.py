"""Registration, animated model groups, walkable areas and live screens."""

from uuid import NAMESPACE_URL, uuid5

from hcmt.mesh import LIFT
from metro.interaction import body_parts, data, part, rounded

from . import cab, nose, saloon
from .body import LED_Y
from .stock import BASE, DOOR, FLEET, FLOOR, GANGWAY, JOINT, ROOT, SEAT, STOCK, car_id

PREFIX = "mtr:" + ROOT + "/"


def definitions(folder, car):
    cubes = []
    groups = {}
    parts = []

    def uid(label):
        return str(uuid5(NAMESPACE_URL, f"victrains/{ROOT}/{car.code}/{label}"))

    def cube(group, key, a, b, **extra):
        element = uid(key)
        groups.setdefault(group, []).append(element)
        cubes.append(
            {
                "name": key,
                "uuid": element,
                "type": "cube",
                "box_uv": True,
                "from": rounded(a),
                "to": rounded(b),
                **extra,
            }
        )

    def floor(key, x, z0, z1, group="floors", centre=0):
        y = 16 * (FLOOR + LIFT)
        assert z0 < z1 and x > 0
        cube(group, key, (-16 * (centre + x), y, -16 * z1), (-16 * (centre - x), y, -16 * z0))

    def display(group, key, p, w, h, yaw=0, pitch=0):
        x, y, z = p
        u, v, t = -16 * x, 16 * (y + LIFT), -16 * z
        cube(
            group,
            key,
            (u - w / 2, v - h / 2, t),
            (u + w / 2, v + h / 2, t),
            origin=rounded((u, v, t)),
            rotation=rounded((pitch, yaw, 0)),
        )

    def register(group, mode, colour, text, options, **kwargs):
        parts.append(
            part(
                group,
                type="DISPLAY",
                displayType=mode,
                displayColor=colour,
                displayColorCjk=colour,
                displayDefaultText=text,
                displayOptions=["SINGLE_LINE", *options],
                **kwargs,
            )
        )

    # Player corners are 0.3 m either side of the centre. Keep consecutive
    # rectangles overlapping, including across the moving gangway seams.
    parts.extend((part("floors", type="FLOOR"), part("doorways", type="DOORWAY")))
    floor("aisle", 0.411, car.rear, car.salon)
    half = car.length / 2
    floor("rear gangway", GANGWAY / 2, -half, -half + 0.872)
    if not car.cab:
        floor("front gangway", GANGWAY / 2, half - 0.872, half)
    for i, (width, a, b) in enumerate(car.aisles):
        floor(f"open bay {i}", width, a, b)
    for i, z in enumerate(car.doors):
        floor(f"vestibule {i}", 1.356, z - 1.013, z + 1.013)
        for s in (-1, 1):
            floor(f"platform {i} side {s}", 0.3125, z - DOOR / 2, z + DOOR / 2, "doorways", 1.625 * s)
    if car.cab:
        floor("cab vestibule", 1.17, car.doors[-1] - 0.01, car.salon)
        floor("partition", 0.391, car.salon - 0.54, SEAT[1] + 0.14, "cab_floor")
        floor("driving compartment", 1.239, car.salon + 0.057, 10.666, "cab_floor")
        floor("driving position", 0.338, SEAT[1] - 0.345, 10.687, "cab_floor", SEAT[0])
        parts.append(part("cab_floor", type="FLOOR"))
        for name, mode, pos, w, h, colour, px, py in cab.displays():
            display(name, name, pos, w, h, 180)
            parts.append(
                part(
                    name,
                    stage="INTERIOR",
                    type="CAB_DISPLAY",
                    displayType=mode,
                    displayColor=colour,
                    displayColorCjk=colour,
                    displayOptions=["SINGLE_LINE"],
                    displayXPadding=px,
                    displayYPadding=py,
                )
            )
        pos, w, h, pitch = nose.sign()
        display("end_pid", "front destination", pos, w, h, pitch=pitch)
        register("end_pid", "DESTINATION", "FFB24C", "Not In Service", ["METRO_XTRAPOLIS_200"], condition="OUTER_CAR")
    for s in (-1, 1):
        display("side_pid", f"side destination {s}", (s * 1.506, LED_Y, car.side_pid), 18, 3, 90 * s)
    register("side_pid", "DESTINATION", "FFB24C", "Not In Service", ["METRO_XTRAPOLIS_200"])
    for kind, s, i, pos, w, h, yaw, pitch in saloon.screens(car):
        group = kind + ("_opposite" if s < 0 else "")
        if group not in groups:
            strip = kind == "strip"
            options = ["ROUTE_TERMINUS", "HCMT_TRIP"] if strip else ["HCMT_CEILING"]
            if s < 0:
                options.append("HCMT_OPPOSITE")
            register(
                group,
                "DESTINATION" if strip else "NEXT_STATION",
                "F3F9FF",
                "Welcome to Metro",
                [*options, "METRO_XTRAPOLIS_200"],
                displayXPadding=0.12,
                displayYPadding=0.05,
            )
        display(group, f"{group} {i}", pos, w, h, yaw, pitch)
    outliner = [
        {"name": key, "origin": [0, 0, 0], "uuid": uid("group/" + key), "children": ids} for key, ids in groups.items()
    ]
    data(
        folder,
        "interaction_" + car.code + ".bbmodel",
        {
            "meta": {"format_version": "4.10", "model_format": "modded_entity", "box_uv": True},
            "name": "xt2_" + car.code,
            "resolution": {"width": 16, "height": 16},
            "elements": cubes,
            "outliner": outliner,
        },
    )
    props = {
        "parts": parts,
        "modelYOffset": 0,
        "gangwayWidth": GANGWAY,
        "gangwayHeight": saloon.PASSAGE,
        "gangwayYOffset": round(FLOOR + LIFT, 6),
        "gangwayZOffset": JOINT + 0.005,
    }
    for area, tile in (("Side", "side"), ("Bottom", "floor"), ("Top", "ceiling")):
        props["gangwayInner" + area + "Resource"] = PREFIX + "gangway_" + tile + ".png"
    data(folder, "interaction_" + car.code + ".json", props)


def bellows(hood=False):
    # MTR articulates matching model indices between cars. The inner
    # passage is model 0, the wide skirt model 1 and the raised hood model
    # 2. Keep these slots in the same order on all six vehicles.
    width, bottom, top = (2.301, 3.324, 3.521) if hood else (2.734, 1.058, 3.328)
    fabric = PREFIX + "gangway_" + ("hood" if hood else "outer") + ".png"
    props = {
        "gangwayWidth": width,
        "gangwayHeight": round(top - bottom, 6),
        "gangwayYOffset": round(bottom + LIFT, 6),
        "gangwayZOffset": JOINT + 0.006,
        "gangwayOuterTopResource": fabric,
        "gangwayOuterSideResource": fabric,
    }
    if not hood:
        props["gangwayOuterBottomResource"] = PREFIX + "gangway_side.png"
    return props


def vehicle(folder, car, n, loops):
    flip = n == car.numbers[1]
    i = FLEET.index(n) + 1
    suffix = "cab_2" if i == 6 else "cab_1" if i == 1 else "trailer"
    # Keep the number and role legible even in the narrow Selected column.
    role = ("Front cab", "Pantograph", "Motor 1", "Motor 2", "Pantograph", "Rear cab")[i - 1]

    def model(file, props, bb=False):
        return {
            "modelResource": PREFIX + file + (".bbmodel" if bb else ".obj"),
            "textureResource": PREFIX + "detail.png",
            "modelPropertiesResource": PREFIX + props + ".json",
            "positionDefinitionsResource": PREFIX + ("reverse" if flip else "forward") + ".json",
            "flipTextureV": not bb,
        }

    body = body_parts(car, n, flip)
    body.update(bellows())
    for direction, name in car.links.items():
        end = 2 if (direction < 0) != flip else 1
        body["parts"].append(part(name, stage="EXTERIOR", condition=f"COUPLED_END_{end}"))
    if car.cab:
        end = "2" if flip else "1"
        body["parts"].extend(
            [
                part("recess", stage="EXTERIOR"),
                part("coupler_cover", stage="EXTERIOR", condition="FREE_END_" + end),
                part("coupler", stage="EXTERIOR", condition="COUPLED_END_" + end),
            ]
        )
        body["parts"].extend(
            [
                part("visor", stage="LIGHT", condition="LEADING_CAB"),
                part("sunblind", stage="LIGHT", condition="TRAILING_CAB"),
            ]
        )
    data(folder, "body_" + n + ".json", body)
    interior = part("saloon", "carriage_" + n, *(["cab"] if car.cab else []), stage="INTERIOR")
    saloon_parts = [interior, part("shell", stage="EXTERIOR"), part("illuminated", stage="LIGHT")]
    if car.cab:
        saloon_parts.append(part("door_status", stage="LIGHT", condition="DOORS_OPENED"))
    data(
        folder,
        "saloon_" + n + ".json",
        {
            **bellows(True),
            "modelYOffset": 0,
            "parts": saloon_parts,
        },
    )
    models = [
        model("interaction_" + car.code, "interaction_" + car.code, True),
        model("body_" + car.code, "body_" + n),
        model("saloon_" + car.code, "saloon_" + n),
    ]
    if car.cab:
        models.append(model("controls", "controls"))
    bogie = model("bogie_trailer" if car.pantograph else "bogie_motor", "bogie")
    bogies = car.pivots if flip else [-p for p in reversed(car.pivots)]
    vehicle = {
        "id": car_id(n),
        "name": f"XT2 {n} · {i}/6 {role}",
        "color": "209DDF",
        "transportMode": "TRAIN",
        "length": car.length,
        "width": 2 * STOCK.half_width,
        "bogie1Position": round(bogies[0], 6),
        "bogie2Position": round(bogies[1], 6),
        "couplingPadding1": 0,
        "couplingPadding2": 0,
        "description": (
            f"Melbourne X'Trapolis 2.0 (200) · Set 05 | {car.code.upper()} {n} · {car.seats} seats"
            " | 8105 8205 8305 8405 8505 8605"
        ),
        "wikipediaArticle": "X%27Trapolis_2.0",
        "tags": ["family:" + ROOT, "iso_3166:AU", "doors:3", "type:" + suffix],
        "models": models,
        "bogie1Models": [bogie],
        "bogie2Models": [bogie],
        "hasGangway1": i != 1,
        "hasGangway2": i != 6,
        "hasBarrier1": False,
        "hasBarrier2": False,
        "bveSoundBaseResource": BASE + ("_tp" if car.pantograph else ""),
    }
    if car.cab:
        for key, loop in loops.items():
            stem = "horn" + key.title()
            vehicle[stem + "SoundResource"] = f"mtr:{BASE}_horn_{key}"
            vehicle[stem + "Loop"] = loop
    return vehicle
