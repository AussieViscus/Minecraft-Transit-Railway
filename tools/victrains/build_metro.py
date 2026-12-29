"""Build the suburban edition of VicTrains on top of the unmodified HCMT zip.

Run with Python 3.10+, Pillow and NumPy from any directory. Only the three
declared stock directories and their registry entries are rebuilt. No network,
3D editor or game installation is required to generate the archive.
"""

import argparse
import hashlib
import json
import tempfile
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from hcmt.mesh import LIFT, Mesh
from metro import body, cab, instruments, interaction, materials, nose, roof, running, saloon
from metro.stock import TRAINS, Car

ROOT = Path(__file__).resolve().parents[2]
PACKS = ROOT / "resourcepacksforgpt"
BASE = PACKS / "MTR_VicTrains_RP-HCMT.zip"
OUTPUT = PACKS / "MTR_VicTrains_RP-Metro.zip"
SOURCE_SHA = "c4b0769836f86eb7b805b9a664f386de8049afe296556f21b4b3f9d2ddf2fb3e"
REG = "assets/mtr/mtr_custom_resources.json"
PREFIXES = tuple(f"assets/mtr/melbourne_{t.key}/" for t in TRAINS)


def encoded(data):
    return (json.dumps(data, ensure_ascii=False, indent=2) + "\n").encode("utf-8")


def generate(v, folder, registry):
    print("\n" + v.name)
    folder.mkdir(parents=True)
    c = materials.base_materials(v, folder)
    mask = nose.paint(folder, v)
    instruments.art(folder, v, c)
    saloon.bellows(folder, v)
    used = set()

    def obj(name, m, lift=LIFT):
        path = folder / (name + ".obj")
        m.write(path, "vehicle", lift)
        original = path.read_bytes()
        path.write_bytes(original.replace(b"# VicTrains HCMT", b"# VicTrains " + v.name.encode("ascii"), 1))
        used.update(mat for (group, mat), faces in m.faces.items() if faces)

    controls, poses = cab.controls(c, v)
    obj("controls", controls, 0)
    interaction.positions(folder, poses)
    for has_cab in (True, False):
        car = Car(v, has_cab)
        skin = materials.body_sheet(folder, car)
        saloon.art(folder, car, c)
        exterior = Mesh()
        body.sides(exterior, c, car, skin)
        running.underbody(exterior, c, car)
        roof.plant(exterior, c, car)
        if car.cab:
            nose.cab_end(exterior, c, v, mask)
        obj("body_" + car.code, exterior)
        obj("bogie_" + car.code, running.bogie(c, car))
        interior = Mesh()
        saloon.build(interior, c, car)
        if car.cab:
            cab.build(interior, c, v)
        obj("saloon_" + car.code, interior)
        interaction.definitions(folder, car)
        interaction.register(folder, registry, car)
    for mat in used:
        if not (folder / (mat + ".png")).is_file():
            raise ValueError("Missing texture " + mat)
    (folder / "vehicle.mtl").write_text(
        "".join(
            "newmtl " + mat + "\nKa 1 1 1\nKd 1 1 1\nKs 0 0 0\nmap_Kd " + mat + ".png\n\n" for mat in sorted(used)
        ),
        encoding="ascii",
        newline="\n",
    )


def put(out, name, content):
    info = ZipInfo(name, (2026, 1, 1, 0, 0, 0))
    info.create_system = 3
    info.external_attr = 0o100644 << 16
    out.writestr(info, content, compress_type=ZIP_DEFLATED, compresslevel=6)


def build(source, target):
    if source.resolve() == target.resolve() or target.resolve() in (
        BASE.resolve(),
        (PACKS / "MTR_VicTrains_RP.zip").resolve(),
    ):
        raise ValueError("The new edition needs its own output file")
    sha = hashlib.sha256(source.read_bytes()).hexdigest()
    if sha != SOURCE_SHA:
        raise ValueError("Expected the HCMT edition of VicTrains (" + SOURCE_SHA + "), got " + sha)
    target.parent.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory(prefix="victrains-", dir=target.parent) as root, ZipFile(source) as original:
        path = Path(root)
        registry = json.loads(original.read(REG))
        header = json.loads(original.read("pack.mcmeta"))
        header["pack"]["description"] = "MTR 4 • Victorian Trains\nSiemens • Comeng • X'Trapolis 100"
        report = {
            "sourceSha256": sha,
            "generator": "tools/victrains/build_metro.py",
            "verticalOffset": LIFT,
            "treadBand": [running.HEEL, running.OUTER],
            "formations": {},
        }
        for v, prefix in zip(TRAINS, PREFIXES):
            generate(v, path / prefix, registry)
            report["formations"][v.key] = {
                "cars": list(v.fleet),
                "cabDisplay": v.pid,
                "wheelbase": v.wheelbase,
                "seats": [v.seats[0], v.seats[1], v.seats[0]],
                "lengths": [Car(v, k).length for k in (True, False, True)],
            }
        archive = path / "edition.zip"
        with ZipFile(archive, "w") as out:
            for name in original.namelist():
                if not name.startswith(PREFIXES) and name not in (REG, "pack.mcmeta"):
                    put(out, name, original.read(name))
            for file in sorted((path / "assets").rglob("*")):
                if file.is_file():
                    put(out, file.relative_to(path).as_posix(), file.read_bytes())
            put(out, REG, encoded(registry))
            put(out, "pack.mcmeta", encoded(header))
            put(out, "metro-build.json", encoded(report))
        with ZipFile(archive) as out:
            failure = out.testzip()
            if failure:
                raise ValueError("Failed CRC for " + failure)
        archive.replace(target)
    print(f"\n{target} ({target.stat().st_size:,} bytes)\nSHA256 {hashlib.sha256(target.read_bytes()).hexdigest()}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=BASE)
    parser.add_argument("--output", type=Path, default=OUTPUT)
    args = parser.parse_args()
    build(args.source, args.output)
