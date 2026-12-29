# VicTrains Yard

[Compare yard performance and in-game models](../../build/release/VicTrains-Yard/yard.html) &middot; [Listen to both HCMT versions](../../build/release/VicTrains-Yard/index.html)

## Install

1. Close Minecraft. Keep the previous mod and pack for comparison.
2. Replace the MTR JAR in the instance's `mods` folder with **one** matching file. On Quilt 0.29.1 with Minecraft 1.20.1, choose **Fabric 1.20.1**. Keep the other loader dependencies.

   | Minecraft | Fabric | Forge |
   | --- | --- | --- |
   | 1.20.1 | [Fabric 1.20.1](../../build/release/VicTrains-Yard/MTR-fabric-4.0.5+1.20.1-yard.jar) | [Forge 1.20.1](../../build/release/VicTrains-Yard/MTR-forge-4.0.5+1.20.1-yard.jar) |
   | 1.20.4 | [Fabric 1.20.4](../../build/release/VicTrains-Yard/MTR-fabric-4.0.5+1.20.4-yard.jar) | [Forge 1.20.4](../../build/release/VicTrains-Yard/MTR-forge-4.0.5+1.20.4-yard.jar) |

3. Put [MTR_VicTrains_RP-Yard.zip](../../build/release/VicTrains-Yard/MTR_VicTrains_RP-Yard.zip) in `resourcepacks`. Leave it zipped. Enable it and disable earlier VicTrains packs.
4. After the pack loads, look for `Prepared 19 vehicles` in the client log. To return to Junctions 2, close Minecraft, restore its matching JAR and enable its resource pack on its own. The listening player compares both releases without changing the installation.

Yard keeps the Junctions 2 wiring, gantries, signals, PIDs, cab controls, route settings and train dimensions. The changes are client-side and add no block IDs or world data. No changes to existing tracks, signals or train configurations are required. Each player who wants the faster loading needs both the mod and pack on their client. To use just the new sounds with Junctions 2, enable the Yard pack instead of the previous pack. The preparation list only takes effect with the updated mod.

## Hearing the HCMT

Keep both HTML files in the same folder to switch between the performance and audio pages. The [offline player](../../build/release/VicTrains-Yard/index.html) switches between **A** (Yard) and **B** (Junctions 2) at the same playback position. Click a section to start there. Use **Repeat** to listen to a transition or **MP3** to save the selected take. The linked references open on the web.

| Recording | What to listen for |
| --- | --- |
| [Station run](../../build/release/VicTrains-Yard/HCMT-Station.mp3) | Departure begins at 8.2 s. Listen for the first pitch change around 14 s. Braking starts at 46.9 s and the final whine continues almost to the stop at 68.5 s. |
| [Seven-car cruise at 80 km/h](../../build/release/VicTrains-Yard/HCMT-Onboard.mp3) | The motor picks up from 2 to 4 s, 6 to 8 s and again from 10 s until the driver takes over at about 10.7 s. The wheels and ventilation continue. |
| Seven-car cruise in the player | Choose 50, 60, 70, 80 or 96 km/h. Each speed has separate in-game recordings for both releases. All twelve takes use the same playback gain. Select **First pickup** to see the motor pitch estimated from each recording. |

