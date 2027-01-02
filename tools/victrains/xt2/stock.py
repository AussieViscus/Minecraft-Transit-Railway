"""MTM L1-CHE-MAN-016 sections 6.5.7 and 6.6, DTP six-car elevation and floor plan."""

from dataclasses import dataclass, replace

from metro.running import TREAD_Y
from metro.stock import TRAINS

FLEET = ("8105", "8205", "8305", "8405", "8505", "8605")
ROOT = "melbourne_xt2"
BASE = "victrains_xt2"
# LIFT is applied only on export. The survey heights are measured from the
# contact line, 5.5 mm above the origin of the tapered VicTrains wheels.
FLOOR = 1.17 + TREAD_Y
CROWN = 3.70 + TREAD_Y
EQUIPMENT = 4.163 + TREAD_Y
WALL = 1.479
LINING = 1.358
PARTITION = 8.875
SEAT = (0.32, 10.195)
DOOR = 1.80
PITCH = 7.62
GANGWAY = 1.18
JOINT = 0.302
# Reuse the Alstom builder's materials and the standard air-sprung Metro
# bogie tooling. The three pre-existing stock definitions stay unmodified.
STOCK = replace(
    TRAINS[2],
    key="xt2",
    name="X'Trapolis 2.0",
    fleet=FLEET,
    half_width=1.499,
    floor=FLOOR,
    crown=CROWN,
    ceiling=3.49,
    eave=3.55,
    wheelbase=2.35,
    tyre=0.425,
    gangway=GANGWAY,
    door_width=DOOR,
    door_height=2.05,
    cab_wall=PARTITION,
    cab_x=SEAT[0],
    seat_z=SEAT[1] - 0.11,
    desk_z=10.96,
    shoulder=10.65,
    nose=12.40,
    seats=(58, 74),
)


@dataclass(frozen=True)
class Car:
    code: str
    numbers: tuple[str, str]
    seats: int
    pivot: float
    stock = STOCK

    @property
    def cab(self):
        return self.code == "mc"

    @property
    def pantograph(self):
        return self.code == "tp"

    @property
    def length(self):
        return 24.935 if self.cab else 23.62

    @property
    def rear(self):
        return JOINT - self.length / 2

    @property
    def front(self):
        return STOCK.shoulder if self.cab else -self.rear

    @property
    def salon(self):
        return PARTITION if self.cab else self.front

    @property
    def links(self):
        return {-1: "rear_link"} if self.cab else {-1: "rear_link", 1: "front_link"}

    @property
    def doors(self):
        # Same pitch, displaced half the difference in car length at each cab.
        return tuple(i * PITCH - (0.655 if self.cab else 0) for i in (-1, 0, 1))

    @property
    def pivots(self):
        return self.doors[1] - self.pivot, self.doors[1] + self.pivot

    @property
    def windows(self):
        spans = [(self.doors[0] - 2.53, 1.54)]
        if not self.cab:
            spans.append((self.doors[2] + 2.53, 1.54))
        for a in self.doors[:2]:
            spans.extend((a + PITCH / 2 + dz, 1.50) for dz in (-1.711, 0, 1.711))
        return sorted(spans)

    @property
    def accessible(self):
        return 3 if self.cab else 2 if self.pantograph else 0

    @property
    def side_pid(self):
        return self.doors[1] + PITCH / 2

    @property
    def aisles(self):
        # Additional open floor beyond the 2+2 seat rows.
        if self.cab:
            yield 1.11, self.doors[1] + 0.81, self.doors[2] - 0.81
        elif self.pantograph:
            yield 1.093, 3.312, self.doors[2] - 0.81
        if not self.cab:
            yield 0.807, self.rear, self.doors[0] - 0.82
        if self.code == "m":
            yield 0.807, self.doors[-1] + 0.82, self.front


CARS = (
    Car("mc", ("8105", "8605"), 58, 8.20),
    Car("tp", ("8205", "8505"), 74, 8.20),
    Car("m", ("8305", "8405"), 76, 8.20),
)


def car_id(number):
    kind = "cab_1" if number == FLEET[0] else "cab_2" if number == FLEET[-1] else "trailer"
    return f"{ROOT}_{number}_{kind}"
