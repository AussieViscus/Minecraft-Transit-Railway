# Driving the Victorian fleet

Use the matching **MTR 4.0.5 for Minecraft 1.20.1** on the client and server. Choose the JAR for your loader. On each client, enable [VicTrains Balance](../../resourcepacksforgpt/MTR_VicTrains_RP-Balance/) as a folder or ZIP and disable older copies of VicTrains. The Sprinter is unchanged.

For the **[X'Trapolis 2.0 (200)](XT2.md)** use this branch's updated mod. In an empty train siding, search for **XT2** and add **8105 → 8205 → 8305 → 8405 → 8505 → 8605** individually. Allow 145 blocks for one set or 289 for two. A second set in the same formation removes the two facing nose covers. Apply the speed curve below before saving your template.

For [CBTC and Metro passenger displays](CBTC.md), enable **CBTC equipped** on each participating siding and save the template again. The driving display shows **CBTC** during automatic moving-block operation. Taking manual control restores fixed-block protection.

## Sound a horn

Take a driver key that can drive this depot into either driving cab. You can stand at the controls or right-click the driver's chair to sit.

- Tap **H** for low (about **0.4 seconds**) or **U** for high (about **0.9 seconds**). A tap plays the same complete blast as ATO, including the natural fade.
- Hold either key for **0.2 seconds or longer** to control the duration. There is no fixed maximum. The pitch stays steady until you let go, then you hear the valve close and the sound decay.
- Change **Train Horn (Low)** and **Train Horn (High)** under **Options → Controls → Key Binds**. Use the Blocks volume slider for playback. The sound follows the cab and is audible to nearby players.

### How far the sound carries

Both horns sound from the active cab. A tap, an ATO blast and a held note all use the same distance fade for their tone. The **low horn** reaches **256 blocks**, one third of the **high horn** range of **768 blocks**. At 160 blocks, the low horn retains about 38% of its original amplitude and the high about 79%. At 256 blocks the low horn falls silent while the high still has two thirds of its original amplitude. The high horn range is a gameplay choice informed by an [ARTC noise assessment](https://www.artc.com.au/library/IRAS_WP7%20Preliminary%20Environmental%20Assessment%20-%20Full%20Paper.pdf#page=149) describing clear audibility at 500 metres as a typical design goal.

| Balance fleet | Idle and powered motors | Low horn (H) | High horn (U) |
| --- | ---: | ---: | ---: |
| HCMT, Siemens, Comeng, X’Trapolis 100 and 2.0 | 80 blocks | 256 blocks | 768 blocks |
| VLocity | 120 blocks | 256 blocks | 768 blocks |

In **Distance from the cab**, click **Play motor** and switch between **Idle** and **55 km/h**. The preview places one motor at the cab. The powered mix includes the speed-dependent auxiliary hum. At rest the VLocity also runs its unloaded diesel. The stationary level of each fleet is matched to its own powered mix at 55 km/h. The extra idle gain fades out by 12 km/h.

In Minecraft each motor plays from its own car. Wheel noise, wind and brake shoes retain 40 blocks. Door and air cues retain 32 blocks. During a blast, that train’s running sounds dip and recover smoothly. Doors and other trains keep their normal levels.

In multiplayer, update **both the server and the clients**. The server now sends the cab model, position and direction of travel with the horn command. A distant listener can hear a train beyond their view distance. Their own resource pack must include the horn. No additional Minecraft chunks are needed.

### When ATO sounds the horn

| Situation | Tone | Trigger |
| --- | --- | --- |
| Departure, including a restart after a signal stop | Low | About 1.8 s before moving |
| Entering or leaving a Metro Tunnel or City Loop tunnel | High | About 3 s before the front crosses the portal node |
| Running through a platform without a stop | High | About 3 s before the front enters the platform rail |
| Crossing a node with **Horn required** enabled | High | At the node itself, in either direction |

A scheduled departure can use the last part of door closure for the warning. If a train is waiting for a signal, it sounds the low horn once the route is clear and allows time for the warning before moving. Ordinary roofs, underground track and internal joints between tunnel sections do not trigger a horn. A scheduled stop or a blocking signal at or before a portal takes priority. If the train restarts within the approach window, the low departure warning covers that portal. A deliberately flagged node is an independent instruction.

**Manual driving has no automatic warnings.** The driver decides when to sound the horn.

### Mark a crossing

Right-click the train rail node with the brush. Switch **Horn required · Off** to **Horn required · On**. The setting belongs to the node and covers its connected paths. Switch it off with the same brush.

The **VicRail Whistle Post** (`mtr:vr_whistle_post`) is a separate two-block-high marker. Place it beside the track or anywhere else with room above it. Face along the approach when placing it. Removing or moving the post leaves the node setting alone. Craft one with white dye in the two upper corners, an iron ingot in the middle and iron bars below it. The white cross is based on the [Victorian whistle board in TA20 section 9](https://www.artc.com.au/uploads/TA20-Section-9.pdf#page=16).

## Set a speed curve

1. Open the train siding in the dashboard and select **Speed curve** beside its number.
2. Choose a fleet or enter your own figures. The green line shows acceleration and the orange line shows service braking. The graph appears when the window has room.
3. Select **Apply curve**. The check mark on **Speed curve** confirms it is active. The two main sliders now set the rates at rest. Set **Maximum Train Speed** separately.
4. To reuse the setup, open **Templates**, give it a name and choose **Save template**. At another siding, use **Templates → Apply to siding**. The template includes the train and its settings, including all four rows, while retaining the target siding number. Templates live in `config/mtr-siding-templates.json`.
5. Dispatch a fresh train to test a change. An already dispatched train keeps the performance it started with. Saving a change to a single row also updates the siding’s planned journey times.

With MAGIC 1.7.1, the **Maximum Train Speed** slider caps the curve. You can adjust the cap independently or use **No limit** to follow the track and signal limits. MAGIC’s minimum dwell and custom departure times still apply. A faster profile can therefore mean a longer wait at a timed stop.

**Use constant** removes the speed-dependent rows and uses the existing sliders at every speed. **Cancel** or Escape leaves the original settings in place. Old saves and templates without a curve continue to use constant rates.

Speeds are increasing whole numbers from 1 to 1,000 km/h after the fixed 0 km/h row. Use positive rates with up to two decimal places. The initial rates can be 0.40–20 m/s². The other rows allow 0.01–20 m/s². The simulation blends the reciprocal rates smoothly, including the slope at every join, and holds the final rates beyond the last speed. ATO braking, speed-limit anticipation, timetable estimates and manual power and brake notches use the same curve. Emergency braking remains separate.

### Suggested settings

Each entry gives **km/h → acceleration / service braking** in m/s². The presets are editable starting points for gameplay. They do not change the train selected at the siding.

| Fleet | At rest | Point 1 | Point 2 | Point 3 |
| --- | --- | --- | --- | --- |
| HCMT | 1.10 / 1.10 | 35 → 1.10 / 1.10 | 85 → 0.52 / 1.05 | 130 → 0.24 / 0.97 |
| X'Trapolis 100 | 1.20 / 1.00 | 35 → 1.08 / 1.00 | 75 → 0.52 / 0.97 | 115 → 0.25 / 0.91 |
| X'Trapolis 2.0 | 1.20 / 1.15 | 35 → 1.13 / 1.15 | 80 → 0.54 / 1.10 | 130 → 0.26 / 1.02 |
| Siemens Nexas | 1.00 / 0.90 | 40 → 0.94 / 0.90 | 80 → 0.49 / 0.87 | 115 → 0.24 / 0.83 |
| Comeng | 0.80 / 0.85 | 35 → 0.73 / 0.85 | 75 → 0.37 / 0.82 | 115 → 0.16 / 0.77 |
| VLocity | 0.84 / 0.95 | 18 → 0.76 / 0.95 | 130 → 0.19 / 0.93 | 160 → 0.09 / 0.90 |

These are idealised predictions at full power and full service braking on level track. Actual in-game times and distances vary with speed limits, signals, available power, ATO and tick timing. Use these figures for the mod only.

| Fleet | Final speed | Time from rest | Distance from rest | Braking to rest |
| --- | ---: | ---: | ---: | ---: |
| HCMT | 130 km/h | 66.6 s | 1,562 m | 631 m |
| X'Trapolis 100 | 115 km/h | 57.3 s | 1,191 m | 533 m |
| X'Trapolis 2.0 | 130 km/h | 65.0 s | 1,522 m | 603 m |
| Siemens Nexas | 115 km/h | 58.9 s | 1,201 m | 589 m |
| Comeng | 115 km/h | 85.1 s | 1,781 m | 630 m |
| VLocity | 160 km/h | 176.8 s | 5,290 m | 1,063 m |

### How the figures were chosen

- The **VLocity** traction curve fits the level-track elapsed times in [VRIOGS 009.3 revision B, VLocity Acceleration](https://www.scribd.com/document/232660209/VRIOGS-009-3-Train-Dynamics-Rev-B). The reference run reaches 160 km/h in 177 s over about 5,295 m. The fitted model smooths the steps in the source. The [ATSB Ballarat investigation](https://www.atsb.gov.au/investigations/ro-2020-007) gives the dry-rail full-service braking reference of 0.95 m/s².
- For the **HCMT**, the [procurement performance summary](https://danielbowen.com/2015/07/01/next-gen-trains/) gives a minimum acceleration of 1.1 m/s² through 35 km/h and comparable braking. The preset uses that lower bound and estimates service braking at 1.10 m/s².
- VICSIG gives the initial and full-service figures for the [X'Trapolis](https://vicsig.net/suburban/train/XTrapolis) and [Siemens](https://vicsig.net/suburban/train/Siemens). The Siemens uses the reported in-service acceleration limit. The [Comeng specification](https://en.wikipedia.org/wiki/Comeng_%28train%29) distinguishes service braking from emergency braking.
- For the **[X'Trapolis 2.0](XT2.md)** the preset starts at 1.20 m/s² under power and 1.15 m/s² under full service braking. Choose **XT 2.0** on narrow screens.
- For the five electric fleets, higher-speed traction is estimated to fall as power becomes the limiting factor. The small reductions in service braking at speed are tuning choices for all six fleets. A matching set of measured service curves for every fleet was unavailable.

## Board and exit

Build the track-facing row at rail level, two blocks from the track centre. Use **VR Platform Edge • Suburban**, **Regional** or **Metro Tunnel**. **VR Platform • Asphalt** and **VR Platform • Metro Tunnel** paving also work immediately beside the doorway. Paving across a missing edge row cannot open a door across the gap.

Wait for a stop and an open door, then walk across normally. The doorway accounts for the difference between the train floor and platform height and releases the player on the platform side. The Comeng motor and trailer also have standing space up to the backs of the seats in the open bays.

The [VR Platform Builder](../../examples/VR-Platform-Builder.md) can fit screens automatically for a seven-car HCMT or the X'Trapolis 2.0. For the 2.0, face the track from the deck and choose **XT 2.0 to right** or **XT 2.0 to left** to match the train's direction. Other formations can use individually aligned openings. Where different door spacings share a platform, choose **No screens**. Solid glass still blocks a passenger, as does a closed screen door.

## Horn sound design and model configuration

The first ten effects are original Sound-generated air-horn recordings edited for the pack. The two X'Trapolis 2.0 effects use additive synthesis based on the pitches and harmonics heard in service. Each has a single attack and decay and a phase-matched section for sustained playback. No field audio or manufacturer samples are distributed. The following approximate times describe the sounding portion, before the short tail.

| Fleet | Low | High | Character |
| --- | --- | --- | --- |
| HCMT | 0.42 s | 0.90 s | Kockum-style 371 Hz low and clear 668 Hz high |
| X'Trapolis 100 | 0.39 s | 0.92 s | Reedy 370 Hz low, stronger and brighter near 376 Hz on high |
| X'Trapolis 2.0 | 0.40 s | 0.90 s | 385 Hz low with a prominent fifth harmonic and 667 Hz high with a strong second harmonic |
| Siemens Nexas | 0.42 s | 0.87 s | Rounded 370 Hz low and a sharper 662 Hz high |
| Comeng | 0.41 s | 0.89 s | Modern single-tone 368 Hz low and a more prominent 374 Hz high |
| VLocity | 0.40 s | 0.92 s | 369 Hz low and a paired 369 / 660 Hz blast on high |

These timings are gameplay choices for ATO and quick taps. Removing whole cycles from the middle keeps the original attack, pitch and release intact, so the durations vary by a few hundredths of a second. Each audio file includes an additional 0.42 seconds for the sound to fade away. The ATO warning lead times are unchanged.

### Horn references by fleet

- **HCMT and X'Trapolis 100** share a [370 Hz Kockum horn](https://www.youtube.com/watch?v=T585qwJ0_uw&t=379s). The [660 Hz Kockum high](https://www.youtube.com/watch?v=wdrTj_O02Lg&t=1985s) is listed for the HCMT. The references do not establish a separate 660 Hz unit for the 100, so its high setting brings out the upper harmonics.
- **X'Trapolis 2.0** uses a [stationary low at Bentleigh](https://www.youtube.com/watch?v=6JPlhfJ3_JI&t=40s) and the [pair of blasts at Coolaroo](https://www.youtube.com/watch?v=OHfwxMXBAXw&t=3s). See the [measurements and Doppler correction](XT2.md#sound).
- **Comeng and Siemens** use [Zöllner horns](https://www.youtube.com/watch?v=T585qwJ0_uw&t=346s). The [Siemens high](https://www.youtube.com/watch?v=wdrTj_O02Lg&t=4107s) uses the 660 Hz reference. The [Comeng fleet history](https://vicsig.net/suburban/train/Comeng) records the final three-chime replacement in March 2024. Both Comeng settings keep the modern single tone, with more intensity on high.
- **VLocity** units vary. The pack uses a [paired 370 and 660 Hz warning](https://www.youtube.com/watch?v=wdrTj_O02Lg&t=4138s) for high and the lower horn alone for low. This is one interpretation of the available combinations.

Equipment specifications include the [Kockum MKT-75/370](https://www.hupenshop.de/Kockum-Air-Tyfon-MKT-75/370), [Zöllner ZM75/370](https://www.pacatlantic.com/zollner/product/makrofon-zm75370/) and [ZM75/660](https://www.pacatlantic.com/zollner/product/makrofon-zm75-660/). The frequencies in the table describe the edited sounds in the pack. Individual units and operating practices vary.

### Configure another model

In the resource pack creator, edit the cab vehicle's horn fields. The equivalent excerpt for an HCMT driving car in `assets/mtr/mtr_custom_resources.json` is

```json
{
  "hornLowSoundResource": "mtr:victrains_hcmt_horn_low",
  "hornHighSoundResource": "mtr:victrains_hcmt_horn_high",
  "hornLowLoop": "12543:15128",
  "hornHighLoop": "35615:38417"
}
```

1. Point each ID at a sound event in `sounds.json`. Use one non-streaming mono OGG per event with the full attack, steady note and release. Each ID is optional. Leave both empty for a silent model.
2. To enable holding, enter a pair of PCM frame offsets as `start:end`, measured at the file's native sample rate. Start is inclusive and end is exclusive. Match both the waveform and slope, leave an ending after the loop, and make the earlier sustained region match that cycle for short holds. Choose points for that exact file. Missing or unsupported loop settings play a single complete blast.
3. Configure both driving ends. ATO uses the leading car. A manual blast comes from the driver's car. Reload the pack and select the vehicles again when changing fitted equipment on a pre-existing siding so the server receives the new settings. Existing Balance cabs from before the horn fields were added are recognised automatically.

Sustaining a note uses OpenAL Soft loop points on the client. A short timeout prevents stuck horns if a driver disconnects.

## Set individual sound distances

Edit `assets/<namespace>/sounds/<sound base>/sound.cfg` in the resource pack. Add an optional `[AudibleDistance]` section or edit the one that is already there. Values are positive whole numbers of blocks from the source to silence. The game applies a linear fade and honours the volume sliders.

For example, this BVE sound bank uses one motor recording for two slots. The first slot reaches 80 blocks and the second reaches 120. Its door opening sound reaches 48.

```ini
[Motor]
0 = drive.wav
1 = drive.wav
[Door]
Open = dooropn.wav
[AudibleDistance]
0 = 80
1 = 120
dooropn = 48
```

- For BVE4, BVE5 and blended banks, match the number on the left of `[Motor]`. A file name such as `drive.wav`, `drive.ogg` or `drive` sets a default for every use of that sound. A numbered slot takes precedence. File names also work for running noise, compressors, doors and brake cues.
- For legacy speed sounds, place the section in `assets/mtr/sounds/<legacySpeedSoundBaseResource>/sound.cfg`. The zero-based speed index covers acceleration and deceleration at that step. For a single event, use its suffix, such as `acceleration_0a` or `deceleration_0b`. Use `door_open` and `door_close` under the legacy door sound base if it differs.
- Omitted, non-positive and malformed values leave the normal fallback in place. With no matching override, Minecraft uses the selected sample’s original attenuation from `sounds.json`. Packs without this section keep their existing motor settings. All equipped models automatically use 256 blocks for the low horn and 768 for the high horn.
- Reload the pack after editing. Extra vehicle tracking for motors is limited to 512 blocks, including up to 32 blocks of allowance for travel between updates. Larger values still affect tracked trains. Horns use independent cab updates.
