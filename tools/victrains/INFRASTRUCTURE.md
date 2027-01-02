# VicTrains Infrastructure

> This guide describes the Infrastructure release. The [Fabric 1.20.1 performance update](PERFORMANCE.md) adds a ground start for bridges, reshapes the concrete pier heads and lowers new fitted bores to six blocks. The measurements below apply to the older release.

## Install

1. [Build MTR](../../CHANGELOG.md#building-the-mod) for Fabric or Forge on Minecraft 1.20.1. For Quilt 0.29.1 on Minecraft 1.20.1, use Fabric. Close Minecraft and back up your save. Replace your existing MTR jar in `mods` with **one** matching file. Keep the dependencies you use with your current MTR installation. On a server, match the builds on the server and every client.
2. Use [VicTrains Balance](BALANCE.md#install) for the six Australian train families. Copy the [Balance folder](../../resourcepacksforgpt/MTR_VicTrains_RP-Balance/) into `resourcepacks`, disable older editions and keep MTR's optimised renderer enabled. All the new infrastructure comes with the jar.
3. Start in Creative. Search for **VR Bridge & Tunnel Tool** under MTR Core or Railway Facilities and **VR Platform** under Station Building Blocks. Keep this build installed when reopening worlds containing the new blocks.

## Follow the rails

1. Place train nodes, connect the track and finish the rail settings, including any **Two Radii** changes. For dual track, lay both routes first. Use matching pairs of end nodes at the same elevation, **six blocks from centre to centre**. The two curves can share a centre or use the same X and Z displacement from their respective starts. The tool checks that the tracks stay alongside each other through the bend. Put a node at each change of structure, platform side or tunnel clearance.
2. Right-click **in the air** with the tool. Choose your design, the side of the other track and any open platform side. The diagram looks from the first click towards the second. The **gold** track is the one to click. Select **Use settings**.
3. Right-click the start and finish **on that same track**. The survey follows the connected route between those nodes. Reverse your clicks and left and right also reverse. At junctions, select shorter, unambiguous runs. The upper limit is 2,048 blocks along the connected line.
4. The finished structure stores the rail profile it followed. To change the curve later, remove the section with the tool, adjust the rail and build again. A section can be joined to the next one at a common node.

**Cancel** by sneaking and using the tool in the air or by selecting the first node again. **Remove a run** by sneaking and right-clicking its deck, parapet, pier or lining twice within seven seconds. Aim away from the rail node itself. The tool restores recorded terrain in cells that are still clear and preserves joined sections. Breaking a piece manually removes that short piece and leaves excavated space clear. Remove the whole run with the tool if you want its terrain back.

## Lay out the platform

Place the bottom of the edge at the **rail node's Y coordinate**, two block positions across from the track centre. Stand facing the track. The white coping points towards the train. Extend along the row by clicking the side of either half. Fill behind the coping with **VR Platform • Asphalt**. Both halves are reserved by one placement, so leave two cells clear vertically.

| For a straight line running north | Example X coordinate |
| --- | --- |
| Left mast or left gantry leg | −3 |
| First track | 0 |
| Centre mast | 3 |
| Second track | 6 |
| Right mast or right gantry leg | 9 |
| Edge if opening the outer left or right side | −2 or 8 |

An outside mast and a full platform can compete for the same space. At a stop, use centre masts, move the outside supports to the ends, or leave an opening for their bases. For a single track, use offsets of three blocks for the masts and two for the platform. The **VR Overhead Wiring Tool** follows the track separately. Face along the direction of travel on its first click.

**Suburban** edges use three orange, three yellow and six orange rows. **Regional** edges have two yellow rows followed by ten orange. The [six Balance fleets](DRIVING.md) can board and alight at all three edge styles, including Metro Tunnel. Asphalt and tunnel paving also work directly beside a doorway. Infill further back does not trigger doors. Keep the usual MTR platform rail, station and route setup for passenger service. A straight, level stop gives the closest fit.

The platform surface is **1.42878 blocks above the node**. [The measurement script](platforms.py) reads the doorway planes in the Balance pack and counts each train family once.

| Train family | Door plane above node | Door relative to deck |
| --- | ---: | ---: |
| VLocity | 1.330561 | −0.098219 |
| Comeng | 1.408780 | −0.020000 |
| HCMT | 1.428780 | 0.000000 |
| X'Trapolis 2.0 | 1.434280 | +0.005500 |
| X'Trapolis 100 | 1.443780 | +0.015000 |
| Siemens Nexas | 1.488780 | +0.060000 |

The lower median keeps the existing HCMT threshold level with the deck. The X'Trapolis 2.0 floor sits 5.5 mm higher. These are measurements of the game models.

### Escalators

Build the usual two-wide MTR escalator facing uphill. End each flight with a flat pair of steps immediately beside the paving. Place matching paving across both lanes. The landing senses whether it touches the lower or upper half of a VR platform and changes the comb plates and collision height automatically. Ordinary paving retains the standard landing. You can mix a standard floor and a VR floor on the same flight. Use the usual brush to cycle up, down and stopped.

## Bridges and tunnels

| Choice | What it builds |
| --- | --- |
| Concrete bridge | Precast concrete box girders, coping, deck joints, walkways and galvanised railings |
| Steel bridge | Plate girders with stiffeners, flanges, bearings and cross-bracing |
| Piers | Choose flared concrete crossheads, four-leg steel trestles or no piers independently of the deck. Spacing is a target from 8 to 64 blocks. The tool distributes whole spans evenly and finds ground under each leg. |
| Crushed ballast | A dark crushed-stone bed with sloping shoulders beneath the sleepers |
| Concrete slab | A formed slab beneath the existing MTR rails with a central channel |
| City Loop | Darker lining, a flatter arch, exposed conduits, older warm lights, hazard stripes and a raised refuge walk |
| Metro Tunnel | Pale segmental lining, bolted joints, cable trays, fire services, cool lights and a rigid overhead conductor in the fitted bore |

### Join an entrance, a running tunnel and a station

**Start** and **Finish** are independent. Each follows your click order. For example, make four nodes A–B–C–D on one line and select the following sections.

| Select | Start | Finish | Open side |
| --- | --- | --- | --- |
| A to B | Entrance | Continuous | Neither |
| B to C | Continuous | Station throat | Neither |
| C to D | Station throat | Station throat | Platform side |

On a shorter line, choose **Entrance** and **Station throat** on one run. At the station, open the side where the passengers step out. The wall, barrier and side fittings disappear there. The full deck, underside and roof remain. A bridge uses the same open-side control. For a central island, use one of the layouts below.

| Clearance | Height above the rail node | Equipment |
| --- | --- | --- |
| Fitted bore | 7 blocks in City Loop, 8 in Metro Tunnel | Includes the contact system. No added mast is needed. |
| Mast height | 10 blocks | Allows the separate single, centre and outside masts. A tight curve that needs a portal frame automatically gets additional clearance. |
| Gantry height | 13 blocks | Allows full-height wired or regional signal gantries over parallel tracks. |

The straight outer profile is nine blocks wide for one track or fifteen for a six-block pair. These are game dimensions. A double-track tunnel shares a roof so the centre stays available for poles. On bends the overhead layouts can widen the outer margin to clear a swinging car. Keep the same clearance on adjoining runs. For the neatest fit, use **Fitted bore** when you don't need freestanding overhead hardware. Its conductor is decorative, as is the existing overhead tool.

### Two ways to run side by side

**Central island.** With level tracks at X = 0 and 6 running north, set the tool to **Second on right** and leave both outer walls in place. Lay an edge at X = 2 facing west, asphalt at X = 3, and another edge at X = 4 facing east. Use outside masts or a gantry to keep the middle clear. For a wider island, use two single-track sections opening towards one another. Continue the paving across the gap between them.

**Separate bores.** Victoria’s Big Build shows [how the Metro Tunnel’s twin bores were constructed](https://bigbuild.vic.gov.au/projects/metro-tunnel/construction). To model this arrangement on straight track, set **Single track** and **Fitted bore**. Make two runs with centres at X = 0 and 10. Each spans nine cells. The column at X = 5 stays intact. Allow more space where the line curves. Use the shared six-block layout for equipment that must span both tracks.

### Excavation and existing builds

The tool checks the full selection before writing. It removes permitted vanilla terrain cells intersecting the floor, running space and profiled roof. On a diagonal or curved grade, a corner that actually crosses into a block counts. Merely touching a face does not. The entrance stops at the chosen nodes. The platform hall outside the structure, approach cuttings and landscaping are yours to excavate. Build a retaining wall around the finished lining. On a rising grade even a small part of the arch may enter the next row of blocks. Replacing one of those blocks dismantles that short piece.

It recognises natural block **types**, including grass, dirt, sand, gravel, stone, common ores and water. Hand-placed blocks of the same types are indistinguishable. Chests, bedrock, constructed blocks and other unrecognised obstructions stop construction with coordinates. The tool checks Minecraft edit permissions. Keep a backup before using it in an established build. A bridge needs clear space for the deck and girders. It can sit into a natural bank at the ends and replace temporary dirt just beneath a node. If there is no ground for the legs, choose **No piers**.

### Attach a VR signal

Signals on a gantry, bridge or tunnel can turn through a full circle with the structure. Their housings, lights and route indicators turn together. On the ground or on an ordinary signal pole, placement still uses 22.5° steps. Place any existing signal again to pick up the angle of its support.

- **On a gantry**, stand on the approaching side and aim at the vertical front face of the beam over your track. Click the lower half to hang the heads down the face, or the upper half to project them upwards. The front mount adds brackets, an access ladder and a guarded grated landing, following the truss in the supplied Garfield photograph. Both **VR Overhead • Signal Gantry** and **VR Regional Signal Gantry** support it.
- **On a bridge**, click the deck directly or place the signal on a continuous stack of signal poles rooted on the deck or beside the parapet. Look along the track in the direction trains will travel. The lamp faces approaching trains.
- **In a tunnel**, use the inner face of a side wall, usually one or two blocks above rail level. Look along the line towards the train's direction of travel as you place the signal. The lamp faces the approaching train. A pair of braced arms reaches back to the lining. Leave one extra cell for a two-head signal or two for one with indicators.
- **Vertical mounts** take priority when a pole or beam connects directly above or below the heads. Remove the pole to restore the side bracket. Put a connected train node close to the signal, ideally at its chainage and within four blocks horizontally. The mounting hardware changes the height used to find the rail. Keep the usual signal groups and aspect configuration.

For a contemporary Metro scene, the [project’s signalling overview](https://bigbuild.vic.gov.au/projects/metro-tunnel/construction) describes instructions sent to the driver’s cab. The wall bracket is available in both styles when your line uses visible wayside signals.

## River Junction example

The original Minecraft 1.20.1 Creative example ran on Quilt with the Fabric jar. These coordinates apply to existing copies of the River Junction save. The repository does not include the world.

- Face north at spawn. Follow the blue platform to the wired concrete viaduct and twin Metro Tunnel or the purple platform to the steel trestle and City Loop. Both routes meet at an underground island. Walk south from spawn to try the escalators.
- Fly south to `3, −54, 214` or enter `/tp @s 3 -54 214`. The two practice routes start here. Their **Two Radii** rails are already set. Select **Second on right** for both trials.
- **To bore through the hill**, face north. Click `0, −54, 214` then `0, −54, 151`. Try Metro Tunnel, slab, fitted bore, entrances at both ends and neither side open.
- **To cross the valley**, turn south. Click `6, −54, 214` then `6, −47, 278`. Try a steel bridge with crushed ballast, steel trestles and spacing of 16. Both trials can be undone with two sneak-clicks on the structure.

## Victorian references

The models and artwork were built for this mod. The references informed their proportions, materials and equipment. Dimensions accommodate all six train families, MTR track geometry and block placement.

- The two tactile layouts follow [Marcus Wong's platform photographs](https://wongm.com/2014/11/little-plastic-bumps-along-railway-platforms/). [V/Line's accessibility report](https://ara.net.au/wp-content/uploads/07_Endorsed-VLine-temporary-exemption-report-2020.pdf#page=15) describes the real boarding-height problem across a mixed network.
- The elevated guideway takes cues from [Parkdale's concrete beams and pier crossheads](https://bigbuild.vic.gov.au/news/level-crossing-removal-project/the-last-concrete-beam-is-in-at-parkdale), [Caulfield–Dandenong construction photographs](https://wongm.com/2023/04/melbourne-level-crossing-removals-skyrail-precast-concrete/) and [Maribyrnong's steel spans](https://railgallery.wongm.com/melbourne-freight-terminals/mcintyre-loop/F159_1616.jpg.html). The two track beds reflect [the Victorian definition of ballast](https://bigbuild.vic.gov.au/__data/assets/pdf_file/0010/646912/ECQ_Rail_Infrastructure_Recycled_Materials_Guide_MAY2025.pdf#page=51) and [the Metro Tunnel slab installation](https://bigbuild.vic.gov.au/news/metro-tunnel-project/final-rail-delivery-to-metro-tunnel-marks-new-milestone).
- [Webuild's City Loop account](https://www.webuild-group.com.au/en/what-we-do/projects/melbourne-underground-rail-loop-project/), [the Burnley Loop at Flagstaff](https://railgallery.wongm.com/city-loop/F149_9533.jpg.html) and [the City Loop approach](https://railgallery.wongm.com/city-loop/F151_3671.jpg.html) informed the older arch, cable runs and wall signals.
- [Arden before track laying](https://railgallery.wongm.com/metro-tunnel-arden-open-day/F149_4784.jpg.html), [South Yarra's walkway and approach](https://railgallery.wongm.com/metro-tunnel-south-yarra/J100_6306.jpg.html) and [Metro Trains' commissioning bulletin, page 2](https://www.metrotrains.com.au/wp-content/uploads/2025/11/PRJ-BUL-50-2025-Commissioning-of-the-Metro-Tunnel-for-Service.pdf#page=2) informed the newer lining, service equipment and overhead conductor.
