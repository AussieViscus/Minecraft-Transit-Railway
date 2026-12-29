# VicTrains • Junctions and fleet sounds

This release of MTR 4.0.5 adds turnout wiring, lowers the two gantries and gives five Victorian train families their own sounds. Open [the offline player](../../build/release/Junctions/index.html) to compare station runs and see the in-game overhead photos. The first photo lets you switch between the old and new gantries from the same viewpoint. [The 15-second stereo clip](../../build/release/Junctions/HCMT-ATO-80.mp3) isolates the seven-car HCMT at 80 km/h, including a switch to manual at about 10.7 seconds.

## Install

Close Minecraft and back up the world. Replace the previous MTR JAR in `mods` with **one** file for your Minecraft version and loader. Keep the existing loader dependencies. Use matching builds on the client and server.

| Minecraft | Fabric | Forge |
| --- | --- | --- |
| 1.20.1 | [Fabric JAR](../../build/release/Junctions/MTR-fabric-4.0.5+1.20.1-junctions.jar) | [Forge JAR](../../build/release/Junctions/MTR-forge-4.0.5+1.20.1-junctions.jar) |
| 1.20.4 | [Fabric JAR](../../build/release/Junctions/MTR-fabric-4.0.5+1.20.4-junctions.jar) | [Forge JAR](../../build/release/Junctions/MTR-forge-4.0.5+1.20.4-junctions.jar) |

Copy [MTR_VicTrains_RP-Junctions.zip](../../build/release/Junctions/MTR_VicTrains_RP-Junctions.zip) to each client’s `resourcepacks` folder. Leave it zipped, enable it and disable earlier VicTrains packs. Keep MTR’s optimised renderer enabled. Use the Blocks volume slider for the train sounds.

The same vehicle IDs, models, gauges, pantograph heights, cabs and passenger displays carry over. The installation leaves third-party overheads in place. Clear them where you want to build new ones. Restore your backup if you go back to an earlier mod after building junctions, as older versions cannot read the extra wire data.

## Wire a turnback or crossover

1. Use two tracks with their rail node centres **six blocks apart**. Leave five intervening blocks. Put a node on both roads at each end of the selection. A shared mast sits on the middle block.
2. In Creative, right-click the air with the **VR Overhead Wiring Tool**. Choose **Two outside masts**, **Shared centre mast** or **Signal gantry**. Left and Right choose which side the second track is on when you face along the line at the first click.
3. Right-click two connected nodes on the **same through track**, with the points between them. The tool follows the running rails and can pick up one diagonal, both legs of a scissors crossover or a return to a terminating road. It follows an unambiguous connecting path up to 144 blocks and 32 rail links.
4. For a siding or branching junction, use **Single mast**, pick the pole side and select the actual branch nodes. Select short sections through ambiguous forks. The tool leaves unrelated sidings alone. Sneak and use the tool in the air to cancel a selection.

For example, with track centres at 0 and 6 and a crossover 40 blocks long, choose the nodes at 0 and 40 along the first track. A shared mast at each end can carry both running wires and the turnout. Outside masts can carry a second arm facing the same way as the first. A powered gantry can gain a third angled hanger, or a fourth for scissors. Those extra contacts are automatic.

**Clearance.** Ordinary runs use 20-block spacing, with shorter spans on bends. Near points, the tool checks the space swept by the cars, moves a foot back, skips a mast, shares a support or bridges a longer gap when necessary. A shared centre mast can change to a gantry if the centre is fouled. Where a third road blocks one side, that leg can move beyond it while the other leg stays put. The tool still wires only the selected pair. If two outside masts cannot fit at a particular point, the tool can share one support there and resume separate masts at the next clear position. A tight reverse curve can use two contact wires beneath one messenger. The tool checks nearby tracks even if there is no rail node beside the proposed mast.

Allow at least eight blocks forward for a level six-block change of road. For a train that crosses over **and comes straight back without reversing**, leave at least ten straight blocks between the two moves. With less room a long car can swing far enough to lose contact even though its body clears the masts. This spacing advice does not apply to a train reversing through one crossover.

Sharper or unusual tracks can still fail. If the tool reports insufficient clearance, select farther beyond the points, split the job at a clear section, or ease the rail curve. It does not move existing masts out of the way. Check for scenery, platforms, other mods’ wires and unusually large trains. The clearance calculation is for VicTrains and does not guarantee clearance for every custom vehicle. A single survey covers up to 2,048 blocks and 512 support positions.

