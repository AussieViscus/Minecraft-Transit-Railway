"""Adapt the user-supplied JoTrain VLocity to MTR's resource-pack geometry.

Run with Blender 4.5 in background mode and automatic scripts disabled:
  blender --background --disable-autoexec --python tools/convert_vlocity_model.py -- \
    --source "path/to/source/Vline Sketchfab.blend" --textures "path/to/textures" \
    --texture-python "path/to/python-with-Pillow"

The source archive is deliberately not redistributed. Original UVs, faceted
geometry and split normals are retained; no guessed replacement cab is used.
This converter exports body/doors/interior only. convert_vlocity_bogie.py owns
the standard-gauge running gear; vlocity_integration.py owns MTR bindings.
"""
from __future__ import annotations

import argparse
from collections import defaultdict
import json
from pathlib import Path
import subprocess
import sys

import bpy
from mathutils import Matrix, Vector

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(Path(__file__).resolve().parent))
ASSETS = ROOT / 'resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318/assets/mtr/vline_vlocity'
SY = SZ = 2.92 / (2 * 1.38668787479401)
Z_OFFSET = .0289342236
CAR = {
    'dmd': {'centre': (-12.4538049697876 + 11.1217832565308) / 2,
            'scale': 25.255 / (11.1217832565308 + 12.4538049697876), 'length': 25.255},
    'tm': {'centre': (-35.1411285400391 - 12.3531503677368) / 2,
           'scale': 24.710 / (35.1411285400391 - 12.3531503677368), 'length': 24.710},
}
CAR['dm'] = dict(CAR['dmd'])
TEXTURES = {
    'donor_exterior': 'exterior_BaseColor.png',
    'donor_exterior_middle': 'exterior_middle.png',
    'donor_interior': 'interior_BaseColor.png',
    'donor_interior_middle': 'interior_middle_BaseColor.png',
}


def author(point, car):
    return (-point[1] * SY, (point[2] + Z_OFFSET) * SZ,
            -(point[0] - CAR[car]['centre']) * CAR[car]['scale'])


def obj_point(point, car):
    x, y, z = author(point, car)
    return Vector((-x, y, -z))


class Writer:
    def __init__(self):
        self.groups = defaultdict(list)
        self.sources = defaultdict(int)
        self.skipped = 0
        self.repaired_normal_corners = 0

    def object(self, ob, car, group, material=None, filter_triangle=None,
               classify_triangle=None, reverse=False):
        depsgraph = bpy.context.evaluated_depsgraph_get()
        evaluated = ob.evaluated_get(depsgraph)
        mesh = evaluated.to_mesh(preserve_all_data_layers=True, depsgraph=depsgraph)
        mesh.calc_loop_triangles()
        if not mesh.uv_layers.active:
            raise ValueError(f'{ob.name}: missing UV map')
        uv_map = mesh.uv_layers.active.data
        transform = Matrix(((0, SY, 0), (0, 0, SZ), (CAR[car]['scale'], 0, 0)))
        normal_transform = transform.inverted().transposed() @ ob.matrix_world.to_3x3().inverted().transposed()
        for tri in mesh.loop_triangles:
            source = [ob.matrix_world @ mesh.vertices[mesh.loops[li].vertex_index].co for li in tri.loops]
            if filter_triangle and filter_triangle(source):
                continue
            points = [obj_point(p, car) for p in source]
            geometric = (points[1] - points[0]).cross(points[2] - points[0])
            if geometric.length < 1e-8:
                self.skipped += 1
                continue
            normals = [(normal_transform @ mesh.corner_normals[li].vector).normalized() for li in tri.loops]
            # The donor contains a handful of inverted custom normals on
            # tiny mirrored coupler details. Preserve all valid smoothing;
            # repair only corners facing against their actual triangle.
            geometric.normalize()
            for i, normal in enumerate(normals):
                if geometric.dot(normal) < 0:
                    normals[i] = geometric.copy()
                    self.repaired_normal_corners += 1
            uvs = [tuple(uv_map[li].uv) for li in tri.loops]
            actual_group = classify_triangle(source, tri.normal, ob) if classify_triangle else group
            actual_material = material or 'donor_' + mesh.materials[tri.material_index].name
            if reverse:
                points = [Vector((-p.x, p.y, -p.z)) for p in points]
                normals = [Vector((-n.x, n.y, -n.z)) for n in normals]
            self.groups[(actual_group, actual_material)].append((points, uvs, normals))
            self.sources[ob.get('original_name', ob.name)] += 1
        evaluated.to_mesh_clear()

    def save(self, path):
        lines = ['# Adapted from Joshua G (JoTrain), VLocity, Sketchfab Free Standard licence.',
                 '# MTR coordinates: metres; original UVs and smooth corner normals.', 'mtllib vlocity.mtl']
        # Index identical values globally: the source has many shared seat and
        # shell vertices. Keep separate UV/normal indices at material seams.
        values = [[], [], []]
        indexes = [{}, {}, {}]
        sections = []
        for (group, material), tris in self.groups.items():
            section = [f'g {group}', f'usemtl {material}']
            for points, uvs, normals in tris:
                face = []
                for corner in range(3):
                    ids = []
                    for kind, data in enumerate((points, uvs, normals)):
                        key = tuple(round(v, 9) for v in data[corner])
                        if key not in indexes[kind]:
                            indexes[kind][key] = len(values[kind]) + 1
                            values[kind].append(key)
                        ids.append(indexes[kind][key])
                    face.append('/'.join(str(v) for v in ids))
                section.append('f ' + ' '.join(face))
            sections.extend(section)
        for label, items in zip(('v', 'vt', 'vn'), values):
            lines.extend(label + ' ' + ' '.join(f'{v:.9f}' for v in item) for item in items)
        lines.extend(sections)
        path.write_text('\n'.join(lines) + '\n', encoding='utf-8')
        return {'file': path.name, 'vertices': len(values[0]),
                'triangles': sum(len(tris) for tris in self.groups.values()),
                'groups': {group: sum(len(t) for (g, _), t in self.groups.items() if g == group)
                           for group, _ in self.groups},
                'source_triangles': dict(self.sources), 'discarded_slivers': self.skipped,
                'repaired_inverted_normal_corners': self.repaired_normal_corners}


