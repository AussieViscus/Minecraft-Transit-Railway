#!/usr/bin/env python3
"""Validate generated VLocity geometry, UV/material references and winding.

Run after convert_vlocity_model.py, convert_vlocity_bogie.py and the runtime
integration helper. This is a static check, not an in-game test.
"""
from __future__ import annotations

import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318/assets/mtr/vline_vlocity'


def sub(a, b):
    return tuple(x-y for x, y in zip(a, b))


def cross(a, b):
    return (a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0])


def dot(a, b):
    return sum(x*y for x, y in zip(a, b))


def length(a):
    return math.sqrt(dot(a, a))


def centre(points):
    return tuple(sum(p[i] for p in points)/len(points) for i in range(3))


def normal(points):
    return cross(sub(points[1], points[0]), sub(points[2], points[0]))


def materials(path):
    result = {}
    current = None
    for line in path.read_text().splitlines():
        tokens = line.split()
        if not tokens:
            continue
        if tokens[0] == 'newmtl':
            current = tokens[1]
            assert current not in result, f'Duplicate material: {current}'
            result[current] = None
        elif tokens[0] == 'map_Kd':
            texture = path.parent / tokens[1]
            assert texture.is_file(), f'Missing texture: {texture}'
            result[current] = texture
    assert all(result.values()), 'Every material must resolve to a texture'
    return result


