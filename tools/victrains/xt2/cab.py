"""Left-of-centre driving position. The controller is pulled back for power."""

from math import cos, sin, tau

from hcmt.mesh import Mesh, X, Y, Z, add, cross, point, scale, unit
from metro import cab
from metro.cab import AFT, RIGHT, gauge, monitor, phone, press, radio
from metro.geometry import circle, lathe

from .stock import FLOOR as F
from .stock import PARTITION, STOCK

DECK = F + 0.817
DIAL = (0.316, DECK + 0.214, 11.051)
ACCEL = (-0.034, DECK + 0.063, 11.049)
DRIVE = (0.649, DECK + 0.021, 10.827)
WING = unit((-1, 0, -0.8))
AXIS = cross(WING, Y)
RADIO = (-0.488, DECK + 0.179, 10.934)
STOP = add(point(RADIO, WING, -0.23, Y, -0.092), scale(AXIS, 0.032))


def controls(c):
    assembly, poses = cab.controls(c, STOCK)
    m = Mesh()
    button = Mesh()
    for (group, material), faces in assembly.faces.items():
        if group == "power_brake_lever":
            continue
        (button if group == "emergency_button" else m).faces[group, material].extend(faces)
    m.place(button, (0, 0, 0), WING, AXIS, scale(Y, -1))
    # Combined traction/brake controller. A curved black quadrant rolls
    # beneath a narrow chromed shaft and an offset cylindrical hand grip.
    m.group = "power_brake_lever"
    m.pipe(c["rubber"], [(-0.016, 0, 0), (0.016, 0, 0)], 0.076, 20)
    m.pipe(c["seal"], [(0, 0.068, 0), (0, 0.081, 0)], 0.016, 12)
    m.pipe(c["chrome"], [(0, 0.079, 0), (0, 0.162, 0)], 0.011, 12)
    m.pipe(c["black"], [(-0.139, 0.158, 0), (0.038, 0.158, 0)], 0.021, 14)
    for q in (-0.136, 0.032):
        m.pipe(c["graphite"], [(q - 0.006, 0.158, 0), (q + 0.006, 0.158, 0)], 0.022, 14)
    m.pipe(c["grip"], [(-0.129, 0.158, 0), (0.025, 0.158, 0)], 0.022, 14)
    poses["needle"] = ("SPEEDOMETER_160", DIAL)
    poses["power_brake_lever"] = ("POWER_BRAKE_LEVER_REVERSED", DRIVE)
    poses["emergency_button"] = ("XT2_EMERGENCY_BUTTON", STOP)
    return m, poses


def displays():
    yield "cab_speed", "SPEED_KMH", add(DIAL, (0, -0.052, -0.0025)), 2, 1, "FF563A", 0.32, 0.23
    yield "cab_accel", "ACCELERATION_MPS2", ACCEL, 3, 1, "D3F8E7", 0.13, 0.085


