"""Blender regressions for the VLocity dashboard and preserved cabin geometry."""
from __future__ import annotations

import argparse
from collections import Counter
import copy
import math
from pathlib import Path
import sys
import unittest

try:
    import bpy
    from mathutils import Matrix, Vector
    from mathutils.bvhtree import BVHTree
except ImportError:
    bpy = None


HERE = Path(__file__).resolve().parent
SOURCE = HERE.parents[1] / 'build/vlocity-adjustments/rebuild/source/source/Vline Sketchfab.blend'


@unittest.skipUnless(bpy is not None, 'Requires Blender to inspect the supplied cabin geometry')
class VLocityCabGeometryTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        sys.path.insert(0, str(HERE))
        import export_vlocity as exporter
        cls.exporter = exporter
        bpy.ops.wm.open_mainfile(filepath=str(SOURCE.resolve()))
        deps = bpy.context.evaluated_depsgraph_get()
        root = bpy.data.objects['exterior']
        objects = [obj for obj in (root, *root.children_recursive)
                   if obj.type == 'MESH' and not obj.name.startswith(('bogies', 'wheel'))]
        points = []
        for obj in objects:
            evaluated = obj.evaluated_get(deps); mesh = evaluated.to_mesh()
            points.extend(obj.matrix_world @ vertex.co for vertex in mesh.vertices)
            evaluated.to_mesh_clear()
        center = (min(point.x for point in points) + 10.872) / 2
        transform = exporter.AXES @ Matrix.Translation(Vector((-center, 0, 0)))
        cls.parts = [exporter.evaluate_object(obj, transform, deps) for obj in objects]
        cls.original = copy.deepcopy(cls.parts)
        cls.cab = exporter.remodel_cab(cls.parts, exporter.component_vertices)

    def test_only_old_desk_and_control_faces_are_removed(self):
        original = next(part for part in self.original if part['source'] == 'interior')
        retained = next(part for part in self.parts if part['source'] == 'interior')
        removed_controls = set(self.cab['source_vertices_removed'])
        removed_desk = set(self.cab['desk']['source_face_indices_removed'])
        self.assertTrue(removed_controls)
        self.assertTrue(removed_desk, 'The welded original desk must be replaced, not hidden under new panels')
        # Source IDs remain valid for the separate roof-PID processing pass.
        self.assertEqual(original['positions'], retained['positions'])
        expected = [face for number, face in enumerate(original['faces'])
                    if number not in removed_desk and not any(index in removed_controls for index, _, _ in face[1])]
        self.assertEqual(retained['faces'], expected, 'Every unrelated cabin face, normal and UV must survive exactly')
        for index in removed_controls:
            x, y, z = original['positions'][index]
            self.assertTrue(-.75 < x < .1 and 1.73 < y < 1.9 and -11.02 < z < -10.45)
        for number in removed_desk:
            # Measured source desk region: the windscreen frame above this and
            # the saloon/partition behind it must not enter the deletion set.
            for index, _, _ in original['faces'][number][1]:
                x, y, z = original['positions'][index]
                self.assertTrue(abs(x) < 1.28 and 1.06 < y < 2.12 and z < -9.85)
        for seed in (3567, 3631, 3675, 3771, 4161, 4205, 4629, 4637, 4727, 4812, 4816, 5159):
            before = self.exporter.component_vertices(original, seed)
            after = self.exporter.component_vertices(retained, seed)
            self.assertEqual(before, after, 'Seats, telephone, roof PID and closed partition must stay intact')

    def test_shell_windows_and_every_other_source_object_are_unchanged(self):
        retained = {part['source']: part for part in self.parts}
        for original in self.original:
            if original['source'] != 'interior':
                self.assertEqual(original, retained[original['source']], original['source'])

    @staticmethod
    def geometry(parts, include_glass=False):
        positions, faces = [], []
        for part in parts:
            offset = len(positions); positions.extend(part['positions'])
            faces.extend(tuple(offset + i for i, _, _ in corners) for material, corners in part['faces']
                         if include_glass or material != 'glass')
        return BVHTree.FromPolygons(positions, faces, all_triangles=True)

    def test_desk_structure_has_closed_front_back_and_underside(self):
        groups = set(self.cab['desk']['groups'])
        structure = [part for part in self.parts if part['group'] in groups]
        self.assertEqual({part['group'] for part in structure}, groups)
        self.assertTrue(structure)
        for part in structure:
            with self.subTest(group=part['group']):
                edges = Counter()
                volume = 0
                for _, corners in part['faces']:
                    vertices = [tuple(round(v, 7) for v in part['positions'][index]) for index, _, _ in corners]
                    for first, second in zip(vertices, vertices[1:] + vertices[:1]):
                        if first != second:
                            edges[tuple(sorted((first, second)))] += 1
                    a, b, c = map(Vector, vertices)
                    volume += a.dot(b.cross(c)) / 6
                self.assertTrue(edges)
                # Adjacent or overlapping closed structural solids may share
                # edges more than twice, but no exposed boundary is allowed.
                self.assertFalse([edge for edge, count in edges.items() if count % 2],
                                 'A front-only facade must not leave an open back or underside')
                self.assertGreater(abs(volume), 1e-6, 'The desk needs solid structure, not a double-sided sheet')

    def test_every_fascia_and_control_panel_is_supported_by_the_new_desk(self):
        desk = self.cab['desk']
        structure = self.geometry([part for part in self.parts if part['group'] in desk['groups']])
        self.assertGreaterEqual(len(desk['panels']), 6)
        for panel in desk['panels']:
            center = Vector(panel['center'])
            u, v, normal = map(Vector, panel['basis'])
            self.assertAlmostEqual(normal.length, 1, delta=1e-6)
            for horizontal in (-.45, 0, .45):
                for vertical in (-.45, 0, .45):
                    with self.subTest(panel=panel['name'], sample=(horizontal, vertical)):
                        face = center + u * (panel['size'][0] * horizontal) + v * (panel['size'][1] * vertical)
                        hit, _, _, _ = structure.ray_cast(face + normal * .005, -normal, .06)
                        self.assertIsNotNone(hit, 'Panel has no supporting desk material behind it')
                        if hit is not None:
                            depth = (face - hit).dot(normal)
                            self.assertGreaterEqual(depth, -.001, 'Desk structure must not cover the panel face')
                            self.assertLess(depth, .04, 'A detached floating fascia is not a supported panel')

    def test_return_cabinets_clear_preserved_seats_and_window_panes(self):
        structure = self.geometry([part for part in self.parts if part['group'] in self.cab['desk']['groups']])
        original = next(part for part in self.original if part['source'] == 'interior')
        # The two cab seats are authored inside the interior mesh, separately
        # from the repeated passenger-chair object. Test their actual cushions,
        # backs, armrest and headrest instead of an arbitrary seat bounding box.
        for seed in (3567, 3631, 3675, 3771, 4161, 4205):
            indices = set(self.exporter.component_vertices(original, seed))
            seat = {**original, 'faces': [face for face in original['faces'] if face[1][0][0] in indices]}
            with self.subTest(seat_component=seed):
                self.assertFalse(structure.overlap(self.geometry([seat])),
                                 'A new return or cabinet must not intersect an unchanged cab seat')
        panes = [{**part, 'faces': [face for face in part['faces'] if face[0] == 'glass']}
                 for part in self.original if any(face[0] == 'glass' for face in part['faces'])]
        self.assertFalse(structure.overlap(self.geometry(panes, include_glass=True)),
                         'The new side liners must remain below or inside the preserved window panes')

    def test_corner_lining_blocks_downward_views_from_both_cab_sides(self):
        # Measured sightlines through the holes beneath the curved window jambs.
        # An exterior body face or a floor far below must not count as a repair.
        interior = self.geometry([part for part in self.parts if part['group'].startswith('interior')])
        views = (
            ((0, 2.44, -10.35), ((1.0, 1.924, -11.02), (1.05, 1.924, -10.94), (1.1, 1.924, -10.9))),
            ((0, 2.9, -10.35), ((-.9, 1.924, -11.10), (-1.0, 1.924, -11.06), (-1.1, 1.924, -11.02))),
            ((-.5, 2.7, -10.35), ((-.9, 1.924, -11.10), (-1.0, 1.924, -11.06), (-1.1, 1.924, -11.02))),
            # The front corner slopes down to the windscreen ledge, below the
            # horizontal side returns. Probe the sill on that same sightline.
            ((.5, 2.9, -10.35), ((.637922, 1.846299, -11.197798),)),
        )
        for origin, targets in views:
            eye = Vector(origin)
            for point in targets:
                with self.subTest(eye=origin, target=point):
                    ray = Vector(point) - eye
                    hit, normal, _, _ = interior.ray_cast(eye, ray.normalized(), ray.length + .05)
                    self.assertIsNotNone(hit, 'The cab lining must close the view beneath the window jamb')
                    if hit is not None:
                        self.assertLess((hit - Vector(point)).length, .05,
                                        'Coverage must join the window surround, not hide a gap with a distant face')
                        self.assertGreater(normal.dot(eye - hit), 0,
                                           'The lining must face the cab so backface culling cannot reopen the hole')

    def test_window_sill_faces_survive_desk_replacement(self):
        original = next(part for part in self.original if part['source'] == 'interior')
        retained = next(part for part in self.parts if part['source'] == 'interior')
        # These source triangles complete the windscreen and right window sill.
        # They share vertices with the old desk but belong to the retained cabin.
        for number in (913, 917, 940, 953, 1028, 1047):
            with self.subTest(source_face=number):
                self.assertTrue(original['faces'][number] in retained['faces'],
                                'The original sill triangle, UVs and normals must remain intact')

    def test_lining_keeps_windscreen_and_low_side_window_views_clear(self):
        interior = self.geometry([part for part in self.parts if part['group'].startswith('interior')])
        glass = self.geometry([{**part, 'faces': [face for face in part['faces'] if face[0] == 'glass']}
                               for part in self.original], include_glass=True)
        eye = Vector((0, 2.44, -10.35))
        targets = ((0, 2.44, -11.35), (-.45, 2.25, -11.35), (.45, 2.25, -11.35),
                   (-1.25, 2.25, -10.6), (1.25, 2.25, -10.6),
                   (-1.25, 2.05, -10.6), (1.25, 2.05, -10.6))
        for point in targets:
            with self.subTest(target=point):
                ray = Vector(point) - eye
                direction = ray.normalized()
                pane, _, _, _ = glass.ray_cast(eye, direction, ray.length + .01)
                self.assertIsNotNone(pane, 'The visibility probe must pass through an actual original window')
                hit, _, _, _ = interior.ray_cast(eye, direction, ray.length + .01)
                self.assertIsNone(hit, 'Closing the lower cab lining must not cover the window opening')

    def test_speed_readout_is_visible_from_the_driver_seat(self):
        geometry = self.geometry(self.parts)
        display = self.cab['display']
        eye = Vector(self.cab['desk']['driver_eye'])
        self.assertEqual(display['yaw'] % 360, 180, 'The live overlay requires a vertical driver-facing screen')
        for horizontal in (-.5, 0, .5):
            for vertical in (-.5, 0, .5):
                target = Vector(display['center']) + Vector((horizontal*display['width'], vertical*display['height'], 0))
                ray = target-eye
                hit, _, _, _ = geometry.ray_cast(eye, ray.normalized(), ray.length-.0005)
                self.assertIsNone(hit, 'Original fascia or new hardware must not hide live speed text')

    def test_full_lever_sweep_clears_the_desk_and_remains_reachable(self):
        controls = {control['name']: control for control in self.cab['controls']}
        # The game rotates the already XY-enlarged control. Scaling a rotated
        # source handle instead would miss collisions introduced by that order.
        factor = self.exporter.BODY_SCALE
        enlarged = copy.deepcopy(self.parts)
        self.exporter.scale_geometry(enlarged, 0)
        static = self.geometry(enlarged, include_glass=True)
        eye = Vector(tuple(value * (factor if axis < 2 else 1)
                           for axis, value in enumerate(self.cab['desk']['driver_eye'])))
        for part in self.cab['parts']:
            control = controls[part['group']]
            if control['cab_control'] != 'POWER_BRAKE_LEVER_REVERSED':
                continue
            # The black grip is the part the driver holds. Its shaft and pivot
            # intentionally enter the mount, so they are not collision probes.
            grip_faces = [face for face in part['faces'] if face[0] == 'cab_rubber']
            grip_ids = {index for _, corners in grip_faces for index, _, _ in corners}
            self.assertTrue(grip_ids)
            pivot = [value * (factor if axis < 2 else 1) for axis, value in enumerate(control['pivot'])]
            local = [(x * factor, y * factor, z) for x, y, z in part['positions']]
            for notch in range(-8, 8):
                with self.subTest(control=control['name'], notch=notch):
                    angle = math.radians(5 * notch)
                    actual = [(pivot[0]+x, pivot[1]+y*math.cos(angle)-z*math.sin(angle),
                               pivot[2]+y*math.sin(angle)+z*math.cos(angle)) for x, y, z in local]
                    grip = {**part, 'positions': actual, 'faces': grip_faces}
                    self.assertFalse(static.overlap(self.geometry([grip])),
                                     'The moving grip intersects the rebuilt desk or retained cabin')
                    top_y = max(actual[index][1] for index in grip_ids)
                    top = [Vector(actual[index]) for index in grip_ids if actual[index][1] >= top_y - 1e-6]
                    target = sum(top, Vector()) / len(top)
                    ray = target - eye
                    hit, _, _, _ = static.ray_cast(eye, ray.normalized(), ray.length - .0005)
                    self.assertIsNone(hit, 'The driver must have a clear view of the handle at every notch')

    def test_emergency_button_remains_visible_when_pressed(self):
        controls = {control['name']: control for control in self.cab['controls']}
        geometry = self.geometry(self.parts)
        eye = Vector(self.cab['desk']['driver_eye'])
        panel = next(panel for panel in self.cab['desk']['panels'] if panel['name'] == 'emergency')
        for part in self.cab['parts']:
            control = controls[part['group']]
            if control['cab_control'] != 'EMERGENCY_BRAKE_BUTTON':
                continue
            top_y = max(point[1] for point in part['positions'])
            top = [Vector(point) for point in part['positions'] if point[1] >= top_y - 1e-6]
            target = Vector(control['pivot']) + sum(top, Vector()) / len(top)
            for depression in (0, .024):
                with self.subTest(depression=depression):
                    pressed = target - Vector((0, depression, 0))
                    self.assertGreater(pressed.y, panel['center'][1], 'The mushroom cap must remain above its fixed panel')
                    ray = pressed - eye
                    hit, _, _, _ = geometry.ray_cast(eye, ray.normalized(), ray.length - .0005)
                    self.assertIsNone(hit, 'The emergency brake must not hide behind another control or fascia')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=SOURCE)
    arguments = sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else sys.argv[1:]
    SOURCE = parser.parse_args(arguments).source
    result = unittest.TextTestRunner(verbosity=2).run(unittest.defaultTestLoader.loadTestsFromTestCase(VLocityCabGeometryTest))
    if not result.wasSuccessful():
        raise SystemExit(1)
