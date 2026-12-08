"""Detailed VLocity control desk, retaining the authored cabin and desk shell.

Geometry is in the exporter's physical metre coordinates before body scaling.
The texture atlas is original schematic artwork generated with the standard
library so the resource-pack rebuild does not require additional dependencies.
"""
from __future__ import annotations

import math
import struct
import zlib


MATERIALS = {
    'cab_charcoal': (25, 29, 31, 255),
    'cab_rubber': (10, 12, 13, 255),
    'cab_silver': (165, 174, 179, 255),
    'cab_blue': (24, 112, 181, 255),
    'cab_red': (178, 29, 24, 255),
    'cab_green': (37, 119, 69, 255),
    'cab_amber': (197, 133, 24, 255),
}

FONT = dict(zip('ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-/.:', (
    '01110 10001 10001 11111 10001 10001 10001', '11110 10001 10001 11110 10001 10001 11110',
    '01111 10000 10000 10000 10000 10000 01111', '11110 10001 10001 10001 10001 10001 11110',
    '11111 10000 10000 11110 10000 10000 11111', '11111 10000 10000 11110 10000 10000 10000',
    '01111 10000 10000 10111 10001 10001 01111', '10001 10001 10001 11111 10001 10001 10001',
    '11111 00100 00100 00100 00100 00100 11111', '00111 00010 00010 00010 10010 10010 01100',
    '10001 10010 10100 11000 10100 10010 10001', '10000 10000 10000 10000 10000 10000 11111',
    '10001 11011 10101 10101 10001 10001 10001', '10001 11001 10101 10011 10001 10001 10001',
    '01110 10001 10001 10001 10001 10001 01110', '11110 10001 10001 11110 10000 10000 10000',
    '01110 10001 10001 10001 10101 10010 01101', '11110 10001 10001 11110 10100 10010 10001',
    '01111 10000 10000 01110 00001 00001 11110', '11111 00100 00100 00100 00100 00100 00100',
    '10001 10001 10001 10001 10001 10001 01110', '10001 10001 10001 10001 10001 01010 00100',
    '10001 10001 10001 10101 10101 10101 01010', '10001 10001 01010 00100 01010 10001 10001',
    '10001 10001 01010 00100 00100 00100 00100', '11111 00001 00010 00100 01000 10000 11111',
    '01110 10001 10011 10101 11001 10001 01110', '00100 01100 00100 00100 00100 00100 01110',
    '01110 10001 00001 00010 00100 01000 11111', '11110 00001 00001 01110 00001 00001 11110',
    '00010 00110 01010 10010 11111 00010 00010', '11111 10000 10000 11110 00001 00001 11110',
    '01110 10000 10000 11110 10001 10001 01110', '11111 00001 00010 00100 01000 01000 01000',
    '01110 10001 10001 01110 10001 10001 01110', '01110 10001 10001 01111 00001 00001 01110',
    '00000 00000 00000 11111 00000 00000 00000', '00001 00010 00010 00100 01000 01000 10000',
    '00000 00000 00000 00000 00000 00110 00110', '00000 00110 00110 00000 00110 00110 00000',
)))

TILES = {'main': (0, 0, 768, 256), 'left': (0, 256, 512, 512),
         'right': (512, 256, 1024, 512), 'lever': (0, 512, 512, 1024),
         'buttons': (512, 512, 1024, 768), 'emergency': (512, 768, 768, 1024)}


