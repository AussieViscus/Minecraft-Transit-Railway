"""Rebuilt VLocity control desk, retaining the authored cabin around it.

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
    'cab_desk_grey': (137, 143, 142, 255),
    'cab_desk_edge': (113, 121, 122, 255),
    'cab_desk_base': (91, 100, 103, 255),
}

# Atlas coordinates stay in the original 1024-unit layout so panel UVs and the
# live speed aperture retain their dimensions. Artwork is rasterized directly
# at the final resolution; this is not an enlarged bitmap font.
BASE_ATLAS_SIZE = 1024
ATLAS_SIZE = 2048

# Original single-stroke engineering sans. Points use a 10-unit cap height;
# curves have enough vertices to remain smooth at the final atlas resolution.
# Keeping the outlines here makes exports deterministic on Blender's Python,
# without an installed system font or a separate raster/font dependency.
FONT = {
    'A': (((0,10),(3,0),(6,10)), ((1.2,6),(4.8,6))),
    'B': (((0,10),(0,0),(3.5,0),(5.4,.8),(6,2),(5.7,3.6),(4.4,4.8),(0,4.8)), ((4,4.8),(5.7,5.7),(6.2,7.1),(5.9,8.8),(4.4,10),(0,10))),
    'C': (((6,1),(4.5,0),(2,0),(.5,1.3),(0,3),(0,7),(.5,8.7),(2,10),(4.5,10),(6,9)),),
    'D': (((0,10),(0,0),(3,0),(5,1),(6,3),(6,7),(5,9),(3,10),(0,10)),),
    'E': (((6,0),(0,0),(0,10),(6,10)), ((0,4.8),(4.8,4.8))),
    'F': (((6,0),(0,0),(0,10)), ((0,4.8),(4.8,4.8))),
    'G': (((6,1),(4.5,0),(2,0),(.5,1.3),(0,3),(0,7),(.5,8.7),(2,10),(4.5,10),(6,9),(6,5.5),(3.4,5.5)),),
    'H': (((0,0),(0,10)), ((6,0),(6,10)), ((0,5),(6,5))),
    'I': (((1.5,0),(1.5,10)),),
    'J': (((5,0),(5,7.5),(4.4,9.2),(3,10),(1.3,10),(0,8.8)),),
    'K': (((0,0),(0,10)), ((6,0),(0,6)), ((2.2,3.8),(6,10))),
    'L': (((0,0),(0,10),(5.5,10)),),
    'M': (((0,10),(0,0),(3.5,6.1),(7,0),(7,10)),),
    'N': (((0,10),(0,0),(6,10),(6,0)),),
    'O': (((2,0),(.5,1.2),(0,3),(0,7),(.5,8.8),(2,10),(4,10),(5.5,8.8),(6,7),(6,3),(5.5,1.2),(4,0),(2,0)),),
    'P': (((0,10),(0,0),(3.8,0),(5.4,.8),(6,2.5),(5.4,4.3),(3.8,5),(0,5)),),
    'Q': (((2,0),(.5,1.2),(0,3),(0,7),(.5,8.8),(2,10),(4,10),(5.5,8.8),(6,7),(6,3),(5.5,1.2),(4,0),(2,0)), ((3.8,7.7),(6.8,10.8))),
    'R': (((0,10),(0,0),(3.8,0),(5.4,.8),(6,2.5),(5.4,4.3),(3.8,5),(0,5)), ((3.3,5),(6.3,10))),
    'S': (((6,.9),(4.6,0),(1.8,0),(.4,.9),(0,2.5),(.7,4),(5.2,6),(6,7.4),(5.6,9),(4.1,10),(1.5,10),(0,9.1)),),
    'T': (((0,0),(6,0)), ((3,0),(3,10))),
    'U': (((0,0),(0,7.5),(.6,9.2),(2,10),(4,10),(5.4,9.2),(6,7.5),(6,0)),),
    'V': (((0,0),(3,10),(6,0)),),
    'W': (((0,0),(1.8,10),(4,3.6),(6.2,10),(8,0)),),
    'X': (((0,0),(6,10)), ((6,0),(0,10))),
    'Y': (((0,0),(3,5),(6,0)), ((3,5),(3,10))),
    'Z': (((0,0),(6,0),(0,10),(6,10)),),
    '0': (((2,0),(.5,1.2),(0,3),(0,7),(.5,8.8),(2,10),(4,10),(5.5,8.8),(6,7),(6,3),(5.5,1.2),(4,0),(2,0)),),
    '1': (((.5,2),(3,0),(3,10)), ((.5,10),(5.5,10))),
    '2': (((0,1.4),(1.3,0),(4.2,0),(5.7,1.1),(6,2.7),(5.2,4.3),(0,10),(6,10)),),
    '3': (((0,.8),(1.5,0),(4.3,0),(5.7,1),(6,2.5),(5.2,4),(3,4.8)), ((3,4.8),(5,5.4),(6,7),(5.7,8.7),(4.2,10),(1.4,10),(0,9.2))),
    '4': (((4.5,10),(4.5,0),(0,7),(6.5,7)),),
    '5': (((6,0),(.5,0),(0,4.8),(3.8,4.8),(5.5,5.7),(6,7.3),(5.5,9),(4,10),(1.5,10),(0,9)),),
    '6': (((5.5,.7),(4,0),(2,0),(.5,1.6),(0,4.5),(0,7.6),(.6,9.1),(2,10),(4,10),(5.5,9.1),(6,7.5),(5.4,5.8),(4,5),(2,5),(0,6)),),
    '7': (((0,0),(6,0),(1.5,10)),),
    '8': (((2,0),(.4,1),(0,2.5),(.7,4),(4.8,5.7),(6,7.3),(5.5,9),(4,10),(2,10),(.5,9),(0,7.3),(1.2,5.7),(5.3,4),(6,2.5),(5.6,1),(4,0),(2,0)),),
    '9': (((6,4),(4,5),(2,5),(.6,4.2),(0,2.5),(.5,.9),(2,0),(4,0),(5.4,.9),(6,2.4),(6,5.5),(5.5,8.4),(4,10),(2,10),(.5,9.3)),),
    '-': (((0,5),(5,5)),), '/': (((0,10),(5,0)),),
    '.': (((1,9.5),(1,10)),), ':': (((1,2),(1,2.5)),((1,7.5),(1,8))),
    '+': (((0,5),(6,5)),((3,2),(3,8))),
}

TILES = {'main': (0, 0, 768, 256), 'left': (0, 256, 512, 512),
         'right': (512, 256, 1024, 512), 'lever': (0, 512, 512, 1024),
         'buttons': (512, 512, 1024, 768), 'emergency': (512, 768, 768, 1024)}


def write_atlas(path):
    """Draw the instrument artwork at full resolution, with smooth fine type."""
    size = ATLAS_SIZE
    scale = size / BASE_ATLAS_SIZE
    pixels = bytearray((27, 31, 34, 255)) * (size * size)
    white = (218, 221, 215, 255)
    muted = (148, 157, 158, 255)
    gray = (82, 91, 96, 255)
    black = (13, 17, 19, 255)
    dark_ink = (28, 32, 34, 255)

    def blend(x, y, color, coverage):
        if not (0 <= x < size and 0 <= y < size) or coverage <= 0:
            return
        index = 4 * (y * size + x)
        if coverage >= 1:
            pixels[index:index + 4] = bytes(color)
        else:
            for channel in range(3):
                pixels[index + channel] = round(pixels[index + channel] * (1 - coverage) + color[channel] * coverage)

    def rect(box, color):
        left, top, right, bottom = [round(value * scale) for value in box]
        left, right = max(0, left), min(size, right)
        row = bytes(color) * max(0, right - left)
        for y in range(max(0, top), min(size, bottom)):
            start = 4 * (y * size + left)
            pixels[start:start + len(row)] = row

    def line(a, b, color=white, thickness=.85):
        ax, ay, bx, by = a[0]*scale, a[1]*scale, b[0]*scale, b[1]*scale
        radius = thickness * scale / 2
        length2 = (bx - ax)**2 + (by - ay)**2
        for y in range(max(0, math.floor(min(ay, by)-radius-1)), min(size, math.ceil(max(ay, by)+radius+1))):
            for x in range(max(0, math.floor(min(ax, bx)-radius-1)), min(size, math.ceil(max(ax, bx)+radius+1))):
                projection = min(1, max(0, ((x+.5-ax)*(bx-ax)+(y+.5-ay)*(by-ay))/length2)) if length2 else 0
                distance = math.hypot(x+.5-ax-projection*(bx-ax), y+.5-ay-projection*(by-ay))
                blend(x, y, color, min(1, max(0, radius+.5-distance)))

    def circle(cx, cy, radius, color, thickness=None):
        cx, cy, radius = cx*scale, cy*scale, radius*scale
        inner = max(0, radius - thickness*scale) if thickness is not None else 0
        for y in range(max(0, math.floor(cy-radius-1)), min(size, math.ceil(cy+radius+1))):
            for x in range(max(0, math.floor(cx-radius-1)), min(size, math.ceil(cx+radius+1))):
                distance = math.hypot(x+.5-cx, y+.5-cy)
                coverage = min(1, radius+.5-distance)
                if inner:
                    coverage = min(coverage, distance-inner+.5)
                blend(x, y, color, max(0, coverage))

    def outline(box, color=gray, thickness=.75, corner=4):
        left, top, right, bottom = box
        # A modest chamfer keeps the inset panel outlines neat at oblique views.
        points = ((left+corner,top),(right-corner,top),(right,top+corner),(right,bottom-corner),
                  (right-corner,bottom),(left+corner,bottom),(left,bottom-corner),(left,top+corner),(left+corner,top))
        for a, b in zip(points, points[1:]):
            line(a, b, color, thickness)

    def label(text, x, y, height=10, color=white, x_scale=1):
        widths = [3.3 if character == ' ' else max(point[0] for stroke in FONT[character] for point in stroke) + .7 for character in text]
        spacing = 1.8
        unit = height / 10
        start = x - (sum(widths) + max(0, len(text)-1)*spacing) * unit * x_scale / 2
        for character, width in zip(text, widths):
            for stroke in FONT.get(character, ()):
                for a, b in zip(stroke, stroke[1:]):
                    line((start+a[0]*unit*x_scale,y+a[1]*unit), (start+b[0]*unit*x_scale,y+b[1]*unit), color, max(.55, height*.075))
            start += (width+spacing) * unit * x_scale

    def screw(x, y):
        circle(x, y, 3.2, (12, 15, 17, 255))
        circle(x, y, 2.5, (119, 127, 130, 255))
        circle(x-.3, y-.3, 2, (153, 160, 160, 255), .4)
        line((x-1.6,y+.8),(x+1.6,y-.8), black, .7)

    def panel(box, metal=False):
        left, top, right, bottom = box
        for y in range(round(top*scale), round(bottom*scale)):
            # Subtle, deterministic horizontal machining/paint variation.
            brush = ((y*37) % 11 - 5) * (.19 if metal else .06)
            shade = 2.3 * math.cos((y/scale-top)/(bottom-top)*math.pi) + brush
            base = (150,158,163) if metal else (29,34,37)
            color = tuple(round(channel + shade) for channel in base) + (255,)
            rect((left,y/scale,right,(y+1)/scale),color)
        outline((left+5,top+5,right-5,bottom-5), (81,89,92,255) if metal else (60,68,72,255), .6)
        for x in (left+11,right-11):
            for y in (top+11,bottom-11):
                screw(x,y)

    def dial(cx, cy, radius, name, maximum, needle):
        circle(cx,cy,radius+4,(17,21,23,255))
        circle(cx,cy,radius+2,(126,134,136,255),1.3)
        circle(cx,cy,radius,(7,11,12,255))
        circle(cx,cy,radius-.8,(62,71,75,255),.6)
        for n in range(61):
            angle = math.radians(140 + n*260/60)
            major = n % 10 == 0
            inner = radius*(.77 if major else .85 if n%5==0 else .9)
            line((cx+math.cos(angle)*inner,cy+math.sin(angle)*inner),
                 (cx+math.cos(angle)*radius*.95,cy+math.sin(angle)*radius*.95),white,1.0 if major else .6)
            if major:
                number = str(round(n/60*maximum))
                label(number,cx+math.cos(angle)*radius*.62,cy+math.sin(angle)*radius*.62-4.5,8.5)
        # These pressure dials are printed reference instruments. Only the
        # central speed field is a native, live vehicle display.
        angle=math.radians(140+needle/maximum*260)
        line((cx-math.cos(angle)*10,cy-math.sin(angle)*10),
             (cx+math.cos(angle)*radius*.73,cy+math.sin(angle)*radius*.73),(204,75,49,255),2)
        circle(cx,cy,5,(129,137,137,255)); circle(cx,cy,2.9,(36,40,42,255))
        label('BAR',cx,cy+17,7.5,muted)
        label(name,cx,cy+radius+10,9.5)

    for name, box in TILES.items():
        panel(box, name=='lever')

    # The existing native SPEED_KMH display occupies this exact aperture.
    outline((252,37,516,194),(110,119,120,255),1,7)
    rect((260,45,508,186),(4,10,11,255))
    line((262,47),(506,47),(31,47,49,255),.6)
    label('SPEED',384,17,10.5)
    label('KM/H',384,204,10)
    label('V/LINE',384,230,8,muted)
    dial(132,108,76,'BRAKE PIPE',6,5)
    dial(636,108,76,'MAIN RESERVOIR',12,8)
    for box in ((28,205,238,246),(530,205,740,246)):
        outline(box,(123,132,131,255),.55,3)
    for x,name in ((50,'SAND'),(105,'DEMIST'),(160,'FAN'),(215,'HEAT'),
                   (552,'PA'),(607,'DEST'),(662,'ACK'),(717,'TEST')):
        label(name,x,210,5.8)
        circle(x,225,9,(88,98,99,255),.55)
        for angle in (-140,-90,-40):
            a=math.radians(angle)
            line((x+math.cos(a)*10.5,225+math.sin(a)*10.5),
                 (x+math.cos(a)*12,225+math.sin(a)*12),white,.55)
        label('0',x-12,235,4.8,muted)
        label('1',x+12,235,4.8,muted)

    label('DOOR CONTROL',129,278,11)
    label('EXTERIOR LIGHTS',356,278,10)
    line((245,274),(245,489),gray,.6)
    outline((24,305,226,493),(123,132,131,255),.65,4)
    label('LEFT',70,316,8.5); label('RIGHT',188,316,8.5)
    label('RELEASE',129,344,8.5)
    label('CLOSE',129,435,8.5)
    for x in (70,188):
        for y in (376,468):
            circle(x,y,22,(105,117,119,255),.65)
            line((x-5,y-25),(x+5,y-25),white,.65)
    label('HEADLIGHT',294,339,8); label('MARKER',415,339,8)
    label('WIPERS',355,435,8.5)
    for x,y in ((294,376),(415,376),(355,468)):
        circle(x,y,20,(105,117,119,255),.65)
        line((x,y-22),(x,y-27),white,.65)
        label('OFF',x-24,y+22,5.8,muted)
        label('ON',x+23,y+22,5.8,muted)
    label('ENGINE',628,278,11,x_scale=1.45)
    label('START',578,343,8.5,x_scale=1.45); label('STOP',687,343,8.5,x_scale=1.45)
    label('STATUS',870,278,11,x_scale=1.45)
    outline((537,308,734,418),(123,132,131,255),.65,4)
    for x in (578,687):
        circle(x,376,24,(105,117,119,255),.65)
    outline((775,307,974,414),gray,.7)
    rect((780,312,969,409),(9,18,21,255))
    label('SYSTEM MONITOR',874,326,8,(139,169,157,255),1.35)
    for x,y,name in ((788,350,'BRAKE'),(880,350,'ENGINE'),(788,375,'DOORS'),(880,375,'AIR')):
        rect((x,y,x+81,y+21),(25,35,37,255))
        outline((x,y,x+81,y+21),(52,69,69,255),.5,1)
        label(name,x+40,y+7,6,(137,159,150,255),1.35)
    label('CAB LIGHT',635,435,8.5,x_scale=1.45)
    label('RADIO',875,435,8.5,x_scale=1.45)
    for x in (635,875):
        circle(x,468,23,(105,117,119,255),.65)
        line((x,442),(x,447),white,.7)
        label('OFF',x-36,490,5.8,muted,1.45)
        label('ON',x+36,490,5.8,muted,1.45)

    label('POWER / BRAKE',256,537,15,dark_ink)
    label('BRAKE',256,581,12,dark_ink)
    label('POWER',256,975,12,dark_ink)
    outline((214,619,298,952),(79,88,92,255),1.1,7)
    rect((225,630,287,941),(15,19,21,255))
    line((228,633),(228,938),(4,7,8,255),1.5)
    detents = (('EMER',638),('7',655),('6',671),('5',687),('4',703),('3',719),('2',735),('1',751),
               ('N',768),('1',791),('2',814),('3',837),('4',860),('5',883),('6',906),('7',929))
    for name,y in detents:
        ink=(118,34,24,255) if name=='EMER' else dark_ink
        line((187,y),(215,y),ink,1.3 if name in ('EMER','N') else .8)
        line((297,y),(325,y),ink,1.3 if name in ('EMER','N') else .8)
        label(name,164,y-4.5,8.5,ink)
    label('NEUTRAL',387,763,10,dark_ink)
    line((335,768),(345,768),dark_ink,.8)

    label('HORN',618,536,12)
    label('REVERSER',876,536,12)
    label('LOW',586,685,9); label('HIGH',649,685,9)
    label('F',830,674,11); label('N',876,691,11); label('R',922,674,11)
    outline((532,526,713,735),gray,.7)
    outline((733,526,1003,735),gray,.7)
    label('DIRECTION',876,719,8,muted)

    # Safety collar surrounds the separate animated mushroom button.
    rect((518,774,762,1018),(178,159,55,255))
    outline((522,778,758,1014),(65,61,31,255),1)
    label('EMERGENCY',640,794,16,dark_ink)
    label('BRAKE',640,971,16,dark_ink)
    circle(640,896,75,(72,66,32,255),1)
    label('PUSH',640,838,10,dark_ink)
    for x in (529,751):
        for y in (785,1007):
            screw(x,y)

    raw = b''.join(b'\0'+pixels[y*size*4:(y+1)*size*4] for y in range(size))

    def chunk(kind, data):
        return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data)&0xffffffff)
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',size,size,8,6,0,0,0))+
                     chunk(b'IDAT',zlib.compress(raw,9))+chunk(b'IEND',b''))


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


def _cylinder(part, center, radius, depth, material, axis=(0, 1, 0), segments=24):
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


def _rounded_outline(points, radius=.025, segments=6):
    """Round an X/Z or U/V polygon without changing its straight-edge tangents."""
    rounded=[]
    for i,point in enumerate(points):
        before,after=points[i-1],points[(i+1)%len(points)]
        lengths=[math.dist(point,other) for other in (before,after)]
        distance=min(radius,min(lengths)/3)
        start=tuple(point[a]+(before[a]-point[a])*distance/lengths[0] for a in range(2))
        end=tuple(point[a]+(after[a]-point[a])*distance/lengths[1] for a in range(2))
        for step in range(segments+1):
            t=step/segments
            rounded.append(tuple((1-t)**2*start[a]+2*(1-t)*t*point[a]+t*t*end[a] for a in range(2)))
    return rounded


def _area(points):
    return sum(p[0]*points[(i+1)%len(points)][1]-points[(i+1)%len(points)][0]*p[1] for i,p in enumerate(points))/2


def _triangulate(points):
    """Ear clipping keeps the driver's concave knee recess open."""
    remaining=list(range(len(points))); triangles=[]
    if _area(points)<0:remaining.reverse()
    def cross(a,b,c):return (b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])
    while len(remaining)>3:
        for i,index in enumerate(remaining):
            previous,next_index=remaining[i-1],remaining[(i+1)%len(remaining)]
            a,b,c=[points[n] for n in (previous,index,next_index)]
            if cross(a,b,c)<=1e-10:continue
            if any(cross(a,b,points[n])>=-1e-10 and cross(b,c,points[n])>=-1e-10 and cross(c,a,points[n])>=-1e-10
                   for n in remaining if n not in (previous,index,next_index)):continue
            triangles.append((previous,index,next_index));remaining.pop(i);break
        else:raise ValueError('Desk outline cannot be triangulated')
    triangles.append(tuple(remaining));return triangles


