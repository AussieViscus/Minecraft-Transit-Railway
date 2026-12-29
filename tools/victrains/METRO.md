# VicTrains · Melbourne suburban fleet

This edition updates Siemens Nexas, Alstom Comeng and **X'Trapolis 100**. It includes the existing HCMT, VLocity and the rest of the HCMT pack. The three updated families keep their nine vehicle IDs. No X'Trapolis 200 assets or definitions were added or changed.

## Install

1. Close the game. Choose **one** Metro build for your loader and Minecraft version. Replace the existing MTR JAR in `mods` and keep the dependencies you already use. The Metro JAR includes the HCMT route editor, VLocity support and the signal render distance work.
2. Use the matching MTR build on a multiplayer server as well. Route text is stored on the server. The new vehicle assets are needed on each client.
3. Copy `MTR_VicTrains_RP-Metro.zip` into `resourcepacks`. Leave it zipped. Enable the entry listing Siemens, Comeng and X'Trapolis 100. Disable the other VicTrains packs so only one edition supplies the shared IDs. Keep MTR's optimised renderer enabled for the OBJ models.
4. Existing formations can use their original IDs. For a new set, order the vehicles **Forwards → Trailer → Backwards**. Repeat the three cars to make six. The two middle cabs go dark.

| Minecraft | Fabric | Forge |
| --- | --- | --- |
| 1.20.4 | `MTR-fabric-4.0.5+1.20.4-metro.jar` | `MTR-forge-4.0.5+1.20.4-metro.jar` |
| 1.20.1 | `MTR-fabric-4.0.5+1.20.1-metro.jar` | `MTR-forge-4.0.5+1.20.1-metro.jar` |

To compare in an existing world, use the same Metro JAR and enable `MTR_VicTrains_RP-HCMT.zip` alone for the earlier models. Switch back to the Metro ZIP for the new ones. Restart after a JAR change. Neither original ZIP is overwritten.

## The three sets

