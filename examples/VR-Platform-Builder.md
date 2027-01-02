# VR Platform Builder

In Creative, search for **VR Platform Builder** in the MTR Core or Station Building Blocks tab. You can also use `/give @s mtr:vr_platform_builder`.

## Build a platform

1. Lay a straight, level MTR train rail running north–south or east–west. Put a solid marker block at each of two diagonally opposite corners of the deck. Both markers go at the **same Y as the rail node**. Leave one clear column between the track centre and the platform edge.
2. Right-click in the air. Choose **Island** or **Single-sided**, a finish and the screen setting. Press **Use settings**.
3. Right-click the two markers. The tool replaces both and fills the rectangle, including the end rows. For a single-sided platform, **click the track-side corner first**. For an island, either diagonal works in either order.

Sneak and right-click, or click the same corner again, to clear the first point. Applying settings also starts a new selection. The tool remembers its settings. Its icon and tooltip change after the first click.

For example, with tracks running along Z at X = 0 and X = 10, at Y = 64, click `(2, 64, 0)` and `(8, 64, 170)`. The island will be 7 blocks wide and 171 long. Its edges at X = 2 and X = 8 face the tracks. To build just the left edge, select **Single-sided** and click the X = 2 corner first.

| Finish | Edge | Infill |
| --- | --- | --- |
| Metropolitan | VR Platform Edge • Suburban | VR Platform • Asphalt |
| Regional | VR Platform Edge • Regional | VR Platform • Asphalt |
| Metro Tunnel | VR Platform Edge • Metro Tunnel | VR Platform • Metro Tunnel |

You can select either half of an existing VR platform to change its finish or add screens. The walking surface is 1.42878 blocks above the node. Leave the two platform layers clear and stand outside the selection. If you or a mob are in the way, clear the area and click just the second corner again. The tool checks for obstructions before placing blocks. Only the two selected solid markers, compatible VR platform blocks and thin ground cover can be replaced. Each side can be up to 2,048 blocks with up to 16,384 tiles in total.

## Fit screen doors to the VicTrains HCMT

Use the standard seven-car VicTrains HCMT. Enable [VicTrains Balance](../tools/victrains/BALANCE.md#install) or a VicTrains pack with the same raised HCMT. The original unversioned `MTR_VicTrains_RP.zip` puts the doors at 1.17 blocks, too low for this deck.

Set up the MTR **platform rail** before building for the most accurate alignment. Allow about 161 blocks or more for the 160.196-block train. The layout uses the end node where the front of the train stops. With ordinary track it uses the selected end of the deck instead.

- **Face the track from the platform.** Choose **HCMT to right** or **HCMT to left** according to the direction the arriving train travels. The preview arrows show both directions on an island. Each edge uses its own stopping end.
- **Metro Tunnel** starts with screens enabled. You can choose **No screens** for a bare platform, or enable screens on either of the other VR finishes.
- A full train has **21 door pairs per side**. Short selections only get the complete pairs that fit, with fixed glass between them. The completion message gives the number installed.
- Each slider follows the aligned doors of a stationary HCMT, Comeng, Siemens, X'Trapolis 100, X'Trapolis 2.0 or VLocity in the [Balance pack](../tools/victrains/DRIVING.md). The indicator flashes amber during movement and turns green when fully open. A moving train, a mixed consist or a doorway facing fixed glass cannot open a screen.
- For a platform shared between fleets with different door spacing, choose **No screens**. For another fleet with a consistent stopping position, place the sliders manually opposite the doors.

With the Metro Tunnel structure tool, leave the side facing the platform open. For a fitted island, use two single-track bores, each open towards the deck. The tunnel and platform can be built in either order. Each screen uses the three blocks above the platform's upper half. The glass reaches down to the walking surface and the top grille meets the fitted ceiling.

## Fit screen doors to the X'Trapolis 2.0

Select the finish first. **Metro Tunnel** starts on the HCMT setting. Face the track from the platform and cycle the screen setting to **XT 2.0 to right** or **XT 2.0 to left** to match the direction the arriving train travels. Select **Use settings** and mark the corners. Each side of an island follows its own exit node.

Allow at least **145 blocks** back from the stopping end for the [six-car set](../tools/victrains/XT2.md). This fits **18 openings per side**. With **289 blocks** or more, including the stopping column, the builder fits **36** for two coupled sets. The cab and intermediate cars have different offsets. The builder rounds each centre to the nearest sixteenth of a block. An existing wall of HCMT screens keeps its old spacing until you replace it.

## Install or change individual panels

Use **Metro Tunnel • Platform Screen Doors** on the middle of three clear, consecutive VR platform edges facing the same way. Use **Metro Tunnel • Fixed Glass** on a single edge. Both items work on either half of all three VR edge styles. The door item centres the pair on the clicked column. Automatic placement also adjusts the centre in sixteenths of a block.

Break a panel to remove that assembly. Adjacent fixed windows stay in place. To change the automatic layout, remove conflicting screens first. Choosing **No screens** preserves screens on edges that still face the same way.

If a train stops with its doors opposite the glass, check the travel setting, the platform rail's exit node and the consist. Moving a rail or changing the stopping point does not move an existing screen.

The design draws on [Arden Station photographs](https://railgallery.wongm.com/arden-station-sneak-peek/page/2/) and [Victoria's description of Metro Tunnel screen doors](https://bigbuild.vic.gov.au/use-metro-tunnel/accessibility/platform-screen-doors).
