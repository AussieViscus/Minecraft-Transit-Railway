#!/usr/bin/env python3
"""Report alpha sampled by delivered donor triangles, rather than unused atlas pixels."""
import argparse
import json
from collections import Counter
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT/'resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318/assets/mtr/vline_vlocity'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--require-cutout', action='store_true', help='Require delivered atlas alpha to contain only0/255')
    args = parser.parse_args()
    images = {}
    texture_report = {}
    for path in ASSETS.glob('*.mtl'):
        name = ''
        for line in path.read_text().splitlines():
            p = line.split()
            if not p:
                continue
            if p[0] == 'newmtl':
                name = p[1]
            elif p[0] == 'map_Kd' and name.startswith('donor_'):
                images[name] = Image.open(path.parent/p[1]).convert('RGBA').getchannel('A')
                histogram = images[name].histogram()
                values = [i for i, count in enumerate(histogram) if count]
                texture_report[p[1]] = {'alpha_values': values, 'transparent_pixels': histogram[0], 'opaque_pixels': histogram[255]}
                if args.require_cutout:
                    assert all(a in (0, 255) for a in values), (p[1], 'fractional alpha requires blending')
    report = {}
    # 45 barycentric samples per triangle include corners, edges and interior.
    weights = [(1/3, 1/3, 1/3)] + [(i/8, j/8, (8-i-j)/8) for i in range(9) for j in range(9-i)]
    for path in ASSETS.glob('*.obj'):
        vertices, uvs, counts, examples = [], [], Counter(), []
        centres, mostly, fully = Counter(), Counter(), Counter()
        group = material = ''
        minimum = 255
        for lineno, line in enumerate(path.read_text().splitlines(), 1):
            p = line.split()
            if not p:
                continue
            if p[0] == 'v':
                vertices.append(tuple(map(float, p[1:4])))
            elif p[0] == 'vt':
                uvs.append(tuple(map(float, p[1:3])))
            elif p[0] == 'g':
                group = p[1]
            elif p[0] == 'usemtl':
                material = p[1]
            elif p[0] == 'f' and material in images:
                refs = [tuple(int(i)-1 for i in token.split('/')) for token in p[1:]]
                uv = [uvs[r[1]] for r in refs]
                im = images[material]
                alpha = []
                for weights3 in weights:
                    u, v = (sum(w*t[axis] for w, t in zip(weights3, uv)) for axis in (0, 1))
                    # OBJ V points up; repeat is also used by the source TM atlas.
                    x = min(int((u % 1)*im.width), im.width-1)
                    y = min(int((1-v % 1)*im.height), im.height-1)
                    alpha.append(im.getpixel((x, y)))
                least = min(alpha)
                minimum = min(minimum, least)
                if least < 128:
                    counts[group+':'+material] += 1
                    if alpha[0] < 128:
                        centres[group+':'+material] += 1
                    if sum(a < 128 for a in alpha) > len(alpha)/2:
                        mostly[group+':'+material] += 1
                    if max(alpha) < 128:
                        fully[group+':'+material] += 1
                    if len(examples) < 20:
                        points = [vertices[r[0]] for r in refs]
                        examples.append({'line': lineno, 'group': group, 'material': material, 'min_alpha': least,
                                         'centre_alpha': alpha[0], 'max_alpha': max(alpha), 'low_samples': sum(a < 128 for a in alpha),
                                         'centre_obj': [sum(v[a] for v in points)/3 for a in (0, 1, 2)], 'uv': uv, 'vertices': points})
        if vertices:
            report[path.name] = {'sampled_min_alpha': minimum, 'triangles_below_128': dict(counts),
                                 'centre_below_128':dict(centres), 'majority_below_128':dict(mostly), 'fully_below_128':dict(fully),'examples': examples}
    output = ROOT/'artifacts/vlocity-alpha-audit.json'
    output.parent.mkdir(exist_ok=True)
    output.write_text(json.dumps(report, indent=2)+'\n')
    (ROOT/'artifacts/vlocity-texture-alpha.json').write_text(json.dumps(texture_report, indent=2)+'\n')
    for name, value in report.items():
        print(name, 'min_alpha', value['sampled_min_alpha'], 'affected', value['triangles_below_128'],
              'centre', value['centre_below_128'], 'majority', value['majority_below_128'], 'fully', value['fully_below_128'])
    print('Full report:', output)


if __name__ == '__main__':
    main()
