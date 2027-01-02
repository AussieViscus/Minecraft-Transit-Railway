# Melbourne X'Trapolis 2.0 (200) • set 05

## Put a train into service

1. Use the matching **MTR 4.0.5 for Minecraft 1.20.1** from this branch. Replace the previous MTR JAR with the build for your loader. In multiplayer update the server and each client. Keep the normal loader dependencies. The new driving desk, speed curve, screen placement and coupling logic need the updated code.
2. Put the [Balance folder](../../resourcepacksforgpt/MTR_VicTrains_RP-Balance/) or its ZIP in the instance's `resourcepacks`. Enable one copy. Disable older VicTrains packs. With the ZIP, `pack.mcmeta` should be at its root.
3. In the **Railway Dashboard**, open a train depot and edit an empty siding of **145 blocks** or longer. Search for **XT2** in the vehicle list. Add the cars one by one from **1/6** to **6/6** in the order below. Choose **Done**.
4. Choose **Speed curve → X'Trapolis 2.0 → Apply curve**. Narrow windows label the preset **XT 2.0**. Set **Maximum Train Speed** separately, up to **130 km/h** for the model. Open **Templates**, enter a name and choose **Save template** to reuse both the cars and the settings. Select that template on another siding to apply it. Dispatch a fresh service. See [driving and templates](DRIVING.md#set-a-speed-curve).
5. Lay the usual MTR platform rail. Put the track-facing VR edge two blocks from the track centre at rail node level. Suburban, Regional and Metro Tunnel edges work, as do adjacent asphalt and tunnel paving. Use straight, level track for screen doors.

### Adding individual cars

Each car is a separate entry, as on the HCMT. The labels in the **Available** and **Selected** columns include each car's position out of six.

**8105** Front cab → **8205** Pantograph → **8305** Motor 1 → **8405** Motor 2 → **8505** Pantograph → **8605** Rear cab.

### Two coupled sets

Allow at least **289 blocks** of siding and platform. Repeat the six numbered rows in the **same formation**, or use **Duplicate Cars** on one complete set with room for one more. The inner **8605** and **8105** lose the removable centre fairings. The connector heads meet between them. The two outer cabs keep their yellow and blue covers. Reversing swaps the lights and active driving cab while keeping the covers at the exposed ends. Each unit uses the same set 05 numbers.

This follows the car list. Two independent services parked nose to nose remain separate. To split the train, edit the formation and dispatch again. The model has five through gangways per unit. There is no passenger passage through the coupled cabs.

### Metro Tunnel screens

With the **VR Platform Builder**, choose the finish first. Facing the track, select **XT 2.0 to right** or **XT 2.0 to left** according to the train's direction, then **Use settings**. Each edge uses its own exit node. The builder fits 18 openings per side, or 36 where at least 289 deck columns are available back from the stop. On shared platforms with other door spacings choose **No screens**. An existing wall laid out for HCMTs will block some XT2 doors. See [screen installation](../../examples/VR-Platform-Builder.md#fit-screen-doors-to-the-xtrapolis-20).

### Cab

Use an appropriate driver key and enable manual driving for the service. Right-click the driving seat. Look up to lean forward, then tap **Sneak** to stand. Release Sneak before using it again to leave. Default [driving controls](DRIVING.md) are **↑** and **↓** for power and brake, **←** to toggle doors, **H** for the low horn and **U** for the high horn. Tap for one blast, or hold to sustain.

- The lever pulls back for power and pushes forward to brake. The emergency mushroom on the angled radio panel depresses at MTR's emergency detent. Both follow the active cab and use the existing MTR controls.
- The speedometer needle and digital speed show km/h. The smaller readout shows the signed change in simulated speed per second in m/s². Positive values mean powering up and negative values mean slowing down. The six-car overview shows door release. The additional radio, PA menus, pressure gauges, breakers and stopping-aid artwork are decorative.
- The exterior amber displays follow the route destination. The overhead screens and strips use the current service, stops, route colour and opening side when available. Set the route and platform data in the dashboard. A train out of service falls back to **Not In Service**.

## Formation and dimensions