def desk(m, c):
    m.group = "cab"
    z = 11.092
    m.box(c["graphite"], (0.171, DECK + 0.173, z + 0.074), (1.111, 0.363, 0.192), 0.021)
    m.box(c["ebony"], (0.171, DECK + 0.359, z + 0.121), (1.237, 0.026, 0.311), 0.012)
    for x, w in ((0.614, 0.269), (0.316, 0.323), (-0.067, 0.425)):
        m.box(c["graphite"], (x, DECK + 0.175, z - 0.007), (w, 0.341, 0.031), 0.009)
        for u in (-1, 1):
            for t in (-1, 1):
                circle(m, c["lip"], (x + u * (w / 2 - 0.017), DECK + 0.173 + t * 0.149, 11.067), 0.004, RIGHT, n=6)
    gauge(m, c, DIAL, "speed", 0.108)
    gauge(m, c, (0.684, DECK + 0.238, 11.05), "air", 0.055)
    gauge(m, c, (0.548, DECK + 0.238, 11.05), "reservoir", 0.055)
    m.panel(c["alstom"], (0.594, DECK + 0.101, 11.065), 0.146, 0.038, RIGHT)
    tms = (-0.068, DECK + 0.217, 11.042)
    monitor(m, c, tms, 0.348, 0.214, "tms")
    # The train overview changes when the doors are released. Keep the
    # bezel, six vehicle numbers and the rest of the display stationary.
    m.group = "door_status"
    pos = add(tms, (0.348 * 0.044, 0.002 + 0.214 * 0.792 * (164 - 86) / 328, -0.0025))
    m.panel(c["tms_open"], pos, 0.348 * 0.78, 0.214 * 0.792 * 80 / 328, RIGHT)
    m.group = "cab"
    m.box(c["ebony"], add(ACCEL, (0, 0, 0.013)), (0.207, 0.072, 0.021), 0.004)
    m.panel(c["label11"], (-0.193, DECK + 0.062, 11.053), 0.1, 0.03, RIGHT)
    # Recess for the driver's knees, diamond tread and brake pedal.
    m.box(c["frame"], (0.043, F + 0.433, 11.227), (1.946, 0.852, 0.279), 0.039)
    m.box(c["plate"], (0.269, F + 0.081, 10.895), (0.79, 0.676, 0.061), 0.032, front=c["plate"], right=RIGHT, up=Z)
    for x, w in ((0.359, 0.252), (0.071, 0.083)):
        m.box(
            c["carbon"],
            (x, F + 0.147, 11.007),
            (w, 0.202, 0.073),
            0.019,
            front=c["grate"],
            right=RIGHT,
            up=unit((0, 0.39, 1)),
        )
    for x in (-0.346, 0.765):
        m.box(c["blacksteel"], (x, F + 0.393, 10.978), (0.173, 0.736, 0.342), 0.027)
    # Main desk, folded front lip and two wings around the seat.
    m.box(c["frame"], (0.212, DECK - 0.048, 10.972), (1.198, 0.507, 0.091), 0.04, right=RIGHT, up=Z)
    m.box(c["graphite"], (0.596, DECK - 0.029, 10.862), (0.494, 0.471, 0.087), 0.053, right=RIGHT, up=Z)
    pos = (0.59, DECK + 0.017, DRIVE[2])
    m.panel(c["drive"], pos, 0.352, 0.382, RIGHT, Z, 0.012)
    m.box(c["ebony"], (0.647, DECK + 0.033, 10.826), (0.042, 0.279, 0.033), 0.016, right=RIGHT, up=Z)
    for z0 in (10.731, 10.915):
        m.pipe(c["seal"], [(0.486, DECK + 0.018, z0), (0.486, DECK + 0.028, z0)], 0.027, 14)
        m.box(c["black"], (0.486, DECK + 0.044, z0), (0.019, 0.041, 0.047), 0.006)
        m.panel(c["warmwall"], (0.486, DECK + 0.065, z0 + 0.009), 0.003, 0.019, RIGHT, Z)
    for x in (0.431, 0.749):
        for t in (10.653, 10.999):
            circle(m, c["strut"], (x, DECK + 0.018, t), 0.007, RIGHT, Z, 7)
    m.box(c["blacksteel"], (0.343, DECK + 0.006, 10.848), (0.101, 0.238, 0.019), 0.018, right=RIGHT, up=Z)
    m.panel(c["label9"], (0.343, DECK + 0.017, 10.778), 0.082, 0.019, RIGHT, Z)
    for t in (10.821, 10.912):
        press(m, c, (0.343, DECK + 0.015, t), "black", Y, 0.024)
    for k, (x, key, label) in enumerate(
        ((0.106, "blue", 0), (0.024, "black", 1), (-0.06, "rim", 2), (-0.142, "yellow", 3), (-0.231, "black", 4))
    ):
        press(m, c, (x, DECK - 0.001, 10.893), key, Y, 0.022 if k == 2 else 0.016)
        if k == 2:
            m.pipe(c["red"], [(x, DECK + 0.01, 10.893), (x, DECK + 0.038, 10.893)], 0.027, 14)
        m.panel(c["label" + str(label)], (x, DECK - 0.001, 10.846), 0.081, 0.018, RIGHT, Z)
        circle(m, c["rail_edge"], (x, DECK + 0.0003, 10.94), 0.009, RIGHT, Z, 8)
    m.panel(c["label7"], (-0.142, DECK - 0.001, 10.741), 0.087, 0.019, RIGHT, Z)
    press(m, c, (-0.142, DECK, 10.795), "graphite", Y, 0.021)
    m.pipe(c["black"], [(-0.231, DECK + 0.014, 10.893), (-0.233, DECK + 0.074, 10.881)], 0.011, 8)
    m.pipe(c["black"], [(-0.233, DECK + 0.058, 10.884), (-0.236, DECK + 0.103, 10.875)], 0.019, 10)
    m.box(c["carbon"], (0.024, DECK + 0.033, 10.893), (0.013, 0.043, 0.039), 0.005)
    for x in (0.024, -0.06):
        circle(m, c["grey"], (x, DECK + 0.0006, 10.792), 0.023, RIGHT, Z, n=10)
        circle(m, c["mesh"], (x, DECK + 0.001, 10.792), 0.014, RIGHT, Z, n=10)
    for x in (0.149, -0.269):
        for z0 in (10.757, 10.957):
            circle(m, c["steel"], (x, DECK + 0.001, z0), 0.006, RIGHT, Z, 7)


