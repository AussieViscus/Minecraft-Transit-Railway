"""Check original roof PIDs against the supplied Blender train geometry.

Run with Blender 3.6 without changing the source file:
  blender --background --disable-autoexec --python-exit-code 1 \
    --python tools/victrains/test_vlocity_displays.py -- --source /input/train.blend

Ordinary Python discovery skips these checks when bpy is unavailable. These
exercise the native-size PID helper; global body enlargement is checked against
the final pack separately.
"""
import argparse
import copy
import importlib.util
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
SOURCE = HERE.parent.parent / 'build/vlocity/source/source/Vline Sketchfab.blend'


def bounds(points):
    return [[function(p[axis] for p in points) for axis in range(3)] for function in (min, max)]


def centre(box):
    return [(low + high) / 2 for low, high in zip(*box)]


def component_indices(part, seed):
    adjacency = {}
    for _, corners in part['faces']:
        indices = [corner[0] for corner in corners]
        for index in indices:
            adjacency.setdefault(index, set()).update(indices)
    found, pending = set(), [seed]
    while pending:
        index = pending.pop()
        if index not in found:
            found.add(index)
            pending.extend(adjacency[index] - found)
    return found


def face_signatures(part, faces):
    return [(material, tuple((part['positions'][index], uv, normal) for index, uv, normal in corners))
            for material, corners in faces]