## Manual work and signals

- In Creative, place a complete mast or gantry with one block at its foot. For tracks at 0 and 6, use −3 or 9 for the two outside feet, or 3 for a shared mast. A gantry starts at the left foot and spans 12 blocks to the right.
- Select two powered structures with the tool to join them directly. Mixed types work, including a single mast to a gantry. Sneak on the second selection to disconnect that pair. Manual links are straight, with a limit of 64 blocks between feet and eight neighbours per structure. Use rail nodes for shaped turnout wires.
- Both new gantries have a beam **nine blocks above the feet**, down from eleven. The deck, truss, rails, brackets and signal mounts remain. The contact stays at **5.268263 blocks above the rail-node base**. Existing eleven-block frames keep their original geometry and mounted signals. Remove and replace a frame to shorten it, then remount the signals at their new height.
- Hang a VR head beneath the truss, fit a signal pole first, or mount an upward head on the deck. Provide a rail node below a working signal and configure it as usual. On the shorter powered frame, the upper wire moves aside at hanging signal sockets. Check clearance under long assemblies.
- **VR Regional Signal Gantry** is the manual, unelectrified block. It has the same frame and signal sockets. Automatic placement and the wire connector leave it alone.
- Overheads are visual. Train power, physics, routes, signalling logic and driving modes stay as they were.

## What to listen for

The pack contains 46 running layers and 25 one-shot sounds as mono 48 kHz Ogg Vorbis files. Each family blends its own power, coasting and braking curves. The closing warnings, door actuators, starting air, brake application and stop sounds vary by train. The Sprinter retains its previous sound configuration.

| Family | Character of this recreation | Closing warning in this build |
| --- | --- | --- |
| X’Trapolis 100 | Stepped inverter changes, distinct gear whine | Three long pulses about 1.04 seconds apart |
| Siemens Nexas | Inverter and gear tones, air release at the stop | Short pulses about 0.24 seconds apart |
| Comeng | DC traction growl, gear and brake noise | Alstom-style pulses about 0.25 seconds apart |
| HCMT | Low-speed carrier, changing inverter bands, speed-hold corrections | Short pulses about 0.21 seconds apart |
| VLocity | Six-cylinder diesel idle, turbo, two shifts under load and overrun | Pulses about 0.50 seconds apart |

**Only the HCMT has the speed-hold sound.** It starts with a quiet coast at the current ATO target. With the train on route and traction at zero, it adds motor sound for 2.28–2.80 seconds, then coasts for 3.19–3.78 seconds. The timing varies slightly. A speed or target change, a power or brake command, leaving the route, stopping or taking manual control cancels the cycle. The next steady ATO interval begins with a fresh coast. All seven cars use the same clock. Every other train retains its existing ATO capability.

The player contains in-game OpenAL output from a scripted station cycle with the sound source held near the listener. The four electric runs reach 80 km/h. The VLocity reaches 116 km/h. The player uses one common gain adjustment for comparison. Choose **HCMT → 7-car cruise** for the separate stereo test. It switches to manual at 10.7 seconds. The **Station run** switches to manual 11.1 seconds into the cruise. Choose **Save clip** to export the selected run as an MP3. The individual game sounds and speed curves live inside the ZIP under `assets/mtr/sounds/victrains_*`.

## Reference notes

The new sounds are original synthesised effects. No audio from a video or another mod was copied into the new profiles. The recordings guided the pitch, rhythm, timbre and transitions. Expect some differences between the recreation and a particular unit, line, microphone position or Comeng refurbishment. Shift points and gain curves are game tuning estimates.

