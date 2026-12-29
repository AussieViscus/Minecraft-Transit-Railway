"""Verify the Junctions ZIP itself, including every Vorbis stream and BVE table."""

import configparser
import hashlib
import io
import json
import os
import unittest
from collections import Counter
from pathlib import Path
from zipfile import ZipFile

import numpy as np
import soundfile as sf

import build_sounds as builder

PACK = Path(os.environ.get("JUNCTIONS_PACK", builder.OUTPUT))
FLEETS = {"xtrap100": 9, "siemens": 8, "comeng": 8, "hcmt": 11, "vlocity": 10}


class FleetSoundsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.old = ZipFile(builder.BASE)
        cls.pack = ZipFile(PACK)
        cls.events = json.loads(cls.pack.read(builder.SOUNDS))

    @classmethod
    def tearDownClass(cls):
        cls.old.close()
        cls.pack.close()

    def data(self, family, name):
        return self.pack.read(f"assets/mtr/sounds/victrains_{family}/{name}")

    def config(self, family):
        config = configparser.ConfigParser()
        config.read_string(self.data(family, "sound.cfg").decode().split("\n", 1)[1])
        return config

    def test_all_old_meshes_textures_and_display_configs_are_byte_identical(self):
        self.assertIsNone(self.pack.testzip())
        self.assertEqual(len(set(self.pack.namelist())), len(self.pack.namelist()))
        changed = {name for name in self.old.namelist() if self.pack.read(name) != self.old.read(name)}
        self.assertEqual(changed, {"pack.mcmeta", builder.REGISTRY, builder.SOUNDS})
        self.assertEqual(json.loads(self.pack.read("junctions-build.json"))["base"], builder.SOURCE_SHA)
        self.assertEqual(hashlib.sha256(builder.BASE.read_bytes()).hexdigest(), builder.SOURCE_SHA)

    def test_vehicle_assignments_are_sound_only(self):
        old, new = (json.loads(z.read(builder.REGISTRY)) for z in (self.old, self.pack))
        self.assertEqual(len(old["vehicles"]), len(new["vehicles"]))
        revised = Counter()
        for a, b in zip(old["vehicles"], new["vehicles"]):
            if "sprinter" in a["id"]:
                self.assertEqual(a, b)
                continue
            stock = next(key for key in ("hcmt", "comeng", "siemens", "xtrapolis", "vlocity") if key in a["id"])
            profile = "xtrap100" if stock == "xtrapolis" else stock
            self.assertEqual(b["bveSoundBaseResource"], "victrains_" + profile)
            self.assertFalse(b.get("legacySpeedSoundBaseResource"))
            self.assertFalse(b.get("legacyDoorSoundBaseResource"))
            revised[stock] += 1
            for key in ("bveSoundBaseResource", "legacySpeedSoundBaseResource", "legacyDoorSoundBaseResource", "legacySpeedSoundCount"):
                if key in a:
                    b[key] = a[key]
        self.assertEqual(revised, dict(xtrapolis=3, siemens=3, comeng=3, hcmt=7, vlocity=3))
        self.assertEqual(old, new)

    def test_sound_event_references_are_complete_unique_and_decodable(self):
        previous = json.loads(self.old.read(builder.SOUNDS))
        for key, data in previous.items():
            self.assertEqual(data, self.events[key])
        expected = set(previous)
        hashes = set()
        for family, count in FLEETS.items():
            cfg = self.config(family)
            self.assertEqual(cfg.getint("MTR", "MotorNoiseDataType"), 5)
            self.assertGreater(cfg.getfloat("MTR", "MotorBlendTime"), 0)
            self.assertEqual(cfg.getfloat("MTR", "DoorCloseSoundLength"), 1)
            self.assertEqual(cfg.getint("MTR", "HcmtCruiseMotor", fallback=-1), 10 if family == "hcmt" else -1)
            loops = [cfg.get("Motor", str(i)) for i in range(count)]
            self.assertEqual("hold.wav" in loops, family == "hcmt")
            if family == "hcmt":
                self.assertEqual(loops[10], "hold.wav")
            cues = [cfg.get(section, key) for section, key in [
                ("Brake", "BcReleaseHigh"), ("Brake", "BcReleaseFull"), ("Brake Handle", "Apply"),
                ("Door", "Open"), ("Door", "Close")]]
            for file in loops + cues:
                self.assertRegex(file, r"^[a-z0-9_]+\.wav$")
                stem = file[:-4]
                name = f"victrains_{family}_{stem}"
                self.assertNotIn(name, expected)
                expected.add(name)
                sounds = self.events[name]["sounds"]
                self.assertEqual(len(sounds), 1)
                self.assertEqual(sounds[0]["name"], f"mtr:victrains_{family}/{stem}")
                self.assertIn(sounds[0]["attenuation_distance"], range(28, 57))
                data = self.data(family, stem + ".ogg")
                hashes.add(hashlib.sha256(data).hexdigest())
                self.assertEqual(sf.info(io.BytesIO(data)).subtype, "VORBIS")
                builder.check_ogg(data, name, stem)
                x, rate = sf.read(io.BytesIO(data))
                if file in loops:
                    self.assertGreaterEqual(len(x) / rate, 4.8)
                else:
                    self.assertLess(abs(x[0]), 0.005)
                    self.assertLess(abs(x[-1]), 0.005)
        self.assertEqual(expected, set(self.events))
        self.assertEqual(len(hashes), 71)
        self.assertEqual(sum(name.startswith("assets/mtr/sounds/victrains_") and name.endswith(".ogg")
                             for name in self.pack.namelist()), 71)

    def test_tables_have_complete_columns_and_continuous_running_noise(self):
        for family, count in FLEETS.items():
            states = []
            for mode in ("power", "coast", "brake"):
                for kind in ("vol", "freq"):
                    rows = np.loadtxt(io.BytesIO(self.data(family, mode + kind + ".csv")), skiprows=2, delimiter=",")
                    self.assertEqual(rows.shape[1], count + 1)
                    self.assertTrue(np.isfinite(rows).all())
                    self.assertEqual(rows[0, 0], 0)
                    self.assertGreaterEqual(rows[-1, 0], 160)
                    self.assertTrue(np.all(np.diff(rows[:, 0]) > 0))
                    x = np.arange(0, 160.1, 0.1)
                    data = np.stack([np.interp(x, rows[:, 0], c) for c in rows[:, 1:].T])
                    if kind == "vol":
                        self.assertTrue(np.all((0 <= data) & (data <= 1)))
                        self.assertTrue(np.all(data[0] > 0))
                        self.assertEqual(data[1, 0], 0)
                        self.assertTrue(np.all(data[1, 10:] > 0))
                        if family == "hcmt" and mode != "power":
                            self.assertTrue(np.all(data[10] == 0))
                        states.append(data)
                    else:
                        self.assertTrue(np.all((data >= 0.5) & (data <= 2)))
            for bank in states[1:]:
                np.testing.assert_allclose(states[0][:3], bank[:3], atol=1e-7)
                self.assertGreater(np.max(abs(states[0][3:] - bank[3:])), 0.07)

    def test_hcmt_speed_hold_tone_at_80_kmh_and_silent_fallback(self):
        column = self.config("hcmt").getint("MTR", "HcmtCruiseMotor") + 1
        for mode in ("coast", "brake", "power"):
            table = np.loadtxt(io.BytesIO(self.data("hcmt", mode + "vol.csv")), skiprows=2, delimiter=",")
            if mode == "power":
                self.assertGreater(np.interp(80, table[:, 0], table[:, column]), 0.05)
            else:
                self.assertTrue(np.all(table[:, column] == 0))
        pitch = np.loadtxt(io.BytesIO(self.data("hcmt", "powerfreq.csv")), skiprows=2, delimiter=",")
        ratio = np.interp(80, pitch[:, 0], pitch[:, column])
        x, rate = sf.read(io.BytesIO(self.data("hcmt", "hold.ogg")))
        spectrum = np.abs(np.fft.rfft(x * np.hanning(len(x))))
        frequency = spectrum.argmax() * rate / len(x) * ratio
        # Check the encoded sound including both ends of the pitch sweep.
        self.assertGreaterEqual(frequency * 0.990, 665)
        self.assertLessEqual(frequency * 1.008, 690)

    def test_closing_warning_cadence_on_decoded_files(self):
        for stock, hz, period, duty, count in [
                ("comeng", 1941, 0.250, 0.147, 12), ("siemens", 1785, 0.242, 0.137, 13),
                ("xtrap100", 2048, 1.043, 0.565, 3), ("hcmt", 1897, 0.212, 0.116, 15),
                ("vlocity", 1784, 0.503, 0.283, 6)]:
            raw, rate = sf.read(io.BytesIO(self.data(stock, "doorcls.ogg")))
            step = rate // 100
            mixed = raw * np.exp(2j * np.pi * np.arange(len(raw)) * hz / rate)
            strength = abs(mixed.reshape(-1, step).mean(axis=1))
            smooth = np.convolve(strength, np.ones(3) / 3, mode="same")
            # Evaluate every expected pulse against its own gap. A single
            # amplitude threshold mistakes beats and reverberation for pulses.
            def measure(a, b):
                return np.mean(smooth[round(a * 100):round(b * 100)])

            starts = 0.04 + period * np.arange(count)
            pulses = np.array([measure(t + 0.005, t + duty - 0.012) for t in starts])
            gaps = np.array([measure(t + duty + 0.027, t + period - 0.012) for t in starts])
            self.assertTrue(np.all(pulses > 1.45 * gaps), (stock, pulses, gaps))
            self.assertGreater(pulses.mean(), gaps.mean() * 1.90)
            self.assertGreater(pulses.min(), 0.003)
            self.assertLess(smooth[334:].mean(), pulses.mean() * 0.10)

            # Independent measurement of the dominant repetition period.
            distances = range(round(period * 75), round(period * 125))
            scores = [np.corrcoef(smooth[:315 - lag], smooth[lag:315])[0, 1] for lag in distances]
            self.assertAlmostEqual(distances[np.argmax(scores)] * 0.01, period, delta=0.035, msg=stock)


if __name__ == "__main__":
    unittest.main()