| Fleet | Modelled cars | Seats including tip-ups | Three cars | Six cars |
| --- | --- | --- | --- | --- |
| [Siemens Nexas](https://vicsig.net/index.php?page=suburban&section=rollingstock&set=797) | 798M · 2549T · 797M | 68 / 80 / 68 | 72 blocks | 144.6 blocks |
| [Comeng Alstom](https://vicsig.net/index.php?page=suburban&section=rollingstock&set=609) | 610M · 1155T · 609M | 66 / 78 / 66 | 72 blocks | 146 blocks |
| [Alstom X'Trapolis 100](https://vicsig.net/index.php?page=suburban&section=rollingstock&set=177) | 178M · 1389T · 177M | 68 / 80 / 68 | 71 blocks | 144 blocks |

These are MTR lengths, including the join between two units, before any siding margin. Door centres, car lengths, coupling allowances and bogie pivots retain the baseline layout. The car widths are 2.950, 3.050 and 3.046 blocks respectively. The tread positions match the HCMT on MTR rails. Each family has its own axle spacing, suspension, equipment boxes and roof layout.

All three cabs include a three-dimensional driving seat, pedal area, gauge panel, moving speedometer needle and digital speed readout. Use MTR's existing driving controls. The Siemens handle is on the left. The X'Trapolis has a central driving position and a right-hand controller. Comeng has separate power and brake handles, driven by the positive and negative halves of MTR's control. Emergency braking depresses the red button. The desk animations follow the active cab when the train changes direction.

As on the other custom trains, the chair is modelled within a walkable cab. The instruments and button respond to the simulator's driving state. The individual meshes have no click actions. Crew and communicating doors are modelled, while passenger doors use MTR's opening and boarding mechanics.

## Passenger information

In **Railway Dashboard → Routes**, open a route and enter the complete message in **Secondary PID text (optional)** beside the route number. Examples include `Via City Loop` and `Via Altona`. Save by closing the route editor. Clear the field for a direct service. Older routes work without any change.

The main destination comes from the last scheduled platform on the active route. Both ends share the same clock. A change of service starts the new destination first. A fitting destination holds when the secondary field is empty or repeats it. Longer lines move from right to left in LED columns. Each fleet uses the boards in the locations modelled on the selected cars. No extra electronic signs were added to the saloon side windows.

| Car | Exterior boards | Inside |
| --- | --- | --- |
| Siemens | White text above the windscreen, 4.5 s primary hold | Next stop, current stop, route strip with up to four stops and destination |
| Comeng | Amber text low in the left pane when facing the train, 4 s primary hold | Alstom LCD with highlighted station, route strip with up to seven stops and destination |
| X'Trapolis 100 | Amber capitals over the windscreen, 3.4 s primary hold | Rolling dot matrix for the next stop, current stop and service |

The hold times apply when the message fits. Short secondary lines hold for about 2.8 seconds. The LCD strip uses the actual service's station order and line colour when available. Without the route map the train uses the names in its latest stop update. A stationary train at a red signal should retain the next stop. A stop at the platform or the opening doors changes the saloon message. When out of service these boards default to Metro branding.

The original HCMT keeps its fade and its steady side destinations. VLocity does not gain secondary text. The Metro build selects the three new sign layouts only on models which request them.

## Reference notes

The models follow particular sets, so details can vary on another refurbishment or another car. The materials and meshes are generated locally. The pack contains no photographs, footage or audio from these references.

- I used the [Metro rolling stock manual, sections 6.5.2–6.5.4 and the formation table on page 12](https://cmsportal.metrotrains.com.au/docnum.aspx?id=A8520#page=5) for car types, vehicle capacities and the formation checks. For Siemens I used the [2.95 m published width](https://en.wikipedia.org/wiki/Siemens_Nexas) to fit the side panels, seating and door hardware. The manual lists 2.87 m. The game uses the 2.95-block body and the same rail contact as the other two sets.
- The Siemens body, lamps and doorway colours follow [798M](https://victorianrailphotos.com/photos/train/2606), [797M](https://victorianrailphotos.com/photos/train/4095) and the [side wrap](https://railgallery.wongm.com/melbourne-suburban-bits/H100_1574.jpg.html). The [accessible bay](https://railgallery.wongm.com/melbourne-emu-interiors/H104_2530.jpg.html), [tip-up seats](https://railgallery.wongm.com/melbourne-emu-interiors/F162_3768.jpg.html) and [LCD strip](https://railgallery.wongm.com/melbourne-emu-interiors/H114_8632.jpg.html) informed the saloon.
- The selected Comeng has the Alstom front. The [609M face](https://victorianrailphotos.com/photos/train/2360), [610M mid-scroll](https://victorianrailphotos.com/photos/train/4282), [610M with tail lights](https://victorianrailphotos.com/photos/train/4292) and [mixed fleet photographs](https://www.aunzrailfan.com/comeng.html) informed the sign position, mask and text fit. The [saloon](https://railgallery.wongm.com/melbourne-emu-interiors/F145_9636.jpg.html), [intercom](https://railgallery.wongm.com/melbourne-emu-interiors/F142_2734.jpg.html) and [LCD](https://railgallery.wongm.com/melbourne-emu-interiors/F145_7064.jpg.html) show the fittings used for this version.
- For the 100 I compared [178M](https://victorianrailphotos.com/photos/train/397), [177M](https://victorianrailphotos.com/photos/train/4000) and the [full-height side livery](https://railgallery.wongm.com/metro-trains-melbourne-burnley-group/H117_5944.jpg.html). The interior follows [the accessible compartment](https://railgallery.wongm.com/melbourne-emu-interiors/F129_2374.jpg.html), [the blue fabric and seat arrangement](https://railgallery.wongm.com/melbourne-emu-interiors/F129_2375.jpg.html), [the overhead sign](https://railgallery.wongm.com/melbourne-emu-interiors/F148_5413.jpg.html) and [a walk through the train](https://www.youtube.com/watch?v=WB7TDMb-SUY).
- Desk layouts use [Siemens and Comeng driving desk photographs](https://www.brainscape.com/flashcards/basic-air-and-electricity-bae-emu-15884771/packs/22070389), [the Comeng cab in Figure 2](https://www.vic.gov.au/sites/default/files/2023-10/2011-03-03-End-Of-Track-Overrun-MTM-Carrum-Siding-Copy.pdf#page=12) and the [Metro Academy X'Trapolis simulator](https://www.youtube.com/watch?v=vOHUSJHiA0M&t=217s). The live controls use MTR's notch and speed data. Other switches, labels, maps and monitor graphics are representative.
- A long single `FLINDERS STREET` pass on the 100 takes about 5.1 seconds, including roughly a third of a second clear between passes. This is based on the [arrival at Box Hill](https://www.youtube.com/watch?v=dJoIO4AU_cI&t=68s) and [Glen Waverley service approaching Flinders Street](https://www.youtube.com/watch?v=3Uy4HLP-He4&t=9s). [Siemens at South Yarra](https://www.youtube.com/watch?v=eTiUPItOXbk&t=3s) shows the same name fitting on its front board. I estimated the exact via-message dwell times and scroll rates. The footage did not show a complete two-message cycle on every family.

## Comparison viewer

Open `index.html` in the Metro release folder. Choose a train, then a view from the right-hand menu. **Compare** puts matching views over each other. Drag the divider or focus it and use the arrow keys. Elsewhere, the left and right arrows step through the views and **F** toggles full screen. You can switch trains without losing your place.

The gallery uses unedited Minecraft screenshots from controlled test worlds. The silent videos replay game frames at normal speed. The sample combinations of destinations, via text and stopping patterns were chosen to test the displays. Refer to the timetable for actual services. Fleet numbers repeat on a second unit because these models use fixed vehicle numbers. The points of view were chosen to show individual fittings as well as familiar platform and passenger views.

If the original trains are still visible, check the active resource packs and refresh resources with **F3 + T**. If only the signs or controls are missing, check the MTR JAR and renderer first. If the alternate message is absent, confirm the text was saved on the active route, wait for the main hold to finish and make sure the message differs from the destination.

## What I tested

- Both Minecraft versions passed 252 Gradle tests with no skips. I also loaded classes directly from each of the four release JARs and ran 37 targeted tests on each. These cover the dashboard save and reload, a terminus change at a shared platform, route repetition, blank and duplicate messages, long labels, HCMT and VLocity behaviour, power and brake inputs, and end selection on reversal. These 37 cases are a subset of the full suite.
- All 12 resource tests passed on the packaged ZIP. They check vehicle placement, rider and door clearances, seating counts, wheel contact, control pivots, texture references, face normals and the scope of changes. Rebuilding from the original HCMT pack produced a byte-identical ZIP. The new and previous JARs differ only in the 11 affected Java classes and their nested classes.
- I ran Minecraft development clients in separate flat test worlds with standard MTR rails, the optimised renderer and the release ZIP. I checked 105 views on Fabric 1.20.4, 54 on Fabric 1.20.1 with the platform on the opposite side and 48 on each Forge version. I compared matching views and checked the screens, speed, control positions and door state against the supplied inputs. Separate runs covered six cars, cab reversal, curves and night lighting.
- I checked the encoded 20 fps PID clips for movement, direction and blank frames. All three alternated messages without a blank frame. The long single destination on the 100 cleared for seven frames before starting its next pass. The door clips show actual opening and closing. The instrument clips use a stationary test vehicle with a compressed sequence of speed and control inputs. They demonstrate the moving desk parts. The simulator tests cover acceleration and braking.
- I found no remaining visual fault in the checked views. Other shaders, custom rails, multiplayer combinations and other world layouts may look different. The original and updated clients both logged unrelated warnings for three generic minecart sound files and two cargo block loot tables. Those resources are unchanged.

## Rebuild and verify

The release includes `Metro.patch` for the source changes relative to commit `83407f15ed0b4db064b0e869366bcfbede60902c`. That revision already contains the HCMT generator and its pack. The patch excludes the generated archive and comparison files. The current workspace already has these changes.

In a checkout with the changes, run the following commands from the repository root. Use Python 3.10 or newer with Pillow and NumPy. The release uses Arial for printed lettering, with a DejaVu Sans fallback on machines without Arial.

```text
python -B tools/victrains/build_metro.py
python -B tools/victrains/test_metro.py -v
```

The generator checks the SHA-256 of `resourcepacksforgpt/MTR_VicTrains_RP-HCMT.zip` before it starts. Use `--output` to direct a comparison build to another ZIP. Set `METRO_PACK` to its path to run the pack tests against it.

For this build I ran the Gradle wrapper with Java 21 and used the repository’s Java 17 compilation toolchain. For 1.20.1, change the version argument in the following PowerShell commands.

```powershell
.\gradlew.bat "-PminecraftVersion=1.20.4" fabric:setupFiles forge:setupFiles fabric:remapJar forge:reobfShadowJar
.\gradlew.bat "-PminecraftVersion=1.20.4" fabric:test --tests "*MetroDisplayTest" --tests "*Cab*Test" --tests "*EndConditionTest" --tests "*VLineDisplayStateTest"
```

The release folder also contains `SHA256.txt`. To compare a file against it in PowerShell, run `Get-FileHash .\MTR_VicTrains_RP-Metro.zip` from that folder.
