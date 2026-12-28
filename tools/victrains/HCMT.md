# VicTrains HCMT · Metro Tunnel edition

This edition models a regular blue and silver seven-car HCMT, set 001. The vehicle IDs are unchanged. The base pack `MTR_VicTrains_RP.zip` stays separate so you can switch back to it.

## Installation

1. Close Minecraft. Replace the current MTR JAR in `mods` with **one** of the four HCMT JARs for your Minecraft version and loader. Keep the other dependencies you already use. These builds include the previous signal render distance changes.
2. For multiplayer, update the server's MTR JAR too. The server stores the route field and tells clients which service is active. Each client needs the new mod and pack to see the full behaviour.
3. Put `MTR_VicTrains_RP-HCMT.zip` directly into `resourcepacks`. Leave the ZIP intact. Enable **HCMT • Metro Tunnel edition** in place of the old VicTrains pack. Only enable one VicTrains edition at a time. Restart after switching builds.
4. Use the existing HCMT or select cars **9001 • 9101 • 9201 • 9301 • 9701 • 9801 • 9901** in that order. The seven cars occupy 160.196 blocks before any siding margin.

## Route signs

In **Railway Dashboard → Routes**, edit a route. By **Route Number**, enter the complete second line in **Secondary PID text (optional)**, for example `Via Metro Tunnel`. Close the editor to save. To disable it, clear the field. The setting belongs to each route, so you can use `Via Town Hall` on a different leg.

* The first page shows the station at the last scheduled platform on the active route. This also applies when someone has typed an interim destination override. Both end displays share a clock on the client.
* A through service keeps the incoming destination on approach to a shared stop. Once that leg ends and the next begins there, the signs change to the new terminus first. A repeating schedule works at the wraparound too.
* Side LEDs and the interior side destination screens hold that same terminus while the cab changes. The separate next-station boards continue to show next-station information. Off route, the HCMT destination signs show `Not in service`.
* An empty or identical secondary line leaves the destination steady. The field accepts a single line up to 256 characters. Short messages are easier to read because MTR fits the line to the panel. VLocity and all other non-participating models retain their existing display logic. Old routes need no conversion.

