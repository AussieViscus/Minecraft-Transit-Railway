"""Build the HCMT edition from the unmodified VicTrains ZIP. See README.md."""

import argparse
import json
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from hcmt import art, cab, exterior, interior, livery, prints, roof, seats
from hcmt.mesh import LIFT, lift_only

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "resourcepacksforgpt/MTR_VicTrains_RP.zip"
PACK = ROOT / "resourcepacksforgpt/MTR_VicTrains_RP-HCMT.zip"
PREFIX = "assets/mtr/melbourne_hcmt/"
CARS = {"9001": "tc", "9101": "dmp", "9201": "mp", "9301": "dt", "9701": "mp", "9801": "dmp", "9901": "tc"}


def data(path):
    return json.loads(path.read_bytes())


def save(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")


def interactions(folder):
    lift = LIFT * 16
    for path in folder.glob("interaction_*.json"):
        properties = data(path)
        properties["gangwayYOffset"] = round(1.17 + LIFT, 6)
        for part in properties["parts"]:
            if "cab_led" in part["names"]:
                part["displayOptions"].append("ALTERNATE_ROUTE_TEXT")
            elif {"side_led", "side_lcd"}.intersection(part["names"]):
                part["displayOptions"].append("ROUTE_TERMINUS")
        save(path, properties)
    for path in folder.glob("interaction_*.bbmodel"):
        doc = data(path)
        for el in doc["elements"]:
            if el["name"] == "cab destination":
                # Match the sloping face and avoid coplanarity with the dark insert.
                cy, cz = cab.BOARD_Y * 16, -(cab.BOARD_Z + 0.027) * 16
                el.update(origin=[0, cy, cz], to=[13, cy + 2, cz], rotation=[cab.BOARD_PITCH, 0, 0])
                el["from"] = [-13, cy - 2, cz]
            for prop in ("from", "to", "origin"):
                if prop in el:
                    el[prop][1] = round(el[prop][1] + lift, 6)
        save(path, doc)
    for name in ("forward", "reverse"):
        path = folder / (name + ".json")
        doc = data(path)
        for part in doc["positionDefinitions"]:
            if part["name"] in ("emergency_button", "power_brake_lever"):
                for p in part.get("positions", []) + part.get("positionsFlipped", []):
                    p["y"] = round(p["y"] - lift, 6)
        save(path, doc)


def append_materials(folder, library, names):
    path = folder / (library + ".mtl")
    text = path.read_text()
    for name in names:
        if f"newmtl {name}\n" not in text:
            text += f"\nnewmtl {name}\nKa 1 1 1\nKd 1 1 1\nKs 0 0 0\nmap_Kd {name}.png\n"
    path.write_text(text, encoding="utf-8", newline="\n")


def detail_atlas():
    c = art.colours()
    livery.signage(c)
    roof.textures(c)
    cab.matrix_tile(c)
    seats.upholstery(c)
    return c


def models(folder):
    c = detail_atlas()
    glass = art.glass(folder)
    signs = prints.signs()
    cab.mask_texture(folder)
    for path in folder.glob("bogie_*.obj"):
        lift_only(path)
    exterior.models(folder, c, glass, CARS, signs)
    interior.models(folder, c, glass, signs)
    interactions(folder)
    c.save(folder)
    signs.save(folder)
    append_materials(folder, "gear", ("detail",))
    append_materials(folder, "exterior", ("glass", "detail", "signs"))
    append_materials(folder, "saloon", ("glass", "detail", "signs", "saloon_floor_dt", "cab_desk"))


def export(src, folder, target, source_hash):
    target.parent.mkdir(parents=True, exist_ok=True)
    stage = target.with_name(target.name + ".partial")
    with ZipFile(stage, "w") as result:

        def put(name, contents):
            info = ZipInfo(name, (2026, 12, 28, 0, 0, 0))
            info.external_attr = 0o100644 << 16
            result.writestr(info, contents, ZIP_DEFLATED, 7)

        for name in src.namelist():
            if name.startswith(PREFIX):
                continue
            contents = src.read(name)
            if name == "pack.mcmeta":
                doc = json.loads(contents)
                doc["pack"]["description"] = "MTR 4 • Victorian Trains\nHCMT • Metro Tunnel edition"
                contents = json.dumps(doc, ensure_ascii=False).encode()
            put(name, contents)
        for path in sorted(folder.iterdir()):
            if path.is_file():
                put(PREFIX + path.name, path.read_bytes())
        put(
            "hcmt-build.json",
            json.dumps(
                {
                    "sourceSha256": source_hash,
                    "generator": "tools/victrains/build_hcmt.py",
                    "formation": list(CARS),
                    "verticalOffset": LIFT,
                    "wheelSpacingChanged": False,
                    "cabDisplay": "DESTINATION + ALTERNATE_ROUTE_TEXT",
                    "sideDisplay": "DESTINATION + ROUTE_TERMINUS",
                },
                indent=2,
            ).encode(),
        )
    with ZipFile(stage) as result:
        if result.testzip() is not None:
            raise ValueError("Archive CRC check failed")
    stage.replace(target)
    print(f"{target} | SHA256 {sha256(target.read_bytes()).hexdigest()}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=BASE)
    parser.add_argument("--output", type=Path, default=PACK)
    parser.add_argument("--work", type=Path, default=ROOT / "build/hcmt/pack")
    parser.add_argument("--preview", action="store_true", help="Build the model tree only")
    args = parser.parse_args()
    if args.output.resolve() in {BASE.resolve(), args.source.resolve()}:
        parser.error("The output must differ from the original resource pack.")
    args.work.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.source) as src, TemporaryDirectory(dir=args.work) as scratch:
        if "hcmt-build.json" in src.namelist():
            parser.error("Use the original resource pack as the source.")
        # A fresh tree prevents files left by previous previews being packaged.
        folder = args.work / PREFIX if args.preview else Path(scratch)
        folder.mkdir(parents=True, exist_ok=True)
        for name in src.namelist():
            if name.startswith(PREFIX) and not name.endswith("/"):
                if Path(name).parent.as_posix() != PREFIX.rstrip("/"):
                    raise ValueError(f"Unexpected HCMT layout: {name}")
                (folder / Path(name).name).write_bytes(src.read(name))
        models(folder)
        if not args.preview:
            export(src, folder, args.output, sha256(args.source.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
