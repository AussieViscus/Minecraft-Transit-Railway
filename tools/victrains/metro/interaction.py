"""Emit the resource-pack definitions. Keep train IDs, car lengths, coupling
padding, sounds and pivot positions compatible with placed VicTrains consists."""

import json
from uuid import NAMESPACE_URL, uuid5

from hcmt.mesh import LIFT

from . import cab, nose, saloon, seats
from .body import door_group


def data(folder, name, obj):
    (folder / name).write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")


def rounded(values):
    return [round(n, 7) for n in values]


def elements(car):
    v = car.stock
    groups = {}
    cubes = []
    name = f"{v.key}_{car.code}"

    def unique(key):
        return str(uuid5(NAMESPACE_URL, f"victrains/metro/{name}/{key}"))

    def cube(group, key, a, b, **extra):
        uid = unique(key)
        groups.setdefault(group, []).append(uid)
        cubes.append(
            {"name": key, "uuid": uid, "type": "cube", "box_uv": True, "from": rounded(a), "to": rounded(b), **extra}
        )

    def floor(key, x0, x1, z0, z1, group="floors"):
        y = (v.floor + LIFT) * 16
        assert z0 < z1 and x0 < x1
        cube(group, key, (-16 * x1, y, -16 * z1), (-16 * x0, y, -16 * z0))

    def display(group, key, p, w, h, yaw=0, pitch=0):
        x, y, z = p
        a, b, d = -x * 16, (y + LIFT) * 16, -z * 16
        cube(
            group,
            key,
            (a - w / 2, b - h / 2, d),
            (a + w / 2, b + h / 2, d),
            origin=rounded((a, b, d)),
            rotation=rounded((pitch, yaw, 0)),
        )

    # MTR bounds the four corners of a 0.6 m player, not just its centre.
    # Leave room for the cantilevered handles of the X'Trapolis aisle seats.
    aisle = (-0.516, 0.112) if v.c else (-0.368, 0.368) if v.x else (-0.417, 0.417)
    floor("aisle", *aisle, car.rear, car.salon)
    for s in (-1, 1):
        if s == 1 and car.cab:
            continue
        z = car.length / 2
        floor(f"gangway {s}", -v.gangway / 2, v.gangway / 2, -z if s < 0 else z - 0.85, 0.85 - z if s < 0 else z)
    rows = seats.layout(car) if v.c else []
    for i, z in enumerate(car.doors):
        half = v.door_width / 2
        start, end = z - half - 0.084, z + half + 0.084
        if v.c and not (car.cab and i == len(car.doors) - 1):
            # The transverse Comeng seats face away from the doors. The clear
            # bays run to the seat backs, well beyond the actual door leaves.
            # The cab's folded seats have a separate, narrower accessible floor.
            start = max(row.z for row in rows if row.z < z and row.dz < 0) + 0.10
            end = min(row.z for row in rows if row.z > z and row.dz > 0) - 0.10
        floor(f"vestibule {i}", -1.356, 1.356, start, end)
        for s in (-1, 1):
            floor(
                f"platform {i} side {s}",
                min(s * 1.3125, s * 1.9375),
                max(s * 1.3125, s * 1.9375),
                z - half,
                z + half,
                "doorways",
            )
        if v.x:
            floor(f"longitudinal seats {i}", -0.783, 0.783, max(car.rear, z - 1.811), min(car.salon, z + 1.811))
    for i, (pos, w, h, yaw) in enumerate(saloon.screens(car)):
        display("saloon_pid", f"passenger information {i}", pos, w, h, yaw)
    if car.cab:
        floor("accessible space", -1.002, 1.002, saloon.spaces(v)[0][1], car.salon - 0.276)
        floor("cab threshold", -0.369, 0.369, car.salon - 0.56, v.seat_z + 0.102, "cab_floor")
        floor("driving compartment", -1.249, 1.249, car.salon + 0.09, v.desk_z - 0.316, "cab_floor")
        floor("driving position", v.cab_x - 0.326, v.cab_x + 0.326, v.seat_z - 0.147, v.desk_z - 0.219, "cab_floor")
        (x, y, z), w, h, pitch = nose.sign(v)
        display("end_pid", "cab destination", (x, y, z), w, h, pitch=pitch)
        display("cab_speed", "digital speed", *cab.speed_display(v), yaw=180)
    outliner = [
        {"name": key, "origin": [0, 0, 0], "uuid": unique("group/" + key), "children": ids}
        for key, ids in groups.items()
    ]
    return {
        "meta": {"format_version": "4.10", "model_format": "modded_entity", "box_uv": True},
        "name": name,
        "resolution": {"width": 16, "height": 16},
        "elements": cubes,
        "outliner": outliner,
    }


