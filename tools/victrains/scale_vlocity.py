"""Resize carriage width/height and place the complete train on the rail head."""
from __future__ import annotations

import math


BODY_SCALE = 1.075
# The default 3D rail's running surface in assets/mtr/models/rail/rail.obj.
# Use the tyre tread, not the deeper wheel flange, as the contact plane.
RAIL_HEAD_Y = 0.264280
SOURCE_TREAD_Y = 0.011889
RAIL_Y_OFFSET = RAIL_HEAD_Y - SOURCE_TREAD_Y


def body_point(point, floor_y, factor=BODY_SCALE, y_offset=0):
    x, y, z = point
    return [x * factor, floor_y + (y - floor_y) * factor + y_offset, z]


def body_bounds(bounds, floor_y, factor=BODY_SCALE, y_offset=0):
    return [body_point(point, floor_y, factor, y_offset) for point in bounds]


def scale_geometry(parts, floor_y, factor=BODY_SCALE, y_offset=0):
    """Scale only the supplied carriage meshes; never pass bogie meshes here."""
    for part in parts:
        part['positions'] = [body_point(point, floor_y, factor, y_offset) for point in part['positions']]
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


def translate_geometry(parts, y_offset):
    """Lift bogies without resizing their wheels or altering their normals/UVs."""
    for part in parts:
        part['positions'] = [[x, y + y_offset, z] for x, y, z in part['positions']]


def scale_door(door, floor_y, factor=BODY_SCALE, y_offset=0):
    for field in ('min', 'max', 'center'):
        door[field] = body_point(door[field], floor_y, factor, y_offset)


def scale_display(display, floor_y, factor=BODY_SCALE, y_offset=0):
    display['center'] = body_point(display['center'], floor_y, factor, y_offset)
    yaw = math.radians(display['yaw'])
    # A nose/interior screen spans X; a side destination screen spans Z.
    horizontal_scale = math.hypot(math.cos(yaw) * factor, math.sin(yaw))
    display['width'] *= horizontal_scale
    display['height'] *= factor
    for field in ('housing_bounds', 'window_bounds'):
        if field in display:
            display[field] = body_bounds(display[field], floor_y, factor, y_offset)
    for field in ('roof_anchor_y', 'housing_anchor_y'):
        if field in display:
            display[field] = floor_y + (display[field] - floor_y) * factor + y_offset
    # source_bounds and component scale describe the authored, unscaled input.