def validate_obj(path):
    vertices = []
    uvs = []
    normals = []
    faces = []
    current_material = ''
    group = ''
    mtllib = None
    material_names = {}
    for line_number, line in enumerate(path.read_text().splitlines(), 1):
        tokens = line.split()
        if not tokens or tokens[0].startswith('#'):
            continue
        kind = tokens[0]
        if kind in ('v', 'vt', 'vn'):
            values = tuple(map(float, tokens[1:]))
            assert all(math.isfinite(x) for x in values), (path.name, line_number, 'nonfinite value')
            if kind == 'v':
                assert len(values) == 3
                vertices.append(values)
            elif kind == 'vt':
                assert len(values) == 2 and all(abs(x) < 16 for x in values), (path.name, line_number, 'invalid UV coordinate')
                uvs.append(values)
            else:
                assert len(values) == 3 and abs(length(values)-1) < 2e-5, (path.name, line_number, 'normal not unit length')
                normals.append(values)
        elif kind == 'g':
            group = tokens[1]
        elif kind == 'mtllib':
            mtllib = tokens[1]
            assert (path.parent/mtllib).is_file(), f'Missing MTL: {mtllib}'
            material_names.update(materials(path.parent/mtllib))
        elif kind == 'usemtl':
            current_material = tokens[1]
            assert current_material in material_names, f'Undeclared material: {current_material}'
        elif kind == 'f':
            assert len(tokens) == 4, (path.name, line_number, 'face is not a triangle')
            refs = [tuple(int(i)-1 for i in token.split('/')) for token in tokens[1:]]
            assert all(len(ref) == 3 for ref in refs), (path.name, line_number, 'missing UV or normal reference')
            for v, uv, n in refs:
                assert 0 <= v < len(vertices) and 0 <= uv < len(uvs) and 0 <= n < len(normals), (path.name, line_number, 'invalid index')
                # The supplied TM atlas deliberately uses repeat-addressed U
                # around1.076 for small parts. Retain its original tiled UVs.
                if not current_material.startswith('donor_'):
                    assert all(-1e-6 <= x <= 1+1e-6 for x in uvs[uv]), (path.name, line_number, 'overlay UV out of texture')
            points = [vertices[ref[0]] for ref in refs]
            geometric = normal(points)
            area = length(geometric)
            assert area > 1e-10, (path.name, line_number, 'zero area triangle')
            geometric = tuple(x/area for x in geometric)
            if current_material == 'nose' and group == 'shell':
                # Export rotates authoring geometry 180 degrees around Y: the cab faces +Z
                # in the OBJ, so its outer moulding must face forwards.
                assert geometric[2] >= -1e-6, (path.name, line_number, 'nose moulding faces into the cab')
            for v, uv, n in refs:
                # Donor split normals interpolate across smooth wheels/bevels;
                # they need to stay in the face hemisphere, not equal its
                # geometric normal. Original flat-shaded additions stay strict.
                threshold = -.02 if current_material.startswith(('donor_', 'lamp_')) else .999
                assert dot(geometric, normals[n]) > threshold, (path.name, line_number, 'normal disagrees with face winding')
            assert group and current_material, (path.name, line_number, 'missing group or material')
            faces.append((group, current_material, refs))
    assert mtllib and faces and vertices
    # The original requested body width is retained; only bogies use default gauge.
    if path.stem.startswith('exterior_'):
        # Measure the stainless body sides crossing the centre plane, not mirrors,
        # door buttons, steps or other intentional projections outside the body.
        centre_shell = []
        for group, material, refs in faces:
            points = [vertices[ref[0]] for ref in refs]
            if group == 'shell' and material == 'stainless' and min(p[2] for p in points) <= 0 <= max(p[2] for p in points):
                centre_shell.extend(points)
        if not centre_shell:
            # Donor atlases preserve the complete shell under one material.
            for group, material, refs in faces:
                points = [vertices[ref[0]] for ref in refs]
                if group == 'shell' and material.startswith('donor_exterior') and min(p[2] for p in points) <= 0 <= max(p[2] for p in points):
                    centre_shell.extend(points)
        assert centre_shell, (path.name, 'no body shell crosses the centre plane')
        width = max(v[0] for v in centre_shell)-min(v[0] for v in centre_shell)
        assert abs(width-2.92) < .025, (path.name, 'unexpected body width', width)
    if path.stem == 'bogie':
        donor = any(material.startswith('donor_') for group, material, refs in faces)
        # Donor ring vertices retain ~0.03 mm modelling variation around the
        # circumference; assess gauge within 0.05 mm rather than flatten it.
        gauge_tolerance = .00005 if donor else .000002
        # Wheel tread bottom is Y=0, flange bottom is Y=-0.02. Distinguish them.
        bottom = [v[0] for v in vertices if abs(v[1]) < 1e-6]
        for sign in (-1, 1):
            side = [x for x in bottom if x*sign > 0]
            measured = (min(side)+max(side))/2
            assert abs(measured-sign*.7516915) < gauge_tolerance, ('wheel tread misses default rails', measured)
        flange_bottom = min(v[1] for v in vertices) if donor else -.02
        flange = [v[0] for v in vertices if abs(v[1]-flange_bottom) < 1e-6]
        assert flange and max(map(abs, flange)) < .7175, 'Flange crosses the inside of the default rail head'
        assert min(abs(x) for x in bottom) < .7175 < .785883 < max(abs(x) for x in bottom), 'Wheel tread does not cover the full rail head'
        # Axles are horizontal cylinders at +/-1.3 m, radius .095 m. Check
        # their endpoint rings, bearing engagement and wheelbase independently.
        if donor:
            for z in (-1.3, 1.3):
                lowest = [v for v in vertices if abs(v[1]) < 1e-6 and abs(v[2]-z) < .001]
                highest = [v for v in vertices if abs(v[1]-.94) < 1e-6 and abs(v[2]-z) < .001]
                assert lowest and highest, 'Missing 0.94 m running tread at the expected 2.6 m wheelbase'
                for sign in (-1, 1):
                    xs = [v[0] for v in lowest if v[0]*sign > 0]
                    assert abs((min(xs)+max(xs))/2-sign*.7516915) < gauge_tolerance
            assert -.06 < flange_bottom < -.02, 'Donor flange must sit below the running tread'
        else:
            axle_ends = [v for v in vertices if abs(abs(v[0])-.975) < 1e-6 and .3749 <= v[1] <= .5651]
            assert axle_ends, 'Expected transverse axle endpoint rings'
            for z in (-1.3, 1.3):
                ring = [v for v in axle_ends if abs(v[2]-z) <= .09501]
                assert ring, 'Missing axle at wheelbase position'
                assert abs((max(v[2] for v in ring)+min(v[2] for v in ring))/2-z) < 1e-6
                assert abs(min(v[1] for v in ring)-.375) < 1e-6
                assert max(abs(x) for x in bottom) < .93 < max(abs(v[0]) for v in ring) < 1.10, 'Axle must reach bearings outside wheel treads'
    print(f'PASS {path.name}: {len(vertices):,} vertices, {len(faces):,} triangles, {len(set(f[0] for f in faces))} groups')
    return len(faces)


def main():
    expected = ['exterior_dmd', 'exterior_tm', 'exterior_dm', 'saloon_dmd', 'saloon_tm', 'saloon_dm', 'cab_controls', 'cab_overlay', 'bogie', 'display_housings_dmd', 'display_housings_tm', 'display_housings_dm']
    for name in expected:
        assert (ASSETS/(name+'.obj')).is_file(), 'Run the VLocity converters and integration helper before validation'
    total = sum(validate_obj(ASSETS/(name+'.obj')) for name in expected)
    print(f'PASS all VLocity meshes: {total:,} triangles; finite coordinates, valid UV/materials, consistent normals and default gauge')


if __name__ == '__main__':
    main()