def write_atlas(path):
    size = 1024
    pixels = bytearray((30, 34, 37, 255)) * (size * size)
    white = (223, 226, 221, 255)
    gray = (81, 91, 96, 255)

    def rect(box, color):
        left, top, right, bottom = map(int, box)
        for y in range(max(0, top), min(size, bottom)):
            for x in range(max(0, left), min(size, right)):
                pixels[4 * (y * size + x):4 * (y * size + x) + 4] = bytes(color)

    def label(text, x, y, scale=2, color=white):
        start = x - (len(text) * 6 - 1) * scale / 2
        for character in text:
            for row, pattern in enumerate(FONT.get(character, '00000 ' * 6 + '00000').split()):
                for column, pixel in enumerate(pattern):
                    if pixel == '1':
                        rect((start + column * scale, y + row * scale,
                              start + (column + 1) * scale, y + (row + 1) * scale), color)
            start += 6 * scale

    def line(a, b, color, thickness=2):
        steps = max(abs(int(b[0] - a[0])), abs(int(b[1] - a[1])), 1)
        for i in range(steps + 1):
            x, y = (a[j] + (b[j] - a[j]) * i / steps for j in range(2))
            rect((x, y, x + thickness, y + thickness), color)

    def dial(cx, cy, radius, name):
        for n in range(61):
            angle = math.radians(140 + n * 260 / 60)
            inner = radius * (.78 if n % 5 == 0 else .89)
            line((cx + math.cos(angle) * inner, cy + math.sin(angle) * inner),
                 (cx + math.cos(angle) * radius, cy + math.sin(angle) * radius), white, 2)
        # Pressure instruments are decorative; live speed is the central field.
        line((cx, cy), (cx - radius * .55, cy + radius * .38), (219, 74, 42, 255), 3)
        label(name, cx, cy + 18, 2)
        label('BAR', cx, cy + 40, 1)

    rect((260, 45, 508, 186), (4, 10, 11, 255))
    label('SPEED', 384, 13, 3)
    label('KM/H', 384, 210, 3)
    dial(132, 116, 80, 'BRAKE')
    dial(636, 116, 80, 'MAIN RES')
    label('V/LINE - VLOCITY', 384, 238, 1)
    label('DOORS', 118, 276, 3)
    label('LEFT', 70, 342, 2); label('RIGHT', 188, 342, 2)
    label('CLOSE', 130, 439, 2)
    label('EXTERIOR LIGHTS', 352, 278, 2)
    label('HEAD', 294, 347, 2); label('MARKER', 415, 347, 2)
    label('WIPERS', 355, 439, 2)
    line((241, 270), (241, 494), gray)
    label('ENGINE', 624, 276, 3); label('START', 578, 341, 2); label('STOP', 687, 341, 2)
    label('STATUS', 855, 275, 3)
    rect((771, 311, 966, 410), (8, 18, 21, 255))
    label('SYSTEM', 870, 326, 2, (113, 176, 160, 255)); label('MONITOR', 870, 354, 2, (113, 176, 160, 255))
    label('CAB LIGHT', 635, 441, 2); label('RADIO', 875, 441, 2)
    rect((0, 512, 512, 1024), (151, 159, 164, 255))
    label('POWER / BRAKE', 256, 534, 3, (20, 24, 26, 255))
    label('BRAKE', 256, 588, 3, (20, 24, 26, 255)); label('POWER', 256, 955, 3, (20, 24, 26, 255))
    rect((225, 633, 287, 936), (12, 15, 17, 255))
    for y in range(645, 925, 28):
        line((185, y), (216, y), (30, 34, 37, 255), 3)
        line((296, y), (327, y), (30, 34, 37, 255), 3)
    label('NEUTRAL', 104, 779, 2, (20, 24, 26, 255))
    label('HORN', 600, 533, 3); label('REVERSER', 832, 533, 3)
    label('F  N  R', 832, 686, 3)
    rect((512, 768, 768, 1024), (171, 152, 40, 255))
    label('EMERGENCY', 640, 793, 3, (22, 24, 23, 255))
    label('BRAKE', 640, 962, 3, (22, 24, 23, 255))
    raw = b''.join(b'\0' + pixels[y * size * 4:(y + 1) * size * 4] for y in range(size))

    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data) & 0xffffffff)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', size, size, 8, 6, 0, 0, 0)) +
                     chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def _cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def _quad(part, corners, material, uv=None):
    start = len(part['positions']); part['positions'].extend(corners)
    a = [corners[1][i] - corners[0][i] for i in range(3)]
    b = [corners[2][i] - corners[0][i] for i in range(3)]
    normal = _cross(a, b); magnitude = math.sqrt(sum(v * v for v in normal))
    normal = tuple(v / magnitude for v in normal)
    uv = uv or [(0.5, 0.5)] * len(corners)
    for i in range(1, len(corners) - 1):
        part['faces'].append((material, [(start + j, uv[j], normal) for j in (0, i, i + 1)]))


