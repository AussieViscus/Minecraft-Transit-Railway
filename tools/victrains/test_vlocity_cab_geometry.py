"""Blender regressions for the VLocity dashboard and preserved cabin geometry."""
from __future__ import annotations

import argparse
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

    def test_only_old_desk_control_islands_are_removed(self):
        original = next(part for part in self.original if part['source'] == 'interior')
        retained = next(part for part in self.parts if part['source'] == 'interior')
        removed = set(self.cab['source_vertices_removed'])
        self.assertEqual(len(removed), 216)
        self.assertEqual(self.cab['source_control_triangles_removed'], 348)
        # Source IDs remain valid for the separate roof-PID processing pass.
        self.assertEqual(original['positions'], retained['positions'])
        expected = [face for face in original['faces'] if not any(index in removed for index, _, _ in face[1])]
        self.assertEqual(retained['faces'], expected, 'Every non-control face, normal and UV must survive exactly')
        for index in removed:
            x, y, z = original['positions'][index]
            self.assertTrue(-.75 < x < .1 and 1.73 < y < 1.9 and -11.02 < z < -10.45)
        for seed in (3567, 3631, 3675, 3771, 4161, 4205, 4629, 4637, 4727, 4812, 5159):
            before = self.exporter.component_vertices(original, seed)
            after = self.exporter.component_vertices(retained, seed)
            self.assertEqual(before, after, 'Seats, telephone, roof PID and closed partition must stay intact')

    def test_shell_windows_and_every_other_source_object_are_unchanged(self):
        retained = {part['source']: part for part in self.parts}
        for original in self.original:
            if original['source'] != 'interior':
                self.assertEqual(original, retained[original['source']], original['source'])

    def test_speed_readout_is_visible_from_the_driver_seat(self):
        positions, faces = [], []
        for part in self.parts:
            offset = len(positions); positions.extend(part['positions'])
            faces.extend(tuple(offset + i for i, _, _ in corners) for material, corners in part['faces']
                         if material != 'glass')
        geometry = BVHTree.FromPolygons(positions, faces, all_triangles=True)
        display = self.cab['display']
        # Driver's eyes in front of the unchanged seat back, looking forward.
        eye = Vector((0, 2.44, -10.35))
        for horizontal in (-.5, 0, .5):
            for vertical in (-.5, 0, .5):
                target = Vector(display['center']) + Vector((horizontal*display['width'], vertical*display['height'], 0))
                ray = target-eye
                hit, _, _, _ = geometry.ray_cast(eye, ray.normalized(), ray.length-.0005)
                self.assertIsNone(hit, 'Original fascia or new hardware must not hide live speed text')

    def test_full_lever_sweep_keeps_grip_above_desk_and_inside_cabin(self):
        lever = self.cab['parts'][0]
        pivot = self.cab['controls'][0]['pivot']
        # The native reversed control pulls back for power and forward for brake.
        grip = [point for point in lever['positions'] if point[1] > .10]
        self.assertTrue(grip)
        for degrees in (-40, -35, 0, 35):
            angle = math.radians(degrees)
            for x, y, z in grip:
                actual = (pivot[0]+x, pivot[1]+y*math.cos(angle)-z*math.sin(angle),
                          pivot[2]+y*math.sin(angle)+z*math.cos(angle))
                self.assertGreater(actual[1], 1.84)
                self.assertGreater(actual[2], -10.80)
                self.assertLess(actual[2], -10.50)
                self.assertTrue(-.7 < actual[0] < -.3)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=SOURCE)
    arguments = sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else sys.argv[1:]
    SOURCE = parser.parse_args(arguments).source
    result = unittest.TextTestRunner(verbosity=2).run(unittest.defaultTestLoader.loadTestsFromTestCase(VLocityCabGeometryTest))
    if not result.wasSuccessful():
        raise SystemExit(1)