def _inset(points, distance):
    result=[]
    for i,p in enumerate(points):
        before,after=points[i-1],points[(i+1)%len(points)]
        normals=[]
        for start,end in ((before,p),(p,after)):
            dx,dz=end[0]-start[0],end[1]-start[1];length=math.hypot(dx,dz)
            normals.append((-dz/length,dx/length))
        bisector=tuple(normals[0][a]+normals[1][a] for a in range(2))
        denominator=sum(bisector[a]*normals[0][a] for a in range(2))
        result.append(tuple(p[a]+distance*bisector[a]/denominator for a in range(2)))
    return result


def _desk_prism(part, outline, bottom, top, material='cab_desk_grey', bevel=.018, radius=.035):
    """Closed moulding with rounded plan corners and a rounded top/bottom lip."""
    if _area(outline)<0:outline=list(reversed(outline))
    outline=_rounded_outline(outline,radius,6)
    bevel=min(bevel,(top-bottom)/4)
    profile=[(bevel,bottom),(.293*bevel,bottom+.293*bevel),(0,bottom+bevel),
             (0,top-bevel),(.293*bevel,top-.293*bevel),(bevel,top)]
    rings=[[(x,y,z) for x,z in _inset(outline,inset)] for inset,y in profile]
    for a,b in zip(rings,rings[1:]):
        for i in range(len(outline)):
            j=(i+1)%len(outline)
            _quad(part,[a[i],b[i],b[j],a[j]],material)
    for triangle in _triangulate(outline):
        _quad(part,[rings[0][i] for i in triangle],material)
        _quad(part,[rings[-1][i] for i in reversed(triangle)],material)


