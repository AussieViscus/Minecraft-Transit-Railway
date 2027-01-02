"""Verify the VicTrains ZIP itself, including every Vorbis stream and BVE table."""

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
from export_metro_wavs import FOLDERS, source_wav

PACK = Path(os.environ.get("JUNCTIONS_PACK", builder.OUTPUT))
SOURCE = Path(os.environ.get("JUNCTIONS_BASE", builder.BASE))
FLEETS = {"xtrap100": 9, "siemens": 8, "comeng": 8, "hcmt": 15, "vlocity": 10}


class FleetSoundsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.old = ZipFile(SOURCE)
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

    def test_build_preserves_overhead_assets_and_the_later_balance_models(self):
        self.assertIsNone(self.pack.testzip())
        self.assertEqual(len(set(self.pack.namelist())), len(self.pack.namelist()))
        changed = {name for name in self.old.namelist() if self.pack.read(name) != self.old.read(name)}
        self.assertEqual(changed, {"pack.mcmeta", "readme.txt", builder.REGISTRY, builder.SOUNDS} | builder.BALANCE_MODELS)
        for name in builder.BALANCE_MODELS:
            self.assertEqual(self.pack.read(name), (builder.BALANCE / name).read_bytes())
        self.assertEqual(json.loads(self.pack.read("junctions-build.json"))["base"], builder.SOURCE_SHA)
        self.assertEqual(hashlib.sha256(SOURCE.read_bytes()).hexdigest(), builder.SOURCE_SHA)

    def test_yard_preparation_covers_only_the_detailed_fleets(self):
        plan = json.loads(self.pack.read(builder.PREFIX + "vehicle_preload.json"))
        cars = json.loads(self.pack.read(builder.REGISTRY))["vehicles"]
        selected = [v for v in cars if "sprinter" not in v["id"]]
        self.assertEqual(len(selected), 25)
        self.assertEqual(plan["vehicles"], [v["id"] for v in selected])
        self.assertEqual(len(set(plan["vehicles"])), len(plan["vehicles"]))
        folders = {m["modelResource"].split("/")[0] for v in selected
                   for key in ("models", "bogie1Models", "bogie2Models") for m in v[key]}
        textures = plan["textures"]
        self.assertEqual(len(textures), len(set(textures)))
        self.assertEqual(len([t for t in textures if not t.startswith("mtr:melbourne_xt2/")]), 88)
        self.assertEqual({t[4:] for t in textures if t.startswith("mtr:melbourne_xt2/")},
                         {p[len(builder.PREFIX):] for p in self.pack.namelist()
                          if p.startswith(builder.PREFIX + "melbourne_xt2/") and p.endswith(".png")})
        sizes = []
        for texture in textures:
            self.assertIn(texture.split("/")[0], folders)
            self.assertTrue(texture.startswith("mtr:") and texture.endswith(".png"))
            name = builder.PREFIX + texture.split(":")[1]
            self.assertEqual(self.pack.read(name)[:8], b"\x89PNG\r\n\x1a\n")
            sizes.append(self.pack.getinfo(name).file_size)
        self.assertEqual(sizes, sorted(sizes, reverse=True))

    def test_vehicle_assignments_are_sound_only(self):
        old, new = (json.loads(z.read(builder.REGISTRY)) for z in (self.old, self.pack))
        # XT2 was added after the original five fleets.
        self.assertEqual(len(new["vehicles"]), len(old["vehicles"]) + 6)
        self.assertTrue(all(v["id"].startswith("melbourne_xt2_") for v in new["vehicles"][-6:]))
        del new["vehicles"][-6:]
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
            if a["id"].endswith(("_cab_1", "_cab_2", "vlocity_front", "vlocity_rear")):
                for tone in builder.HORNS:
                    self.assertEqual(b.pop(f"horn{tone.title()}SoundResource"), f"mtr:victrains_{profile}_horn_{tone}")
                    start, end = map(int, b.pop(f"horn{tone.title()}Loop").split(":"))
                    info = sf.info(io.BytesIO(self.data(profile, f"horn_{tone}.ogg")))
                    self.assertTrue(0 < start < end < info.frames, a["id"])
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
            self.assertEqual(set(cfg["AudibleDistance"]), set(cfg["Motor"]))
            distances = {"track": 40, "wind": 40, "shoe": 40}
            for i, loop in enumerate(loops):
                radius = distances.get(loop[:-4], 120 if family == "vlocity" else 80)
                self.assertEqual(cfg.getint("AudibleDistance", str(i)), radius, (family, loop))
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
                radius = cfg.getint("AudibleDistance", str(loops.index(file))) if file in loops else 32
                self.assertEqual(sounds[0]["attenuation_distance"], radius, name)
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
            for tone in builder.HORNS:
                event = f"victrains_{family}_horn_{tone}"
                expected.add(event)
                self.assertEqual(self.events[event]["sounds"], [
                    {"name": f"mtr:victrains_{family}/horn_{tone}", "attenuation_distance": 768 if tone == "high" else 256}])
                hashes.add(hashlib.sha256(self.data(family, f"horn_{tone}.ogg")).hexdigest())
        expected.update(k for k in self.events if k.startswith("victrains_xt2_"))
        self.assertEqual(expected, set(self.events))
        expected_files = sum(count + len(builder.CUES) + len(builder.HORNS) for count in FLEETS.values())
        self.assertEqual(len(hashes), expected_files)
        self.assertEqual(sum(name.startswith("assets/mtr/sounds/victrains_") and name.endswith(".ogg") and
                             "/victrains_xt2/" not in name
                             for name in self.pack.namelist()), expected_files)

    def test_electric_streams_against_source_waveforms(self):
        # Measure actual encode error. A larger file alone does not
        # guarantee that the codec retained quiet harmonics and releases.
        for family in FLEETS:
            keys = [layer.key for layer in builder.layers(family)] + list(builder.CUES)
            for key in keys:
                protected = family == "vlocity" or (family == "hcmt" and key in ("idle", "wind", "gear", "track"))
                self.assertEqual(builder.quality(family, key), 5 if protected else 10)
                if protected:
                    continue
                source = builder.samples(family, key)
                decoded, rate = sf.read(io.BytesIO(self.data(family, key + ".ogg")))
                self.assertEqual((rate, len(decoded)), (builder.RATE, len(source)))
                error = np.linalg.norm(decoded - source) / np.linalg.norm(source)
                self.assertLess(error, .04, (family, key, error))

    def test_metro_wav_export_preserves_source(self):
        self.assertEqual(set(FOLDERS), set(FLEETS) - {"vlocity"})
        for family in FOLDERS:
            pcm = builder.samples(family, "traction_dc" if family == "comeng" else "async")
            data = source_wav(pcm)
            self.assertEqual(sf.info(io.BytesIO(data)).subtype, "PCM_24")
            decoded, rate = sf.read(io.BytesIO(data))
            self.assertEqual(rate, 48000)
            np.testing.assert_allclose(decoded, pcm, atol=2 ** -23, rtol=0)
        for invalid in [np.array([np.nan]), np.array([1.1]), np.ones((100, 2))]:
            with self.assertRaises(ValueError):
                source_wav(invalid)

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
            for mode, bank in zip(("coast", "brake"), states[1:]):
                np.testing.assert_allclose(states[0][1:3], bank[1:3], atol=1e-7)
                if family == "hcmt" and mode == "coast":
                    self.assertTrue(np.all(bank[0, x < 12] > states[0][0, x < 12]))
                    np.testing.assert_allclose(states[0][0, x >= 12], bank[0, x >= 12], atol=1e-7)
                else:
                    np.testing.assert_allclose(states[0][0], bank[0], atol=1e-7)
                self.assertGreater(np.max(abs(states[0][3:] - bank[3:])), 0.07)

    def test_idle_carries_as_far_as_the_powered_motor_at_comparable_level(self):
        for family in FLEETS:
            cfg = self.config(family)
            levels = []
            for mode, speed in (("coast", 0), ("power", 55)):
                table = np.loadtxt(io.BytesIO(self.data(family, mode + "vol.csv")), skiprows=2, delimiter=",")
                layers = {}
                for i, values in enumerate(table[:, 1:].T):
                    name = cfg.get("Motor", str(i))[:-4]
                    gain = np.interp(speed, table[:, 0], values)
                    if gain <= 0.002 or name in ("hold", "track", "wind", "shoe"):
                        continue
                    self.assertEqual(cfg.getint("AudibleDistance", str(i)), 120 if family == "vlocity" else 80)
                    samples, _ = sf.read(io.BytesIO(self.data(family, name + ".ogg")))
                    layers[name] = gain * np.std(samples)
                self.assertIn("idle", layers)
                if speed == 0:
                    self.assertEqual(set(layers), {"idle", "idle_diesel"} if family == "vlocity" else {"idle"})
                # Add independent sources by power. The same linear fade
                # applies to both mixes at every distance within the radius.
                levels.append(np.linalg.norm(list(layers.values())))
            self.assertLess(abs(20 * np.log10(levels[0] / levels[1])), 1.25, family)

    def test_hcmt_speed_hold_and_silent_fallback(self):
        column = self.config("hcmt").getint("MTR", "HcmtCruiseMotor") + 1
        for mode in ("coast", "brake", "power"):
            table = np.loadtxt(io.BytesIO(self.data("hcmt", mode + "vol.csv")), skiprows=2, delimiter=",")
            if mode == "power":
                speeds = [50, 60, 70, 80, 96]
                gain = np.interp(speeds, table[:, 0], table[:, column])
                roll = self.hcmt_curve("powervol", "track", speeds)
                self.assertGreater(gain[3], .44)
                # The tone changes register at 64 km/h. The lower register
                # needs more gain to cut through the wheels inside the car.
                self.assertTrue(np.all(gain / roll > [.65, .65, 1.1, 1.1, 1.1]))
            else:
                self.assertTrue(np.all(table[:, column] == 0))
        hz, energy = self.hcmt_spectrum("hold")
        centre = hz[energy.argmax()]
        self.assertAlmostEqual(centre, 540, delta=.4)
        # The case and shaft carry more energy than the narrow peak. Keep
        # it clearly audible even on top of the continuous rolling layer.
        self.assertTrue(.1 < energy[abs(hz - centre) < 8].sum() < .38)
        self.assertGreater(energy[hz < 380].sum(), .47)
        self.assertLess(energy[hz > 1050].sum(), .02)
        for speed, expected in [(12, 952.5), (50, 673), (60, 803), (70, 469), (80, 536), (96, 643)]:
            pitch = self.hcmt_curve("powerfreq", "hold", speed)
            for slip in (.990, 1.008):
                self.assertAlmostEqual(centre * pitch * slip, expected, delta=.014 * expected)

    def test_hcmt_motor_orders_change_register_under_load(self):
        for key, base, order, speed in (("pulse9", 52, 18, 48), ("pulse5", 64, 12, 60), ("fast", 90, 6, 80)):
            hz, energy = self.hcmt_spectrum(key)
            self.assertGreater(energy[abs(hz - order * base) < 10].sum(), .105)
            drive, regen = [self.hcmt_curve(mode + "freq", key, speed) for mode in ("power", "brake")]
            self.assertLess(regen, drive)
            for rate in (drive, regen):
                self.assertAlmostEqual(base * rate, 1.11 * speed, delta=1.4)

    def hcmt_curve(self, mode, column, speeds):
        csv = self.data("hcmt", mode + ".csv")
        table = np.loadtxt(io.BytesIO(csv), skiprows=2, delimiter=",")
        i = csv.splitlines()[1].decode().split(",").index(column)
        return np.interp(speeds, table[:, 0], table[:, i])

    def hcmt_spectrum(self, key):
        x, rate = sf.read(io.BytesIO(self.data("hcmt", key + ".ogg")))
        energy = abs(np.fft.rfft(x * np.hanning(len(x)))) ** 2
        return np.fft.rfftfreq(len(x), 1 / rate), energy / energy.sum()

    def test_hcmt_switching_harmonic_and_moving_pair(self):
        for key, sign in (("async", 0), ("async_up", 1), ("async_down", -1)):
            hz, energy = self.hcmt_spectrum(key)
            peak = hz[energy.argmax()]
            self.assertAlmostEqual(peak, 952.5, delta=.3)
            self.assertGreater(energy[abs(hz - 952.5) < 9].sum(), .75)
            for mode, offsets in (("power", [3.5, 9.9, 19.5]), ("brake", [2.2, 7.9, 17.1])):
                pitch = self.hcmt_curve(mode + "freq", key, [2, 8, 17])
                np.testing.assert_allclose(pitch * peak, 952.5 + sign * np.array(offsets), atol=.5)
                points = [2, 8, 17, 20] if mode == "power" else [2, 8, 10.9, 12]
                gain = self.hcmt_curve(mode + "vol", key, points)
                self.assertTrue(0 < gain[0] < gain[1] < gain[2] and gain[3] == 0, (mode, key))
                silent = np.arange(points[-1], 160.01, .1)
                self.assertTrue(np.all(self.hcmt_curve(mode + "vol", key, silent) == 0))
            self.assertTrue(np.all(self.hcmt_curve("coastvol", key, np.arange(161)) == 0))

    def test_hcmt_motor_and_whine_balance(self):
        # Measure the decoded streams, including any levelling and codec
        # changes, at the gains in the shipped tables. Estimate independent
        # inputs by power so a single favourable phase cannot pass the test.
        def rms(key):
            x, _ = sf.read(io.BytesIO(self.data("hcmt", key + ".ogg")))
            return np.sqrt(np.mean(x * x))

        background = ("idle", "gear", "track", "wind", "shoe", "sync")
        keys = (*background, "async", "async_up", "async_down", "scramble", "sideband")
        levels = {key: rms(key) for key in keys}
        hz, spectrum = self.hcmt_spectrum("async")
        main = np.sqrt(spectrum[abs(hz - 952.5) < 9].sum())
        for state, last in (("power", 18), ("brake", 11)):
            speeds = np.arange(0, last + .01, .1)
            signal = {k: levels[k] * self.hcmt_curve(state + "vol", k, speeds) for k in keys}
            tone = main * signal["async"]
            bed = np.linalg.norm([signal[k] for k in background], axis=0)
            balance = 20 * np.log10(tone / bed)
            # Keep the rumble present even at walking pace. On approach
            # the motor should still dominate the much quieter brakes.
            if state == "power":
                self.assertTrue(np.all(abs(balance) < 1.6), balance)
                self.assertGreater(signal["gear"][40], .021)
                self.assertGreater(signal["sync"][70], .007)
            else:
                self.assertTrue(np.all(balance > .5))
                self.assertTrue(np.all(tone[:41] > bed[:41] * 1.16))
            pair = np.hypot(signal["async_up"], signal["async_down"])
            self.assertTrue(np.all(pair < tone * .63), state)
            self.assertTrue(np.all(pair[:41] < tone[:41] * .23), state)

            # Check both sides of the handoff in 0.1 km/h steps.
            speeds = np.arange(last - 1, last + 4, .1)
            bed = [levels[k] * self.hcmt_curve(state + "vol", k, speeds) for k in background]
            self.assertLess(np.ptp(20 * np.log10(np.linalg.norm(bed, axis=0))), 1.7)
            mix = [levels[k] * self.hcmt_curve(state + "vol", k, speeds) for k in keys]
            self.assertLess(np.max(abs(np.diff(20 * np.log10(np.linalg.norm(mix, axis=0))))), 1)

    def test_hcmt_brake_returns_to_fixed_pitch_at_twelve(self):
        speeds = [10.95, 11.7, 11.95, 12, 15, 18.6]
        for key in ("async", "async_up", "async_down"):
            gain = self.hcmt_curve("brakevol", key, speeds)
            self.assertTrue(gain[0] > gain[1] > gain[2] > 0)
            self.assertTrue(np.all(gain[3:] == 0))
        for key in ("scramble", "sideband", "sync"):
            self.assertTrue(np.all(self.hcmt_curve("brakevol", key, speeds[1:]) > .035), key)
        pitch = self.hcmt_curve("brakefreq", "sync", speeds[1:])
        self.assertTrue(np.all(np.diff(pitch) > 0))

    def test_hcmt_motor_clarity_and_brake_air(self):
        for key in ("async", "async_up", "async_down", "start", "stop", "shoe"):
            hz, energy = self.hcmt_spectrum(key)
            if key.startswith("async"):
                self.assertGreater(energy[abs(hz - 952.5) < 9].sum(), .92, key)
                self.assertLess(energy[hz > 2000].sum(), .005, key)
            else:
                self.assertLess(energy[hz > 2000].sum(), .15 if key == "start" else .06, key)
        # The whine should stay audible over the rush of air. Check the
        # loudest 50 ms of release as well as the full-length average.
        air, rate = sf.read(io.BytesIO(self.data("hcmt", "start.ogg")))
        size = rate // 20
        loudest = np.max(np.std(air[:len(air) // size * size].reshape(-1, size), axis=1))
        tone, _ = sf.read(io.BytesIO(self.data("hcmt", "async.ogg")))
        self.assertLess(loudest, np.std(tone) * self.hcmt_curve("powervol", "async", .75))
        # A large dip in the centre voice sounds like a pulsing whistle.
        beats = np.std(tone.reshape(-1, size), axis=1)
        self.assertGreater(np.percentile(beats, 5), .58 * np.std(tone))

    def test_hcmt_dtc_resonances_and_different_braking_curve(self):
        for key, target in (("scramble", 1510), ("sideband", 819)):
            hz, energy = self.hcmt_spectrum(key)
            # The broader resonance in the reference is audible between
            # the narrow switching tone and the higher-speed pulse modes.
            self.assertLess(abs(hz[energy.argmax()] - target), 10)
            self.assertLess(energy[abs(hz - target) < 9].sum(), .5)
            self.assertGreater(energy[abs(hz - target) < 110].sum(), .62)
            self.assertLess(energy[hz > 4000].sum(), .055)
            for mode in ("power", "brake"):
                gain = self.hcmt_curve(mode + "vol", key, [18 if mode == "power" else 11, 22, 48])
                self.assertTrue(gain[0] == gain[2] == 0 and gain[1] > .055)
        speeds = [19.7, 21, 28, 42]
        for mode, hz in (("power", [1230, 1610, 1570, 1363]), ("brake", [1101, 1174, 1511, 1430])):
            actual = self.hcmt_curve(mode + "freq", "scramble", speeds) * 1510
            np.testing.assert_allclose(actual, hz, atol=20)

    def test_hcmt_traction_handoffs(self):
        keys = ("async", "scramble", "sync", "pulse9", "pulse5", "fast")
        speeds = np.arange(5, 116, .025)
        for mode, transitions in (("power", [19.42, 45.1, 53.45, 62.2]), ("brake", [11.7, 46.3, 57.2, 62.2])):
            layers = np.array([self.hcmt_curve(mode + "vol", key, speeds) for key in keys])
            self.assertGreater(np.min(np.linalg.norm(layers, axis=0)), .04)
            for speed, a, b in zip(transitions, ("async", "sync", "pulse9", "pulse5"),
                                  ("scramble", "pulse9", "pulse5", "fast")):
                for key in (a, b):
                    self.assertGreater(self.hcmt_curve(mode + "vol", key, speed), .02, (mode, speed, key))

    def test_hcmt_brake_holds_its_final_pitch_then_decays(self):
        speeds = [0, .5, 1, 3, 6]
        gain = self.hcmt_curve("brakevol", "async", speeds)
        self.assertGreater(gain[0], .04)
        self.assertTrue(np.all(np.diff(gain) > 0))
        hz = self.hcmt_curve("brakefreq", "async", speeds) * 952.5
        np.testing.assert_allclose(hz, 952.5, atol=.3)
        x, rate = sf.read(io.BytesIO(self.data("hcmt", "stop.ogg")))

        def level(t):
            part = x[round(rate * t):round(rate * (t + .15))]
            power = abs(np.fft.rfft(part * np.hanning(len(part)), rate)) / len(part)
            return np.max(power[949:957])

        early, middle, tail, end = map(level, (.16, .28, .46, .77))
        self.assertGreater(early, .0021)
        self.assertGreater(middle, .0011)
        self.assertGreater(tail, .0002)
        self.assertTrue(early > middle > tail > end)
        self.assertLess(end, .00015)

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