The low-speed whine stays close to 952.5 Hz. Two quieter tones move apart as speed rises and come back together under braking. The transition into higher-speed traction and the braking transition have different shapes. The final tone fades with the stop. The [Malvern departure](https://www.youtube.com/shorts/J84KNihegW8), [platform and inductor recording](https://www.youtube.com/watch?v=iCAeQ8Soc5Q) and [Springvale arrival and departure](https://www.youtube.com/watch?v=S0oRXZQuDpU&t=32s) informed those changes. Within the 900 to 1,000 Hz band, the strongest note was about 954 Hz at 4 to 8 seconds in the Malvern clip and about 953 Hz at 7 to 12 seconds in the second clip. The platform recordings guided the timing and strength of the whine to reduce the effect of any slowdown in the second clip.

The cruise tone drops into a lower range around 64 km/h. At 80 km/h the two full pickups in the onboard recording centre around 535 Hz, compared with 680 Hz in Junctions 2. The tone rises slightly on engagement and settles as the train holds speed. The [onboard run between Hughesdale and Oakleigh](https://www.youtube.com/watch?v=m0ppTCZfrpQ&t=2185s), [repeated motor pickups](https://www.youtube.com/watch?v=DaGF2z5fuAk&t=1150s) and [station distances](https://vicsig.net/infrastructure/line/pakenham) helped estimate the pitch. In short sections around 36 min 39 s in the first onboard recording, the motor note stayed near 545 Hz. The second recording has higher notes around 680 to 690 Hz. Passenger footage cannot confirm the control mode or the exact speed. The timing follows the requested two seconds on and two seconds off. The new traction layers were synthesised from scratch. The pack contains no audio from those videos.

Only the HCMT plays the extra motor pulse. It requires automatic operation, a steady speed at the current target and neutral power. Manual driving, a change of target, acceleration or braking interrupts it. The other trains retain their ATO behaviour. The station preview follows a controlled speed profile at a fixed listening distance. The cruise recordings use the in-game seven-car consist with the listener inside. Carriage position and nearby trains can change what you hear in your world.

## Train loading

The pack supplies a list of 19 car designs and 88 textures covering the HCMT, X'Trapolis 100, Comeng, Siemens Nexas and VLocity. Minecraft decodes textures while the mod reads the next car's OBJ files. The render thread batches uploads and reuses fixed geometry when doors open or close. Door panels, cab controls and live displays keep their own behaviour. A second set of the same train can reuse the uploaded meshes. Once per render pass, the game checks whether a shader is drawing shadows. This keeps sound playback out of shadow passes and avoids repeating the check for each car.

Some graphics drivers delay work until a model is first drawn. The client prepares those buffers during loading when possible. With a shader pack or after an in-world reload, it can work through small batches during ordinary world rendering. Models remain available until resource reload, including when a train is out of view for over a minute. The mod also reuses identical Victorian signal model conditions during each resource load to reduce memory pressure.

Graphics memory for these trains stays in use even outside a yard. The 88 original textures contain about 698 MiB of uncompressed RGBA pixels. That figure describes the complete set of images. The actual change in memory use depends on what was already loaded and on the graphics driver. The game would also load these images on a visit to a full yard with the old pack. To disable pack-requested preparation, add `-Dmtr.disableVehiclePreload=true` to the instance's Java arguments and restart. Remove the argument to restore it. Existing MTR preload settings are still honoured. Older packs without a preparation list continue to work.

## Measured results

| Test | All ready before | All ready now | Longest frame before | Longest frame now | Frames over 50 ms before / now |
| --- | ---: | ---: | ---: | ---: | ---: |
| Mixed yard | 12.56 s | 103 ms | 388.7 ms | 66.9 ms | 69 / 1 |
| Two HCMTs | 4.80 s | 75 ms | 209.9 ms | 48.4 ms | 23 / 0 |
| Return visit | 11.75 s | 56 ms | 115.2 ms | 19.1 ms | 58 / 0 |
| Ten trains | 12.96 s | 92 ms | 396.4 ms | 63.1 ms | 77 / 1 |

These runs use an isolated flat Minecraft world with the trains entering view together after the terrain loads. The tracks are six blocks apart. The HCMT has seven cars and each of the other four sets has three. The two-HCMT test uses the same seven designs twice. Times measure when a game tick first confirmed every distinct car model was available. A loading interval includes ordinary rendered frames. The longest individual frame describes the visible hitch. Frame counts cover the entry period through half a second after all models became ready. The comparison page also plots frame times for the first three seconds of each run.

The comparison used Minecraft 1.20.1 on Quilt 0.29.1 with Sodium, ImmediatelyFast and MAGIC on an RTX 4080 in a 1,200 by 680 window. The first three rows used a 12-chunk view distance, a 160 FPS cap and a 4 GB Java heap. The return pass follows 63.5 seconds out of view. The numbers describe this test world and hardware. World generation, shader packs, large draw distances and server updates can add costs.

The mixed yard was tested on three separate launches per build. The table uses the first run. Across all three, Junctions 2 took 12.55 s to 13.25 s to show all the models and Yard took 82 ms to 103 ms. The median load time fell from 12.56 s to 86 ms. Taking the longest frame from each launch, the median fell from 397.4 ms to 47.7 ms.

In the first three seconds of the mixed yard test, 17 frames exceeded 50 ms before the change and 1 did afterwards. The previous client parsed 118 OBJ files and started 185 shader reloads during entry. The updated client recorded zero for both during entry. Loading VLocity textures took 351.1 ms of the original 388.7 ms worst frame. The new client logged 2.17 s of work preparing models and requesting textures during resource loading. The full launch also includes other Minecraft and mod loading work.

The ten-train test used two sets from each fleet with 38 cars in total, a 32-chunk view distance, a 12 GB Java heap and the frame rate set to 260. During the first three seconds, the number of frames above 50 ms changed from 19 to 1.

## Verification

- Minecraft tests covered both loaders and game versions, opening and closing doors, leaving and re-entering view, resource reload, switching the pack off and back on twice, an older pack and the preload opt-out. The performance comparison used the packaged Fabric builds on Quilt.
- The 181 OBJ, material, Blockbench and PNG files match Junctions 2 byte for byte. The comparison page includes four yard views and a cab, passenger compartment and open doorway for each fleet. The scrolling and fading PIDs run live. Their animation and cloud movement can differ between captures.
- The Victorian signal comparison covered 84,480 block states across 41 types. The vertex positions, face directions, colour indices and sprite identifiers produced the same combined checksum across 30,103,392 quads on both releases.
- In a separate ten-train test, the renderer previously checked for shadows 39 times per pass with all 38 cars visible. The final build checked once per pass across 1,220 frames with all trains in view.
- The client checked all 75 VicTrains sound events and all 19 car registrations. The seven-car HCMT test checked each pickup and manual takeover at all five speeds. Further checks covered braking and changes of target and actual speed.
- All 317 Java tests passed for each Minecraft version. An additional run of 104 packaged checks passed against each of the four release JARs. All 101 resource and geometry tests passed. Blender ran 18 of them.

## Build and checks

The [source patch](../../build/release/VicTrains-Yard/VicTrains-Yard.patch) is relative to the Junctions 2 workspace snapshot. The source tree already contains the changes. [SHA256.txt](../../build/release/VicTrains-Yard/SHA256.txt) lists checksums for the release files.

Run `tools/victrains/build_sounds.py` with Python 3.12, NumPy, SoundFile and FFmpeg. It verifies the Overhead base ZIP before writing the complete pack. To make a separate copy, pass `--output` with a new ZIP path. The sound tests read the built ZIP, check every encoded layer and verify the BVE tables, transitions and preparation list.
