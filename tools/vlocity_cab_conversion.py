"""Measured interaction geometry for the user's Vline Sketchfab.blend.

The small cab geometry payload contains only the donor's moving PBC handle and
emergency-button cap. Keeping those separate preserves the original desk,
secondary brake lever, reverser, radio and instrument texture.
"""
from __future__ import annotations

import json
import math
from pathlib import Path

HERE = Path(__file__).resolve().parent
SY = SZ = 2.92 / (2 * 1.38668787479401)
RAIL_DATUM = .0289342236
CX = (-12.4538049697876 + 11.1217832565308) / 2
SX = 25.255 / (11.1217832565308 + 12.4538049697876)
TM_CX = (-35.1411285400391 - 12.3531503677368) / 2
TM_SX = 24.710 / (35.1411285400391 - 12.3531503677368)
SOURCE_FLOOR = 1.0781726837158203
LENGTHS = {"dmd": 25.255, "tm": 24.710, "dm": 25.255}


def source_to_authoring(point, car="dmd"):
    x, y, z = point
    return (-y * SY, (z + RAIL_DATUM) * SZ, -(x - (TM_CX if car == "tm" else CX)) * (TM_SX if car == "tm" else SX))


PAYLOAD = json.loads((HERE / "vlocity_cab_geometry.json").read_text(encoding="utf-8"))
STATIC_POINTS = {tuple(round(v, 5) for v in p) for c in PAYLOAD["components"] for face in c["triangles"] for p in face}


def skip_static_cab_triangle(source_points):
    """Call for triangles of the unmodified donor's `interior` mesh only."""
    return all(tuple(round(float(v), 5) for v in p) in STATIC_POINTS for p in source_points)


SOURCE_PIVOTS = {"power_brake_lever": (9.8710, .4750, 1.7585),
                 "emergency_button": (10.14095, -.0151, 1.7886)}
PIVOTS = {k: source_to_authoring(p) for k, p in SOURCE_PIVOTS.items()}
FLOOR = source_to_authoring((0, 0, SOURCE_FLOOR))[1]
DOORS = {"dmd": tuple(source_to_authoring((x, 0, 0))[2] for x in (7.542, -11.164)),
         "tm": tuple(source_to_authoring((x, 0, 0), "tm")[2] for x in (-13.642735, -33.849192)),
         "dm": tuple(source_to_authoring((x, 0, 0))[2] for x in (7.542, -11.164))}
DOOR_WIDTHS = {"dmd": .982541 * SX, "tm": .982541 * TM_SX, "dm": .982541 * SX}
BOGIE_POSITIONS = {
    "dmd": tuple(source_to_authoring((x, 0, 0))[2] for x in (6.7013978958, -8.7553091049)),
    "tm": tuple(source_to_authoring((x, 0, 0), "tm")[2] for x in (-16.0516452789, -31.5083522797)),
}
BOGIE_POSITIONS["dm"] = tuple(-p for p in reversed(BOGIE_POSITIONS["dmd"]))
SIDE_PID_Y = source_to_authoring((0, 0, 2.65))[1]
SIDE_PID_X = 1.473
SIDE_PID_HALF_LENGTH = .59
SIDE_PID_DOOR_CLEARANCE = .08
# Board replaces the donor's rectangular interior PID recess over the cab
# bulkhead. Middle-car board sits over the accessible-saloon transition.
SALOON_PIDS = {"dmd": source_to_authoring((7.895, 0, 3.235)),
               "dm": source_to_authoring((7.895, 0, 3.235)),
               "tm": source_to_authoring((-29.10, 0, 3.235), "tm")}
SPEED_PITCH = math.degrees(math.atan((.1027 * SX) / (.2789 * SZ)))
_speed = source_to_authoring((10.2092 + (1.95 - 1.77) * .1027 / .2789, .0, 1.95))
SPEEDO = (_speed[0], _speed[1] + .003 * math.sin(math.radians(SPEED_PITCH)), _speed[2] + .003 * math.cos(math.radians(SPEED_PITCH)))
CAB_PARAMETERS = {"pivots": PIVOTS, "speedometer": {"centre": SPEEDO, "width": .1875, "height": .125, "rotation": [SPEED_PITCH, 180, 0]},
                  "cab_bulkhead_z": source_to_authoring((8.30, 0, 0))[2]}


