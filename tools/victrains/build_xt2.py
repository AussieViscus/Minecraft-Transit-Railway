"""Regenerate the six-car X'Trapolis 2.0 in the editable Balance resource pack.

Run with Python 3.10+, Pillow, NumPy, SoundFile and FFmpeg with libvorbis.
Use --models-only for geometry work or --sounds-only when tuning the mix.
"""

import argparse
import hashlib
import json
import shutil
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

from build_overhead import PACKS, encode, put
from hcmt.mesh import LIFT, Mesh
from metro import interaction
from xt2 import audio, body, cab, nose, paint, plant, resources, running, saloon
from xt2.stock import CARS, FLEET, ROOT, car_id

BALANCE = PACKS / "MTR_VicTrains_RP-Balance"


def generate(folder):
    folder.mkdir(parents=True, exist_ok=True)
    c = paint.build(folder)
    paint.gangways(folder)
    used = set()

    def export(name, m, lift=LIFT):
        path = folder / (name + ".obj")
        m.write(path, "vehicle", lift)
        path.write_bytes(path.read_bytes().replace(b"# VicTrains HCMT", b"# VicTrains X'Trapolis 2.0", 1))
        used.update(key for (group, key), faces in m.faces.items() if faces)

    controls, poses = cab.controls(c)
    export("controls", controls, 0)
    interaction.positions(folder, poses)
    for powered in (True, False):
        export("bogie_motor" if powered else "bogie_trailer", running.bogie(c, powered))
    vehicles = {}
    for car in CARS:
        skin = Mesh()
        body.sides(skin, c, car)
        plant.build(skin, c, car)
        running.underbody(skin, c, car)
        if car.cab:
            nose.build(skin, c, car)
        export("body_" + car.code, skin)
        inside = Mesh()
        saloon.build(inside, c, car)
        if car.cab:
            cab.build(inside, c)
        export("saloon_" + car.code, inside)
        resources.definitions(folder, car)
        for n in car.numbers:
            vehicles[n] = resources.vehicle(folder, car, n, audio.LOOPS)
    for mat in used:
        if not (folder / (mat + ".png")).is_file():
            raise ValueError("Missing texture " + mat)
    (folder / "vehicle.mtl").write_text(
        "".join(f"newmtl {name}\nKa 1 1 1\nKd 1 1 1\nKs 0 0 0\nmap_Kd {name}.png\n\n" for name in sorted(used)),
        encoding="ascii",
        newline="\n",
    )
    return [vehicles[n] for n in FLEET]


def merge(assets, vehicles):
    registry = assets / "mtr_custom_resources.json"
    doc = json.loads(registry.read_bytes())
    ids = {car_id(n) for n in FLEET}
    doc["vehicles"] = [v for v in doc["vehicles"] if v["id"] not in ids] + vehicles
    registry.write_bytes(encode(doc))
    preload = assets / "vehicle_preload.json"
    queue = json.loads(preload.read_bytes())
    queue["vehicles"] = [v for v in queue["vehicles"] if v not in ids] + [v["id"] for v in vehicles]
    old = [path for path in queue["textures"] if not path.startswith(resources.PREFIX)]
    textures = old + [resources.PREFIX + file.name for file in (assets / ROOT).glob("*.png")]
    queue["textures"] = sorted(textures, key=lambda path: (-(assets / path[4:]).stat().st_size, path))
    preload.write_bytes(encode(queue))


def package(pack, target):
    if pack.resolve() in target.resolve().parents:
        raise ValueError("Write the archive outside the pack folder")
    target.parent.mkdir(exist_ok=True, parents=True)
    with TemporaryDirectory(dir=target.parent) as temporary:
        path = Path(temporary) / target.name
        with ZipFile(path, "w") as archive:
            for file in sorted(pack.rglob("*")):
                if file.is_file():
                    put(archive, file.relative_to(pack).as_posix(), file.read_bytes())
        with ZipFile(path) as archive:
            bad = archive.testzip()
            if bad:
                raise ValueError("Failed ZIP verification for " + bad)
        path.replace(target)
    print(target, hashlib.sha256(target.read_bytes()).hexdigest())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--models-only", action="store_true")
    group.add_argument("--sounds-only", action="store_true")
    parser.add_argument("--pack", type=Path, default=BALANCE)
    parser.add_argument("--ffmpeg", default="ffmpeg")
    parser.add_argument("--zip", type=Path)
    args = parser.parse_args()
    assets = args.pack / "assets/mtr"
    if not (assets / "mtr_custom_resources.json").is_file():
        parser.error("Expected an unpacked Balance resource pack")
    if not args.sounds_only:
        with TemporaryDirectory() as temp:
            folder = Path(temp) / ROOT
            vehicles = generate(folder)
            shutil.copytree(folder, assets / ROOT, dirs_exist_ok=True)
        merge(assets, vehicles)
    if not args.models_only:
        audio.build(assets, args.ffmpeg)
    if args.zip:
        package(args.pack, args.zip)


if __name__ == "__main__":
    main()
