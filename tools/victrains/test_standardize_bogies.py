"""Geometry regressions for the standard-gauge bogie conversion."""

import math
import unittest
from pathlib import Path
from zipfile import ZipFile

from standardize_bogies import MODELS, Obj, RAIL_CENTRE_X, convert, transformed_normal, wheel_treads


REPOSITORY = Path(__file__).resolve().parents[2]


class StandardBogieTest(unittest.TestCase):
    def test_target_matches_actual_mtr_rail_head(self):
        rail = Obj((REPOSITORY / "fabric/src/main/resources/assets/mtr/models/rail/rail.obj").read_bytes())
        # Top surfaces of both rails, excluding fasteners and sleepers.
        top_y = max(point[1] for point in rail.vertices)
        right_head = [point[0] for point in rail.vertices if point[0] > 0 and abs(point[1] - top_y) < 0.000001]
        self.assertAlmostEqual((min(right_head) + max(right_head)) / 2, RAIL_CENTRE_X, places=8)

    def test_real_pack_geometry_and_idempotency(self):
        with ZipFile(REPOSITORY / "resourcepacksforgpt/MTR_VicTrains_RP.zip") as archive:
            for name, (group, wheel_count) in MODELS.items():
                with self.subTest(model=name):
                    source = archive.read(name)
                    output, _ = convert(source, group, wheel_count)
                    before, after = Obj(source), Obj(output)
                    vertices, normals = before.selected(group)
                    self.assertEqual(len(before.vertices), len(after.vertices))
                    self.assertEqual(before.faces, after.faces)
                    for index, point in enumerate(before.vertices):
                        self.assertEqual(point[1:], after.vertices[index][1:])
                        if index not in vertices:
                            self.assertEqual(point, after.vertices[index])
                    for index in normals:
                        self.assertAlmostEqual(sum(value * value for value in after.normals[index]), 1, places=6)
                    centre, treads = wheel_treads(after, group, wheel_count)
                    self.assertAlmostEqual(centre, 0, places=7)
                    self.assertEqual(len(treads), wheel_count)
                    for tread in treads:
                        self.assertAlmostEqual(tread["contact"], RAIL_CENTRE_X, places=7)
                        self.assertLess(tread["inner"], RAIL_CENTRE_X)
                        self.assertGreater(tread["outer"], RAIL_CENTRE_X)
                    again, _ = convert(output, group, wheel_count)
                    self.assertEqual(output, again)

    def test_shared_body_vertices_are_rejected(self):
        source = b"v 0 0 0\nv 1 0 0\nv 0 1 0\ng body\nf 1 2 3\ng bogie\nf 1 3 2\n"
        with self.assertRaisesRegex(ValueError, "shares vertices"):
            Obj(source).selected("bogie")

    def test_normals_remain_perpendicular_after_lateral_scaling(self):
        normal = (1 / math.sqrt(3), 1 / math.sqrt(3), 1 / math.sqrt(3))
        tangents = ((1, -1, 0), (1, 0, -1))
        scale = 0.8740598837209301
        transformed = transformed_normal(normal, scale)
        for tangent in tangents:
            scaled_tangent = (scale * tangent[0], tangent[1], tangent[2])
            self.assertAlmostEqual(sum(a * b for a, b in zip(transformed, scaled_tangent)), 0, places=12)


if __name__ == "__main__":
    unittest.main()