def wings(m, c):
    m.group = "cab"
    # Left bank, upper PA terminal and lower stopping aid.
    left = unit((-1, 0, 0.861))
    normal = cross(left, Y)
    p = (0.956, DECK + 0.174, 10.923)
    m.box(c["graphite"], add(p, scale(normal, -0.071)), (0.662, 0.39, 0.159), 0.022, right=left)
    m.box(c["frame"], (0.918, DECK - 0.047, 10.774), (0.575, 0.478, 0.107), 0.034, right=left, up=scale(normal, -1))
    # Return along the left window with a recessed cup holder.
    m.box(c["frame"], (1.124, DECK - 0.056, 10.477), (0.314, 0.506, 0.114), 0.044, right=RIGHT, up=Z)
    p0 = (1.123, DECK + 0.002, 10.349)
    lathe(m, c["blacksteel"], p0, [(0, 0.092), (0.013, 0.083), (0.016, 0.078), (0.009, 0.071)], Y, Z, 20)
    circle(m, c["black"], add(p0, (0, 0.004, 0)), 0.074, RIGHT, Z, 20)
    for x in (1.066, 1.179):
        press(m, c, (x, DECK + 0.002, 10.544), "black", Y, 0.021)
    m.panel(c["label8"], (1.123, DECK + 0.003, 10.48), 0.126, 0.018, RIGHT, Z)
    monitor(m, c, (0.948, DECK + 0.548, 10.903), 0.492, 0.375, "pa", left)
    m.pipe(c["blacksteel"], [(0.952, DECK + 0.322, 10.99), (0.952, DECK + 0.499, 10.99)], 0.038, 9)
    monitor(m, c, (1.044, DECK + 0.173, 10.78), 0.278, 0.199, "stopping", left)
    for k, key in enumerate(("amber", "silver", "red")):
        press(m, c, add(point(p, left, 0.173, Y, 0.061 * (k - 1)), scale(normal, 0.017)), key, normal, 0.017)
    for i, key in enumerate(("lemon", "silver", "red", "black")):
        x = 0.894 + 0.061 * (i % 2)
        z = 10.731 + 0.076 * (i // 2)
        press(m, c, (x, DECK + 0.006, z), key, Y, 0.019)
    m.panel(c["label5"], (0.916, DECK + 0.009, 10.686), 0.113, 0.021, RIGHT, Z)
    # Radio, two illuminated banks, red emergency mushroom and handsets.
    face = RADIO
    m.box(c["graphite"], add(face, scale(AXIS, -0.075)), (0.671, 0.368, 0.154), 0.021, right=WING)
    m.box(c["frame"], (-0.443, DECK - 0.049, 10.728), (0.655, 0.468, 0.096), 0.041, right=WING, up=scale(AXIS, -1))
    radio(m, c, add(point(face, WING, 0.038, Y, 0.101), scale(AXIS, 0.019)), 0.326, 0.111, WING)
    phone(m, c, add(point(face, WING, 0.312, Y, -0.008), scale(AXIS, 0.025)), WING)
    # The handset is outboard of the radio microphone, on its own hook.
    hanger = add(point(face, WING, 0.418, Y, -0.006), scale(AXIS, -0.014))
    m.box(c["graphite"], hanger, (0.107, 0.316, 0.133), 0.026, right=WING)
    grip = add(hanger, scale(AXIS, 0.109))
    m.box(c["rubber"], grip, (0.054, 0.228, 0.047), 0.019, right=WING)
    for j in (-1, 1):
        m.box(c["black"], point(grip, Y, j * 0.112, AXIS, -0.013), (0.079, 0.074, 0.084), 0.018, right=WING)
    take = point(grip, Y, -0.131, AXIS, -0.004)
    m.pipe(
        c["seal"],
        [
            take,
            add(take, (0, -0.153, 0)),
            add(take, (0.011, -0.185, 0.013)),
            add(take, (0.065, -0.207, 0.021)),
            add(take, (0.118, -0.199, 0.021)),
            add(take, (0.14, -0.115, 0.023)),
        ],
        0.009,
        6,
    )
    for i in range(8):
        x, y = (-0.24 + 0.067 * (i % 2), 0.131 - 0.061 * (i // 2)) if i < 4 else (-0.24 + 0.067 * (i - 4), 0.002)
        p = point(face, WING, x, Y, y)
        m.box(c["ebony"], add(p, scale(AXIS, 0.008)), (0.048, 0.048, 0.023), 0.004, right=WING)
        m.box(c["rim"], add(p, scale(AXIS, 0.024)), (0.036, 0.032, 0.014), 0.003, right=WING)
        m.panel(c["square" + str(i)], add(p, scale(AXIS, 0.0315)), 0.032, 0.029, WING)
    # PA/PTT and PI/cab bank, outlined on the sloping right fascia.
    origin = add(point(face, WING, 0.106, Y, -0.065), scale(AXIS, 0.004))
    m.panel(c["lemon"], origin, 0.189, 0.19, WING, r=0.019)
    m.panel(c["graphite"], add(origin, scale(AXIS, 0.001)), 0.181, 0.182, WING, r=0.015)
    for i, key in enumerate(("whitecross", "yellow", "red", "yellow")):
        p = add(point(face, WING, 0.063 + 0.085 * (i % 2), Y, -0.016 - 0.082 * (i // 2)), scale(AXIS, 0.006))
        press(m, c, p, key, AXIS, 0.017)
        m.panel(c["wing" + str(i)], add(p, (0, -0.033, 0)), 0.047, 0.013, WING)
    for i, key in enumerate(("red", "yellow")):
        p = point(face, WING, -0.119 + 0.077 * i, Y, -0.085)
        m.box(c["ebony"], add(p, scale(AXIS, 0.008)), (0.054, 0.054, 0.02), 0.004, right=WING)
        m.box(c[key], add(p, scale(AXIS, 0.018)), (0.042, 0.042, 0.017), 0.004, right=WING)
        m.panel(c["wing" + str(4 + i)], add(point(p, WING, 0, Y, -0.041), scale(AXIS, 0.005)), 0.077, 0.019, WING)
    m.pipe(c["ebony"], [add(STOP, scale(AXIS, -0.034)), add(STOP, scale(AXIS, 0.007))], 0.046, 14)
    m.panel(c["label10"], add(point(face, WING, -0.231, Y, -0.154), scale(AXIS, 0.006)), 0.107, 0.019, WING)
    for i, key in enumerate(("yellow", "whitecross", "red", "grey", "black", "yellow")):
        u = (i - 1.5 if i < 4 else i - 4.5) * 0.094 + 0.028
        p = point((-0.443, DECK, 10.728), WING, u, AXIS, 0.0 if i < 4 else 0.099)
        press(m, c, p, key, Y, 0.02 if i == 3 else 0.016)
        m.panel(
            c["wing" + str(6 + i)], add(add(p, scale(AXIS, 0.035)), (0, 0.002, 0)), 0.08, 0.016, WING, scale(AXIS, -1)
        )
        if i == 4:
            m.box(c["ebony"], add(p, (0, 0.026, 0)), (0.016, 0.032, 0.045), 0.005, right=WING)
            m.panel(c["silver"], add(p, (0, 0.043, 0)), 0.004, 0.031, WING, scale(AXIS, -1))
        if i == 3:
            for j in range(7):
                a = tau * j / 7
                circle(m, c["rim"], add(p, (0.012 * cos(a), 0.0166, 0.012 * sin(a))), 0.003, RIGHT, Z, n=6)
    # Secondary side-mounted emergency plunger and window ledge.
    m.box(c["graphite"], (-0.836, DECK + 0.179, 10.75), (0.102, 0.323, 0.236), 0.027)
    m.pipe(c["red"], [(-0.879, DECK + 0.211, 10.773), (-0.977, DECK + 0.211, 10.773)], 0.017, 10)
    m.pipe(c["red"], [(-0.951, DECK + 0.211, 10.773), (-0.973, DECK + 0.211, 10.773)], 0.041, 12)


def build(m, c):
    cab.driver(m, c, STOCK)
    m.group = "cab"
    m.box(c["mat"], (0, F - 0.033, 10.003), (2.705, 0.066, 2.301))
    # Tapered glare shield following the windscreen. The driver's view is clear
    # between its front lip and the sun blind.
    m.box(c["blacksteel"], (0, F + 0.543, 11.364), (2.304, 1.086, 0.372), 0.051)
    m.box(c["carbon"], (0, F + 1.113, 11.496), (2.232, 0.645, 0.066), 0.163, 3, right=RIGHT, up=Z)
    m.box(c["panel"], (0, 3.389, 10.034), (2.714, 0.191, 2.337), 0.051)
    m.panel(c["ceilingair"], (0, 3.291, 9.66), 0.627, 0.414, X, Z)
    m.box(c["warmwall"], (0, F + 0.987, PARTITION + 0.06), (0.773, 1.974, 0.022))
    m.box(c["lip"], (0, F + 0.074, PARTITION + 0.075), (0.771, 0.148, 0.015))
    m.panel(c["crew_warning"], (0, F + 1.326, PARTITION + 0.074), 0.44, 0.101)
    m.pipe(
        c["pole"],
        [
            (-0.303, F + 0.972, PARTITION + 0.067),
            (-0.303, F + 0.972, PARTITION + 0.143),
            (-0.274, F + 0.972, PARTITION + 0.171),
            (-0.133, F + 0.972, PARTITION + 0.171),
        ],
        0.017,
        7,
    )
    for s in (-1, 1):
        m.box(c["graphite"], (s * 1.223, F + 0.111, 10.682), (0.229, 0.233, 1.039))
        # Set the return back behind the left-hand terminal. The right
        # window ledge carries the first-aid box and has a wider shelf.
        edge = 1.225 if s > 0 else 1.054
        width = 1.341 - edge
        x = s * (edge + width / 2)
        m.box(c["charcoal"], (x, F + 0.629, 10.896), (width - 0.012, 1.014, 0.531), 0.019)
        m.box(c["blacksteel"], (x, F + 1.132, 10.716), (width, 0.077, 0.786), 0.016)
        m.box(c["bar"], (s * 1.072, 3.269, 9.884), (0.193, 0.046, 1.252), 0.013)
        m.group = "illuminated"
        m.box(c["warm"], (s * 1.069, 3.249, 9.884), (0.117, 0.02, 1.184), 0.008)
        m.group = "cab"
        m.box(c["panel"], (s * 0.896, 2.253, PARTITION + 0.141), (0.837, 2.139, 0.167), 0.029)
        m.box(c["charcoal"], (s * 0.896, 2.395, PARTITION + 0.236), (0.696, 1.042, 0.037), 0.017)
        m.panel(c["breakers"], (s * 0.896, 2.395, PARTITION + 0.259), 0.663, 1.013)
        m.panel(c["authorised"], (s * 0.896, 3.05, PARTITION + 0.231), 0.313, 0.137)
    m.box(c["arm"], (-0.766, F + 0.475, 9.885), (0.457, 0.414, 0.092), 0.05, front=c["driver"], up=AFT)
    m.box(c["arm"], (-0.766, F + 0.808, 9.624), (0.478, 0.737, 0.138), 0.07, front=c["driver"])
    m.pipe(c["blacksteel"], [(-0.766, F, 9.818), (-0.766, F + 0.44, 9.818)], 0.088, 10)
    m.box(c["graphite"], (-1.171, 2.161, 10.584), (0.216, 0.209, 0.109), 0.021)
    m.panel(c["firstaid"], (-1.171, 2.167, 10.527), 0.134, 0.129, RIGHT)
    desk(m, c)
    wings(m, c)
