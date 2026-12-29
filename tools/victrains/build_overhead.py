"""Opt in the two HCMT saloon screens. All train and collector meshes pass through unchanged."""

import argparse
import copy
import hashlib
import json
import uuid
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

PACKS = Path(__file__).resolve().parents[2] / "resourcepacksforgpt"
BASE = PACKS / "MTR_VicTrains_RP-Metro.zip"
OUTPUT = PACKS / "MTR_VicTrains_RP-Overhead.zip"
SOURCE_SHA = "f64c1adf702861e2187793411de60534d4430712815447958220da9517855a22"
PREFIX = "assets/mtr/melbourne_hcmt/"
SCREENS = {"side_lcd": "HCMT_TRIP", "saloon_station": "HCMT_CEILING"}


def resize(element, strip):
    """Use the full glass area, leaving a dark rim inside each original bezel."""
    x, y, z = element["origin"]
    if strip:
        width, height = 26, 3
    else:
        # Old text was below centre to leave room for the static 'Next' badge.
        # Raise along the 0.44 slope, clearing the insert as well as the fascia.
        width, height = 17, 5
        y = round(y + 0.0415 * 16, 6)
        z = round(z + (-1 if element["rotation"][1] == 0 else 1) * 0.0415 * 0.44 * 16, 6)
    element["origin"] = [x, y, z]
    for key, sign in (("from", -1), ("to", 1)):
        element[key] = [round(x + sign * width / 2, 6), round(y + sign * height / 2, 6), z]


def panels(model):
    elements = {element["uuid"]: element for element in model["elements"]}
    for group in list(model["outliner"]):
        if group["name"] not in SCREENS:
            continue
        opposite = copy.deepcopy(group)
        opposite["name"] += "_opposite"
        opposite["uuid"] = str(uuid.uuid5(uuid.UUID(group["uuid"]), "opposite"))
        opposite["children"] = []
        strip = group["name"] == "side_lcd"
        for key in list(group["children"]):
            element = elements[key]
            resize(element, strip)
            if element["rotation"][1] == (90 if strip else 180):
                group["children"].remove(key)
                opposite["children"].append(key)
        assert len(group["children"]) == len(opposite["children"]) == (2 if strip else 3)
        model["outliner"].append(opposite)


def properties(doc):
    for part in list(doc["parts"]):
        name = part["names"][0]
        if name in SCREENS:
            # Keep the legacy text source, so older versions can still show a
            # plain saloon destination and next station with this resource pack.
            part["displayOptions"].append(SCREENS[name])
            part["displayXPadding"] = 0.12
            part["displayYPadding"] = 0.05
            opposite = copy.deepcopy(part)
            opposite["names"] = [name + "_opposite"]
            opposite["displayOptions"].append("HCMT_OPPOSITE")
            doc["parts"].append(opposite)


def encode(doc):
    return (json.dumps(doc, indent=2, ensure_ascii=False) + "\n").encode("utf8")


def transform(name, content):
    if name == "pack.mcmeta":
        doc = json.loads(content)
        doc["pack"]["description"] = "MTR 4 • Victorian Trains\nOverhead • HCMT station trip displays"
        return encode(doc)
    if not name.startswith(PREFIX):
        return content
    filename = name[len(PREFIX) :]
    if filename == "interior.json":
        doc = json.loads(content)
        doc["parts"] = [part for part in doc["parts"] if not part["names"][0].startswith("pid_heading")]
    elif filename.startswith("interaction_") and filename.endswith(".bbmodel"):
        doc = json.loads(content)
        panels(doc)
    elif filename.startswith("interaction_") and filename.endswith(".json"):
        doc = json.loads(content)
        properties(doc)
    else:
        return content
    return encode(doc)


def put(archive, name, content):
    info = ZipInfo(name, (2026, 1, 1, 0, 0, 0))
    info.create_system = 3
    info.external_attr = 0o100644 << 16
    archive.writestr(info, content, compress_type=ZIP_DEFLATED, compresslevel=6)


def build(source, target):
    originals = [PACKS / f"MTR_VicTrains_RP{suffix}.zip" for suffix in ("", "-HCMT", "-Metro")]
    if target.resolve() in [path.resolve() for path in [source, *originals]]:
        raise ValueError("Specify a new output ZIP")
    if hashlib.sha256(source.read_bytes()).hexdigest() != SOURCE_SHA:
        raise ValueError("Expected the Metro edition of VicTrains (" + SOURCE_SHA + ")")
    target.parent.mkdir(exist_ok=True, parents=True)
    with TemporaryDirectory(dir=target.parent) as temp:
        path = Path(temp) / target.name
        with ZipFile(source) as before, ZipFile(path, "w") as after:
            for name in before.namelist():
                put(after, name, transform(name, before.read(name)))
            put(after, "overhead-build.json", encode({"base": SOURCE_SHA, "hcmt": SCREENS, "collectorY": 5.268263}))
        path.replace(target)
    print(target, hashlib.sha256(target.read_bytes()).hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=BASE)
    parser.add_argument("--output", type=Path, default=OUTPUT)
    args = parser.parse_args()
    build(args.source, args.output)