def side_pid_centres(car):
    # The single leaf slides toward the saloon. Keep the complete fixed board
    # beyond its entire closed-to-open sweep, with an 8 cm longitudinal gap.
    offset = DOOR_WIDTHS[car] / 2 + (DOOR_WIDTHS[car] + .10) + SIDE_PID_HALF_LENGTH + SIDE_PID_DOOR_CLEARANCE
    return [(x, SIDE_PID_Y, z + (offset if z < 0 else -offset)) for z in DOORS[car] for x in (-SIDE_PID_X, SIDE_PID_X)]


def source_rect(name, xmin, xmax, ymin, ymax, car="dmd"):
    a = source_to_authoring((xmin, ymin, SOURCE_FLOOR), car)
    b = source_to_authoring((xmax, ymax, SOURCE_FLOOR), car)
    return {"name": name, "x1": min(a[0], b[0]), "x2": max(a[0], b[0]), "z1": min(a[2], b[2]), "z2": max(a[2], b[2])}


def floors(car):
    if car == "tm":
        return [source_rect("middle-car centre aisle", -34.787, -12.705, -.32, .32, car),
                source_rect("wheelchair and tip-up saloon", -33.24, -29.30, -1.14, 1.14, car),
                source_rect("front gangway landing", -13.151, -12.705, -.649, .649, car),
                source_rect("rear gangway landing", -34.787, -34.343, -.649, .649, car)]
    if car == "dmd":
        return [source_rect("centre aisle and cab-door approach", -7.75, 8.504, -.32, .32),
                source_rect("accessible toilet bypass", -10.55, -7.70, .10, 1.20),
                source_rect("accessible toilet front landing", -7.80, -7.65, -.32, 1.20),
                source_rect("rear vestibule and toilet approach", -11.655, -10.45, -.32, 1.20),
                source_rect("rear gangway landing", -12.1024, -11.655, -.649, .649)]
    return [source_rect("donor centre aisle and cab-door approach", -11.655, 8.504, -.32, .32),
            source_rect("rear gangway landing", -12.1024, -11.655, -.649, .649)]


def cab_floors():
    # Follows the measured floor of the cab behind the curved desk. The donor
    # cab door at source X8.268..8.334 is visual-only, as requested for HCMT.
    return [source_rect("cab-door landing", 8.25, 8.53, -.3504, .3504),
            source_rect("cab walking floor", 8.50, 10.10, -1.10, 1.10)]


