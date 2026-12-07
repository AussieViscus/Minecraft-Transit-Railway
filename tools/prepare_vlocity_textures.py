"""Export donor atlases for MTR's cutout renderer without changing their RGB.

Requires Pillow. The source images remain unchanged. Alpha below 128 is glass
and becomes a true hole; the remainder becomes opaque. Fractional donor glass
alpha (typically 75/255) would otherwise survive Minecraft's cutout threshold
and write depth over signals. Original UVs and every RGB byte are preserved.
"""
import argparse
from pathlib import Path
import shutil

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
TEXTURES = {'donor_exterior': 'exterior_BaseColor.png',
            'donor_exterior_middle': 'exterior_middle.png',
            'donor_interior': 'interior_BaseColor.png',
            'donor_interior_middle': 'interior_middle_BaseColor.png'}


def prepare(source, destination):
    destination.mkdir(parents=True, exist_ok=True)
    for name, filename in TEXTURES.items():
        path = destination / (name + '.png')
        with Image.open(source / filename) as original:
            if 'A' in original.getbands():
                output = original.convert('RGBA')
                alpha = output.getchannel('A').point(lambda a: 0 if a < 128 else 255)
                output.putalpha(alpha)
                output.save(path, compress_level=9)
                with Image.open(path) as exported:
                    assert exported.convert('RGB').tobytes() == original.convert('RGB').tobytes()
                    assert all(not count or value in (0, 255)
                               for value, count in enumerate(exported.getchannel('A').histogram()))
            else:
                shutil.copyfile(source / filename, path)
        print('Prepared cutout atlas:', name)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, required=True)
    parser.add_argument('--output', type=Path, default=ROOT / 'resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318/assets/mtr/vline_vlocity')
    args = parser.parse_args()
    prepare(args.source, args.output)
