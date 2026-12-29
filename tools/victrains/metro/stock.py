"""Vehicle dimensions in blocks (metres), measured above the unlifted running surface.

The existing VicTrains car lengths, inter-unit clearances, bogie positions and door
centres are part of the installation's track and platform layout. Keep them fixed.
"""

from dataclasses import dataclass


@dataclass(frozen=True)
class Stock:
    key: str
    name: str
    fleet: tuple[str, str, str]
    half_width: float
    floor: float
    eave: float
    crown: float
    ceiling: float
    cab_wall: float
    shoulder: float
    nose: float
    wheelbase: float
    tyre: float
    door_width: float
    door_height: float
    gangway: float
    cab_x: float
    seat_z: float
    desk_z: float
    seats: tuple[int, int]

    @property
    def pid(self):
        return "METRO_" + ("XTRAPOLIS_100" if self.key == "xtrapolis" else self.key.upper())

    @property
    def s(self):
        return self.key == "siemens"

    @property
    def c(self):
        return self.key == "comeng"

    @property
    def x(self):
        return self.key == "xtrapolis"


TRAINS = (
    Stock(
        "siemens",
        "Siemens Nexas",
        ("798M", "2549T", "797M"),
        1.475,
        1.230,
        3.499,
        3.861,
        3.524,
        9.655,
        11.095,
        11.811,
        2.60,
        0.425,
        1.916,
        2.184,
        1.30,
        0.356,
        10.344,
        11.182,
        (68, 80),
    ),
    Stock(
        "comeng",
        "Comeng Alstom",
        ("610M", "1155T", "609M"),
        1.525,
        1.150,
        3.321,
        3.807,
        3.49,
        9.852,
        12.127,
        12.525,
        2.50,
        0.430,
        1.416,
        1.975,
        0.872,
        0.570,
        11.039,
        11.876,
        (66, 78),
    ),
    Stock(
        "xtrapolis",
        "Alstom X'Trapolis 100",
        ("178M", "1389T", "177M"),
        1.523,
        1.185,
        3.482,
        3.895,
        3.489,
        10.714,
        11.957,
        12.678,
        2.20,
        0.445,
        1.460,
        2.080,
        1.142,
        0,
        11.282,
        12.008,
        (68, 80),
    ),
)


@dataclass(frozen=True)
class Car:
    stock: Stock
    cab: bool

    @property
    def length(self):
        return 23.0 if self.stock.x and not self.cab else 24.0

    @property
    def pivot(self):
        return 7.82 if self.length == 23 else 8.16

    @property
    def code(self):
        return "motor" if self.cab else "trailer"

    @property
    def numbers(self):
        return self.stock.fleet[::2] if self.cab else self.stock.fleet[1:2]

    @property
    def doors(self):
        if self.stock.s:
            return (-5.821, 5.827)
        if self.stock.c:
            return (-7.619, 0.001, 7.621)
        return (-9.8285, -0.369, 9.0825) if self.cab else (-9.46, 0, 9.451)

    @property
    def rear(self):
        return 0.295 - self.length / 2

    @property
    def front(self):
        return self.stock.shoulder if self.cab else -self.rear

    @property
    def salon(self):
        return self.stock.cab_wall if self.cab else self.front

    @property
    def pantograph(self):
        return self.stock.x != self.cab

    @property
    def windows(self):
        # Glass in the saloon only. The crew door and lookout are separate openings.
        if self.stock.s:
            spans = [(-10.53, 1.43), (-8.31, 1.43), (-3.33, 1.43), (-1.102, 1.43), (1.115, 1.43), (3.348, 1.43)]
            return spans + ([(8.319, 1.43)] if self.cab else [(8.319, 1.43), (10.53, 1.43)])
        if self.stock.c:
            spans = [(-10.171, 1.61)]
            for direction in (-1, 1):
                spans.extend((direction * z, 1.61) for z in (2.635, 4.970))
            return sorted(spans + ([] if self.cab else [(10.171, 1.61)]))
        result = []
        for a, b in zip(self.doors, self.doors[1:]):
            mid = (a + b) / 2
            result.extend((mid + z, 1.186) for z in (-2.111, -0.704, 0.704, 2.111))
        return result
