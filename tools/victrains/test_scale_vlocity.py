"""Check the requested body enlargement without changing rail or boarding geometry."""
import hashlib
import json
import math
from pathlib import Path
import unittest
import zipfile

from scale_vlocity import BODY_SCALE, body_point, scale_display, scale_geometry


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
            # Exact pre-enlargement bogie mesh, including every tread and axle.
            self.assertEqual(hashlib.sha256(pack.read(prefix + 'bogie.obj')).hexdigest(),
                             'ef65c6c4a14198adc663ebb293ff33edf047472a96b819c44fa1a0a5259950d5')
            vehicles = {v['id']: v for v in json.loads(pack.read('assets/mtr/mtr_custom_resources.json'))['vehicles']}
            for label, kind in (('front', 'cab'), ('middle', 'middle'), ('rear', 'cab')):
                car = report['cars'][kind]
                self.assertEqual(car['body_scale'], {'x': 1.075, 'y': 1.075, 'z': 1, 'anchor_y': 1.07817})
                self.assertEqual(car['floor_y'], 1.07817)
                low, high = car['source_envelope']
                self.assertAlmostEqual(car['width'], (high[1] - low[1]) * BODY_SCALE)
                self.assertAlmostEqual(car['length'], car['source_coupling_planes'][1] - car['source_coupling_planes'][0])
                vehicle = vehicles['vline_vlocity_' + label]
                self.assertAlmostEqual(vehicle['width'], car['width'], delta=1e-6)
                self.assertAlmostEqual(vehicle['length'], car['length'], delta=1e-6)
                interaction = json.loads(pack.read(prefix + 'interaction_' + kind + '.json'))
                self.assertAlmostEqual(interaction['gangwayWidth'], 1.1 * BODY_SCALE)
                self.assertAlmostEqual(interaction['gangwayHeight'], 2.05 * BODY_SCALE)


if __name__ == '__main__':
    unittest.main()