def _rounded_box(part, center, size, material, basis=((1,0,0),(0,1,0),(0,0,1)), radius=.025):
    width,height,depth=size;u,v,n=basis
    outline=_rounded_outline([(-width/2,-height/2),(width/2,-height/2),(width/2,height/2),(-width/2,height/2)],radius,8)
    profiles=[(depth/2-.008,.008),(depth/2,0),(-depth/2,0),(-depth/2+.008,.008)]
    rings=[[_point(center,u,v,n,x,y,z) for x,y in _inset(outline,inset)] for z,inset in profiles]
    for a,b in zip(rings,rings[1:]):
        for i in range(len(outline)):
            j=(i+1)%len(outline)
            _quad(part,[a[i],b[i],b[j],a[j]],material)
    _quad(part,rings[0],material);_quad(part,list(reversed(rings[-1])),material)


def _mounted_panel(details, shell, panels, name, center, size, tile, angle=0, horizontal=False):
    basis=_panel(details,center,size,tile,angle,horizontal)
    u,v,n=basis
    # A closed grey enclosure follows each fascia exactly, with its base sunk
    # into the common countertop. Horizontal controls have dedicated plinths.
    depth=.045 if horizontal else .13
    housing_center=tuple(center[i]-n[i]*(depth/2-.007) for i in range(3))
    _rounded_box(shell,housing_center,(size[0]+.06,size[1]+.055,depth),'cab_desk_grey',basis)
    panels.append({'name':name,'center':[center[i]+n[i]*.012 for i in range(3)],'size':list(size),'basis':[list(axis) for axis in basis]})
    return basis


