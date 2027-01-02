"""Build a VicTrains ZIP with the original speed-responsive sound profiles.

Requires NumPy, SoundFile and an ffmpeg executable with libvorbis.
Running tables and traction audio come from traction/. The finished cab
horns and model changes since Overhead live in the versioned Balance folder.
"""

import argparse
import hashlib
import io
import json
import subprocess
from collections import Counter
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import numpy as np
import soundfile as sf

from build_overhead import PACKS, encode, put
from traction import effects, motors
from traction.curves import FADE, FLEETS, STATES, at, layers, scalar
from traction.synthesis import RATE, rms
from xt2.stock import BASE as XT2_SOUND, ROOT as XT2_MODEL

BASE = PACKS / "MTR_VicTrains_RP-Overhead.zip"
OUTPUT = PACKS / "MTR_VicTrains_RP-Balance.zip"
BALANCE = OUTPUT.with_suffix("")
SOURCE_SHA = "0e054b35a2b659b38a0d7dbe8a9d5e06e763fa0cc542147fe57dc7dd0332a965"
PREFIX = "assets/mtr/"
REGISTRY = PREFIX + "mtr_custom_resources.json"
SOUNDS = PREFIX + "sounds.json"
FAMILIES = {
    "mtr_custom_train_melbourne_xtrapolis_": "xtrap100",
    "mtr_custom_train_melbourne_comeng_": "comeng",
    "mtr_custom_train_melbourne_siemens_": "siemens",
    "melbourne_hcmt_": "hcmt",
    "vline_vlocity_": "vlocity",
    XT2_MODEL + "_": "xt2",
}
CUES = ("dooropn", "doorcls", "start", "stop", "apply")
HORNS = {"low": 256, "high": 768}
WALKWAYS = {PREFIX + "melbourne_comeng/interaction_" + car + ".bbmodel" for car in ("motor", "trailer")}
# Preserve the cab seats and glazing added in ed6bb6da. Starting with the
# archived Overhead pack alone would revert them on every sound rebuild.
BALANCE_MODELS = WALKWAYS | {PREFIX + path for path in (
    "melbourne_comeng/saloon_motor.obj",
    "melbourne_hcmt/exterior_tc.obj",
    "melbourne_hcmt/glass.png",
    "melbourne_hcmt/saloon_tc.obj",
    "melbourne_siemens/saloon_motor.obj",
    "melbourne_xtrapolis/saloon_motor.obj",
    "vline_vlocity/cab.obj",
    "vline_vlocity/cab_reverse.obj",
)}


def samples(family, key):
    if key in ("dooropn", "doorcls"):
        return effects.door(family, key == "dooropn")
    if key in CUES:
        return effects.valve(family, key)
    if key in ("idle", "track", "wind", "shoe"):
        return effects.running(family, key)
    return motors.motor(family, key)


def quality(family, key):
    # Preserve every VLocity stream and the four HCMT loops that can
    # sound during an ordinary coast, including the original encoding.
    if family == "vlocity" or (family == "hcmt" and key in ("idle", "track", "wind", "gear")):
        return 5
    return 10


def vorbis(ffmpeg, pcm, quality=10):
    return subprocess.run([
        ffmpeg, "-hide_banner", "-loglevel", "error", "-f", "f32le", "-ar", str(RATE), "-ac", "1",
        "-i", "pipe:0", "-fflags", "+bitexact", "-flags:a", "+bitexact", "-map_metadata", "-1",
        "-c:a", "libvorbis", "-q:a", str(quality), "-f", "ogg", "pipe:1",
    ], input=np.asarray(pcm, dtype="<f4").tobytes(), stdout=subprocess.PIPE, check=True).stdout


def check_ogg(data, name, key, length=None):
    raw, rate = sf.read(io.BytesIO(data))
    if rate != RATE or raw.ndim != 1 or (length and len(raw) != length):
        raise ValueError((name, rate, raw.shape, length))
    if not 0.006 < rms(raw) < 0.22 or np.max(np.abs(raw)) > 0.965 or abs(raw.mean()) > 0.0005:
        raise ValueError((name, rms(raw), abs(raw).max(), raw.mean()))
    if key not in CUES and abs(raw[0] - raw[-1]) > max(0.006, np.quantile(abs(np.diff(raw)), 0.995)):
        raise ValueError((name, "loop boundary", raw[0], raw[-1]))


def audible_distance(family, key):
    """Linear attenuation radius in blocks. Keep running noise and non-motor cues local."""
    if key in CUES:
        return 32
    if key in ("track", "wind", "shoe"):
        return 40
    return 120 if family == "vlocity" else 80


