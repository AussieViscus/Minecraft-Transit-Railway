# VicTrains · Victorian overhead wiring

This guide describes the original Overhead release. In the [current wiring tool](README.md#overhead-wiring), **Left** and **Right** identify the outer rail you click for a multi-track layout.

This edition adds Victorian overhead line equipment, working signal mounts and HCMT passenger trip screens. The wiring is decorative. Trains run under it using the existing MTR rails and driving controls.

## Install

1. Close Minecraft and back up any world you plan to edit. Pick **one JAR** from the table. Replace the current MTR JAR in `mods` and keep your usual loader dependencies. Match the server and client builds in multiplayer.
2. Copy `MTR_VicTrains_RP-Overhead.zip` into `resourcepacks` on each client. Leave it zipped, enable it and disable other VicTrains editions. Keep MTR’s optimised renderer enabled for the OBJ trains.
3. In Creative, search **VR Overhead** in the item list. The tool and all four complete structures are in Railway Facilities. The tool is also in MTR Core.

| Minecraft | Fabric | Forge |
| --- | --- | --- |
| 1.20.4 | `MTR-fabric-4.0.5+1.20.4-overhead.jar` | `MTR-forge-4.0.5+1.20.4-overhead.jar` |
| 1.20.1 | `MTR-fabric-4.0.5+1.20.1-overhead.jar` | `MTR-forge-4.0.5+1.20.1-overhead.jar` |

All Metro vehicles and their IDs carry over. The new JAR supplies the blocks, wiring tool and renderer. The ZIP directs the HCMT’s interior screens to the new displays. The old packs and worlds are left in place. Existing third-party poles and wires stay where you placed them. Clear the section you want to replace before building. Keep the new mod installed when reopening a world containing its blocks.

## Wire a line

1. With the **VR Overhead Wiring Tool** in hand, right-click in the air. Pick the layout and a **Left** or **Right** button. Single mast starts on the left by default.
2. Face along the line and right-click the first train rail node. The tool remembers this direction, so you can turn around to select the other end. A selected tool has a gold hook and shows the stored coordinates in its tooltip.
3. Right-click a second connected train node. The tool follows the connected rails, places the supports and runs the wires. Sneak and use the tool in the air to cancel a selection.

| Layout | What Left or Right chooses | Structure |
| --- | --- | --- |
| Single mast | Side of the selected track | One cantilever 3 blocks from the rail |
| Two outside masts | Which side the second track is on | Two independent outside masts, each serving its own track |
| Shared centre mast | Which side the second track is on | One double cantilever on the middle block |
| Signal gantry | Which side the second track is on | Two outside legs and one complete truss over both tracks |

Place parallel node centres **6 blocks apart** with five clear blocks between them. With rail centres at 0 and 6, the shared mast goes at 3 and the outside feet go at −3 and 9. Each paired run needs a corresponding node on the other track at both ends. Keep the nodes level at each cross-section. In a curve, the inner and outer tracks can have different lengths.

Spacing is normally **20 blocks**. The tool shortens spans on bends and changes of grade, and shares a short remainder between the final bays. Use shorter selections through junctions to choose the branch. A single survey can cover up to 2,048 blocks of track and 512 support positions. The tool checks all the feet, uprights and crossbeams before building. Clear an obstruction at the reported coordinates, then try again. Check the space for projecting arms, handrails and wires separately.

On tight curves the tool moves the contact clamp up to 0.28 blocks towards the outside of the bend. Each track gets its own adjustment, including where a straight meets a curve. The mast bases stay in place.

**Allow for the car body on bends.** Aim for an inside radius of **40 blocks or more** where possible. On tighter curves, check both the cab swinging out and the middle of the car swinging in. Either can reach a mast even when the pantograph is under the wire. Check the full train at low speed before opening the line. On very tight bends or abrupt changes of grade, check contact as well as clearance.

## Connect different structures

To change layout, begin the next section at the previous end node. The tool reuses an aligned support and follows the selected track through the change. For example, a single line can meet a gantry, continue as two outside masts and then share a centre mast. A single-track survey between two existing gantries can wire one track first and add the second later.

For manual placement, face down the line and place **one item** at the same height as the bottom of the rail node. Each complete structure snaps to one of 16 headings. The game creates the upright and beam hit targets automatically.

| Creative block | Place it here |
| --- | --- |
| VR Overhead • Left Mast | 3 blocks left of the rail. Its arm reaches right. |
| VR Overhead • Right Mast | 3 blocks right of the rail. Its arm reaches left. |
| VR Overhead • Double Mast | Midway between two rails, 3 blocks from each. |
| VR Overhead • Signal Gantry | At the outside left foot. The far leg appears 12 blocks to your right on a standard pair. |

Right-click two supports with the wiring tool to add the contact wire, upper catenary, droppers and side feeder. You can click a foot, upright, either gantry leg or the beam. Connect each outside mast to the same gantry for two separate tracks. Two double structures connect both matching tracks. Turning one structure around preserves the physical pairing.

**Try a mixed run on level track.** Face down the first track with the second on your right. Place a Left Mast three blocks to your left. Move 20 blocks straight ahead along that same row and place a Signal Gantry. Move another 20 blocks forward and six to your right to place a Double Mast between the rails.

With the tool, select the Left Mast and the gantry. Select the gantry again, then the Double Mast. The first span serves one track and the second span serves both. To add a wire over the second approach, put a Right Mast opposite the first mast, twelve blocks across, and connect it to the existing gantry.

- **Unlink** by selecting the first support and sneaking as you select the second.
- **Remove** a complete structure by breaking an upright, foot or beam. Its attached wires go with it. Neighbouring supports and independent signal heads remain.
- Manual links run directly between the selected supports. Keep them short enough to follow the track. The limits are 64 blocks between feet and eight neighbours per support.

## Signals and clearance

Place a VR signal head on the underside of the truss, or hang a signal pole first and add the head below it. Upward variants can sit on top. The mounting plate and signal stem adjust when the connection changes. On top of the gantry, the handrails open around a mounted head or pole and close when it is removed. Keep the taller heads clear of the cantilever and upper wire.

For working aspects, **put a train rail node below the head** and configure the signal as usual. Gantry-mounted heads look for the node at track height. The ordinary MTR search range still applies around that point. A gantry in the middle of a long rail does not split the rail or insert a signal node.

The contact wire’s underside sits **5.268263 blocks above the rail-node base** on level track. That is about 0.268 blocks above the bottom of the sixth block. The support beam begins at +11, and the handrails reach just under +13. Allow extra clearance above the deck for upward signals. The HCMT, Siemens Nexas, Comeng and X’Trapolis 100 keep their original collectors, roofs, train lengths, bogies and wheel positions.

## HCMT Station Trip

The strip above the doors shows a moving window of route stops, the active station, the terminus and continuation arrows. The two walls read in opposite directions. The ceiling screens alternate between the next station and the service, then show the current station and the opening side when doors open.

**Express through** appears only when the front of the train is on a named station’s actual platform rail and that platform is being passed without a booked stop. The next scheduled stop stays highlighted. The message clears on leaving the platform track. A platform on the adjacent line, a station boundary, a timetable gap or a typed express announcement cannot trigger it. Where the client lacks the station or platform data, it keeps the normal trip view.

The exterior boards, dashboard secondary text, other trains’ displays and VLocity behaviour carry over from Metro. Configure **Secondary PID text (optional)** under **Railway Dashboard → Routes**. For a visual comparison, open `index.html` in the release folder. The clips and screenshots use scripted test services in a separate Creative world.

## Test results

Fabric and Forge were checked in separate Creative test worlds on Minecraft 1.20.1 and 1.20.4. The tests used scripted services and camera positions with MTR’s optimised renderer.

- **Placing and changing supports** covered 100 combinations of layout, track and build direction on straight track. The checks also covered twelve diagonal joins, eight sharp-curve joins, a blocked build, manual links and removal. Both directly mounted and suspended signals found their respective rail nodes.
- **Saving and reopening** restored 42 supports and 67 wired track spans in one 1.20.4 test world, including the clamp offsets on all twelve adjusted supports.
- **Contact** was checked against the four families’ existing meshes. Both strips stayed under the wire on the sampled level curves with inside radii of 24, 54, 174 and 414 blocks. At least one strip stayed in contact in the tighter tests down to a 12-block radius. These tests measure collector reach. Car bodies need the extra clearance described above.
- **Station Trip** showed Hawksburn only while traversing its platform without a stop. A booked stop there and a run on the adjacent line kept the ordinary trip display. At 10 blocks per second, the strip and ceiling screen both changed on the first frame inside a 160-block platform and reverted on the first frame beyond it. A separate check used MTR’s pathfinder and 1,980 client snapshots per JAR to test three skipped stations in both directions.
- **Release files** passed 275 Java tests per Minecraft version, 60 checks run directly against each JAR and 22 pack checks. Rebuilding the ZIP reproduced the same bytes.

The test logs also contain existing messages about absent minecart sounds and two cargo block loot tables. The offline development clients could not connect to Realms. No live save or multiplayer server was used.

## Design references

The mast shape and hardware were informed by [Melbourne stanchion drawings](https://raildocs.wongm.com/overhead-stanchions/), [Metro Trains’ overhead diagram](https://www.metrotrains.com.au/wp-content/uploads/2026/06/SWIRC-Learner-Guide.pdf#page=11) and photographs of [twin cantilevers](https://railgallery.wongm.com/overhead-line-electrification/F140_3538.jpg.html), [portal suspension](https://railgallery.wongm.com/overhead-line-electrification/E117_7011.jpg.html), [side feeders](https://railgallery.wongm.com/overhead-line-electrification/F101_1384.jpg.html), [contact-wire droppers](https://railgallery.wongm.com/overhead-line-electrification/E115_4559.jpg.html) and [a signal gantry near South Kensington](https://railgallery.wongm.com/metro-tunnel-south-kensington/H115_5247.jpg.html). The 20-block spacing and clearances are specific to this Minecraft build.

The [Victorian HCMT project](https://www.vic.gov.au/high-capacity-metro-trains-project) and onboard photos of [the trip strip](https://railgallery.wongm.com/melbourne-emu-interiors/H114_1081.jpg.html), [the ceiling display](https://railgallery.wongm.com/melbourne-emu-interiors/H114_1080.jpg.html) and [door-side information](https://railgallery.wongm.com/melbourne-emu-interiors/H114_5604.jpg.html) informed the layout. The platform-only express rule is specific to this edition.

## Rebuild and compare

`Overhead.patch` applies to the Metro sources. `Metro-and-Overhead.patch` applies to the HCMT source checkout at `83407f15ed0b`. Choose one if you want the code. The installed mod and resource pack need neither patch.

From the repository root, `python tools/victrains/overhead_art.py` regenerates the original hardware artwork and block resources. `python tools/victrains/build_overhead.py` builds the new pack from the preserved Metro ZIP. Run `python tools/victrains/test_overhead.py` to verify its contents and the four collector heights. File checksums are in `SHA256.txt`.