- [Fleet sound comparison](https://www.youtube.com/watch?v=_7HzMHX3xVE) and [four electric door warnings](https://www.youtube.com/watch?v=mOwDFc2sRnU) provided side-by-side arrival, departure and door references. The [VLocity door recording](https://www.youtube.com/watch?v=peitVaIkkmo) provided the separate regional warning.
- [X’Trapolis traction](https://www.youtube.com/watch?v=_3UQfErJRSI), [Siemens at Laverton](https://www.youtube.com/watch?v=Ohy0Q5lERd8) and [a Comeng ride](https://www.youtube.com/watch?v=HckznJDR9SU) helped distinguish the running sounds.
- [HCMT at Springvale](https://www.youtube.com/watch?v=S0oRXZQuDpU&t=66s) and [HCMT traction pickup](https://www.youtube.com/watch?v=m4CzRK4QvR4) informed the departure and inverter layers. The [Malvern–Footscray ride from 19 min 20 s](https://www.youtube.com/watch?v=DaGF2z5fuAk&t=1160s) contains repeated short tones around 665–690 Hz over continuous running noise. I also compared the [West Footscray–Westall ride](https://www.youtube.com/watch?v=m0ppTCZfrpQ). The cab mode is not visible. The specified 2–3 second pickup and 3–4 second coast pattern and the ATO-only condition follow the requested behaviour. [Victoria’s high-capacity signalling overview](https://bigbuild.vic.gov.au/library/metro-tunnel/high-capacity-signalling) gives the operating context.
- The [VLocity departure](https://www.youtube.com/watch?v=Jmgsu7RluTI), [ride recording](https://www.youtube.com/watch?v=GZAKPZff7kw) and [Cummins description](https://www.cummins.com/en-na/news/2024/07/12/full-velocity) informed the diesel layers.
- [Victorian stanchion drawings](https://raildocs.wongm.com/overhead-stanchions/), [Melbourne overhead equipment](https://railgallery.wongm.com/overhead-line-electrification/), [twin cantilevers](https://railgallery.wongm.com/overhead-line-electrification/F140_3538.jpg.html) and [portal suspension](https://railgallery.wongm.com/overhead-line-electrification/E117_7011.jpg.html) informed the models. [Transport for NSW turnout geometry](https://standards.transport.nsw.gov.au/_entity/annotation/357a9b05-b5f6-ee11-a1fe-002248100552#page=28) was a separate reference for wire routing. Dimensions and clearances here apply to this Minecraft pack.

## Test coverage

Both Minecraft versions passed 303 Java tests each, and 88 checks ran directly against each of the four release JARs. All 95 pack and model tests passed, including 18 run separately in Blender.

Each of the four Minecraft clients built 204 crossover layouts and 99 more layouts with consecutive crossovers or a third track. I checked the saved block data for the wire paths, six gantries spanning different widths and a regional signal mount. All four recordings put the HCMT pickup between 673 and 686 Hz at 80 km/h.

The placement tests include straight and curved lines, single and scissors crossovers, a terminating road, a third track entering from either side, and transitions to existing supports. The checks compare forward and reverse surveys. Geometry tests use the train models’ bogie spacing and carbon strip positions. All 3,888 double moves tested with 10, 11, 12 or 16 straight blocks between the moves kept contact in both directions. Some shorter gaps lost contact. Other rolling stock and unusual track layouts may have different clearance requirements.

For the driving comparison I ran the same six consists on the previous and new builds. Each followed 80, 55 and 100 km/h limits over 105 simulated seconds, with a manual takeover and return to ATO. The comparison checks position, speed, speed target, power, stopping point and driving mode every 50 milliseconds. All 12,600 samples per build matched the previous release. In each run the HCMT produced 14 motor pickups. The X’Trapolis 100, Siemens Nexas, Comeng, VLocity and Sprinter produced zero.

The separate in-game audio check records all five sound sets and tests the HCMT when the driver takes over, actual speed changes or only the target changes. In the seven-car preview the 660–690 Hz tone rose by about 12 dB during the first pickup. The sound below 400 Hz stayed within 1 dB of the coast level.

I tested local worlds with integrated servers. Realms was unavailable to the offline clients. Minecraft logged existing MTR warnings about minecart sounds and errors reading the cargo loader and unloader loot tables. The five new profiles use their own sound events.

## Rebuilding and verification

The optional [source patch](../../build/release/Junctions/Junctions.patch) is relative to the Regional Gantry source snapshot `07230a1c9deb`. From the repository root, `python tools/victrains/build_sounds.py` builds the new ZIP from the preserved Overhead edition using NumPy, SoundFile and FFmpeg with libvorbis. Use `--ffmpeg` for a specific executable. Run `python tools/victrains/test_sounds.py -v` to check the finished ZIP. The mod tests include `OverheadJunctionTest`, `TractionMixTest` and `HcmtSpeedHoldTest`. See [file checksums](../../build/release/Junctions/SHA256.txt) for the release hashes.
