# VicTrains Balance

[Get the complete resource pack](../../build/release/VicTrains-Balance/MTR_VicTrains_RP-Balance.zip) &middot; [Compare the HCMT whine](../../build/release/VicTrains-Balance/index.html#hcmt/async) &middot; [Download the 60 source WAVs](../../build/release/VicTrains-Balance/VicTrains-Balance-Source-WAVs.zip)

## Install

Keep the [Yard mod](YARD.md) for your Minecraft version and loader. Copy `MTR_VicTrains_RP-Balance.zip` to your instance's `resourcepacks` folder and leave it zipped. Select Balance in Minecraft and disable the previous VicTrains pack. To switch back, select [Clarity](CLARITY.md) in its place. The separate WAV archive is for listening only.

## Compare the sounds directly

To hear just the main HCMT tone, open the [Balance Ogg](../../build/release/VicTrains-Balance/Whine/HCMT-async-Balance.ogg), [Clarity Ogg](../../build/release/VicTrains-Balance/Whine/HCMT-async-Clarity.ogg) or [uncompressed source WAV](../../build/release/VicTrains-Balance/Whine/HCMT-async-Source.wav). The full train sound also includes two quieter tones that move with speed.

Open the [offline player](../../build/release/VicTrains-Balance/index.html) in Edge or Chrome. The page includes the recordings and images. The optional links under **About these recordings** open online.

Select **Sound files**, choose a train and press **Repeat**. Press **A** to hear the shipped Balance Ogg, **B** for the previous Clarity Ogg, or **C** for the new 24-bit source WAV. Each plays at its original pitch and the same playback gain. Click the download icon to save the selected file. These individual sounds play alone. In Minecraft, the train blends them as speed and power change.

| Listen for | Where to start |
| --- | --- |
| HCMT whine and motor building together | [Front car](../../build/release/VicTrains-Balance/WAV/HCMT-Front.wav) or the slower [middle car](../../build/release/VicTrains-Balance/WAV/HCMT-Middle.wav). Choose **Power change** in the player to repeat the transition. |
| Shorter braking tone | In the [HCMT station run](../../build/release/VicTrains-Balance/index.html#hcmt/station), select **Final stop**. The fixed tone starts around 65.3 s in Balance and 63.4 s in Clarity. The train stops at 68.5 s. |
| ATO motor above the running sound | [80 km/h](../../build/release/VicTrains-Balance/index.html#ato/80). Listen at 2 and 6 s. The driver takes over around 10.7 s and cuts the last pickup short. Try the other speeds while the clip plays. |
| Each train's traction sound | Compare [Siemens Nexas](../../build/release/VicTrains-Balance/index.html#siemens/async), [X'Trapolis 100](../../build/release/VicTrains-Balance/index.html#xtrap100/rise) and [Comeng](../../build/release/VicTrains-Balance/index.html#comeng/traction_dc). Choose **Station run** to hear the selected train accelerate and brake. |

The [WAV folder](../../build/release/VicTrains-Balance/WAV/) has 12 stereo game recordings. The player includes both packs as lossless FLAC, with the same audio samples as the WAV exports for Balance. All runs use the same gain of 3.5 and brief fades at the clip edges. The original game capture was 16-bit. The 24-bit exports retain the fractional values after volume adjustment.

## What changed

- The HCMT retains the 952.5 Hz whine. Less pitch wobble, gentler saturation and quieter surrounding noise let the main tone come through. Lower motor and gear sounds now build earlier as power comes on. The fixed braking whine fades in below **12 km/h**. The same speed threshold applies to all three braking rates in **On board**.
- Only the HCMT has the automatic motor pulses. The motor is stronger during the two seconds of traction. The next two seconds use the existing coast. Manual driving or a change in speed or target cancels the pulses. All other trains retain their existing automatic driving behaviour.
- The HCMT idle, gear, wheel and airflow Ogg files and both coast tables match Clarity byte for byte. Every VLocity file, train model, texture and display configuration also matches.
- The Siemens and X'Trapolis inverter tones have less pitch variation. The Comeng's DC motor has clearer shaft and brush sounds. The doors retain each fleet's warning pitch and cadence. The 56 revised files use 48 kHz mono Vorbis at quality 10.

## Checks and limits

These are original synthesised effects. The [Yard notes](YARD.md) cover the HCMT references. Pitch and timing are approximations. The following measurements describe this game build.

The comparison uses an isolated Minecraft 1.20.1 Quilt client with the Yard Fabric JAR. The test places the listener at a fixed distance and scripts the same speeds for both packs. **On board** and **ATO hold** use a seven-car HCMT. **Station run** tests one car of each metro fleet. The position of a listener and the sounds of other trains can affect the in-world mix.

| Measured in the HCMT game recordings | Clarity | Balance |
| --- | ---: | ---: |
| Front car, departure whine above low rumble | 4.6 dB | 1.0 dB |
| Middle car, departure whine above low rumble | 6.7 dB | 1.5 dB |
| Gangway, departure whine above low rumble | 6.6 dB | 1.3 dB |
| Front car, final whine above high-frequency noise | 26.7 dB | 29.1 dB |
| Middle car, final whine above high-frequency noise | 26.4 dB | 28.0 dB |
| Gangway, final whine above high-frequency noise | 26.8 dB | 28.6 dB |

These are median power differences from 150 ms windows measured from 0.19 to 1.04 seconds after movement began and during the last 1.1 seconds before rest. The bands cover 927 to 978 Hz for the whine, 30 to 649 Hz for the rumble and 2.02 to 7.89 kHz for the high-frequency noise.

At 50, 60, 70, 80 and 96 km/h the strongest measured ATO motor band rose by 4.7 to 5.7 dB compared with Clarity. Between pulses the low rumble stayed within 0.1 dB of Clarity.

Across the 56 revised sounds the median RMS difference between the decoded Ogg and its own source, divided by the source RMS, fell from 7.58% to 2.07%. This measures how closely each encoded file follows its source. It does not measure how closely a train matches real life.

## Rebuild

From the repository root with Python, NumPy, SoundFile and FFmpeg with libvorbis installed, run the following commands. The pack builder uses the original Overhead ZIP as its base. The optional WAV export checks the regenerated sources against the pack and requires a new output filename.

```powershell
python tools/victrains/build_sounds.py
python tools/victrains/test_sounds.py
python tools/victrains/export_metro_wavs.py VicTrains-Balance-Source-WAVs.zip
```