def _tile_control(part, center, size, basis, tile, pixel, style, material='cab_rubber'):
    left,top,right,bottom=TILES[tile];px,py=pixel;u,v,n=basis
    x=((px-left)/(right-left)-.5)*size[0]
    y=(.5-(py-top)/(bottom-top))*size[1]
    small=style=='small_selector';radius=.009 if small else .018
    _cylinder(part,_point(center,u,v,n,x,y,.020),radius+.004,.012,'cab_silver',n)
    _cylinder(part,_point(center,u,v,n,x,y,.029),radius,.013,material,n)
    if 'selector' in style:
        _box(part,_point(center,u,v,n,x,y,.039),(radius*.32,radius*1.4,.004),'cab_silver',basis)


def _lining_strip(part, outer, inner):
    """Close a return between the authored sill and the inset desk lining.

    Each rail follows its own height; a level, straight wall leaves a wedge
    beneath the curved window jamb when viewed from the driver's seat.
    The underside and end caps keep the return solid from below as well.
    """
    top = outer + list(reversed(inner))
    if _area([(x, z) for x, _, z in top]) < 0:
        outer, inner = inner, outer
    lower_outer = [(x, y - .025, z) for x, y, z in outer]
    lower_inner = [(x, y - .025, z) for x, y, z in inner]
    for i in range(len(outer) - 1):
        j = i + 1
        for corners in ((outer[i], inner[i], inner[j], outer[j]),
                        (lower_outer[i], lower_outer[j], lower_inner[j], lower_inner[i]),
                        (outer[i], outer[j], lower_outer[j], lower_outer[i]),
                        (inner[i], lower_inner[i], lower_inner[j], inner[j])):
            _quad(part, corners, 'cab_desk_grey')
    _quad(part, (outer[0], lower_outer[0], lower_inner[0], inner[0]), 'cab_desk_grey')
    _quad(part, (outer[-1], inner[-1], lower_inner[-1], lower_outer[-1]), 'cab_desk_grey')