def part(*names, stage=None, pose="pose", **info):
    d = {"names": list(names), "positionDefinitions": [pose], **info}
    if stage:
        d["renderStage"] = stage
    return d


def definitions(folder, car):
    v = car.stock
    data(folder, "interaction_" + car.code + ".bbmodel", elements(car))
    parts = [part("floors", type="FLOOR"), part("doorways", type="DOORWAY")]
    if car.cab:
        parts.extend(
            [
                part("cab_floor", type="FLOOR"),
                part(
                    "cab_speed",
                    stage="INTERIOR",
                    type="CAB_DISPLAY",
                    displayType="SPEED_KMH",
                    displayColor="E5EECB" if not v.x else "DCE880",
                    displayColorCjk="E5EECB",
                    displayOptions=["SINGLE_LINE"],
                ),
            ]
        )
    for key, mode in (("saloon_pid", "NEXT_STATION"), ("end_pid", "DESTINATION")):
        if key == "end_pid" and not car.cab:
            continue
        colour = "F7F9FF" if v.s or (v.c and key == "saloon_pid") else "FFB24C"
        parts.append(
            part(
                key,
                type="DISPLAY",
                displayType=mode,
                displayColor=colour,
                displayColorCjk=colour,
                condition="OUTER_CAR" if key == "end_pid" else "NORMAL",
                displayDefaultText="Metro" if key == "end_pid" else "Welcome to Metro",
                displayOptions=["SINGLE_LINE", v.pid],
            )
        )
    props = {
        "parts": parts,
        "modelYOffset": 0,
        "gangwayWidth": v.gangway,
        "gangwayHeight": saloon.passage_height(v),
        "gangwayYOffset": round(v.floor + LIFT, 6),
        "gangwayZOffset": 0.307,
    }
    for key, filename in (("Side", "side"), ("Top", "ceiling"), ("Bottom", "floor")):
        for side in ("Inner", "Outer"):
            props["gangway" + side + key + "Resource"] = (
                f"mtr:melbourne_{v.key}/gangway_{filename if side == 'Inner' else 'outer'}.png"
            )
    data(folder, "interaction_" + car.code + ".json", props)


def positions(folder, places):
    for reverse in (False, True):
        flag = "positionsFlipped" if reverse else "positions"
        defs = [{"name": "pose", flag: [{}]}, {"name": "fixed", "positions": [{}]}]
        controls = []
        for key, (control, (x, y, z)) in places.items():
            coords = rounded(((-16 if reverse else 16) * x, -16 * (y + LIFT), -16 * z))
            defs.append({"name": key, flag: [dict(zip("xyz", coords))]})
            controls.append(part(key, stage="INTERIOR", pose=key, cabControl=control))
        data(folder, "reverse.json" if reverse else "forward.json", {"positionDefinitions": defs})
        if not reverse:
            data(folder, "controls.json", {"modelYOffset": 0, "parts": controls})
    data(folder, "bogie.json", {"modelYOffset": 0, "parts": [part("bogie", stage="EXTERIOR")]})