Both pages use the existing warm amber MTR lettering. I estimated a five-second hold, 0.85-second fade down, 1.3 seconds dark and a 0.85-second rise from the [rear display at Footscray](https://www.youtube.com/watch?v=30Ovm82h4Tw&t=47s). One complete cycle takes 16 seconds. Camera exposure affects the visible fade, so these are approximate timings. [Metro Tunnel trial photographs](https://wongm.com/2025/07/sunbury-pakenham-cranbourne-metro-tunnel-test-trains-june-2025/) also show the short via messages.

## Matching the train

The [Metro rolling stock manual, section 6.5.5, page 9](https://cmsportal.metrotrains.com.au/docnum.aspx?id=A8520) gives the vehicle lengths and seat counts. [Vicsig](https://vicsig.net/suburban/train/HCMT) and [Rail Tram](https://www.railtram.com.au/high-capacity-metro-train-hcmt) give useful checks on the formation. The original car lengths and 3.04 m width already matched the reference dimensions. One block represents one metre.

| Cars | Type | Length per car | Modelled seats per car |
| --- | --- | ---: | ---: |
| 9001 and 9901 | Tc cab trailer | 24.648 m | 62 |
| 9101 and 9801 | DMp motor | 22.180 m | 70 |
| 9201 and 9701 | Mp1 and Mp2 motors | 22.180 m | 80 |
| 9301 | DT trailer | 22.180 m | 78 |
| Seven cars | Complete set | 160.196 m | 502 |

The count includes tip-up seats shown folded. It describes the visible model. MTR controls passenger boarding and capacity.

* **Cabs.** The old front had a flatter windscreen, broad straight edges and a shallow bottom cover. Both ends now have a curved, raked shell, a recessed screen, a tapered yellow panel, a separate lower fairing, swept lamp strips, a tinted windscreen, a blind, a linked wiper and reshaped crew windows. The desk, side consoles and controls were checked against [Metro's driver simulator](https://www.metrotrains.com.au/drivers-getting-up-to-speed-for-new-trains/). The speed display and native driving controls remain live.
* **Bodywork.** [Exterior, vestibule and interior photographs](https://www.aunzrailfan.com/hcmt.html) informed the blue facets at the cab and gangway ends, brushed steel sections, yellow door outlines, glazing, push buttons and markings. Both leaves and glass move together when doors open. The body, controls, floor, passenger areas and bogies move up together by 0.25878 blocks to meet MTR's default 3D railhead. Every bogie vertex retains its original lateral and longitudinal coordinates, including the wheel spacing.
* **Passenger areas.** The [walk-through of a complete set](https://www.youtube.com/watch?v=1JhaaiqtuFo&t=39s), [saloon photographs](https://railgallery.wongm.com/melbourne-emu-interiors/page/10/) and [Victorian Government accessibility notes](https://www.vic.gov.au/high-capacity-metro-trains-project) informed the staggered seat pairs, end benches, blue and orange upholstery, wheelchair areas in the first two cars at each end, central flexible areas, hand straps, poles, lighting, ramp cabinets and passenger help points. The small printed diagrams are simplified for the texture scale.
* **Roof and underframe.** Equipment now differs by car. The [cab roof](https://railgallery.wongm.com/melbourne-suburban-bits/F143_9754.jpg.html), [air-conditioning units](https://railgallery.wongm.com/melbourne-suburban-bits/F143_9748.jpg.html) and [pantograph](https://railgallery.wongm.com/melbourne-suburban-bits/F143_9747.jpg.html) informed the fans, grilles, antenna guards and electrical equipment. The original wire contact heights are preserved.

Cab contours, individual offsets, colours, upholstery and equipment details are reconstructed from public views. Exact factory surfaces and materials were unavailable. Photographs and third-party video are reference material only. The pack retains its original credits and terms.

## Rebuilding the HCMT pack

From the repository root, use Python 3.12 with NumPy and Pillow. The release used Python 3.12.14, NumPy 2.3.5, Pillow 13 and the Windows Arial fonts. The generator also accepts DejaVu Sans, which changes the raster lettering and ZIP digest. It needs only the original VicTrains ZIP. Blender is unnecessary for the HCMT build.

```text
python -B tools/victrains/build_hcmt.py
python -B tools/victrains/test_hcmt.py -v
python -B tools/victrains/validate_pack.py --pack resourcepacksforgpt/MTR_VicTrains_RP-HCMT.zip
```

Use `--preview` to write a model tree under `build/hcmt/pack`, or `--source` and `--output` for alternative paths. Set the `HCMT_PACK` environment variable when testing a custom output. The nine HCMT tests check archive integrity, unchanged assets outside the HCMT folder, measured wheel coordinates, rail contact, normals and UVs, glazing, doorway direction, equipment and pantographs, seat counts from the exported mesh, driver visibility and display capabilities.

The simulation core is vendored in `libs`. Its changes are recorded in `libs/core-patch/core.patch`. To reproduce the JAR from the pinned sources, use Git and `python libs/core-patch/rebuild.py <path-to-JDK-8-javac>`. For the mod itself, run Gradle with JDK 21 and either target version. The build uses the existing version-specific mapping and setup tasks.

```text
gradlew.bat "-PminecraftVersion=1.20.1" fabric:setupFiles forge:setupFiles fabric:remapJar forge:reobfShadowJar
gradlew.bat "-PminecraftVersion=1.20.4" fabric:setupFiles forge:setupFiles fabric:remapJar forge:reobfShadowJar
gradlew.bat "-PminecraftVersion=1.20.4" fabric:test --tests "org.mtr.core.data.CabRouteTest" --tests "org.mtr.mod.data.CabDisplayStateTest"
```

`secondaryText` is optional on a route. Vehicle snapshots carry the active service ID, terminal station name and secondary message separately from legacy destination fields. The cab panel alone opts into `ALTERNATE_ROUTE_TEXT`. Side destination screens opt into `ROUTE_TERMINUS`. Both options extend `DESTINATION`. Existing definitions without these options keep their old semantics. A legacy snapshot lacking the new data produces a steady destination when available. The client dims the colour of opaque glyphs so the optimised renderer cannot reveal objects behind the train during a fade.