def _cab_lining(parts, interior, side_path):
    """Join the replacement desk to the original curved jambs and window sills."""
    lining = _part('interior_cab_lining')
    parts.append(lining)
    # Exact retained sill/jamb vertices, ordered from the side window toward
    # the windscreen. The source is slightly asymmetric, so do not mirror it.
    contours = ((719, 715, 716, 672, 3093, 695, 3091, 3094),
                (635, 633, 634, 966, 965, 967, 968, 969))
    front_joins = []
    for side, indices in zip((-1, 1), contours):
        outer = [interior['positions'][index] for index in indices]
        inner = []
        for x, y, z in outer:
            # Meet the existing liner just inside its rounded top edge.
            sample_z = max(side_path[-1][1] + .01, z)
            for (ax, az), (bx, bz) in zip(side_path, side_path[1:]):
                if bz <= sample_z <= az:
                    t = (sample_z - az) / (bz - az)
                    inner.append((side * (ax + t * (bx - ax) - .01), 1.908, sample_z))
                    break
            else:
                raise ValueError('Cab sill no longer meets the replacement side lining')
        _lining_strip(lining, outer, inner)
        front_joins.append(inner[-1])
    # A separate shallow apron closes the narrow gap behind the centre fascia
    # and joins both corner returns to the lower windscreen ledge.
    outer = [interior['positions'][index] for index in (3094, 663, 575, 3090, 969)]
    inner = [front_joins[0], (-.62, 1.79, -11.0), (0, 1.79, -11.105),
             (.62, 1.79, -10.95), front_joins[1]]
    _lining_strip(lining, outer, inner)


