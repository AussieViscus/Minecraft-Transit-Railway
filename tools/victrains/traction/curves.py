"""Victoria sound profiles. Gain and playback-rate curves against km/h.
Speed breakpoints are estimates for simulation, not manufacturer tables.
"""

from dataclasses import dataclass

import numpy as np

FLEETS = ("xtrap100", "siemens", "comeng", "hcmt", "vlocity")
STATES = ("power", "coast", "brake")
FADE = dict(comeng=0.13, siemens=0.145, xtrap100=0.105, hcmt=0.12, vlocity=0.22)


def curve(*pairs):
    return tuple(zip(pairs[0::2], pairs[1::2]))


def scalar(v):
    return ((0, v),) if np.isscalar(v) else v


def at(points, speed):
    x, y = zip(*scalar(points))
    return np.interp(speed, x, y)


@dataclass
class Layer:
    key: str
    volume: tuple
    pitch: tuple

    def values(self, state, speed):
        index = STATES.index(state)
        return at(self.volume[index], speed), at(self.pitch[index], speed)


def layers(family):
    result = []

    def use(key, power, coast=None, brake=None, pitch=1, coast_pitch=None, brake_pitch=None):
        result.append(Layer(key, (power, power if coast is None else coast, power if brake is None else brake),
                            (pitch, pitch if coast_pitch is None else coast_pitch, pitch if brake_pitch is None else brake_pitch)))

    idle = dict(xtrap100=0.137, hcmt=0.138, siemens=0.159, comeng=0.232, vlocity=0.206)[family]
    use("idle", curve(0, idle, 12, idle * 0.91, 43, idle * 0.56, 105, idle * 0.37))
    use("track", curve(0, 0, 1, 0.022, 9, 0.112, 22, 0.186, 45, 0.279, 75, 0.372, 115, 0.421, 160, 0.442),
        pitch=curve(0, 0.50, 22, 0.55, 58, 0.968, 101, 1.35, 161, 1.67))
    use("wind", curve(0, 0, 13, 0, 34, 0.061, 68, 0.14, 108, 0.237, 160, 0.33),
        pitch=curve(0, 0.74, 75, 0.98, 160, 1.22))
    shoe = dict(xtrap100=0.17, hcmt=0.172, siemens=0.185, comeng=0.245, vlocity=0.19)[family]
    use("shoe", 0, 0, curve(0, 0, 0.9, shoe * 0.79, 2, shoe, 8, shoe * 0.82, 17, shoe * 0.43, 32, 0),
        pitch=curve(0, 1.16, 4, 1.03, 13, 0.96, 32, 0.91))
    if family != "vlocity":
        use("gear", curve(0, 0, 4, 0.146, 13, 0.237, 36, 0.318, 65, 0.30, 115, 0.222),
            curve(0, 0, 14, 0.063, 53, 0.146, 115, 0.18), curve(0, 0, 7, 0.13, 22, 0.23, 45, 0.29, 110, 0.207),
            curve(0, 0.50, 11, 0.55, 39, 1.03, 71, 1.58, 116, 1.94))
    if family == "comeng":
        # The growl builds over the constant auxiliary motor. Less traction
        # on run-down, with the shoes progressively taking over near rest.
        use("traction_dc", curve(0, 0, 3, 0.077, 11, 0.205, 20, 0.297, 34, 0.351, 52, 0.332, 73, 0.224, 92, 0.086, 110, 0),
            0, 0, curve(0, 0.5, 17, 0.52, 40, 1.0, 62, 1.49, 85, 1.92, 100, 1.98))
        use("brake_dc", 0, 0, curve(0, 0, 4, 0, 12, 0.124, 27, 0.255, 52, 0.279, 89, 0.116, 115, 0.072),
            pitch=curve(0, 0.5, 16, 0.51, 40, 0.94, 87, 1.87, 115, 1.98))
        use("field", curve(0, 0, 24, 0, 43, 0.137, 66, 0.23, 102, 0.266),
            curve(0, 0, 26, 0, 64, 0.048, 115, 0.108), curve(0, 0, 38, 0, 68, 0.137, 115, 0.161),
            curve(0, 0.5, 36, 0.52, 69, 1, 115, 1.61))
    elif family == "xtrap100":
        # ONIX. Initial steady band, rising pair, then lower synchronous
        # pulse ratios. Crossfades occur at different loads on deceleration.
        use("async", curve(0, 0.045, 1, 0.146, 6.6, 0.151, 8.2, 0.105, 10.4, 0),
            0, curve(0, 0, 0.8, 0.042, 3, 0.107, 7, 0.10, 9.5, 0),
            curve(0, 0.986, 6.8, 1.001, 10.4, 1.47))
        use("rise", curve(0, 0, 6.7, 0, 8.1, 0.096, 12, 0.131, 18, 0.156, 24.5, 0.116, 26, 0.011, 27.4, 0),
            0, curve(0, 0, 5, 0, 7, 0.089, 12, 0.153, 20, 0.164, 25, 0.113, 26, 0),
            curve(0, 0.50, 7.4, 0.5, 12, 0.792, 19, 1.226, 26, 1.676),
            brake_pitch=curve(0, 0.50, 6.9, 0.50, 12, 0.847, 25, 1.66))
        use("sync", curve(0, 0, 19, 0, 25.1, 0.043, 26.5, 0.171, 32.8, 0.142, 36, 0.117, 43, 0.028, 46, 0),
            0, curve(0, 0, 18, 0, 24, 0.059, 26, 0.186, 32, 0.151, 41, 0.044, 46, 0),
            curve(0, 0.50, 18, 0.634, 31, 1.016, 36, 1.174, 46, 1.53))
        use("fast", curve(0, 0, 30, 0, 34, 0.10, 40, 0.216, 67, 0.223, 115, 0.165), 0,
            curve(0, 0, 28, 0, 36, 0.09, 42, 0.182, 80, 0.196, 115, 0.165),
            curve(0, 0.50, 32, 0.51, 60, 0.992, 114, 1.82))
    elif family == "siemens":
        # Nearly static high switching tone with a rising mechanical bed.
        use("async", curve(0, 0.023, 0.9, 0.068, 4.4, 0.084, 9, 0.081, 16, 0.059, 25, 0.042, 32, 0.026, 43, 0),
            0, curve(0, 0, 0.95, 0.044, 3, 0.082, 10, 0.104, 22, 0.079, 30, 0.056, 39, 0.013, 42, 0),
            curve(0, 1.001, 13, 0.997, 27, 0.992, 47, 0.978),
            brake_pitch=curve(0, 0.998, 15, 1.003, 27, 1.017, 33, 1.06, 43, 1.37))
        use("sync", curve(0, 0, 5, 0.054, 14, 0.138, 27, 0.20, 40, 0.248, 51, 0.184, 66, 0),
            0, curve(0, 0, 9, 0.075, 19, 0.147, 33, 0.202, 48, 0.19, 68, 0),
            curve(0, 0.50, 13, 0.52, 35, 1.03, 67, 1.879))
        use("fast", curve(0, 0, 36, 0, 50, 0.111, 69, 0.237, 115, 0.174), 0,
            curve(0, 0, 34, 0, 53, 0.12, 74, 0.19, 115, 0.15), curve(0, 0.52, 67, 1, 115, 1.68))
    elif family == "hcmt":
        # First carrier, spread-spectrum band, then synchronous running.
        # Regeneration sweeps back towards the low tone more gradually.
        use("async", curve(0, 0.068, 1.5, 0.183, 6, 0.203, 12.8, 0.187, 14.1, 0.106, 14.9, 0),
            0, curve(0, 0, 1.1, 0.058, 3.5, 0.149, 9, 0.168, 14.4, 0.136, 20, 0.064, 24.1, 0),
            curve(0, 0.995, 11, 1.002, 15.2, 0.994),
            brake_pitch=curve(0, 0.964, 7, 0.975, 12, 1.02, 20, 1.165, 24, 1.22))
        use("scramble", curve(0, 0, 13, 0, 14.8, 0.144, 17, 0.167, 20, 0.153, 28, 0.098, 33, 0.069, 34.3, 0),
            0, curve(0, 0, 15, 0, 20, 0.084, 23, 0.127, 28, 0.142, 35, 0.112, 37, 0),
            curve(0, 0.82, 13.4, 0.822, 14.5, 0.909, 16.2, 1.057, 18.3, 1.074, 25, 0.982, 32, 0.894, 35, 0.845),
            brake_pitch=curve(0, 0.75, 18, 0.816, 22, 0.958, 28, 0.953, 36, 0.913))
        use("sideband", curve(0, 0, 13.7, 0, 14.9, 0.094, 20, 0.072, 27, 0.058, 32, 0.042, 36, 0),
            0, curve(0, 0, 12, 0, 22, 0.067, 29, 0.084, 36, 0),
            curve(0, 1.047, 14, 1.047, 21, 1.015, 30, 0.945, 36, 0.927))
        use("sync", curve(0, 0, 9, 0, 18, 0.035, 27, 0.092, 33, 0.129, 35, 0.198, 42, 0.17, 46.5, 0.069, 51, 0),
            0, curve(0, 0, 13, 0, 22, 0.052, 30, 0.103, 37.5, 0.209, 45, 0.169, 51, 0),
            curve(0, 0.50, 17.2, 0.50, 34, 0.966, 43, 1.182, 51, 1.374))
        use("fast", curve(0, 0, 39, 0, 45, 0.114, 48.4, 0.189, 67, 0.155, 75, 0.132, 86, 0.175, 130, 0.148),
            0, curve(0, 0, 37, 0, 44, 0.096, 52, 0.193, 91, 0.197, 130, 0.181),
            curve(0, 0.5, 38, 0.61, 47, 0.76, 72, 1.121, 86, 1.338, 130, 1.958))
        # Dedicated ATO speed correction. The power column is the full
        # envelope gain, gated by the train's shared automatic cruise state.
        use("hold", curve(0, 0.061, 20, 0.066, 43, 0.071, 68, 0.082, 90, 0.078, 120, 0.072),
            0, 0, curve(0, 0.5, 29, 0.5, 45, 0.703, 64, 1, 80, 1.25, 115, 1.795, 130, 1.98))
    elif family == "vlocity":
        # Rolling off the hydraulic converter into two coupling ranges.
        # A separate unloaded bank lets the engine fall back as power eases.
        use("idle_diesel", curve(0, 0.34, 1.4, 0.26, 4, 0.08, 8, 0),
            curve(0, 0.342, 9, 0.297, 25, 0.141, 48, 0.044, 86, 0),
            curve(0, 0.338, 9, 0.305, 22, 0.11, 42, 0.041, 61, 0),
            curve(0, 1, 3, 1.41, 9, 1.63),
            coast_pitch=curve(0, 1, 13, 1.112, 44, 1.26), brake_pitch=curve(0, 1, 15, 1.075, 52, 1.214))
        use("converter", curve(0, 0.054, 1.7, 0.298, 4, 0.43, 9, 0.482, 15, 0.433, 20, 0.335, 24, 0.132, 32, 0),
            0, 0, curve(0, 0.543, 1, 0.673, 4, 0.931, 8, 0.999, 14, 1.084, 21, 1.16, 26, 1.372, 32, 1.416))
        use("diesel", curve(0, 0, 11, 0, 20, 0.232, 25, 0.426, 32, 0.51, 56, 0.534, 61.5, 0.473,
                            64, 0.273, 67, 0.482, 99, 0.525, 104, 0.30, 108, 0.462, 153, 0.487, 160, 0.427),
            0, 0, curve(0, 0.708, 13, 0.82, 20, 0.886, 26, 1.033, 31, 1.074, 52, 1.076, 61, 1.077,
                        62.2, 1.058, 64.5, 0.755, 66, 0.748, 96, 1.033, 102, 1.076,
                        103.1, 1.045, 105.8, 0.772, 109, 0.783, 152, 1.031, 160, 1.077))
        use("overrun", 0, curve(0, 0, 4, 0.016, 15, 0.098, 34, 0.248, 70, 0.297, 160, 0.263),
            curve(0, 0, 10, 0.051, 27, 0.201, 50, 0.247, 140, 0.19),
            curve(0, 0.668, 19, 0.81, 47, 0.98, 90, 1.113, 160, 1.233))
        use("turbo", curve(0, 0, 4, 0.04, 12, 0.136, 31, 0.218, 54, 0.217, 64, 0.129, 95, 0.223, 106, 0.14, 150, 0.248),
            0, 0, curve(0, 0.51, 12, 0.731, 32, 1.033, 61, 1.085, 65, 0.88, 101, 1.123, 106, 0.891, 160, 1.152))
        use("retarder", 0, 0, curve(0, 0, 7, 0.037, 29, 0.184, 61, 0.229, 128, 0.231),
            curve(0, 0.50, 59, 0.957, 101, 1.38, 160, 1.88))
    else:
        raise KeyError(family)
    return result