def body_parts(car, number, reverse):
    v = car.stock
    parts = [part("shell", "number_" + number, stage="EXTERIOR"), part("lining", stage="INTERIOR")]
    if car.cab:
        parts.append(part("head_lights", stage="ALWAYS_ON_LIGHT", condition="LEADING_CAB"))
        parts.append(part("tail_lights", stage="ALWAYS_ON_LIGHT", condition="TRAILING_CAB"))
    # The animation is in unflipped car space, including the doorway test.
    for prefix, stage in (("", "EXTERIOR"), ("in_", "INTERIOR"), ("glass_", "ALWAYS_ON_LIGHT")):
        for s in (-1, 1):
            for i in range(len(car.doors)):
                for d in (-1, 1):
                    group = ("reverse_" if reverse else "") + prefix + door_group(s, i, d)
                    sign = -1 if reverse else 1
                    parts.append(
                        part(
                            group,
                            pose="fixed",
                            stage=stage,
                            doorAnimationType="PLUG_FAST" if v.s else "STANDARD",
                            doorXMultiplier=sign * s * 2.27 if v.s else 0,
                            doorZMultiplier=round(-d * sign * (v.door_width / 2 + 0.008) * 16, 6),
                        )
                    )
    parts.append(part("glass", stage="ALWAYS_ON_LIGHT"))
    return {"parts": parts, "modelYOffset": 0}


def saloon_parts(car, number):
    return {
        "modelYOffset": 0,
        "parts": [
            part("saloon", "carriage_" + number, *(["cab"] if car.cab else []), stage="INTERIOR"),
            part("shell", stage="EXTERIOR"),
            part("illuminated", stage="LIGHT"),
            *([part("glass", stage="ALWAYS_ON_LIGHT")] if not car.stock.s else []),
        ],
    }


def register(folder, registry, car):
    v = car.stock
    path = f"mtr:melbourne_{v.key}/"
    for idx, number in enumerate(car.numbers):
        reverse = idx == 1
        ident = f"mtr_custom_train_melbourne_{v.key}_" + (
            ("back_cab_2" if reverse else "front_cab_1") if car.cab else "carriage_trailer"
        )
        vehicle = next(t for t in registry["vehicles"] if t["id"] == ident)
        assert (
            vehicle["length"] == car.length
            and vehicle["bogie1Position"] == -car.pivot
            and vehicle["bogie2Position"] == car.pivot
        )
        assert vehicle["hasGangway1"] == (reverse or not car.cab) and vehicle["hasGangway2"] == (not reverse)
        if v.x:
            vehicle["name"] = vehicle["name"].replace("X'Trapolis ", "X'Trapolis 100 ")
        vehicle["description"] = f"Metro Trains Melbourne | {v.name} {number} | {'Motor' if car.cab else 'Trailer'}"
        vehicle["width"] = v.half_width * 2
        vehicle["tags"] = [
            f"family:melbourne_{v.key}",
            "iso_3166:AU",
            f"doors:{len(car.doors)}",
            "type:" + ("trailer" if not car.cab else "cab_2" if reverse else "cab_1"),
        ]
        vehicle.pop("legacyRiderOffset", None)

        def model(file, props, bb=False, reverse=reverse):
            return {
                "modelResource": path + file + (".bbmodel" if bb else ".obj"),
                "textureResource": path + "detail.png",
                "modelPropertiesResource": path + props + ".json",
                "positionDefinitionsResource": path + ("reverse" if reverse else "forward") + ".json",
                "flipTextureV": not bb,
            }

        data(folder, "body_" + number.lower() + ".json", body_parts(car, number, reverse))
        data(folder, "saloon_" + number.lower() + ".json", saloon_parts(car, number))
        vehicle["models"] = [
            model("interaction_" + car.code, "interaction_" + car.code, True),
            model("body_" + car.code, "body_" + number.lower()),
            model("saloon_" + car.code, "saloon_" + number.lower()),
        ]
        if car.cab:
            vehicle["models"].append(model("controls", "controls"))
        for i in (1, 2):
            vehicle[f"bogie{i}Models"] = [model("bogie_" + car.code, "bogie")]