def cfg(family, bank):
    lines = ["BveTs Vehicle Sound 3.01:utf-8", "[MTR]", "MotorNoiseDataType = 5", "MotorVolumeMultiply = 1",
             f"MotorBlendTime = {FADE[family]}", "MotorOutputAtCoast = 0.32", "DoorCloseSoundLength = 1",
             "RegenerationLimit = 0", "[Motor]"]
    if family == "hcmt":
        lines.insert(-1, f"HcmtCruiseMotor = {[x.key for x in bank].index('hold')}")
    lines += [f"{i} = {layer.key}.wav" for i, layer in enumerate(bank)]
    lines += ["[AudibleDistance]"]
    lines += [f"{i} = {audible_distance(family, layer.key)}" for i, layer in enumerate(bank)]
    lines += ["[Brake]", "BcReleaseHigh = start.wav", "BcReleaseFull = stop.wav", "[Brake Handle]",
              "Apply = apply.wav", "[Door]", "Open = dooropn.wav", "Close = doorcls.wav"]
    return ("\n".join(lines) + "\n").encode()


def table(bank, state, volume):
    rows = ["BveTs Motor Noise Table 0.01", "# km/h," + ",".join(x.key for x in bank)]
    curves = [(x.volume if volume else x.pitch)[STATES.index(state)] for x in bank]
    speeds = sorted({0, 160} | {s for c in curves for s, _ in scalar(c)})
    for s in speeds:
        values = [at(c, s) for c in curves]
        if not all((0 <= v <= 1 if volume else 0.5 <= v <= 2) for v in values):
            raise ValueError((state, s, values))
        rows.append(",".join(f"{v:.8g}" for v in [s, *values]))
    return ("\n".join(rows) + "\n").encode()


def assign(doc):
    counts = Counter()
    # These sample offsets belong to the exact OGGs copied by add_horns.
    masters = {car["id"]: car for car in json.loads((BALANCE / REGISTRY).read_bytes())["vehicles"]}
    # The six XT2 cars postdate Overhead. Keep their full definitions,
    # including the separate unpowered trailer sound table.
    doc["vehicles"] = [v for v in doc["vehicles"] if not v["id"].startswith(XT2_MODEL + "_")]
    doc["vehicles"].extend(v for name, v in masters.items() if name.startswith(XT2_MODEL + "_"))
    for car in doc["vehicles"]:
        for prefix, family in FAMILIES.items():
            if car["id"].startswith(prefix):
                if family != "xt2":
                    car["bveSoundBaseResource"] = "victrains_" + family
                if car["id"].endswith(("_cab_1", "_cab_2", "vlocity_front", "vlocity_rear")):
                    for tone in HORNS:
                        car[f"horn{tone.title()}SoundResource"] = f"mtr:victrains_{family}_horn_{tone}"
                        loop = f"horn{tone.title()}Loop"
                        car[loop] = masters[car["id"]][loop]
                if "legacySpeedSoundBaseResource" in car:
                    car.update(legacySpeedSoundBaseResource="", legacyDoorSoundBaseResource="", legacySpeedSoundCount=1)
                counts[family] += 1
                break
    if counts != dict(xtrap100=3, comeng=3, siemens=3, hcmt=7, vlocity=3, xt2=6):
        raise ValueError(counts)
    return encode(doc)


def add_horns(archive, events):
    for family in (*FLEETS, "xt2"):
        base = "victrains_" + family
        for tone, distance in HORNS.items():
            cue = "horn_" + tone
            event = base + "_" + cue
            path = f"{PREFIX}sounds/{base}/{cue}.ogg"
            sound = (BALANCE / path).read_bytes()
            check_ogg(sound, event, cue)
            if event in events:
                raise ValueError(f"Duplicate event {event}")
            events[event] = {"sounds": [{"name": f"mtr:{base}/{cue}", "attenuation_distance": distance}]}
            put(archive, path, sound)


def add_xt2(archive, events):
    """Carry forward the checked-in six-car model and drive from build_xt2.py."""
    for folder in (XT2_MODEL, "sounds/" + XT2_SOUND, "sounds/" + XT2_SOUND + "_tp"):
        for path in sorted((BALANCE / PREFIX / folder).iterdir()):
            if path.is_file() and not path.name.startswith("horn_"):
                content = path.read_bytes()
                if path.suffix == ".ogg":
                    check_ogg(content, path.name, path.stem)
                put(archive, path.relative_to(BALANCE).as_posix(), content)
    for name, value in json.loads((BALANCE / SOUNDS).read_bytes()).items():
        if name.startswith(XT2_SOUND + "_") and "_horn_" not in name:
            if name in events:
                raise ValueError(f"Duplicate event {name}")
            events[name] = value