@unittest.skipUnless(bpy is not None, 'Requires Blender to inspect the supplied train mesh')
class VLocityDisplayPlacementTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        spec = importlib.util.spec_from_file_location('vlocity_display_exporter', HERE / 'export_vlocity.py')
        cls.exporter = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cls.exporter)
        bpy.ops.wm.open_mainfile(filepath=str(SOURCE.resolve()))
        depsgraph = bpy.context.evaluated_depsgraph_get()
        cls.cars = {}
        for kind, root_name in (('cab', 'exterior'), ('middle', 'exterior_middle')):
            root = bpy.data.objects[root_name]
            objects = [obj for obj in (root, *root.children_recursive)
                       if obj.type == 'MESH' and not obj.name.startswith(('bogies', 'wheel'))]
            body_points = []
            for obj in objects:
                evaluated = obj.evaluated_get(depsgraph)
                mesh = evaluated.to_mesh()
                body_points.extend(obj.matrix_world @ vertex.co for vertex in mesh.vertices)
                evaluated.to_mesh_clear()
            front = 10.872 if kind == 'cab' else max(point.x for point in body_points)
            center_x = (min(point.x for point in body_points) + front) / 2
            transform = cls.exporter.AXES @ Matrix.Translation(Vector((-center_x, 0, 0)))
            parts = [cls.exporter.evaluate_object(obj, transform, depsgraph) for obj in objects]
            original = {part['source']: copy.deepcopy(part) for part in parts}
            displays = cls.exporter.boards(parts, kind, center_x)
            units, excluded = {}, {}
            for face in displays:
                if face['role'] == 'NEXT_STATION_VLINE':
                    units.setdefault(face['housing_group'], []).append(face)
                    excluded.setdefault(face['source_object'], set()).update(face['source_vertex_indices'])
            # Exclude only the old PID components. Source roof, walls, lamps and
            # bathroom remain in the collision/sightline mesh.
            vertices, faces = [], []
            for part in original.values():
                offset = len(vertices)
                vertices.extend(part['positions'])
                removed = excluded.get(part['source'], set())
                for _, corners in part['faces']:
                    indices = [corner[0] for corner in corners]
                    if not all(index in removed for index in indices):
                        faces.append(tuple(offset + index for index in indices))
            cls.cars[kind] = {'original': original, 'parts': parts, 'displays': displays,
                              'units': units, 'geometry': BVHTree.FromPolygons(vertices, faces, all_triangles=True)}

    def assert_points_close(self, actual, expected, tolerance=2e-6):
        for a, b in zip(actual, expected):
            self.assertAlmostEqual(a, b, delta=tolerance)

    def test_reuses_original_unit_without_changing_warning_signs_or_other_interior(self):
        for kind, car in self.cars.items():
            self.assertEqual(len(car['units']), 1, 'Each supplied carriage has one original roof PID')
            self.assertNotIn('station_board_backings', {part['group'] for part in car['parts']})
            for group, pair in car['units'].items():
                with self.subTest(car=kind, housing=group):
                    face = pair[0]
                    self.assertEqual(face['source_component_seed'], 4812 if kind == 'cab' else 1714)
                    original = car['original'][face['source_object']]
                    connected = component_indices(original, face['source_component_seed'])
                    self.assertEqual(connected, set(face['source_vertex_indices']))
                    self.assertEqual(len(connected), 8)
                    source_bounds = bounds([original['positions'][index] for index in connected])
                    for actual, expected in zip(face['source_bounds'], source_bounds):
                        self.assert_points_close(actual, expected)
                    retained = next(part for part in car['parts'] if part['source'] == face['source_object'])
                    remaining = [(material, corners) for material, corners in original['faces']
                                 if not all(corner[0] in connected for corner in corners)]
                    self.assertEqual(face_signatures(retained, retained['faces']), face_signatures(original, remaining),
                                     'Unrelated geometry/UVs, including KEEP CLEAR signage, must survive exactly')

    def test_enlargement_keeps_source_position_and_top_roof_anchor(self):
        for kind, car in self.cars.items():
            for group, pair in car['units'].items():
                with self.subTest(car=kind, housing=group):
                    face = pair[0]
                    source = face['source_bounds']
                    housing = next(part for part in car['parts'] if part['group'] == group)
                    frame = housing['positions'][:len(face['source_vertex_indices'])]
                    actual = bounds(frame)
                    original_centre, new_centre = centre(source), centre(actual)
                    self.assert_points_close((new_centre[0], new_centre[2]), (original_centre[0], original_centre[2]))
                    self.assertAlmostEqual(actual[1][1], source[1][1], delta=2e-6)
                    self.assertAlmostEqual(face['roof_anchor_y'], source[1][1], delta=2e-6)
                    for actual_bound, reported_bound in zip(actual, face['housing_bounds']):
                        self.assert_points_close(actual_bound, reported_bound)
                    self.assertGreater(actual[1][0] - actual[0][0], source[1][0] - source[0][0])
                    self.assertGreater(actual[1][1] - actual[0][1], 1.5 * (source[1][1] - source[0][1]))
                    original = car['original'][face['source_object']]
                    expected = []
                    for index in face['source_vertex_indices']:
                        point = original['positions'][index]
                        anchor = (original_centre[0], face['roof_anchor_y'], original_centre[2])
                        expected.append(tuple(anchor[i] + (point[i] - anchor[i]) * face['scale'][i] for i in range(3)))
                    self.assertEqual(sorted(tuple(round(v, 5) for v in p) for p in frame),
                                     sorted(tuple(round(v, 5) for v in p) for p in expected))
                    attachment = Vector((original_centre[0], face['roof_anchor_y'], original_centre[2]))
                    hit, _, _, _ = car['geometry'].find_nearest(attachment, .04)
                    self.assertIsNotNone(hit, 'Preserved top must remain attached to the source roof')

    def test_two_opposite_faces_have_larger_useful_black_viewports(self):
        for kind, car in self.cars.items():
            for group, pair in car['units'].items():
                with self.subTest(car=kind, housing=group):
                    self.assertEqual(len(pair), 2)
                    self.assertEqual({face['yaw'] % 360 for face in pair}, {0, 180})
                    housing = next(part for part in car['parts'] if part['group'] == group)
                    black_faces = [corners for material, corners in housing['faces'] if material == 'black']
                    self.assertEqual(len(black_faces), 4, 'Two black screen quads must cover the old baked legends')
                    for face in pair:
                        original = face['source_bounds']
                        old_area = (original[1][0] - original[0][0]) * (original[1][1] - original[0][1])
                        self.assertGreater(face['width'] * face['height'], 1.5 * old_area)
                        self.assertGreaterEqual(math.floor(face['height'] * 16), 3)
                        low, high = face['housing_bounds']
                        for axis, size in ((0, face['width']), (1, face['height'])):
                            self.assertGreaterEqual(face['center'][axis] - size / 2, low[axis] - 1e-6)
                            self.assertLessEqual(face['center'][axis] + size / 2, high[axis] + 1e-6)
                        distance = low[2] - face['center'][2] if face['yaw'] == 0 else face['center'][2] - high[2]
                        self.assertGreater(distance, 0)
                        self.assertLess(distance, .02)

    def test_entire_viewport_is_visible_from_both_directions(self):
        for kind, car in self.cars.items():
            for pair in car['units'].values():
                for display in pair:
                    with self.subTest(car=kind, display=display['name']):
                        face = Vector(display['center'])
                        yaw = math.radians(display['yaw'])
                        normal = Vector((-math.sin(yaw), 0, -math.cos(yaw)))
                        right = Vector((normal.z, 0, -normal.x))
                        eye = face + normal * .75
                        eye.y = 2.7
                        for horizontal in (-.5, 0, .5):
                            for vertical in (-.5, 0, .5):
                                target = face + right * (display['width'] * horizontal) + Vector((0, display['height'] * vertical, 0))
                                ray = target - eye
                                hit, _, _, _ = car['geometry'].ray_cast(eye, ray.normalized(), ray.length - .002)
                                self.assertIsNone(hit, 'Roof, lights or partitions obstruct an original PID viewport')

    def test_only_side_destination_boards_remain(self):
        for kind, car in self.cars.items():
            with self.subTest(car=kind):
                destinations = [display for display in car['displays'] if display['role'] == 'DESTINATION']
                self.assertEqual({display['name'] for display in destinations}, {'destination_side_left', 'destination_side_right'})
                housings = [part for part in car['parts'] if part['group'] == 'destination_board_backings']
                self.assertEqual(len(housings), 2)
                self.assertTrue(all(abs(display['yaw']) == 90 for display in destinations))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=SOURCE)
    arguments = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else sys.argv[1:]
    args = parser.parse_args(arguments)
    SOURCE = args.source
    suite = unittest.defaultTestLoader.loadTestsFromTestCase(VLocityDisplayPlacementTest)
    result = unittest.TextTestRunner(verbosity=2).run(suite)
    if not result.wasSuccessful():
        raise SystemExit(1)
