"""Check PID housings and sightlines against the supplied Blender train geometry.

Run with Blender 3.6, without changing the input file:
  blender --background --disable-autoexec --python-exit-code 1 \
    --python tools/victrains/test_vlocity_displays.py -- --source /input/train.blend

Ordinary Python discovery skips these mesh-based checks when bpy is unavailable.
"""
import argparse
import importlib.util
import math
from pathlib import Path
import sys
import unittest

try:
    import bpy
    from mathutils import Vector
    from mathutils.bvhtree import BVHTree
except ImportError:
    bpy = None


HERE = Path(__file__).resolve().parent
SOURCE = HERE.parent.parent / 'build/vlocity/source/source/Vline Sketchfab.blend'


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
            vertices, faces, body_points = [], [], []
            for obj in (root, *root.children_recursive):
                if obj.type != 'MESH':
                    continue
                evaluated = obj.evaluated_get(depsgraph)
                mesh = evaluated.to_mesh()
                mesh.calc_loop_triangles()
                offset = len(vertices)
                world_points = [obj.matrix_world @ vertex.co for vertex in mesh.vertices]
                vertices.extend(world_points)
                faces.extend(tuple(offset + index for index in triangle.vertices) for triangle in mesh.loop_triangles)
                if not obj.name.startswith(('bogies', 'wheel')):
                    body_points.extend(world_points)
                evaluated.to_mesh_clear()
            front = 10.872 if kind == 'cab' else max(point.x for point in body_points)
            center_x = (min(point.x for point in body_points) + front) / 2
            parts = []
            displays = cls.exporter.boards(parts, kind, center_x)
            cls.cars[kind] = {
                'center_x': center_x,
                'geometry': BVHTree.FromPolygons(vertices, faces, all_triangles=True, epsilon=.001),
                'parts': parts,
                'displays': displays,
            }

    @staticmethod
    def source_point(physical, center_x):
        x, y, z = physical
        return Vector((center_x - z, -x, y))

    def housing_tree(self, part, center_x):
        vertices = [self.source_point(point, center_x) for point in part['positions']]
        faces = [tuple(corner[0] for corner in corners) for _, corners in part['faces']]
        return BVHTree.FromPolygons(vertices, faces, all_triangles=True, epsilon=.001)

    def test_all_interior_housings_clear_actual_partition_geometry(self):
        for kind, car in self.cars.items():
            housings = [part for part in car['parts'] if part['group'] == 'station_board_backings']
            self.assertEqual(len(housings), 2)
            for index, housing in enumerate(housings):
                with self.subTest(car=kind, housing=index):
                    collisions = car['geometry'].overlap(self.housing_tree(housing, car['center_x']))
                    self.assertFalse(collisions, 'PID housing intersects supplied interior or exterior geometry')

    def test_entire_pid_face_visible_from_the_saloon_aisle(self):
        for kind, car in self.cars.items():
            for display in car['displays']:
                if display['role'] != 'NEXT_STATION_VLINE':
                    continue
                with self.subTest(car=kind, display=display['name']):
                    face = Vector(display['center'])
                    yaw = math.radians(display['yaw'])
                    normal = Vector((-math.sin(yaw), 0, -math.cos(yaw)))
                    eye = face + normal * 3
                    eye.y = 2.65
                    eye = self.source_point(eye, car['center_x'])
                    # The centre and all edges/corners must be readable, not just
                    # a central ray that would miss the old half-covered panel.
                    for horizontal in (-.5, 0, .5):
                        for vertical in (-.5, 0, .5):
                            target = face + Vector((display['width'] * horizontal, display['height'] * vertical, 0))
                            target = self.source_point(target, car['center_x'])
                            ray = target - eye
                            hit, _, _, _ = car['geometry'].ray_cast(eye, ray.normalized(), ray.length - .002)
                            self.assertIsNone(hit, 'A source partition obstructs part of the PID face')

    def test_old_toilet_position_is_detected_as_a_collision(self):
        car = self.cars['cab']
        old_parts = []
        old_position = (0, 3.04, -(-9.85 - car['center_x']))
        self.exporter.add_box(old_parts, 'station_board_backings', old_position, (1.02, .21, .035))
        self.assertTrue(car['geometry'].overlap(self.housing_tree(old_parts[0], car['center_x'])),
                        'Regression fixture must detect the reported toilet-wall clipping')

    def test_only_side_destination_boards_and_housings_remain(self):
        for kind, car in self.cars.items():
            with self.subTest(car=kind):
                destinations = [display for display in car['displays'] if display['role'] == 'DESTINATION']
                self.assertEqual({display['name'] for display in destinations},
                                 {'destination_side_left', 'destination_side_right'})
                housings = [part for part in car['parts'] if part['group'] == 'destination_board_backings']
                self.assertEqual(len(housings), 2, 'Remove the nose housing together with its text surface')
                for display in destinations:
                    self.assertEqual(abs(display['yaw']), 90, 'Destination boards face the sides, not either cab nose')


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
