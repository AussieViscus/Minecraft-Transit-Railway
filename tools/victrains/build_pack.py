"""Rebuild the Victorian pack from the supplied VLocity source and a base pack.

Uses Blender for evaluated mesh conversion and ordinary Python for integration.
No source model is executed, and no global Blender preferences are changed.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import zipfile

BASE_REF = "8dfe5c42c54bee5f674b0bf7cefbc24f13b554c3"
PACK_PATH = "resourcepacksforgpt/MTR_VicTrains_RP.zip"


def extract(archive: Path, destination: Path) -> None:
    destination.mkdir(parents=True, exist_ok=True)
    root = destination.resolve()
    with zipfile.ZipFile(archive) as source:
        for entry in source.infolist():
            target = (root / entry.filename).resolve()
            if not target.is_relative_to(root):
                raise ValueError(f"Archive entry leaves extraction directory: {entry.filename}")
        source.extractall(root)


def set_static_hcmt_displays(pack: Path) -> None:
    for kind in ("tc", "dmp", "middle"):
        path = pack / "assets/mtr/melbourne_hcmt" / f"interaction_{kind}.json"
        properties = json.loads(path.read_text(encoding="utf-8"))
        for part in properties["parts"]:
            if part.get("displayType") == "DESTINATION" and part["names"] in (["cab_led"], ["side_led"]):
                part["displayOptions"] = ["SINGLE_LINE"]
        path.write_text(json.dumps(properties, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")


def package(directory: Path, output: Path) -> None:
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for path in sorted(directory.rglob("*")):
            if path.is_file():
                entry = zipfile.ZipInfo(path.relative_to(directory).as_posix(), (2026, 12, 7, 0, 0, 0))
                entry.compress_type = zipfile.ZIP_DEFLATED
                entry.external_attr = 0o100644 << 16
                archive.writestr(entry, path.read_bytes(), compresslevel=9)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True, help="Supplied australian-vline-vlocity-dmu-passenger-train.zip")
    parser.add_argument("--blender", type=Path, required=True, help="Blender 3.6 executable")
    parser.add_argument("--base", type=Path, help="Original Victorian pack ZIP; otherwise read the pinned Git revision")
    parser.add_argument("--work", type=Path, default=Path("build/victrains-rebuild"), help="New or empty work directory")
    parser.add_argument("--output", type=Path, default=Path("build/MTR_VicTrains_RP.zip"))
    args = parser.parse_args()
    repo = Path(__file__).resolve().parents[2]
    source = args.source.resolve(strict=True)
    blender = args.blender.resolve(strict=True)
    work = args.work.resolve()
    if work.exists() and any(work.iterdir()):
        parser.error("--work must be empty: use a fresh directory to avoid stale exported assets")
    work.mkdir(parents=True, exist_ok=True)
    base = work / "base.zip"
    base.write_bytes(args.base.resolve(strict=True).read_bytes() if args.base else subprocess.check_output(
        ["git", "show", f"{BASE_REF}:{PACK_PATH}"], cwd=repo))
    pack = work / "pack"
    extract(base, pack)
    set_static_hcmt_displays(pack)
    extract(source, work / "source")
    tools = Path(__file__).resolve().parent
    environment = dict(os.environ, PYTHONDONTWRITEBYTECODE="1")

    def python(script: str, *arguments: object) -> None:
        subprocess.run([sys.executable, "-B", str(tools / script), *map(str, arguments)], cwd=repo, env=environment, check=True)

    subprocess.run([str(blender), "--background", "--factory-startup", "--disable-autoexec", "--python-exit-code", "1", "--python", str(tools / "export_vlocity.py"), "--",
                    "--source", str(work / "source" / "source" / "Vline Sketchfab.blend"),
                    "--output", str(pack / "assets" / "mtr" / "vline_vlocity")], cwd=repo, env=environment, check=True)
    python("standardize_bogies.py", "--source", base, "--output", pack, "--report", work / "bogie-gauge.json")
    python("integrate_vlocity.py", "--pack", pack)
    provenance = {
        "baseCommit": BASE_REF if not args.base else None,
        "baseSha256": hashlib.sha256(base.read_bytes()).hexdigest(),
        "sourceArchive": source.name,
        "sourceSha256": hashlib.sha256(source.read_bytes()).hexdigest(),
        "sourceModel": "source/Vline Sketchfab.blend",
        "blender": "3.6",
        "gaugeReport": json.loads((work / "bogie-gauge.json").read_text(encoding="utf-8")),
    }
    (pack / "victrains-build.json").write_text(json.dumps(provenance, indent=2) + "\n", encoding="utf-8")
    python("validate_pack.py", "--pack", pack, "--base", base, "--repo", repo, "--report", work / "validation.json")
    package(pack, args.output.resolve())
    print(f"Built {args.output.resolve()}")


if __name__ == "__main__":
    main()
