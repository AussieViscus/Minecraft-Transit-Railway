# VicTrains Balance

## Install

Copy the [MTR_VicTrains_RP-Balance folder](../../resourcepacksforgpt/MTR_VicTrains_RP-Balance/) into your instance's `resourcepacks` folder. Check that `pack.mcmeta` sits directly inside the copied folder. Select Balance in Minecraft and disable the previous VicTrains pack. The current pack includes the [X'Trapolis 2.0 (200)](XT2.md) and needs the matching mod build on the client and server for the new cab, door, display and coupler logic.

Use the [driving guide](DRIVING.md) for **H** and **U**, automatic horn timing, siding speed curves and platform alignment. Install the matching mod on the client and server for distant cab horns.

### Audible distance

Idle and powered motors fade to silence at **80 blocks** for all five Metro fleets and **120 blocks** for VLocity. The low horn reaches **256 blocks** from the active cab and the high horn reaches **768 blocks**. [Edit individual motor slots in sound.cfg](DRIVING.md#set-individual-sound-distances) to change the ranges.

## Driving position

Use the [matching mod build](../../CHANGELOG.md#building-the-mod) so the chair, click target and driver's view line up. The driver's chair sits 0.05 blocks higher and 0.08–0.12 blocks closer to the desk at both ends of the HCMT, Siemens Nexas, Comeng, X'Trapolis 100 and VLocity. The lower edge of the HCMT sunblind is 0.25 blocks higher.

Right-click the driver's chair to sit. Look up to lean forward for a closer signal, then tap **Left Shift** to stand.

## Compare the sounds directly

Play the [main HCMT tone](../../resourcepacksforgpt/MTR_VicTrains_RP-Balance/assets/mtr/sounds/victrains_hcmt/async.ogg) in isolation or listen in game for the two quieter tones that move with speed. Compare the [Siemens Nexas](../../resourcepacksforgpt/MTR_VicTrains_RP-Balance/assets/mtr/sounds/victrains_siemens/async.ogg), [X'Trapolis 100](../../resourcepacksforgpt/MTR_VicTrains_RP-Balance/assets/mtr/sounds/victrains_xtrap100/rise.ogg) and [Comeng](../../resourcepacksforgpt/MTR_VicTrains_RP-Balance/assets/mtr/sounds/victrains_comeng/traction_dc.ogg) traction sounds. To compare the previous mix, enable [Clarity](CLARITY.md) in place of Balance.

## What changed

- The HCMT retains the 952.5 Hz whine. Less pitch wobble, gentler saturation and quieter surrounding noise let the main tone come through. Lower motor and gear sounds now build earlier as power comes on. The fixed braking whine fades in below **12 km/h**. The same speed threshold applies to all three braking rates in **On board**.
- Only the HCMT has the automatic motor pulses. Use the brush to turn on **CBTC Enabled** for the [track section](../../CHANGELOG.md#train-operation). At steady speed under ATO, two seconds of traction alternate with two seconds of coast. Leaving CBTC, taking manual control or changing speed or target cancels the pulses.
- Each fleet’s stationary idle matches the loudness of its powered motor mix at 55 km/h. The added idle gain fades out by 12 km/h. The VLocity idle includes both the auxiliary and unloaded diesel layers. The HCMT retains its existing power and brake curves to keep its low-speed whine clear.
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

To package the current folder directly, select its contents including `pack.mcmeta` and `assets` and ZIP them at the root of the archive. Run `python tools/victrains/test_driving.py` to check both Comeng floors, all cab assignments, the finished audio and the horn rebuild. This check needs NumPy and SoundFile. The twelve horn events use the finished Vorbis files in Balance. See the [X'Trapolis 2.0 builder](XT2.md#rebuild) for regenerating that fleet's models and sounds.

When starting from Overhead, the builder also brings across the later Balance cab models, glazing and Comeng walkways. It sorts the preload list by the final texture sizes. To test archives outside `resourcepacksforgpt`, set `JUNCTIONS_BASE` to the Overhead ZIP and `JUNCTIONS_PACK` to the Balance ZIP before running `test_sounds.py`. The original Overhead ZIP is available in Git revision `632c5a24` at `resourcepacksforgpt/MTR_VicTrains_RP-Overhead.zip`.

[Build the Overhead ZIP](README.md#resource-pack-sources) before rebuilding the audio. From the repository root with Python, NumPy, SoundFile and FFmpeg with libvorbis installed, run the following commands. The builder writes `resourcepacksforgpt/MTR_VicTrains_RP-Balance.zip` separately from the unpacked folder. The optional export checks the 60 regenerated WAV sources against the ZIP and requires a new output filename.

```powershell
python tools/victrains/build_sounds.py
python tools/victrains/test_sounds.py
python tools/victrains/export_metro_wavs.py VicTrains-Balance-Source-WAVs.zip
```

For an optional local copy of SoundFile and imageio-ffmpeg in `tools/victrains/.local`, add that directory to `PYTHONPATH` for the session. Use `python -c "import imageio_ffmpeg as ff; print(ff.get_ffmpeg_exe())"` to find the executable and pass its path to `build_sounds.py --ffmpeg`. Git ignores the local tool directory.