def _part(group):
    return {'group': group, 'positions': [], 'faces': [], 'source': 'generated VLocity control desk'}


def _point(center, u, v, n, x, y, z):
    return tuple(center[i] + u[i] * x + v[i] * y + n[i] * z for i in range(3))


def _box(part, center, size, material, basis=((1, 0, 0), (0, 1, 0), (0, 0, 1))):
    u, v, n = basis
    vertices = [_point(center, u, v, n, x * size[0] / 2, y * size[1] / 2, z * size[2] / 2)
                for x, y, z in ((-1,-1,-1),(1,-1,-1),(1,1,-1),(-1,1,-1),(-1,-1,1),(1,-1,1),(1,1,1),(-1,1,1))]
    for face in ((0,3,2,1),(4,5,6,7),(0,4,7,3),(1,2,6,5),(0,1,5,4),(3,7,6,2)):
        _quad(part, [vertices[i] for i in face], material)


def _cylinder(part, center, radius, depth, material, axis=(0, 1, 0), segments=16):
    helper = (1, 0, 0) if abs(axis[0]) < .9 else (0, 0, 1)
    u = _cross(axis, helper); length = math.sqrt(sum(v*v for v in u)); u = tuple(v/length for v in u)
    v = _cross(axis, u)
    rings = [[_point(center, u, v, axis, radius * math.cos(i * math.tau / segments),
                     radius * math.sin(i * math.tau / segments), sign * depth / 2) for i in range(segments)] for sign in (-1, 1)]
    _quad(part, list(reversed(rings[0])), material); _quad(part, rings[1], material)
    for i in range(segments):
        j = (i + 1) % segments
        _quad(part, [rings[0][i], rings[0][j], rings[1][j], rings[1][i]], material)


def _panel(part, center, size, tile, angle=0, horizontal=False):
    if horizontal:
        basis = ((1, 0, 0), (0, 0, -1), (0, 1, 0))
    else:
        a = math.radians(angle); basis = ((math.cos(a), 0, math.sin(a)), (0, 1, 0), (-math.sin(a), 0, math.cos(a)))
    u, v, n = basis
    _box(part, center, (size[0] + .022, size[1] + .022, .022), 'cab_charcoal', basis)
    corners = [_point(center, u, v, n, x * size[0]/2, y*size[1]/2, .012) for x,y in ((-1,-1),(1,-1),(1,1),(-1,1))]
    left, top, right, bottom = TILES[tile]
    uv = [(left/1024,1-bottom/1024),(right/1024,1-bottom/1024),(right/1024,1-top/1024),(left/1024,1-top/1024)]
    _quad(part, corners, 'cab_panel', uv)
    for x in (-1, 1):
        for y in (-1, 1):
            _cylinder(part, _point(center, u, v, n, x*(size[0]/2-.009),y*(size[1]/2-.009),.014), .003, .004, 'cab_silver', n, 8)
    return basis


