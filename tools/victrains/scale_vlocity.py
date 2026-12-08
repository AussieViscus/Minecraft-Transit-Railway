"""Resize carriage width/height while preserving the floor, length and bogies."""
from __future__ import annotations

import math


BODY_SCALE = 1.075


def body_point(point, floor_y, factor=BODY_SCALE):
    x, y, z = point
    return [x * factor, floor_y + (y - floor_y) * factor, z]


def body_bounds(bounds, floor_y, factor=BODY_SCALE):
    return [body_point(point, floor_y, factor) for point in bounds]


def scale_geometry(parts, floor_y, factor=BODY_SCALE):
    """Scale only the supplied carriage meshes; never pass bogie meshes here."""
    for part in parts:
        part['positions'] = [body_point(point, floor_y, factor) for point in part['positions']]
        faces = []
        for material, corners in part['faces']:
            scaled = []
            for index, uv, normal in corners:
                # Inverse transpose for anisotropic XY scaling keeps sloping
                # noses/roofs lit correctly. The positive determinant keeps winding.
                nx, ny, nz = normal[0] / factor, normal[1] / factor, normal[2]
                magnitude = math.sqrt(nx * nx + ny * ny + nz * nz)
                transformed = (nx / magnitude, ny / magnitude, nz / magnitude) if magnitude else (0, 0, 0)
                scaled.append((index, uv, transformed))
            faces.append((material, scaled))
        part['faces'] = faces


def scale_door(door, floor_y, factor=BODY_SCALE):
    for field in ('min', 'max', 'center'):
        door[field] = body_point(door[field], floor_y, factor)


def scale_display(display, floor_y, factor=BODY_SCALE):
    display['center'] = body_point(display['center'], floor_y, factor)
    yaw = math.radians(display['yaw'])
    # A nose/interior screen spans X; a side destination screen spans Z.
    horizontal_scale = math.hypot(math.cos(yaw) * factor, math.sin(yaw))
    display['width'] *= horizontal_scale
    display['height'] *= factor
    if 'housing_bounds' in display:
        display['housing_bounds'] = body_bounds(display['housing_bounds'], floor_y, factor)
    if 'roof_anchor_y' in display:
        display['roof_anchor_y'] = floor_y + (display['roof_anchor_y'] - floor_y) * factor
    # source_bounds and component scale describe the authored, unscaled input.