def remodel(parts, component_vertices):
    """Replace the complete welded desk and its old controls, retaining the cabin.

    The source desk shares boundary vertices with the cabin, so selection is by
    measured desk faces, never by deleting its entire connected component.
    Original indices stay intact until the later roof-PID pass compacts them.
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
    original_faces=list(interior['faces'])
    desk_vertices=set(range(723,818))|set(range(928,978))|set(range(1084,1089))|set(range(3088,3096))|{587}
    desk_faces=[]
    for index,(_,corners) in enumerate(original_faces):
        if any(i in desk_vertices for i,_,_ in corners) and all(abs(interior['positions'][i][0])<1.28 and
                1.06<interior['positions'][i][1]<2.11 and interior['positions'][i][2]<-9.85 for i,_,_ in corners):
            desk_faces.append(index)
    if len(desk_faces)!=310:raise ValueError(f'Source desk topology changed: {len(desk_faces)} faces')
    # These small triangles belong to the adjoining window/windscreen ledges,
    # despite sharing a vertex with the old desk. Keep their original UVs.
    sill_faces = {913, 917, 940, 953, 1028, 1047}
    desk_faces = [index for index in desk_faces if index not in sill_faces]
    removed_faces=set(desk_faces)|{i for i,face in enumerate(original_faces) if face[1][0][0] in removed}
    interior['faces']=[face for i,face in enumerate(original_faces) if i not in removed_faces]
    desk=_part('interior_cab_console');shell=_part('interior_cab_desk');parts.extend((desk,shell));panels=[]
    # Closed horseshoe countertop with a genuine concave knee opening. Its
    # rounded driver-facing edge and skirt are shared by all three fascias.
    outline=[(-.45,-11.12),(.35,-11.12),(.91,-10.80),(.92,-10.61),(.39,-10.61),(.29,-10.70),
             (.17,-10.735),(-.16,-10.735),(-.29,-10.67),(-.38,-10.48),(-.43,-10.36),(-.97,-10.36),(-1.07,-10.68),(-1.04,-10.80)]
    _desk_prism(shell,outline,1.69,1.80,bevel=.025,radius=.055)
    _desk_prism(shell,[(-.99,-10.98),(-.47,-11.05),(-.41,-10.55),(-.45,-10.40),(-.96,-10.40),(-1.03,-10.72)],1.095,1.715,'cab_desk_base',.025,.05)
    _desk_prism(shell,[(.38,-11.03),(.86,-10.82),(.88,-10.64),(.42,-10.64),(.34,-10.76)],1.095,1.715,'cab_desk_base',.025,.035)
    _rounded_box(shell,(-.04,1.40,-11.04),(.82,.60,.15),'cab_desk_base',radius=.04)
    _rounded_box(shell,(-.04,1.63,-10.78),(.50,.16,.08),'cab_desk_edge',radius=.03)
    # The authored desk also formed the lower inner cab walls. Closed return
    # liners cover those pockets below the retained window sills, following the
    # tapered cab sides without extending into either seat or the glazing.
    side_path=[(1.18,-9.88),(1.12,-10.43),(1.08,-10.76),(.65,-11.15)]
    for side in (-1,1):
        path=[(side*x,z) for x,z in side_path]
        liner=[(x-.02,z) for x,z in path]+[(x+.02,z) for x,z in reversed(path)]
        _desk_prism(shell,liner,1.085,1.918,'cab_desk_grey',.005,.008)
    _cab_lining(parts, interior, side_path)
    _desk_prism(shell,[(-1.16,-10.78),(-1.18,-9.88),(-.94,-9.88),(-.94,-10.36),(-1.04,-10.76)],
                1.72,1.80,'cab_desk_grey',.018,.025)
    # Driver-side service covers and ventilation are recessed into the skirt.
    for cx,cz,width in ((-.70,-10.391,.36),(.64,-10.631,.27)):
        _rounded_box(desk,(cx,1.40,cz),(width,.35,.009),'cab_desk_edge',radius=.018)
        for row in range(5):_box(desk,(cx,1.36+row*.032,cz+.006),(width*.72,.006,.003),'cab_charcoal')
        for sx in (-1,1):
            for sy in (-1,1):_cylinder(desk,(cx+sx*(width/2-.018),1.40+sy*.15,cz+.009),.004,.004,'cab_silver',axis=(0,0,1),segments=12)
    main_center=(-.055,1.955,-10.980);left_center=(-.6974,1.945,-10.8345);right_center=(.4907,1.945,-10.8925)
    main_basis=_mounted_panel(desk,shell,panels,'main',main_center,(.76,.28),'main')
    left_basis=_mounted_panel(desk,shell,panels,'left',left_center,(.60,.26),'left',-29)
    right_basis=_mounted_panel(desk,shell,panels,'right',right_center,(.34,.26),'right',31)
    _rounded_box(shell,(.72,1.89,-10.765),(.15,.24,.09),'cab_desk_grey',radius=.018)
    for px in (50,105,160,215,552,607,662,717):_tile_control(desk,main_center,(.76,.28),main_basis,'main',(px,225),'small_selector')
    for px in (70,188):
        for py in (376,468):_tile_control(desk,left_center,(.60,.26),left_basis,'left',(px,py),'button','cab_blue')
    for pixel in ((294,376),(415,376),(355,468)):_tile_control(desk,left_center,(.60,.26),left_basis,'left',pixel,'selector')
    for pixel,style,material in (((578,376),'button','cab_green'),((687,376),'button','cab_red'),((635,468),'selector','cab_rubber'),((875,468),'selector','cab_rubber')):
        _tile_control(desk,right_center,(.34,.26),right_basis,'right',pixel,style,material)
    _mounted_panel(desk,shell,panels,'lever',(-.53,1.831,-10.62),(.24,.36),'lever',horizontal=True)
    _mounted_panel(desk,shell,panels,'buttons',(.13,1.811,-10.85),(.34,.16),'buttons',horizontal=True)
    _mounted_panel(desk,shell,panels,'emergency',(.49,1.811,-10.70),(.12,.12),'emergency',horizontal=True)
    _cylinder(desk,(-.53,1.850,-10.62),.037,.024,'cab_rubber')
    _cylinder(desk,(.035,1.832,-10.85),.022,.025,'cab_silver')
    _cylinder(desk,(.035,1.851,-10.85),.016,.018,'cab_rubber')
    _cylinder(desk,(.203,1.832,-10.85),.022,.025,'cab_silver')
    _box(desk,(.203,1.866,-10.85),(.010,.045,.018),'cab_silver')
    _box(desk,(.220,1.889,-10.85),(.045,.010,.020),'cab_rubber')
    _cylinder(desk,(.49,1.841,-10.70),.032,.030,'cab_silver')
    # Separate secondary brake lever, retained as a labelled visual instrument.
    _rounded_box(shell,(-.79,1.82,-10.62),(.14,.045,.24),'cab_desk_grey',radius=.02)
    _box(desk,(-.79,1.847,-10.62),(.10,.010,.20),'cab_charcoal')
    _cylinder(desk,(-.79,1.894,-10.62),.012,.085,'cab_silver')
    _cylinder(desk,(-.79,1.951,-10.62),.024,.040,'cab_red')
    lever=_part('power_brake_lever')
    _cylinder(lever,(0,.010,0),.028,.034,'cab_silver',axis=(1,0,0))
    _box(lever,(0,.063,0),(.022,.11,.024),'cab_silver')
    _cylinder(lever,(0,.132,0),.027,.15,'cab_rubber',axis=(1,0,0))
    _cylinder(lever,(.077,.132,0),.020,.007,'cab_charcoal',axis=(1,0,0))
    button=_part('emergency_button')
    _cylinder(button,(0,.010,0),.019,.025,'cab_red')
    _cylinder(button,(0,.029,0),.034,.026,'cab_red')
    _cylinder(button,(0,.044,0),.029,.006,'cab_red')
    controls=[{'name':'power_brake_lever','cab_control':'POWER_BRAKE_LEVER_REVERSED','pivot':[-.53,1.865,-10.62]},
              {'name':'emergency_button','cab_control':'EMERGENCY_BRAKE_BUTTON','pivot':[.49,1.859,-10.70]}]
    display={'name':'cab_speed','role':'SPEED_KMH','center':[-.055,1.965,-10.9665],
             'width':.28,'height':.14,'yaw':180,'housing_group':'interior_cab_console'}
    return {'parts':[lever,button], 'controls':controls, 'display':display,
            'source_control_seeds':list(seeds),'source_vertices_removed':sorted(removed),
            'source_control_triangles_removed':sum(face[1][0][0] in removed for face in original_faces),
            'source_desk_face_indices_removed':desk_faces,
            'desk':{'groups':['interior_cab_desk','interior_cab_lining'],'panels':panels,'driver_eye':[0,2.44,-10.35],
                    'source_face_indices_removed':desk_faces,'countertop_y':1.80,
                    'coordinate_space':'source_before_body_scale'}}