def remodel(parts, component_vertices):
    """Replace only eleven disconnected control islands; retain source indices.

    The foundation desk, seat, telephone, walls and partition are kept. Keeping
    the unused source positions until the existing PID pass compacts the mesh
    preserves that pass's authored component identifiers.
    """
    interior = next(part for part in parts if part['source'] == 'interior')
    seeds = (818,838,858,905,920,978,994,1018,1026,1052,1065)
    removed = set()
    for seed in seeds:
        indices = component_vertices(interior, seed)
        if not all(-.75 < interior['positions'][i][0] < .10 and
                   1.73 < interior['positions'][i][1] < 1.90 and
                   -11.02 < interior['positions'][i][2] < -10.45 for i in indices):
            raise ValueError(f'Source desk-control component changed: {seed}')
        removed.update(indices)
    original_faces = len(interior['faces'])
    interior['faces'] = [face for face in interior['faces'] if face[1][0][0] not in removed]
    desk = _part('interior_cab_console'); parts.append(desk)
    _panel(desk, (-.055, 1.915, -10.980), (.76, .28), 'main')
    left_basis = _panel(desk, (-.704, 1.905, -10.826), (.60, .26), 'left', -29)
    # End the right fascia before the authored telephone cradle. Its mounting
    # panel and handset remain in their original geometry and position.
    right_basis = _panel(desk, (.465, 1.905, -10.775), (.34, .26), 'right', 31)
    # Tactile controls sit proud of the dark fascias, with metal retaining rings.
    for center, basis, buttons in (
            ((-.704,1.905,-10.826),left_basis,[(-.21,.008,'cab_blue'),(-.07,.008,'cab_blue'),(-.14,-.085,'cab_blue'),(.08,.008,'cab_amber'),(.22,.008,'cab_silver'),(.15,-.085,'cab_rubber')]),
            ((.465,1.905,-10.775),right_basis,[(-.12,.005,'cab_green'),(-.04,.005,'cab_red'),(-.085,-.085,'cab_rubber')])):
        u,v,n=basis
        for x,y,material in buttons:
            _cylinder(desk,_point(center,u,v,n,x,y,.021),.019,.014,'cab_silver',n)
            _cylinder(desk,_point(center,u,v,n,x,y,.031),.014,.013,material,n)
    # The lever gate is metal with a full printed detent scale.
    _panel(desk, (-.49,1.785,-10.66), (.24,.36), 'lever', horizontal=True)
    _panel(desk, (.19,1.787,-10.825), (.34,.16), 'buttons', horizontal=True)
    _panel(desk, (.45,1.787,-10.69), (.12,.12), 'emergency', horizontal=True)
    _cylinder(desk,(-.49,1.805,-10.66),.037,.024,'cab_rubber')
    _cylinder(desk,(.095,1.808,-10.825),.022,.025,'cab_silver')
    _cylinder(desk,(.095,1.827,-10.825),.016,.018,'cab_rubber')
    _cylinder(desk,(.263,1.808,-10.825),.022,.025,'cab_silver')
    _box(desk,(.263,1.842,-10.825),(.010,.045,.018),'cab_silver')
    _box(desk,(.280,1.865,-10.825),(.045,.010,.020),'cab_rubber')
    _cylinder(desk,(.45,1.817,-10.69),.032,.030,'cab_silver')
    # Separate secondary brake lever, retained as a labelled visual instrument.
    _box(desk,(-.72,1.79,-10.65),(.10,.025,.20),'cab_charcoal')
    _cylinder(desk,(-.72,1.836,-10.65),.012,.085,'cab_silver')
    _cylinder(desk,(-.72,1.893,-10.65),.024,.040,'cab_red')
    lever=_part('power_brake_lever')
    _cylinder(lever,(0,.010,0),.028,.034,'cab_silver',axis=(1,0,0))
    _box(lever,(0,.063,0),(.022,.11,.024),'cab_silver')
    _cylinder(lever,(0,.132,0),.027,.15,'cab_rubber',axis=(1,0,0))
    _cylinder(lever,(.077,.132,0),.020,.007,'cab_charcoal',axis=(1,0,0))
    button=_part('emergency_button')
    _cylinder(button,(0,.010,0),.019,.025,'cab_red')
    _cylinder(button,(0,.029,0),.034,.026,'cab_red')
    _cylinder(button,(0,.044,0),.029,.006,'cab_red')
    controls=[{'name':'power_brake_lever','cab_control':'POWER_BRAKE_LEVER_REVERSED','pivot':[-.49,1.820,-10.66]},
              {'name':'emergency_button','cab_control':'EMERGENCY_BRAKE_BUTTON','pivot':[.45,1.835,-10.69]}]
    display={'name':'cab_speed','role':'SPEED_KMH','center':[-.055,1.925,-10.9665],
             'width':.28,'height':.14,'yaw':180,'housing_group':'interior_cab_console'}
    return {'parts':[lever,button], 'controls':controls, 'display':display,
            'source_control_seeds':list(seeds),'source_vertices_removed':sorted(removed),
            'source_control_triangles_removed':original_faces-len(interior['faces'])}
