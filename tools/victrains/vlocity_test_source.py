"""Load the VLocity geometry fixture for the Blender checks."""
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import bpy


def open_model(source=None):
    if source is not None:
        bpy.ops.wm.open_mainfile(filepath=str(source.resolve()))
        return

    # Geometry checks only need the model, not the separate texture files.
    pack = Path(__file__).resolve().parents[2] / 'resourcepacksforgpt/australian-vline-vlocity-dmu-passenger-train.zip'
    with TemporaryDirectory() as work, ZipFile(pack) as archive:
        bpy.ops.wm.open_mainfile(filepath=archive.extract('source/Vline Sketchfab.blend', work))
