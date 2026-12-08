"""Check body enlargement and full-train placement on the default 3D rails."""
import hashlib
import json
import math
from pathlib import Path
import unittest
import zipfile

from scale_vlocity import BODY_SCALE, RAIL_HEAD_Y, RAIL_Y_OFFSET, body_point, scale_display, scale_geometry


ROOT = Path(__file__).resolve().parents[2]


class BodyScaleTest(unittest.TestCase):
    def test_width_and_roof_grow_around_stationary_floor_without_length_change(self):
        self.assertEqual(body_point((0, 1.07817, 12), 1.07817), [0, 1.07817, 12])
        self.assertAlmostEqual(body_point((1.4, 3.4, -11), 1.07817)[0], 1.505)
        self.assertAlmostEqual(body_point((1.4, 3.4, -11), 1.07817)[1] - 1.07817,
                               (3.4 - 1.07817) * 1.075)
        self.assertEqual(body_point((1.4, 3.4, -11), 1.07817)[2], -11)

    def test_sloping_face_normal_remains_perpendicular_and_uvs_are_preserved(self):
        normal = (1 / math.sqrt(3),) * 3
        positions = [(1, 0, 0), (0, 1, 0), (0, 0, 1)]
        part = {'positions': positions, 'faces': [('interior', [(i, (.2, .8), normal) for i in range(3)])]}
        scale_geometry([part], 1.07817)
        corners = part['faces'][0][1]
        result = corners[0][2]
        for i in (1, 2):
            tangent = [part['positions'][i][axis] - part['positions'][0][axis] for axis in range(3)]
            self.assertAlmostEqual(sum(a * b for a, b in zip(result, tangent)), 0)
        self.assertAlmostEqual(sum(v * v for v in result), 1)
        self.assertEqual([(i, uv) for i, uv, _ in corners], [(i, (.2, .8)) for i in range(3)])

    def test_interior_screens_gain_four_rows_without_stretching_side_board_length(self):
        for yaw in (0, 180, 90, -90):
            display = {'center': [0, 3.1, 2], 'width': .7, 'height': .24, 'yaw': yaw}
            scale_display(display, 1.07817)
            self.assertEqual(math.floor(display['height'] * 16), 4)
            self.assertAlmostEqual(display['width'], .7525 if yaw in (0, 180) else .7)
            self.assertEqual(display['center'][2], 2)

    def test_distributed_body_dimensions_and_bogie_geometry(self):
        with zipfile.ZipFile(ROOT / 'resourcepacksforgpt/MTR_VicTrains_RP.zip') as pack:
            prefix = 'assets/mtr/vline_vlocity/'
            report = json.loads(pack.read(prefix + 'export-report.json'))
            # Moving vertically must not change bogie gauge, wheelbase, faces,
            # texture coordinates or normals. Ignore only vertex Y in the hash.
            bogie = pack.read(prefix + 'bogie.obj').decode('utf-8').splitlines()
            unshifted_fields = [' '.join(line.split()[:2] + line.split()[3:]) if line.startswith('v ') else line for line in bogie]
            self.assertEqual(hashlib.sha256('\n'.join(unshifted_fields).encode()).hexdigest(),
                             'ae2c238aee8c2d79893e5af8caef2fb481539e9c654256b8a5b451f70783a342')
            self.assertAlmostEqual(report['bogie']['bounds'][1][1] - report['bogie']['bounds'][0][1],
                                   1.0534753371030092)
            vehicles = {v['id']: v for v in json.loads(pack.read('assets/mtr/mtr_custom_resources.json'))['vehicles']}
            for label, kind in (('front', 'cab'), ('middle', 'middle'), ('rear', 'cab')):
                car = report['cars'][kind]
                self.assertEqual(car['body_scale'], {'x': 1.075, 'y': 1.075, 'z': 1, 'anchor_y': 1.07817})
                self.assertEqual(car['vertical_offset'], RAIL_Y_OFFSET)
                self.assertAlmostEqual(car['floor_y'], 1.07817 + RAIL_Y_OFFSET)
                low, high = car['source_envelope']
                self.assertAlmostEqual(car['width'], (high[1] - low[1]) * BODY_SCALE)
                self.assertAlmostEqual(car['length'], car['source_coupling_planes'][1] - car['source_coupling_planes'][0])
                vehicle = vehicles['vline_vlocity_' + label]
                self.assertAlmostEqual(vehicle['width'], car['width'], delta=1e-6)
                self.assertAlmostEqual(vehicle['length'], car['length'], delta=1e-6)
                interaction = json.loads(pack.read(prefix + 'interaction_' + kind + '.json'))
                self.assertAlmostEqual(interaction['gangwayWidth'], 1.1 * BODY_SCALE)
                self.assertAlmostEqual(interaction['gangwayHeight'], 2.05 * BODY_SCALE)
                self.assertAlmostEqual(interaction['gangwayYOffset'], car['floor_y'], delta=1e-6)

    def test_wheel_treads_contact_rail_heads_and_body_clears_them(self):
        rail = ROOT / 'fabric/src/main/resources/assets/mtr/models/rail/rail.obj'
        rail_points = [tuple(map(float, line.split()[1:4])) for line in rail.read_text().splitlines() if line.startswith('v ')]
        rail_top = max(point[1] for point in rail_points)
        self.assertEqual(rail_top, RAIL_HEAD_Y)
        with zipfile.ZipFile(ROOT / 'resourcepacksforgpt/MTR_VicTrains_RP.zip') as pack:
            prefix = 'assets/mtr/vline_vlocity/'
            points = [tuple(map(float, line.split()[1:4])) for line in pack.read(prefix + 'bogie.obj').decode().splitlines() if line.startswith('v ')]
            # The wheel flanges extend below the running surface, on its inner
            # side. Measure the wider tyre band above each rail, not the flange.
            for side in (-1, 1):
                for axle in (-1, 1):
                    tread = [y for x, y, z in points if .69 < x * side < .82 and z * axle > 0]
                    self.assertAlmostEqual(min(tread), rail_top, delta=2e-6)
            report = json.loads(pack.read(prefix + 'export-report.json'))
            self.assertAlmostEqual(report['bogie']['tread_y'], rail_top)
            for kind in ('cab', 'middle', 'cab_reverse'):
                body_y = [float(line.split()[2]) for line in pack.read(prefix + kind + '.obj').decode().splitlines() if line.startswith('v ')]
                clearance = min(body_y) - rail_top
                self.assertGreater(clearance, 0)
                self.assertLess(clearance, .2, 'The underbody should remain close to the rail head')
            for kind, car in report['cars'].items():
                elements = json.loads(pack.read(prefix + 'interaction_' + kind + '.bbmodel'))['elements']
                floor = next(element for element in elements if element['name'] == 'continuous aisle')
                self.assertAlmostEqual(floor['from'][1] / 16, car['floor_y'], delta=1e-6)


if __name__ == '__main__':
    unittest.main()
