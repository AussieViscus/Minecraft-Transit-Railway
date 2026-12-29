# VicTrains Clarity

[Open the listening room](../../build/release/VicTrains-Clarity/index.html) &middot; [Get the complete resource pack](../../build/release/VicTrains-Clarity/MTR_VicTrains_RP-Clarity.zip)

## Install

Keep the [Yard mod](YARD.md) for your Minecraft version and loader. Copy `MTR_VicTrains_RP-Clarity.zip` into your instance's `resourcepacks` folder. Leave it zipped. In Minecraft's resource pack screen, disable the previous VicTrains pack and enable Clarity. Switch back to Yard at any time to compare. The JAR and your saved worlds need no changes.

## Listen

Open `index.html` in a browser. The recordings are embedded and work offline. Press **A** for Clarity or **B** for Yard while the train is moving. Both play at the same position and volume. Select a chapter and choose **Repeat** to hear it again.

| Recording | What to listen for |
| --- | --- |
| [On board](../../build/release/VicTrains-Clarity/HCMT-Departure.mp3) | The train moves off at 0.8 s. The whine comes in over the hum and a short air release. Select **Final note** for the last few metres. The player also has a slower run in the middle car and a faster run near a gangway. |
| [Station run](../../build/release/VicTrains-Clarity/HCMT-Station.mp3) | Select **Departure** to hear the first pitch change around 14 s. **Final stop** covers the return to the 952.5 Hz tone at about 63.5 s, the stop at 68.5 s and the brief decay. |
| [ATO hold at 80 km/h](../../build/release/VicTrains-Clarity/HCMT-Onboard.mp3) | Listen at 2 and 6 s. The last pickup starts at 10 s and cuts out when the driver takes over around 10.7 s. The player also has 50, 60, 70 and 96 km/h recordings. |

## What changed

The HCMT keeps its 952.5 Hz low-speed pitch. The motor starts with a stronger centre tone, and the low gear sound builds more gradually. The two nearby tones still move apart on departure and converge under braking. Lowering them reduces the flutter where their frequencies nearly coincide. The brake rub and air releases have less high-frequency hiss, and the final note stays audible as the train comes to rest.

The HCMT automatic speed-hold motor has about 4.35 dB more gain. Its pitch and timing stay the same. At a steady target in automatic operation it cycles for two seconds on and two seconds off. Manual driving, a change in speed or a change in target interrupts it.

The [Yard notes](YARD.md) cover the pitch references and vehicle loading improvements. The sounds are synthesised. The new mix follows listening feedback. The measurements below describe the game recordings and do not establish sound levels inside a real HCMT.

## Listening checks

I captured the pack using the Yard Fabric 1.20.1 JAR on Quilt in an isolated Minecraft world. The onboard tests hold the listener at a fixed position relative to a seven-car train. Each pair uses the same scripted speed profile for both packs. The station run uses one sound source at a fixed distance.

| Whine compared with background sound | Yard | Clarity |
| --- | ---: | ---: |
| Front car, moving off, relative to low rumble | -12.1 dB | +4.6 dB |
| Middle car, moving off, relative to low rumble | -14.5 dB | +6.7 dB |
| Gangway, moving off, relative to low rumble | -9.6 dB | +6.6 dB |
| Front car, final approach, relative to hiss | +2.7 dB | +26.7 dB |
| Middle car, final approach, relative to hiss | +0.9 dB | +26.4 dB |
| Gangway, final approach, relative to hiss | +3.2 dB | +26.8 dB |

These are median differences in frequency-band power in the stereo recordings mixed to mono, before MP3 encoding. I used 150 ms windows centred from 0.19 to 1.04 s after movement began and during the last 1.1 s before rest. The bands cover 927 to 978 Hz for the whine, 30 to 649 Hz for low rumble and 2.02 to 7.89 kHz for hiss. A positive value means more power in the whine band. Position, train speed and other sounds in a world affect what reaches the listener.

The narrow motor note during the first two complete ATO pickups measured 3.6 to 4.3 dB higher across the five speeds. The rolling sound in the gaps changed by less than 0.3 dB. The client checked all 19 car assignments and 75 VicTrains sound events. It verified the motor cutout during manual takeover and with changes to the target and actual speed.

## Files and reproducibility

A clean build reproduced the tested ZIP byte for byte. Nine of its 382 entries differ from Yard. They are the label, two HCMT volume tables and six HCMT sounds. All other entries, including the models, textures, PIDs, preparation list and other fleets' sounds, match Yard exactly.

The [source patch](../../build/release/VicTrains-Clarity/VicTrains-Clarity.patch) is relative to the Yard source snapshot. The workspace already contains these changes. [Checksums](../../build/release/VicTrains-Clarity/SHA256.txt) cover the pack, player, MP3s, patch and guide.

Run `python tools/victrains/build_sounds.py` with Python 3.12, NumPy, SoundFile and FFmpeg available. The builder verifies the Overhead base ZIP and writes `resourcepacksforgpt/MTR_VicTrains_RP-Clarity.zip`. Use `--output` for a separate copy. Run `python tools/victrains/test_sounds.py` to check the default ZIP or set `JUNCTIONS_PACK` to the path of a different build. All 14 sound and pack tests passed.
