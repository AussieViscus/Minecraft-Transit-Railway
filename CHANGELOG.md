# Victorian railway changes in MTR 4.0.5

This guide groups the changes on `devbranch_gpt_AspectJunctionUplift` by feature. Several builds used the same mod version. The short Git revisions below identify where changes landed. Names such as *Junctions 2* and *Yard* refer to milestones in this branch.

[Signals](#signals-and-junctions) · [Train operation](#train-operation) · [Fleet](#trains-and-sounds) · [Construction](#construction) · [Performance](#performance) · [Builds](#building-the-mod)

## Route stops and MAGIC

**[Express trains](tools/victrains/CBTC.md#non-stopping-trains).** Platform displays warn passengers 30 seconds before a non-stopping train reaches the platform rail. The warning stays up until the last carriage clears. Pick-up-only and drop-off-only stops keep their usual messages. Metro, legacy and standard MTR PIDs now render up to 128 blocks away in loaded chunks.

**[Platform displays](tools/victrains/CBTC.md#display-sizes).** Metro and legacy platform boards now highlight the current station in the route colour. The departure warning stays on through the closed-door wait. All five designs show seconds on the live clock and keep scheduled times in hours and minutes.

**[Passenger stop settings](tools/victrains/CBTC.md#set-passenger-stops).** Use the pencil on a route stop and cycle the PID button through Normal, Pick-up only and Drop-off only. Earlier boards grey out pick-up-only stops or show a dash. A drop-off-only service shows **Not Taking Suburban Passengers** at that platform and hides its times. Train stops, doors and passenger movement stay unchanged. Hover over a stop or marker for the reorder arrows. Shift moves the entry to either end.

**[MAGIC compatibility](tools/victrains/CBTC.md#upgrading-with-magic).** The Fabric build supports MAGIC 1.1.0 and 1.7.1. Universal nodes can connect to Victorian signals. Alternative platform controls have their own row. Siding curves now update estimated journey times even when only one higher-speed point changes. Existing trains retain their original performance. Use matching MTR client and server builds for the new passenger information packets.

## Signals and junctions

**Choose a rail node for a signal.** Right-click a train rail node with the brush and choose **Select node for signals**. Then brush the signal face and choose **Connect to brush node**. Check the coordinates above the buttons. You can place the signal between nodes or beside a parallel track. It will monitor the selected node even if another is closer.

The signal block can be up to 20 blocks from the node horizontally and up to 20 blocks above or below it. These limits apply independently, including on gantries. The signal still uses its facing and local track filter. If the node is removed, the signal stays disconnected until the node returns or you choose **Use automatic detection**. You can keep a separate linked junction for route colours.

**Show Stop without a train path (visual only).** Enable this in the signal's brush menu to show double red on a Victorian signal while no train is routed through it in the protected direction. On bidirectional track, you can enable it on just the signal facing the less common direction. When a matching train approaches or passes, the lamps flicker through the configured aspects up to the current indication, even on track without a route colour. Losing the path restores double red immediately. Train reservations, braking and redstone keep their normal behaviour. The option starts off.

**Route-specific aspects** (Stage 1, `a3444252`). Each face can use local track colours or a linked junction. The face default covers unrecognised paths. A path can override four states independently — Stop, next block at Stop, two blocks ahead at Stop and Proceed.

For a passing loop, put Blue on the approach, Pink and Orange on the main, and Red and Orange on the loop. Orange protects both exits. Pink and Red select the appearance.

1. Brush the fork looking back along Blue. Check **Trains arrive from** and choose **Copy junction to brush**.
2. Brush the intended signal face. Set **Local track filter** to Blue, open **Edit signal lamps and paths** and choose **Link to brush junction**.
3. Edit Red and choose **Save path appearance**. Leave Pink on the face default. Use **Highlight** to check the exit and **Live diagnostics** to see which train and path the face selected.

**Builder tools** (Stage 2, `b8a2fbd0`). Name junctions and exits once for all linked signals. Lamp presets copy colours, while path templates also carry Victorian indicators. Each player can save 32 of each per layout in a world. The brush can copy one appearance, all appearances, or appearances with the source link. The MAGIC compatibility fix (`5d773a5a`) restored the rail and signal menus when the rail tilt extension is present.

**Victorian signals** (`4c269c5a`, `c8b7c25d`, `83407f15`). Home heads are centred and Automatic heads are offset. Craft an eligible Automatic by itself to mirror it. Both orientations share presets. The small lower head version uses an Automatic and a redstone lamp and has one orientation. Signal lamps, indicators and semaphores follow render distance. Powered and Regional gantries stay visible across the full signal range, including at the far end of a wide beam. If chunks load separately, mounted signals and their plates wait for the gantry. Curve speed signs retain a 192-block range.

## Train operation

**[Cab horns and siding speed curves](tools/victrains/DRIVING.md).** Hold a driver key in a fitted cab. Tap **H** for the standard low blast or **U** for high. Hold either key for at least 0.2 seconds to control its length, then release to hear the ending. ATO sounds departure and approach warnings. Brush a train rail node to set **Horn required**. A VicRail Whistle Post is a separate trackside marker. In **Speed curve**, choose a fleet preset or enter your own acceleration and service braking rates. **Templates** stores the curve with the train.

**Smoother ATO arrivals.** The client now uses each frame's elapsed time once and eases position corrections as the train approaches its stop. This fixes skips at high frame rates and the visible jump back at platforms, sidings and turnbacks, both on board and from the trackside. Server braking, stopping points and door timing are unchanged.

**[CBTC and mixed running](tools/victrains/CBTC.md).** Select **CBTC equipped** in a train siding and save it in a template. This works with any fleet. Existing sidings and older templates start with the option off, including those with an HCMT. Brush **CBTC Enabled** onto every rail of a connected signal colour on plain track. Leave junctions and turnbacks under fixed-block signalling.

Automatic equipped trains can follow the rear of another train to a 25-block gap. Entry and exit signals show Stop until the train has been stationary for three seconds. The entry goes dark and the exit steps through its normal aspects. At intermediate stations the signals stay dark. Manual and unequipped trains work to fixed blocks and light up to three physical signals ahead. Each passed signal holds Stop until half the train has passed. Two-block **CBTC Start** and **CBTC End** signs mark the boundaries.

**[Metro passenger displays](tools/victrains/CBTC.md#metro-passenger-displays).** The new and legacy platform boards fit in a 3 × 1 or 3 × 2 space. The Metro Station PID has four rows. Each comes in single- and double-sided versions. Use the brush to assign platforms. Boards use dashboard route colours, actual platform rails and the onward route at a through terminus. Platform boards show a blue progress bar while the doors close.

**[PID mounts](tools/victrains/CBTC.md#hang-a-pid).** Click the underside of a full block to bolt a Metro, Legacy Metro or standard MTR display to the ceiling. The ten Victorian displays also clip onto single-arm poles, double-arm poles and wall arms. A double-arm pole holds two independently configured boards on one post. Existing two-legged frames stay in place until picked up and reinstalled. Full platform and station cases are 1⅝ blocks tall and retain their width. Both limited cases keep their original dimensions.

| Setting | When it applies | When it ends |
| --- | --- | --- |
| [Approach speeds](examples/Approach-Speeds.md) | The train will take the selected physical exit before its next stop or reversal. | The rear clears the configured rail. |
| [Medium speed](examples/Medium-Speed.md) | The next signal is at Stop when the front enters the configured rail. | The front leaves that rail, even if the signal has since cleared. |

**Speed limits** (`d78712b8`, `e0ed1a0a`, `a7bc8092`). Open **Approach & medium speeds** on the rail in the direction of travel. The lowest applicable limit wins. Automatic train operation (ATO) brakes in advance where possible and continues braking after a late takeover. Manual drivers see the advisory speed. The train maximum and stop protection still apply.

**Curve speed signs** (`6e003b59`) give drivers a visual instruction. Use the brush to edit the digits, colour, arrow and upper plate. The sign has no effect on automatic braking.

**VR Speed & Route Sign** is a separate blue sign in Railway Facilities. Place it with two blocks of clearance. The twin posts and panel turn together in the same 22.5° steps as signals. Use the MTR brush on either half to preview and save one to four letters or digits, such as `150` or `A007`. The text is for drivers and leaves train speeds and routes unchanged.

**Siding templates** (`eeeed177`). In Railway Dashboard, choose **Templates** beside **Edit** to reuse a formation, speed and acceleration settings, timing and driving controls. The picker checks transport mode, missing cars and train length. Applying a template keeps the destination siding number. Editing the vehicle preserves unsaved siding settings. Back up `config/mtr-siding-templates.json` to keep the local library across worlds.

## Trains and sounds

**[X'Trapolis 2.0 (200)](tools/victrains/XT2.md)** adds set 05 to Balance. Search for **XT2** in the siding editor, add the six individual cars in order and apply the **X'Trapolis 2.0** speed curve. Save a template to reuse the setup. Adding a second set on the same siding exposes and joins both inner couplers. The outer cabs keep their covers. The new cars include two pantographs, 416 seats, 20 wheelchair spaces, live passenger displays, a working driving desk at either end and separate motor and trailer sound profiles. Update the mod and pack together.

Train sound packs can set an optional [audible distance for each motor slot or sound](tools/victrains/DRIVING.md#set-individual-sound-distances). Balance doubles Metro traction range to **80 blocks** and triples VLocity traction range to **120 blocks**. Stationary idle and powered motors have the same range and comparable loudness. From the active driving cab, low horns reach **256 blocks** and high horns reach **768 blocks**, even beyond visual tracking. That train’s running sounds ease back during the warning. Update both the client and the server for the new horn packets.

**[VicTrains Balance](tools/victrains/BALANCE.md)** adds two horn events to each end of the HCMT, Comeng, Siemens, X'Trapolis 100 and VLocity. All five use the VR deck height when stepping across a doorway. Comeng motor and trailer vestibules now include the open floor behind the transverse seats.

In either cab of the [Balance](tools/victrains/BALANCE.md) HCMT, X'Trapolis, Siemens, Comeng or VLocity, right-click the driver's chair to sit facing the desk. The updated seats sit a little higher and closer to the desk. The HCMT blind is also higher. Look up in first person to lean towards the windscreen and see a gantry signal three or four blocks beyond the stopping node. Tap **Left Shift** (Sneak) to stand in the cab. Release it before holding Sneak again to leave the train. Driving still uses the usual driver key.

| Milestone | What changed |
| --- | --- |
| [VLocity](tools/victrains/README.md#using-the-pack) | Repeat Front, Middle, Rear for longer trains. The rebuilt cab has a working power and brake handle, emergency button and speedometer. Side displays show the current destination and the roof displays announce the next station. |
| [HCMT](tools/victrains/HCMT.md) and [Metro](tools/victrains/METRO.md) | The seven-car HCMT gained route-aware signs and optional secondary text. Metro updated Siemens Nexas, Comeng and X'Trapolis 100 while keeping existing vehicle IDs. |
| HCMT Traction and [Junctions](tools/victrains/JUNCTIONS.md) | Traction audio expanded to five fleet profiles. The HCMT gained sounds for holding speed under ATO. |
| [Yard](tools/victrains/YARD.md), [Clarity](tools/victrains/CLARITY.md) and [Balance](tools/victrains/BALANCE.md) | Yard added fleet preparation and revised HCMT sounds. Clarity and Balance refined the audio through the resource pack. Enable one VicTrains edition at a time. |

## Construction

- **Curved overhead and signal placement**. The wiring tool turns poles and gantries with the local rail direction. Hold **Sneak** for exact manual rotation. The Bridge & Tunnel Tool follows pairs of curves made with the same X and Z offsets. Signals on gantries and bridge or tunnel mounts follow the structure. Freestanding signals retain 22.5° steps.

- The **[overhead wiring tool](tools/victrains/README.md#overhead-wiring)** follows laid track, including turnouts and crossovers, for up to 2,048 blocks. Two outside masts, a shared centre mast and powered gantries can follow staggered curves. Powered gantries detect two to four tracks automatically or use an exact count. Both powered and Regional four-track gantries have a wider variant with an extra block between the middle tracks. Regional gantries are placed manually.
- **[Infrastructure](tools/victrains/INFRASTRUCTURE.md)** (`1ee756f1`). Victorian platform edges and paving adjust adjacent escalator landings. The Bridge & Tunnel Tool follows rails for decks, track beds and bores. Signals can mount on structure faces.
- **[Bridge approaches and tunnels](tools/victrains/PERFORMANCE.md#bridge-and-tunnel-tool)** (`4fb41501`, `b4db1419`). Choose **On ground** to start a bridge at a bank. Fitted bores have lower ceilings. End slabs close the gap to the bank and brackets support upright signal poles on slopes. These visual fittings appear on existing spans without adding solid blocks.
- **[VR Platform Builder](examples/VR-Platform-Builder.md)** (`2eab8638`). Select opposite corners for a single-sided or island platform. Set the platform rail and travel direction first to align screen doors with the seven-car HCMT. A full train has 21 door pairs per side. Use Balance or another pack with the same raised HCMT.

## Performance

**Busy stations and overhead wiring.** The renderer now checks the full extent of each gantry, pole and wire span against the camera view. A wire crossing the screen still draws when both supports are out of view. It also groups consecutive copies of the same 3D rail or gravel model when their lighting and materials match. The existing detail distances, wire thickness, banking and brush displays stay in effect. See the [East Pakenham measurements](tools/victrains/PERFORMANCE.md#east-pakenham).

[Yard](tools/victrains/YARD.md) and the [performance update](tools/victrains/PERFORMANCE.md) prepare vehicle models during loading and reuse work for rendering trains, displays and rails. This trades startup time and graphics memory for fewer pauses on entering busy sidings. To load models on demand, restart the client with `-Dmtr.disableVehiclePreload=true`. The published comparisons cover particular test scenes on Fabric 1.20.1 and Quilt.

## Building the mod

**Quilt startup fix.** Some Fabric builds for Minecraft 1.20.1 crashed before the main menu with a `RailNodeChunkMixin` error about `setBlockState`. Loom now writes the runtime method name directly into the JAR. The Fabric build checks the packaged method name and signature before copying the release.

Local builds and the [GitHub Actions Build workflow](.github/workflows/build.yml) target Fabric 1.20.1. Follow the [local build instructions](README.md#building) to generate the Fabric JARs in `build/release/`. Manual workflow runs build the selected branch or tag. Local edits require a local build until pushed.

Install one base MTR JAR for the loader and Minecraft version. Match the server and clients in multiplayer. Keep the resource pack folder or ZIP separate in `resourcepacks`. Back up worlds before switching to a revision that predates blocks or saved settings in use.