class Obj:
    def __init__(self):
        self.faces = []

    def face(self, group, points, colour, double=False):
        self.faces.append((group, list(points), colour))
        if double:
            self.faces.append((group, list(reversed(points)), colour))

    def box(self, group, lo, hi, colour):
        x,y,z=lo;X,Y,Z=hi
        for p in [[(x,y,z),(x,Y,z),(X,Y,z),(X,y,z)],[(x,y,Z),(X,y,Z),(X,Y,Z),(x,Y,Z)],
                  [(x,y,z),(x,y,Z),(x,Y,Z),(x,Y,z)],[(X,y,z),(X,Y,z),(X,Y,Z),(X,y,Z)],
                  [(x,y,z),(X,y,z),(X,y,Z),(x,y,Z)],[(x,Y,z),(x,Y,Z),(X,Y,Z),(X,Y,z)]]:
            self.face(group,p,colour)

    def save(self, path):
        lines=["# User-supplied donor geometry / original dynamic overlays", "mtllib cab_controls.mtl"]
        vi=ti=ni=1
        for group, points, colour in self.faces:
            pts=[(-x,y,-z) for x,y,z in points]
            a=[pts[1][i]-pts[0][i] for i in range(3)];b=[pts[2][i]-pts[0][i] for i in range(3)]
            n=[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];l=math.sqrt(sum(t*t for t in n))
            if l<1e-12:continue
            lines += ["g "+group, "usemtl control_palette"]
            lines += ["v "+" ".join(f"{x:.7f}" for x in p) for p in pts]
            u=(colour%8+.5)/8;v=1-(colour//8+.5)/3
            lines += [f"vt {u:.7f} {v:.7f}" for p in pts]
            lines.append("vn "+" ".join(f"{t/l:.7f}" for t in n))
            for j in range(1,len(pts)-1):
                lines.append("f "+" ".join(f"{vi+k}/{ti+k}/{ni}" for k in [0,j,j+1]))
            vi+=len(pts);ti+=len(pts);ni+=1
        path.write_text("\n".join(lines)+"\n",encoding="utf-8")


def write_controls(asset_dir):
    asset_dir=Path(asset_dir);asset_dir.mkdir(parents=True,exist_ok=True)
    control=Obj()
    for component in PAYLOAD["components"]:
        group=component["group"];pivot=PIVOTS[group]
        for face in component["triangles"]:
            points=[]
            for point in face:
                p=source_to_authoring(point);x,y,z=[p[i]-pivot[i] for i in range(3)]
                # Conjugate the engine's lever pitch to the actual VLocity
                # pull-back-for-power direction, keeping the neutral shape.
                points.append((-x,y,-z) if group=="power_brake_lever" else (x,y,z))
            control.face(group,points,10 if group=="emergency_button" else 13)
    control.save(asset_dir/'cab_controls.obj')
    (asset_dir/'cab_controls.mtl').write_text('newmtl control_palette\nKa 1 1 1\nKd 1 1 1\nKs 0 0 0\nmap_Kd palette.png\n',encoding='utf-8')

    # A thin black plate aligned to the donor's sloping speedometer panel,
    # behind the dynamic digits but forward of the photographic instrument.
    overlay=Obj();pitch=math.radians(SPEED_PITCH)
    normal=(0,math.sin(pitch),math.cos(pitch));up=(0,math.cos(pitch),-math.sin(pitch))
    centre=tuple(SPEEDO[i]-normal[i]*.001 for i in range(3))
    points=[(centre[0]+x,centre[1]+up[1]*y,centre[2]+up[2]*y) for x,y in [(-.115,-.085),(.115,-.085),(.115,.085),(-.115,.085)]]
    overlay.face('cab_overlay',points,3,True);overlay.save(asset_dir/'cab_overlay.obj')
    for car in LENGTHS:
        housing=Obj()
        for x,y,z in side_pid_centres(car):
            lo,hi=sorted((x-math.copysign(.003,x),x-math.copysign(.022,x)))
            housing.box('side_housings',(lo,y-.103,z-SIDE_PID_HALF_LENGTH),(hi,y+.103,z+SIDE_PID_HALF_LENGTH),3)
        x,y,z=SALOON_PIDS[car]
        housing.box('saloon_housing',(x-.40,y-.055,z-.025),(x+.40,y+.055,z+.025),3)
        housing.save(asset_dir/f'display_housings_{car}.obj')
    params={"frame":"authoring X across/Y up/Z toward rear; OBJ rotates Y180", "floor":FLOOR,
            "lengths":LENGTHS,"width":2.92,"doors":DOORS,"door_widths":DOOR_WIDTHS,
            "bogie_positions":BOGIE_POSITIONS,"cab":CAB_PARAMETERS,
            "side_pid_centres":{c:side_pid_centres(c) for c in LENGTHS},"saloon_pids":SALOON_PIDS,
            "door_animation": {c: {"plug_x": (1.5 + .05) / 16,
                "closed_plug_x": .05 / 16, "travel_z": DOOR_WIDTHS[c] + .10,
                "first_door_z_sign": 1, "second_door_z_sign": -1,
                "description": "Authoring frame: plug outward; first door travels +Z, second -Z. Rotate all vectors Y180 for DM."} for c in LENGTHS},
            "walkable_floors":{c:floors(c) for c in LENGTHS},"cab_floors":cab_floors()}
    (asset_dir/'runtime_parameters.json').write_text(json.dumps(params,indent=2)+'\n',encoding='utf-8')
    return params


if __name__=='__main__':
    write_controls(HERE.parent/'resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318/assets/mtr/vline_vlocity')