def make_textures(source, texture_python):
    subprocess.run([texture_python, str(Path(__file__).with_name('prepare_vlocity_textures.py')),
                    '--source', str(source), '--output', str(ASSETS)], check=True)
    lights = {'lamp_white': (1, .95, .82, 1), 'lamp_red': (.92, .008, .012, 1)}
    for name, color in lights.items():
        image = bpy.data.images.new(name, width=16, height=16, alpha=True)
        image.pixels = list(color) * 256
        image.filepath_raw = str(ASSETS / (name + '.png'))
        image.file_format = 'PNG'
        image.save()
    names = list(TEXTURES) + list(lights)
    lines = ['# Adapted VLocity materials; see VLOCITY_REFERENCES.md for attribution.']
    for name in names:
        lines += [f'newmtl {name}', 'Ka 1 1 1', 'Kd 1 1 1', 'd 1', 'illum 1', f'map_Kd {name}.png', '']
    (ASSETS / 'vlocity.mtl').write_text('\n'.join(lines), encoding='utf-8')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=ROOT.parent / 'vlocity-source/source/Vline Sketchfab.blend')
    parser.add_argument('--textures', type=Path, default=ROOT.parent / 'vlocity-source/textures')
    parser.add_argument('--texture-python', default='python', help='Python interpreter with Pillow installed')
    parser.add_argument('--source-layout', action='store_true', help='Inspection only: retain the donor seating layout')
    args = parser.parse_args(sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else [])
    bpy.ops.wm.open_mainfile(filepath=str(args.source.resolve()), load_ui=False, use_scripts=False)
    ASSETS.mkdir(parents=True, exist_ok=True)
    from vlocity_cab_conversion import skip_static_cab_triangle
    if not args.source_layout:
        from vlocity_seating import prepare_seating
    make_textures(args.textures, args.texture_python)
    report = {'basis': 'JoTrain supplied Blender model, adapted for MTR', 'width': 2.92,
              'floor': author((0, 0, 1.07816935), 'dmd')[1], 'source_scale_across_up': SY, 'cars': {}}
    for car in ('dmd', 'tm', 'dm'):
        seating = None if args.source_layout else prepare_seating(car)
        replacements = seating.replacements if seating else {}
        def get(name):
            return replacements.get(name, bpy.data.objects.get(name))
        exterior, saloon = Writer(), Writer()
        if car == 'tm':
            for name in ('exterior_middle', 'exterior.001'):
                exterior.object(get(name), car, 'shell')
            interior_names = ('interior.001', 'interior_middle', 'interior_middle_handles', 'chairs')
            light = 'interior_lights.001'
            suffix = '.001'
        else:
            for name in ('exterior', 'exterior_mirror'):
                exterior.object(get(name), car, 'shell')
            interior_names = ('interior', 'chair')
            for name, group, mat in [('light_forward', 'head_lights', 'lamp_white'), ('light_red', 'tail_lights', 'lamp_red')]:
                exterior.object(get(name), car, group, mat)
            light, suffix = 'interior_lights', ''
        exterior.object(get(light), car, 'interior_lights', 'lamp_white')
        for name in interior_names:
            saloon.object(get(name), car, 'saloon',
                          filter_triangle=skip_static_cab_triangle if name == 'interior' else None)
        for ob in seating.extras if seating else []:
            saloon.object(ob, car, 'saloon')
        door_centres = []
        for index, letter in enumerate(('a', 'b'), 1):
            sides = []
            for side in ('left', 'right'):
                ob = bpy.data.objects[f'door_{side}_{letter}{suffix}']
                ps = [ob.matrix_world @ v.co for v in ob.data.vertices]
                centre = Vector([(min(p[i] for p in ps) + max(p[i] for p in ps)) / 2 for i in range(3)])
                side_name = 'p' if centre.y < 0 else 'n'
                def classify(points, normal, obj, side_name=side_name, index=index, centre=centre):
                    world_normal = obj.matrix_world.to_3x3().inverted().transposed() @ normal
                    inner = world_normal.y * centre.y < -.01
                    return f'door_{"inside_" if inner else ""}x{side_name}_{index}'
                exterior.object(ob, car, '', classify_triangle=classify)
                if car == 'dm':
                    exterior.object(ob, car, '', classify_triangle=lambda p, n, o, c=classify: 'reverse_' + c(p, n, o), reverse=True)
                sides.append(author(centre, car))
            door_centres.append(sum(p[2] for p in sides) / 2)
        metadata = dict(CAR[car], doors=door_centres,
                        door_width=(8.033398 - 7.050854) * CAR[car]['scale'],
                        exterior=exterior.save(ASSETS / f'exterior_{car}.obj'),
                        saloon=saloon.save(ASSETS / f'saloon_{car}.obj'))
        if seating:
            metadata['seating'] = {'fixed': seating.fixed_seats, 'tip_up': seating.tip_up_seats,
                                   'notes': seating.notes}
        report['cars'][car] = metadata
        print(car, metadata['exterior']['triangles'], 'exterior triangles;', metadata['saloon']['triangles'], 'interior triangles')
    (ASSETS / 'geometry_manifest.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
    print('Converted body, doors and interiors:', ASSETS)


if __name__ == '__main__':
    main()