The [Metro rolling stock manual, §§6.5.7 and 6.6](https://cmsportal.metrotrains.com.au/docnum.aspx?id=A8520#page=11) gives the vehicle types, seating and dimensions. [VICSIG set 8005](https://vicsig.net/index.php?page=suburban&section=rollingstock&set=8005) and the [Victorian Government's 8605 photograph](https://www.vic.gov.au/sites/default/files/2026-05/X%27Trapolis-8605.jpg) identify the selected train.

| Car numbers | Role | Length each | Seats each | Wheelchair spaces each |
| --- | --- | ---: | ---: | ---: |
| 8105 and 8605 | MC • driving motor | 24.935 m | 58 | 6 |
| 8205 and 8505 | TP • trailer with pantograph | 23.620 m | 74 | 4 |
| 8305 and 8405 | M1 / M2 • intermediate motor | 23.620 m | 76 | 0 |

The order is **8105 – 8205 – 8305 – 8405 – 8505 – 8605**. MTR's `_trailer` suffix means an intermediate car in the picker. Both centre cars have powered bogies and traction audio. The six vehicle lengths add to **144.350 blocks**. Metro also lists **144.902 m** measured between outer coupler horns. The game uses the vehicle lengths and a shared mating plane for each connection so two joined faces stay together on curves.

- **416 seat positions** follow Metro's production counts. This includes tip-up seating in flexible bays. The **20 wheelchair positions** share space with folded seats. The rendered seating and the open floor areas do not create 416 separate player mounts.
- Driving motors have a nine-seat folding bank per side in the large accessible area. Pantograph trailers have six per side and a shorter transverse section. Intermediate motors have two full bays of seven 2+2 rows. Bike bays pair a folding bank with a fixed bench. Priority upholstery, the facing directions and short rows are interpretations of the [DTP floor plan, page 6](https://www.vic.gov.au/sites/default/files/2024-03/X%27Trapolis-2.0-Conversation-Summary.PDF#page=6), [virtual tour](https://xtrapolistour2024.dtp.vic.gov.au/), [production interior](https://danielbowen.com/2026/04/25/inside-the-new-xtrapolis-2-0-train/) and [preview photographs](https://railgallery.wongm.com/xt2-sneak-preview-2026/). The [state project page](https://www.vic.gov.au/xtrapolis-modern-trains-modern-melbourne) describes the accessible spaces.
- The body is **2.998 m** wide. From rail level the floor is **1.170 m**, the roof crown **3.700 m** and the highest fixed equipment **4.163 m**. The [specification summary](https://en.wikipedia.org/wiki/X%27Trapolis_2.0) distinguishes the roof from roof equipment. The pantograph height follows the existing VR wiring.
- All 24 axles use the Balance wheel profile and standard MTR rail spacing. On level track the rail contact is at **0.26428 blocks** above the node. The car floor is therefore **1.43428** and the top of the raised contact strips on 8205 and 8505 is about **5.26826**. The strips reach the VR contact wire at its standard height. They stay raised as on the other electrics.
- Three double-leaf passenger doors per side have a 1.80 m opening and 7.62 m pitch. The centres move 0.655 m towards the saloon in each cab car. Door offsets, pivots and fittings are scaled from references. The overhead strip and control details use the pack's existing animation and rendering systems.

Other detail references include the [driver's desk](https://railgallery.wongm.com/xtrapolis-2-mockup/F158_0010.jpg.html), [roof and running gear](https://railgallery.wongm.com/xtrapolis-2-transfer-2024), [bogie detail](https://railgallery.wongm.com/melbourne-suburban-bits/H117_5394.jpg.html), [coupled 8101](https://vicsig.net/photo/28900), [exposed coupler](https://railgallery.wongm.com/xtrapolis-2-transfer-2024/H104_4996.jpg.html) and [Belgrave test footage](https://www.youtube.com/watch?v=fyrAgyZ8JRo).

## Driving curve

The [published summary](https://en.wikipedia.org/wiki/X%27Trapolis_2.0) gives 1.20 m/s² acceleration and 1.15 m/s² service braking. Higher-speed points are estimates. No complete factory tractive-effort or service-brake curve was available. The [siding editor](DRIVING.md#suggested-settings) lets you adjust them.

| Speed | Power | Service brake |
| ---: | ---: | ---: |
| 0 km/h | 1.20 m/s² | 1.15 m/s² |
| 35 km/h | 1.13 m/s² | 1.15 m/s² |
| 80 km/h | 0.54 m/s² | 1.10 m/s² |
| 130 km/h | 0.26 m/s² | 1.02 m/s² |

Integrating MTR's reciprocal-rate interpolation gives about 65.0 seconds and 1,522 blocks from rest to 130 km/h. Full service braking takes about 32.7 seconds and 603 blocks from there. These are estimates for level track in the game. Emergency braking retains the existing MTR protection logic, which can stop the train much more abruptly than the published real-world rate.

## Sound

The new sounds are original 48 kHz mono effects. The videos informed timing, pitch and relative levels. No audio from the recordings is in the pack.

- **Low horn.** The stopped set at [Bentleigh, around 0:40](https://www.youtube.com/watch?v=6JPlhfJ3_JI&t=40s) gives a fundamental near 385 Hz. The sustained section has 25 cycles in 3,115 frames, or 385.23 Hz. A tap sounds for 0.40 s before the decay.
- **High horn.** [Coolaroo, around 0:03](https://www.youtube.com/watch?v=OHfwxMXBAXw&t=3s) has two distinct blasts on approach. The high measured near 721 Hz, with a particularly strong second harmonic. Repeated bogie impacts about 0.90 s apart over a 23.62 m intermediate car suggest roughly 26 m/s. Allowing for approach speed gives about 666 Hz for a stationary source. The sustained section has 45 cycles in 3,240 frames, or 666.67 Hz. A tap sounds for 0.90 s before the decay. This estimate is sensitive to the angle and speed of approach.
- **Traction.** [Craigieburn line induction recording](https://www.youtube.com/watch?v=6gsUX5SY5WM) and [Roxburgh Park departure](https://www.youtube.com/watch?v=l8IGMomuZAk) show a 300 Hz launch tone, then two tones moving apart around 800 Hz. The transition is near 9 km/h in the model. Above about 20 km/h five overlapping speed bands reproduce changes in the inverter harmonics. Regeneration returns through the 800 Hz pair at low speed. Coasting leaves the auxiliaries, quieter gears, wheels and wind.
- **Trailers.** The four motor cars use the 16-layer `victrains_xt2` bank. Both pantograph trailers use the four-layer `victrains_xt2_tp` bank. This keeps traction out of the unpowered cars and avoids duplicating the shared Ogg files. The idle has components near 50, 149 and 248 Hz.
- **Doors.** [North Melbourne](https://www.youtube.com/watch?v=EONc7UnA-KQ) and [interior door sounds](https://www.youtube.com/watch?v=uPDFOPJRJQM) informed the warning near 1.9 kHz, roughly six pulses per second, the sliding motor and end stops. Timings follow the game's open and close animation.

## In-game checks

These checks used isolated Minecraft 1.20.1 clients and scripted player inputs. The integrated server ran the scheduled trips on short, purpose-built tracks. The station names identify the two test stops.

| Check | Result |
| --- | --- |
| Dashboard | The XT2 search showed six individual cars. Selecting them in order, choosing the preset and saving a named template restored the same cars, rates and 130 km/h limit on another siding. Its own number was preserved. The template was disabled at 144 blocks and available at 145. |
| Scheduled six-car service on Quilt | MTR generated the depot path with the saved template. All 18 platform-side screens opened at Jacana and again at Glenroy. The test passenger boarded 8105, travelled to the next stop and stepped off onto the platform. |
| Scheduled coupled service on Fabric | Two copies of the formation ran as a single train. All 36 platform-side screens opened at each stop. The passenger boarded and alighted through the first door of car seven. |
| Platform clearance | Controlled stops covered the 36 doorways of one set on suburban, regional and tunnel edges, both types of paving and a tunnel edge with screens. All 216 boarding and alighting checks passed. A separate check used the builder on both sides of the train and passed all 36 doorways. |
| Interior and cab | A player walked between the two cabs in both directions, crossed all five gangways and used both seats. The driving tests checked power, coasting, service braking, emergency indication, horn taps and held blasts. |
| Couplers and overhead | Close views showed both inner fairings removed, heads together in motion on a 68-block radius bend and covers on the free ends. The raised contact strips and standard wheel treads were also checked against VR wire and MTR rail. |
| Forge 47.4.32 | The packaged mod loaded the six vehicle IDs, the two horn bindings and both audio resources. The scheduled passenger runs used Fabric and Quilt. |

The separate instrumented drive used controlled power and brake commands on level track with the preset applied. The game reached 130 km/h in **65.1 s**. Full service braking back to rest took **32.7 s** over **603.1 m**. These are simulator measurements. A public multiplayer server, other mod combinations and custom wire heights were outside the tests.

## Rebuild

The [source folder](xt2/) contains the profile, mesh and texture generators, cab and passenger layout, resource definitions, and sound synthesis. Work from the repository root with Python 3.10+, Pillow, NumPy, SoundFile and FFmpeg with libvorbis. On another machine fonts and encoder versions can affect the generated assets. Use `--ffmpeg` to supply an executable path.

```powershell
python tools/victrains/build_xt2.py --zip build/release/XT2/MTR_VicTrains_RP-Balance.zip
python tools/victrains/test_xt2.py
python tools/victrains/test_driving.py
python tools/victrains/test_infrastructure.py
```

This regenerates the XT2 assets in the editable Balance folder and writes the complete pack to the requested ZIP. Set `--pack` to work in another copy of Balance. Use `--models-only` or `--sounds-only` for individual passes. The older [Overhead to Balance build](BALANCE.md#rebuild) carries these assets forward. [Build MTR](../../README.md#building) separately for changes to controls, model conditions, the picker, platform builder or simulation.