def sound_cache(cache, ffmpeg):
    if not cache:
        return None
    fingerprint = hashlib.sha256(subprocess.check_output([ffmpeg, "-version"]))
    for path in [Path(__file__), *sorted(Path(__file__).with_name("traction").glob("*.py"))]:
        if path.name != "curves.py":
            fingerprint.update(path.read_bytes())
    folder = cache / fingerprint.hexdigest()[:16]
    folder.mkdir(exist_ok=True, parents=True)
    return folder


def vehicle_preload(archive):
    """Give the client an explicit work list without changing any car definitions."""
    vehicles = [car for car in json.loads(archive.read(REGISTRY))["vehicles"]
                if any(car["id"].startswith(prefix) for prefix in FAMILIES)]
    folders = {model["modelResource"].split(":")[1].split("/", 1)[0]
               for car in vehicles for model in car["models"]}
    textures = [info for info in archive.infolist() if info.filename.startswith(PREFIX)
                and info.filename.endswith(".png") and info.filename[len(PREFIX):].split("/")[0] in folders]
    # Start the largest decodes first so they overlap with processing the models.
    textures.sort(key=lambda info: (-info.file_size, info.filename))
    return encode({"vehicles": [v["id"] for v in vehicles],
                   "textures": ["mtr:" + t.filename[len(PREFIX):] for t in textures]})


def build(source, target, ffmpeg, cache=None):
    originals = [PACKS / f"MTR_VicTrains_RP{suffix}.zip" for suffix in ("", "-HCMT", "-Metro", "-Overhead", "-Junctions", "-Junctions-2", "-HCMT-Traction", "-Yard", "-Clarity")]
    if target.resolve() in [p.resolve() for p in [source, *originals]]:
        raise ValueError("Specify a new output ZIP")
    if hashlib.sha256(source.read_bytes()).hexdigest() != SOURCE_SHA:
        raise ValueError("Expected the Overhead edition of VicTrains (" + SOURCE_SHA + ")")
    target.parent.mkdir(exist_ok=True, parents=True)
    cache = sound_cache(cache, ffmpeg)
    with TemporaryDirectory(dir=target.parent) as temp:
        path = Path(temp) / target.name
        with ZipFile(source) as before, ZipFile(path, "w") as after:
            events = json.loads(before.read(SOUNDS))
            for name in before.namelist():
                if name == SOUNDS:
                    continue
                data = before.read(name)
                if name in ("pack.mcmeta", "readme.txt"):
                    data = (BALANCE / name).read_bytes()
                elif name == REGISTRY:
                    data = assign(json.loads(data))
                elif name in BALANCE_MODELS:
                    data = (BALANCE / name).read_bytes()
                put(after, name, data)
            for family in FLEETS:
                bank = layers(family)
                base = "victrains_" + family
                folder = PREFIX + "sounds/" + base + "/"
                put(after, folder + "sound.cfg", cfg(family, bank))
                for state in STATES:
                    for suffix in ("vol", "freq"):
                        put(after, folder + state + suffix + ".csv", table(bank, state, suffix == "vol"))
                for key in [x.key for x in bank] + list(CUES):
                    name = base + "_" + key
                    assert name not in events
                    radius = audible_distance(family, key)
                    events[name] = {"sounds": [{"name": f"mtr:{base}/{key}", "attenuation_distance": radius}]}
                    cached = cache / (name + ".ogg") if cache else None
                    if cached and cached.exists():
                        sound = cached.read_bytes()
                        check_ogg(sound, name, key)
                    else:
                        pcm = samples(family, key)
                        sound = vorbis(ffmpeg, pcm, quality(family, key))
                        check_ogg(sound, name, key, len(pcm))
                        if cached:
                            cached.write_bytes(sound)
                    put(after, folder + key + ".ogg", sound)
                print(f"{base}: {len(bank)} layers + {len(CUES)} one-shots", flush=True)
            add_horns(after, events)
            add_xt2(after, events)
            put(after, SOUNDS, encode(events))
            put(after, PREFIX + "vehicle_preload.json", vehicle_preload(after))
            put(after, "junctions-build.json", encode({"base": SOURCE_SHA, "profiles": FAMILIES, "sampleRate": RATE}))
        path.replace(target)
    print(target, hashlib.sha256(target.read_bytes()).hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=BASE)
    parser.add_argument("--output", dest="target", type=Path, default=OUTPUT)
    parser.add_argument("--cache", type=Path)
    parser.add_argument("--ffmpeg", default="ffmpeg")
    build(**vars(parser.parse_args()))
