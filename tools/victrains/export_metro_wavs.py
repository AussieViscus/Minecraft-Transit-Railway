"""Export the four metro fleets as mono 48 kHz, 24-bit WAVs before Vorbis encoding."""

import argparse
import hashlib
import io
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import numpy as np
import soundfile as sf

from build_overhead import put
from build_sounds import CUES, OUTPUT, PREFIX, RATE, layers, quality, samples

FOLDERS = {"hcmt": "HCMT", "siemens": "Siemens", "comeng": "Comeng", "xtrap100": "XTrapolis-100"}


def source_wav(pcm):
    if pcm.ndim != 1 or not np.isfinite(pcm).all() or abs(pcm).max() >= 1:
        raise ValueError("Expected finite, unclipped mono audio")
    wave = io.BytesIO()
    sf.write(wave, pcm, RATE, format="WAV", subtype="PCM_24")
    return wave.getvalue()


def export(pack, target):
    """Compare every master with its corresponding in-game stream before publishing."""
    if target.exists() or target.suffix.lower() != ".zip":
        raise ValueError("Choose a new WAV archive with a .zip extension")
    target.parent.mkdir(exist_ok=True, parents=True)
    with TemporaryDirectory(dir=target.parent) as temp:
        path = Path(temp) / target.name
        with ZipFile(pack) as game, ZipFile(path, "w") as archive:
            for family, folder in FOLDERS.items():
                keys = [item.key for item in layers(family)] + list(CUES)
                for key in keys:
                    field = f"{PREFIX}sounds/victrains_{family}/{key}.ogg"
                    decoded, rate = sf.read(io.BytesIO(game.read(field)))
                    pcm = samples(family, key)
                    limit = .04 if quality(family, key) == 10 else .20
                    if (rate != RATE or decoded.shape != pcm.shape or
                            np.linalg.norm(decoded - pcm) >= limit * np.linalg.norm(pcm)):
                        raise ValueError(f"Source does not match {field} in {pack}")
                    put(archive, f"{folder}/{key}.wav", source_wav(pcm))
                print(folder, len(keys), "files", flush=True)
        path.rename(target)
    print(target, hashlib.sha256(target.read_bytes()).hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, default=OUTPUT)
    parser.add_argument("target", type=Path)
    export(**vars(parser.parse_args()))
