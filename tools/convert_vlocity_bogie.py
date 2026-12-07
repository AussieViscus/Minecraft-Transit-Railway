"""Export the licensed donor bogie with its UVs and split smooth normals.

blender --background --python tools/convert_vlocity_bogie.py -- \
    --source "path/to/Vline Sketchfab.blend"

Only bogie.obj and an inspection report under artifacts/ are written. The atlas
and its donor_exterior material are supplied by the main carriage converter.
Wheel tread gauge, wheelbase and running diameter are independent dimensions:
stretching the frame to 2.6 m must not stretch the wheels into ellipses.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
import sys

import bpy
from mathutils import Matrix, Vector

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_SOURCE = ROOT.parent/'vlocity-source/source/Vline Sketchfab.blend'
DEFAULT_OUTPUT = ROOT/'resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318/assets/mtr/vline_vlocity/bogie.obj'
TARGET_HALF_GAUGE = .7516915
TARGET_WHEELBASE = 2.6
TARGET_TREAD_RADIUS = .47


def bounds(points):
    return [[min(p[i] for p in points) for i in range(3)],
            [max(p[i] for p in points) for i in range(3)]]


def inspect_wheel(obj):
    points = [obj.matrix_world@v.co for v in obj.data.vertices]
    lo, hi = bounds(points)
    centre_x, centre_z = (lo[0]+hi[0])/2, (lo[2]+hi[2])/2
    flange_radius = (hi[2]-lo[2])/2
    # The donor has distinct 0.40834 m tread and 0.44918 m flange rings.
    # Select the running rings, excluding the deeper inboard flange and hub.
    tread = [p for p in points if .88*flange_radius < math.hypot(p.x-centre_x, p.z-centre_z) < .95*flange_radius]
    assert len(tread) == 64, f'{obj.name}: expected two 16-sided tread rings per wheel'
    left = [p for p in tread if p.y < 0]
    right = [p for p in tread if p.y > 0]
    tread_left = (min(p.y for p in left)+max(p.y for p in left))/2
    tread_right = (min(p.y for p in right)+max(p.y for p in right))/2
    tread_radius = (max(p.z for p in tread)-min(p.z for p in tread))/2
    return dict(name=obj.name, centre_x=centre_x, centre_z=centre_z,
                centre_y=(tread_left+tread_right)/2, tread_radius=tread_radius,
                half_gauge=(tread_right-tread_left)/2, flange_radius=flange_radius,
                tread_vertices=[list(p) for p in tread], bounds=[lo, hi])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=DEFAULT_SOURCE)
    parser.add_argument('--output', type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument('--inspect-only', action='store_true')
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    if not args.source.is_absolute(): args.source = (ROOT/args.source).resolve()
    if not args.output.is_absolute(): args.output = (ROOT/args.output).resolve()
    bpy.ops.wm.open_mainfile(filepath=str(args.source.resolve()), load_ui=False, use_scripts=False)
    frame = bpy.data.objects['bogies']
    wheels = [bpy.data.objects[n] for n in ('wheel01', 'wheel02')]
    assert all(w.parent == frame for w in wheels), 'Unexpected donor bogie hierarchy'
    measured = [inspect_wheel(w) for w in wheels]
    centre_x = sum(m['centre_x'] for m in measured)/2
    centre_z = sum(m['centre_z'] for m in measured)/2
    centre_y = sum(m['centre_y'] for m in measured)/2
    source_wheelbase = measured[1]['centre_x']-measured[0]['centre_x']
    long_scale = TARGET_WHEELBASE/source_wheelbase
    half_gauge = sum(m['half_gauge'] for m in measured)/2
    radius = sum(m['tread_radius'] for m in measured)/2
    lateral_scale = TARGET_HALF_GAUGE/half_gauge
    radial_scale = TARGET_TREAD_RADIUS/radius
    report = dict(source=str(args.source.resolve()), source_objects=['bogies', 'wheel01', 'wheel02'],
                  material='donor_exterior', source_wheelbase=source_wheelbase,
                  source_tread_radius=radius, source_half_gauge=half_gauge,
                  source_centre=[centre_x, centre_y, centre_z],
                  frame_longitudinal_scale=long_scale, lateral_scale=lateral_scale,
                  radial_scale=radial_scale, target_wheelbase=TARGET_WHEELBASE,
                  target_tread_diameter=2*TARGET_TREAD_RADIUS,
                  target_tread_centres=[-TARGET_HALF_GAUGE, TARGET_HALF_GAUGE], wheels=[])
    if args.inspect_only:
        print(json.dumps(report, indent=2))
        return
    depsgraph = bpy.context.evaluated_depsgraph_get()
    lines = ['# VLocity donor bogie; original UVs and split normals retained.',
             '# Metres: X across, Y above rail, Z along vehicle; MTR OBJ convention.',
             'mtllib vlocity.mtl', 'g bogie', 'usemtl donor_exterior']
    index = 1
    output_points = []
    minimum_normal_dot = 1.0
    skipped = 0
    for obj in [frame]+wheels:
        wheel = next((m for m in measured if m['name'] == obj.name), None)
        # Wheels use uniform scaling in their X/Z radial plane, while their
        # centres are repositioned to +/-1.3 m to preserve circular profiles.
        sx = radial_scale if wheel else long_scale
        cy = wheel['centre_y'] if wheel else centre_y
        cx = wheel['centre_x'] if wheel else centre_x
        target_z = (cx-centre_x)*long_scale if wheel else 0
        transform = Matrix(((0, lateral_scale, 0), (0, 0, radial_scale), (sx, 0, 0)))
        normal_transform = transform.inverted().transposed()@obj.matrix_world.to_3x3().inverted().transposed()

        def point(source):
            return Vector(((source.y-cy)*lateral_scale,
                           (source.z-centre_z)*radial_scale+TARGET_TREAD_RADIUS,
                           (source.x-cx)*sx+target_z))

        evaluated = obj.evaluated_get(depsgraph)
        mesh = evaluated.to_mesh(preserve_all_data_layers=True, depsgraph=depsgraph)
        mesh.calc_loop_triangles()
        assert mesh.uv_layers.active, f'{obj.name}: donor UV map missing'
        uv_map = mesh.uv_layers.active.data
        loop_normals = mesh.corner_normals
        obj_min_dot = 1.0
        obj_bad_normals = 0
        for tri in mesh.loop_triangles:
            ps = [point(obj.matrix_world@mesh.vertices[mesh.loops[li].vertex_index].co) for li in tri.loops]
            geometric = (ps[1]-ps[0]).cross(ps[2]-ps[0])
            # The donor includes a nearly collinear 0.00000002 m2 bevel
            # triangulation sliver with a numerically reversed normal. Drop
            # only sub-millimetre-area slivers, preserving visible detail.
            if geometric.length < 1e-7:
                skipped += 1
                continue
            geometric.normalize()
            ns = [(normal_transform@loop_normals[li].vector).normalized() for li in tri.loops]
            us = [uv_map[li].uv for li in tri.loops]
            for p, uv, n in zip(ps, us, ns):
                assert all(math.isfinite(v) for v in (*p, *uv, *n))
                minimum_normal_dot = min(minimum_normal_dot, geometric.dot(n))
                obj_min_dot = min(obj_min_dot, geometric.dot(n))
                if geometric.dot(n) < -.05: obj_bad_normals += 1
                output_points.append(p)
            lines.extend('v '+' '.join(f'{v:.9f}' for v in p) for p in ps)
            lines.extend('vt '+' '.join(f'{v:.9f}' for v in uv) for uv in us)
            lines.extend('vn '+' '.join(f'{v:.9f}' for v in n) for n in ns)
            lines.append('f '+' '.join(f'{i}/{i}/{i}' for i in range(index, index+3)))
            index += 3
        evaluated.to_mesh_clear()
        print('Normal inspection',obj.name,'matrix determinant',obj.matrix_world.determinant(),'min dot',obj_min_dot,'bad corners',obj_bad_normals)
        if wheel:
            tread = [point(Vector(p)) for p in wheel['tread_vertices']]
            centres = []
            for sign in (-1, 1):
                side = [p.x for p in tread if p.x*sign > 0]
                centres.append((min(side)+max(side))/2)
            measured_radius = (max(p.y for p in tread)-min(p.y for p in tread))/2
            assert max(abs(centres[i]-report['target_tread_centres'][i]) for i in (0, 1)) < 2e-6
            assert abs(measured_radius-TARGET_TREAD_RADIUS) < 2e-6
            assert abs(min(p.y for p in tread)) < 2e-6
            report['wheels'].append(dict(name=obj.name, target_z=target_z, tread_centres=centres,
                                         tread_diameter=2*measured_radius, tread_bottom=min(p.y for p in tread)))
    assert minimum_normal_dot > -.05, f'Source normals disagree with face winding: {minimum_normal_dot}'
    report.update(triangles=(index-1)//3, bounds=bounds(output_points),
                  minimum_normal_geometric_dot=minimum_normal_dot, skipped_degenerate_triangles=skipped)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text('\n'.join(lines)+'\n', encoding='utf-8')
    report_path = ROOT/'artifacts/vlocity-bogie.json'
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(json.dumps(report, indent=2)+'\n', encoding='utf-8')
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()
