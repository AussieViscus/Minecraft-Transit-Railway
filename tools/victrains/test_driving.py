"""Check the unpacked Balance installation without historical source ZIPs."""

import io
import json
import unittest
from zipfile import ZipFile

import numpy as np
import soundfile as sf

import build_sounds as build
from metro import interaction, seats
from metro.stock import TRAINS, Car


class BalanceDrivingTest(unittest.TestCase):
    def test_clear_comeng_bays_extend_to_the_seat_backs(self):
        for cab in (False, True):
            car = Car(next(family for family in TRAINS if family.c), cab)
            name = build.PREFIX + f"melbourne_comeng/interaction_{car.code}.bbmodel"
            self.assertIn(name, build.WALKWAYS)
            model = json.loads((build.BALANCE / name).read_bytes())
            self.assertEqual(model, interaction.elements(car))
            boxes = {box["name"]: box for box in model["elements"]}
            rows = seats.layout(car)
            for i, door in enumerate(car.doors):
                if cab and i == 2:
                    self.assertIn("accessible space", boxes)
                    continue  # Fold-up seats have a separate, narrower aisle.
                box = boxes[f"vestibule {i}"]
                start, end = -box["to"][2] / 16, -box["from"][2] / 16
                self.assertAlmostEqual(start - max(row.z for row in rows if row.z < door), 0.10)
                self.assertAlmostEqual(min(row.z for row in rows if row.z > door) - end, 0.10)
                self.assertLessEqual(box["from"][0] / 16, -1.35)
                self.assertGreaterEqual(box["to"][0] / 16, 1.35)
                if not cab and i != 1:
                    # A player walking 1.5 m into the reported bay still
                    # needs 30 cm of clearance beyond their centre.
                    self.assertGreater(max(door - start, end - door), 1.8)

    def test_only_the_twelve_driving_cabs_reference_the_finished_horns(self):
        registry = json.loads((build.BALANCE / build.REGISTRY).read_bytes())
        events = json.loads((build.BALANCE / build.SOUNDS).read_bytes())
        fields = ["hornLowSoundResource", "hornHighSoundResource"]
        equipped = set()
        for car in registry["vehicles"]:
            name = car["id"]
            if name.endswith(("_cab_1", "_cab_2", "vlocity_front", "vlocity_rear")):
                equipped.add(name)
                for field, tone in zip(fields, ("low", "high")):
                    key = car["bveSoundBaseResource"] + "_horn_" + tone
                    self.assertEqual(car[field], "mtr:" + key)
                    self.assertIn(key, events)
                    del car[field]
                    del car[f"horn{tone.title()}Loop"]
            else:
                self.assertTrue(all(field not in car for field in fields + ["hornLowLoop", "hornHighLoop"]), name)
        self.assertEqual(len(equipped), 12)
        self.assertEqual(json.loads(build.assign(registry)), json.loads((build.BALANCE / build.REGISTRY).read_bytes()))

    def test_all_twelve_horns_are_distinct_clean_mono_blasts_and_rebuild_exactly(self):
        events = json.loads((build.BALANCE / build.SOUNDS).read_bytes())
        cars = json.loads((build.BALANCE / build.REGISTRY).read_bytes())["vehicles"]
        rebuilt, samples = {}, set()
        output = io.BytesIO()
        with ZipFile(output, "w") as archive:
            build.add_horns(archive, rebuilt)
        self.assertEqual(rebuilt, {key: value for key, value in events.items() if "_horn_" in key})
        with ZipFile(output) as archive:
            for key, entry in rebuilt.items():
                self.assertEqual(len(entry["sounds"]), 1)
                sound, = entry["sounds"]
                high = key.endswith("_high")
                self.assertEqual(sound["attenuation_distance"], 768 if high else 256, key)
                path = build.PREFIX + "sounds/" + sound["name"].split(":")[1] + ".ogg"
                stream = archive.read(path)
                self.assertEqual(stream, (build.BALANCE / path).read_bytes())
                self.assertEqual(sf.info(io.BytesIO(stream)).subtype, "VORBIS")
                pcm, rate = sf.read(io.BytesIO(stream))
                self.assertEqual((pcm.ndim, rate), (1, 48000))
                # A tap and ATO use the entire file. The natural release
                # continues for 420 ms after the nominal blast.
                blast = len(pcm) - round(0.42 * rate)
                target = 0.90 if high else 0.40
                self.assertAlmostEqual(blast / rate, target, delta=0.04, msg=key)
                stem = "hornHigh" if high else "hornLow"
                points = [car[stem + "Loop"] for car in cars if car.get(stem + "SoundResource") == "mtr:" + key]
                self.assertEqual(len(points), 2)
                self.assertEqual(points[0], points[1])
                start, end = map(int, points[0].split(":"))
                self.assertTrue(0.2 * rate < start < end < len(pcm) - 0.4 * rate, key)
                self.assertTrue(0.05 < (end - start) / rate < 0.1, key)
                # Shorten by complete cycles so the original release stays
                # in phase, within half a cycle of the requested duration.
                self.assertLessEqual(abs(blast - round(target * rate)), (end - start) / 2, key)
                self.assertAlmostEqual((blast - end) / rate, 0.102, delta=0.003, msg=key)
                # Match the final cycle and every phase an early key-up can seek to.
                self.assertLess(build.rms(pcm[start-480:start+480] - pcm[end-480:end+480]), 0.004, key)
                self.assertLess(build.rms(pcm[9600:start] - pcm[9600+end-start:end]), 0.005, key)
                self.assertLess(np.max(abs(pcm)), 0.85, key)
                self.assertTrue(0.10 < build.rms(pcm[:blast]) < 0.20, key)
                self.assertLess(np.max(abs(pcm[-480:])), 0.002, key)
                samples.add(pcm.tobytes())
        self.assertEqual(len(samples), 12)


if __name__ == "__main__":
    unittest.main()
