# Victorian trains resource pack

See the [branch changelog](../../CHANGELOG.md) for the combined features and [how to build MTR](../../CHANGELOG.md#building-the-mod). The guides below describe individual milestones.

[**X'Trapolis 2.0 (200)**](XT2.md) covers the six-car formation, nose covers when coupled, driver controls, seating, measurements, field references and rebuild instructions.

[**VicTrains driving**](DRIVING.md) covers manual and automatic horns, editable speed curves, saved train templates and the six Balance fleets at VR platforms.

[**VicTrains Infrastructure**](INFRASTRUCTURE.md) adds VR platform edges and paving, automatic escalator landings, rail-following bridge and tunnel construction, and face-mounted signals.

Use **[VicTrains Balance](BALANCE.md)** for the updated HCMT, Siemens Nexas, Comeng and X'Trapolis 100 sounds. See [Clarity](CLARITY.md) for the earlier mix.

**[VicTrains Yard](YARD.md)** introduced faster loading for all five detailed fleets. The [performance notes](PERFORMANCE.md) cover later improvements.

For **Junctions 2**, see the [installation and wiring guide](JUNCTIONS-2.md). That build introduced the 2,048-block crossover search, left and right rail selection, manual 3- and 4-track gantries and updated HCMT sounds.

For the previous **Junctions** release with five fleet sound profiles, HCMT automatic cruise sounds, crossover wiring and shorter gantries, see the [installation and build guide](JUNCTIONS.md).

For the seven-car **HCMT Metro Tunnel edition**, see [HCMT installation, research and build notes](HCMT.md).

## Overhead wiring

In Creative, right-click the **VR Overhead Wiring Tool** in the air. For powered gantries, choose **Gantry tracks** first. **Auto** follows up to four adjacent tracks. **2**, **3** and **4** use exactly that many, including the one you click. If there are fewer continuous tracks, the tool leaves the run unchanged.

Face along the line. Choose **Left** or **Right** beside **Signal gantry** to identify the outer track you will click. To wire just the first pair of four tracks, choose **2** and **Left**, then click two nodes on the leftmost track. The tool looks to your right. Use the same convention for **Two outside masts** and **Shared centre mast**, which always follow a pair.

Adjacent tracks can start side by side and have the same bend offset, even when the far nodes no longer line up at right angles to the rails. The tool follows each connected path and checks the spacing through the curve. Split the run at a junction if the number of through tracks changes.

Poles and gantries turn continuously through the bend. Each outside arm follows its own rail. A shared mast or gantry sits square to the run, with the arms reaching forwards or back to keep the wires over staggered end nodes. For manual placement, hold **Sneak** while placing a pole or gantry to use your exact facing. Release it for the usual angle steps.

Signals attached to a gantry follow its angle. [Bridge and tunnel mounts](INFRASTRUCTURE.md#attach-a-vr-signal) follow the local track direction too. Ordinary signals still use 22.5° steps. Existing builds keep their saved positions. Rebuild an older run and place its signals again to apply the new angles.

For four tracks on six-block centres, leave seven blocks between the two middle track centres to get the wider powered gantry automatically. The wide version also appears in Railway Facilities for manual placement, alongside its unwired Regional counterpart.

## Resource pack sources

The current [Balance folder](../../resourcepacksforgpt/MTR_VicTrains_RP-Balance/) contains the complete pack. Copy the folder containing `pack.mcmeta` and `assets` into Minecraft's `resourcepacks` directory. The platform artwork generator can measure this folder directly. Gradle builds the mod independently of the pack.

Generated VicTrains ZIPs are ignored. Keep the unpacked Balance assets and the generators in Git. The original VLocity and HCMT ZIPs are available in the published history. From the repository root, restore only missing inputs to avoid overwriting any local copies.

```sh
git restore --source=83407f15 --worktree -- resourcepacksforgpt/MTR_VicTrains_RP.zip
git restore --source=83407f15 --worktree -- resourcepacksforgpt/MTR_VicTrains_RP-HCMT.zip
```

The original VLocity tests use the first ZIP. For the [Balance sound generator](BALANCE.md#rebuild), you can restore the exact Overhead input directly if the file is missing.

```sh
git restore --source=632c5a24 --worktree -- resourcepacksforgpt/MTR_VicTrains_RP-Overhead.zip
```

To generate the Overhead input from scratch, start with the HCMT ZIP and run the [Metro](METRO.md#rebuild-and-verify) and [Overhead](OVERHEAD.md#rebuild-and-compare) generators in order. Each checks the exact input checksum.

```sh
python -B tools/victrains/build_metro.py
python -B tools/victrains/build_overhead.py
```

The Junctions, Junctions 2, HCMT Traction, Yard and Clarity guides describe historical releases. Reproducing those exact mixes requires an archived copy of the corresponding ZIP. Use the unpacked Balance folder for current installations.

The two Blender geometry checks load the supplied VLocity model from the [original archive](../../resourcepacksforgpt/australian-vline-vlocity-dmu-passenger-train.zip) in a temporary directory. Pass `--source` after Blender's `--` separator to inspect a different extracted model.

## Original VLocity pack

The pack in `resourcepacksforgpt/MTR_VicTrains_RP.zip` adds three separately
selectable VLocity carriages and adjusts the wheel spacing of Comeng, Siemens
Nexas, X'Trapolis and HCMT to MTR's default rails. The earlier Melbourne train
IDs and body dimensions are preserved. HCMT front and side destination LEDs
show the destination or `Not in service` on a single line without scrolling.

## Using the pack

Use the updated MTR build from `devbranch_gpt_VLocityTrain` with this pack;
the current-route displays and reversed VLocity controller require the new JAR.
The current build target is **Minecraft 1.20.1, Fabric**. Enable the pack,
search for **VLocity** in the siding selector, and add **Front, Middle, Rear**.
Repeat the complete sequence for 6, 9, 12, 15 or more cars. A three-car unit
occupies approximately 69.840 blocks; the existing siding-length rules apply.
There is a gangway between cars within a unit and a nose coupling between units.
VLocity bodies and interiors are 7.5% wider and taller than the source model.
The entire train is raised 0.252391 blocks to put its wheel treads on the default
3D rail heads, leaving about 0.079 blocks of clearance under the cab nose.
Floors, doors, gangways and displays move with the body. Carriage length, wheel
diameters, gauge and longitudinal bogie positions are unchanged.

All three cars reference the built-in `iet_diesel` sound profile. Exactly one
exterior PID on each side shows a static service destination from behind the first
fixed saloon window near the forward vestibule. Both cab carriages use their
cab end, including the rear carriage; the cab noses have no display.
`CURRENT_ROUTE_DESTINATION` uses only the active route's destination (normally
its terminus, respecting any configured destination override), and shows
`Not in service` off-route or without current route data. It never borrows a
previous or next route's destination and does not scroll. Interior
boards use `NEXT_STATION_VLINE` to scroll `The next station is StationName`,
then hold the station name still at a scheduled station until departure.
A stop at a signal does not count as a
station stop. Missing route data displays `Not in service`.
The source model's old baked destination inserts are restored to window glass
so they do not leave duplicate displays; other body decals are preserved.

Interior text uses the supplied model's original roof-mounted PID units, with
screens about 23% wider and 25% shorter than the previous pack and a working
screen on each side. Slim central brackets retain their roof attachments while
keeping the wider housings below the ceiling light strips. The earlier added
interior boards are removed. After replacing a previous pack, restart Minecraft
so existing trains refresh cached text sizes.

The dashboard has a fully rebuilt desk, including its top, front and back,
side supports and driver knee recess. The existing instrument panel models are
fitted to the new console, with raised buttons, selector switches and an original
2048 x 2048 instrument atlas with fine lettering and numbered pressure gauges.
A combined power/brake lever, emergency brake button and live digital
speedometer in km/h retain their native cab behaviour. The cabin shell, windows,
driver seat, telephone and partition are retained. Shaped grey returns join the
desk lining to the curved window surrounds and windscreen ledge, closing the
gaps beneath both cab windows while preserving the original sill textures.
Pressure gauges and auxiliary switches are visual details; speed and the two
primary controls are live.

The desk revision changes only resource-pack assets; it works with the Fabric
1.20.1 JAR supplied with the preceding cab-controls update.

Cab boarding uses the normal matching depot key on a manual-enabled service,
or the creative driver key. As with the HCMT, use MTR's driving keys: **Up**
increases power and **Down** reduces power/applies braking. Down beyond B7 selects
emergency braking (E); Up returns to service braking. The VLocity handle pulls
toward the driver for power and pushes forward for braking. Its red emergency
button depresses at E. These controls follow keyboard driving inputs rather than
mouse clicks. Only the leading cab's controls animate; inactive cabs stay neutral.
Continuous floor coverage still allows walking through the closed partition.

## Rebuilding

Requirements: Blender **3.6**, Python **3.10+**, Git, and the user-supplied
`australian-vline-vlocity-dmu-passenger-train.zip`. The ZIP contains
`source/Vline Sketchfab.blend` and its textures. It is an input asset rather
than an executable script. Its SHA-256 is recorded in the output pack.

Run from the repository root, using paths appropriate to your system:

```text
python tools/victrains/build_pack.py --source /path/to/australian-vline-vlocity-dmu-passenger-train.zip --blender /path/to/blender --work build/victrains-rebuild --output build/MTR_VicTrains_RP.zip
```

The work directory must be new or empty. By default, the original pack is read
from Git commit `8dfe5c42c54bee5f674b0bf7cefbc24f13b554c3`; a shallow checkout
without that commit can provide `--base /path/to/original/MTR_VicTrains_RP.zip`.
Blender's bundled Python executable can run the ordinary Python steps too.

The pipeline exports evaluated geometry, integrates native MTR interaction and
display models, calibrates wheel spacing, validates references and formations,
and creates a ZIP with stable entry order and timestamps. It preserves supplied
UVs and diffuse textures outside the rebuilt driver desk, and simplifies only
repeated seat and bogie details. No Blender preferences are changed.

The source is metre-scale. The exporter converts its X-longitudinal/Z-up axes
to MTR's negative-Z-forward/Y-up physical axes. OBJ output includes the extra
180-degree Y rotation required by MTR's OBJ loader, so it aligns with the
Blockbench interaction models. Bogie widths use measured wheel tread
centres, not overall suspension-frame bounds. The VLocity source already has
narrow wheels and therefore needs a small outward calibration; the other four
fleets need inward scaling. Existing wheel diameters and wheelbases are unchanged.
VLocity's tread height is calibrated to the default **3D** rail head at Y=0.264280;
MTR's flat 2D rails have a different height. The other fleets retain their vertical
coordinates.
VLocity alone receives a further 1.075 scale in physical X and Y, around its
boarding floor, with no Z scaling. Interaction floors, gangways, doors and
display coordinates follow that enlargement; the separate bogie export does not.
After scaling, both the body and bogies receive the same vertical translation.

Doorway interaction surfaces are at floor height: MTR samples platform blocks
around their top face to decide which visual doors can open. Full-height door
boxes would move that sample above a normal platform. Fixed and moving window
panes use MTR's non-depth-writing translucent pass (`ALWAYS_ON_LIGHT`), retaining
their subtle alpha tint without hiding signal lamps drawn later in the frame.
The opaque body and cab partitions still occlude objects normally.

The rear carriage uses a pre-rotated OBJ with an identity visual pose. Its
interaction model retains the reverse pose. This avoids applying the native
OBJ door reversal twice when animation starts, which otherwise sends the
asymmetric end-car doors to the wrong side/end. Sliding directions follow the
rear mesh's actual coordinates, and door windows share the same animation.

To generate Blender review images alongside an export:

```text
blender --background --factory-startup --disable-autoexec --python-exit-code 1 --python tools/victrains/export_vlocity.py -- --source "/path/to/source/Vline Sketchfab.blend" --output build/vlocity/pack/assets/mtr/vline_vlocity --previews build/vlocity/previews
```

## Validation

```text
python -B -m unittest discover -s tools/victrains -p "test_*.py"
python -B tools/victrains/test_integrate_vlocity.py --pack resourcepacksforgpt/MTR_VicTrains_RP.zip
python -B tools/victrains/test_vlocity_cab.py --pack resourcepacksforgpt/MTR_VicTrains_RP.zip
python -B tools/victrains/validate_pack.py --pack build/vlocity/pack --base /path/to/original/MTR_VicTrains_RP.zip --repo . --report build/vlocity/validation.json
blender --background --factory-startup --disable-autoexec --python-exit-code 1 --python tools/victrains/test_vlocity_displays.py
blender --background --factory-startup --disable-autoexec --python-exit-code 1 --python tools/victrains/test_vlocity_cab_geometry.py
./gradlew fabric:test --tests org.mtr.mod.data.VLineDisplayStateTest -PminecraftVersion=1.20.1
./gradlew fabric:test --tests org.mtr.mod.resource.CurrentRouteDestinationTest --tests org.mtr.mod.resource.CabControlTest --tests org.mtr.core.data.VehicleCabControlsTest -PminecraftVersion=1.20.1
```

Quote the complete `-PminecraftVersion=1.20.1` argument when using PowerShell.
Full builds also require the repository's normal `setupWebsiteFiles`, Angular
build, and Fabric/Forge `setupFiles` steps, as listed in `.github/workflows/build.yml`.
The existing `BlockbenchModelValidationTest.validate` rewrites built-in models;
run it on a disposable checkout rather than including it in a clean-tree check.

The pack validator checks resource references, OBJ groups/materials, interaction
parts, diesel assignments, display roles, formation lengths up to 15 cars, and
the existing fleet's dimensions and the expected bogie geometry changes.
The integration tests check the actual exported ZIP against MTR's coordinate
transforms, including door clearance, display faces, floors and reversed cars.
Cab tests cover pivot placement and reversed-car animation, live speed displays,
and actual native driving inputs through power, service braking and emergency.
Blender cab checks also verify enclosed desk geometry, support behind every
panel, driver sightlines and lever clearance at every driving notch, while
preserving every source face, UV and normal outside the replaced desk.
Door regressions also reproduce the original failed platform scan and check
both sides, carriage directions and boarding heights. The Blender display
checks verify the original roof attachments, preservation of other interior
geometry and warning signs, and passenger sightlines from both directions.
Glazing checks cover every glass-material face in the ZIP and, when `javap`
is available from a JDK, verify the bundled renderer's alpha blending and
depth behavior for Fabric and Forge.
The display-state tests cover platform arrival, doors closing, departure,
manual platform stops, signal stops, reversal, loop routes and missing names.

In-game acceptance checks: inspect 3/6/9/12/15-car formations on straight and
curved track in both directions; verify door glazing moves with its doors,
transparent cab sightlines, displays, key boarding and cab-floor continuity;
compare acceleration/coasting/braking audio against Class 802 TPE diesel.
Check both normal and optimized renderers. Blender review images verify the
exported geometry and appearance but do not replace these gameplay checks.

## Provenance

VLocity model and textures: user-supplied Blender archive. The cabin, seats,
telephone and partition are retained; the desk shell, dashboard instrument
artwork and control geometry are generated by `vlocity_cab.py`. The visual layout is informed by the
[ATSB's VLocity console description](https://www.atsb.gov.au/investigations/ro-2014-016)
and [Marcus Wong's control-desk photograph](https://railgallery.wongm.com/vline-carriage-interiors/F139_5908.JPG.html);
reference photographs are not included in the pack. Existing Victorian
pack attribution remains in its `readme.txt`. The original interior PID housings
are resized while preserving their roof attachments. Recessed side destination boards
and MTR interaction definitions are generated by these tools. The output includes
`victrains-build.json` and the VLocity `export-report.json` with source hashes,
dimensions, triangle counts and gauge measurements.
