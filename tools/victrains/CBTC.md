# CBTC and Metro passenger displays

Use the matching MTR build on both sides of a multiplayer world. The route editor and PID packets have changed. Existing rail markings, siding settings and templates carry over. **CBTC equipped** defaults to off when the setting is absent, including on HCMTs.

## Upgrading with MAGIC

Back up the save and config folders before upgrading. For a Fabric or Quilt instance on Minecraft 1.20.1, replace the previous MTR JAR with this release and keep just one MAGIC version. Use the full Fabric build for a client or singleplayer world. The smaller server JAR is for a dedicated server.

MAGIC is optional. This build supports the signal node and timetable hooks in MAGIC 1.7.1. Its speed slider sets the cap independently of the siding’s **Speed curve**. The train follows the curve up to that cap, subject to the track and signals. Editing the curve recalculates planned times for the siding. Already dispatched trains keep their original profile. A custom MAGIC departure time can hold an early train at a stop. Check the minimum dwell and departure times after a route change.

## Set up a line

1. Choose a one-way stretch of plain train track. Put the entry and exit at the departure ends of platforms. Leave points, merges, turnbacks and sidings under conventional signalling.
2. Use the usual signal dyes to divide the track into blocks. End one colour and begin the next at each changeover. Leave the entry platform on fixed block. Include the exit platform in the final CBTC block.
3. Brush a train node, choose the rail and turn on **CBTC Enabled**. Repeat for **every rail** in each participating block, including platform rails. The rail setting applies in both directions. Keep opposing services off the same track.
4. In the railway dashboard, open the train siding and tick **CBTC equipped**. Save the siding and, if you use **Templates**, save the updated formation. A CBTC label identifies equipped templates. All fleets use the same setting.
5. Use automatic operation. The driving display changes from **ATO** to **CBTC** when moving block takes over. A manual driver uses the lineside signals, even on an equipped train.

### Example with two colours

| Signal block | First rail | Second rail | Result |
| --- | --- | --- | --- |
| Pink, A to C | A–B enabled | B–C off | Fixed block throughout A–C |
| Orange, C to E | C–D enabled | D–E enabled | Moving block available throughout C–E |

The whole connected colour counts, including track behind the train. An unpainted rail cannot activate CBTC. Overlapping dyes link their coverage checks. A branch, siding or turnback within the connected block keeps it under conventional protection. Use separate colours on either side of a junction.

### What the driver sees

| Location | Equipped automatic train |
| --- | --- |
| Entry, fixed platform followed by CBTC | The signal shows Stop on approach. After three seconds stationary at the departure end it goes dark. |
| Inside, CBTC platform followed by CBTC | Signals stay dark throughout arrival, the entire dwell and departure, including when the dye changes. |
| Exit, CBTC platform followed by fixed track | The signal shows Stop until three seconds stationary. It then steps through the configured aspects towards the current fixed-block indication. An occupied exit can still hold the train. |

The three seconds start when the train stops. They can overlap the scheduled dwell. Even a short dwell or a scheduled express move must allow the changeover. Signal appearance and permission to move are separate. A dark signal does not cancel redstone holds or permit a manual driver to run on moving block.

### Mixed running

- Allow at least **25 blocks** between the front of a following train and the rear of the train ahead. An equipped automatic train inside CBTC can close to that gap behind either type of train. It still observes speed limits and scheduled stops.
- A manual or unequipped train needs a clear fixed block and the usual clearance beyond it. It lights up to **three physical signal faces** ahead along its route, stopping the count at the rear of a CBTC train. Only loaded faces matching the travel direction and signal filter count.
- A conventional train leaves each passed interior signal at Stop until half its length has passed. For a 160-block train that is 80 blocks. The signal goes dark again unless another train needs it.
- Entry and exit signals idle on their ordinary settings. The default inside the section is dark, including route indicators.

### Trackside signs

Find **CBTC Start Sign** and **CBTC End Sign** in **Railway Facilities**. Face down the line to place a sign for approaching drivers. Leave two blocks of height. Both signs rotate in 22.5° steps. The red cross marks the end. You can move either sign without affecting the rail settings.

Craft the start sign with black, white and black dye across the top, an iron ingot in the centre and iron bars below it. Add red dye to the start sign to make the end sign.

## Metro passenger displays

Search **Metro** in **Railway Facilities**. All five designs have single- and double-sided versions. The sizes below are the spaces to leave clear. The full Metro platform, Metro station and legacy platform cases are now 1⅝ blocks tall, about 16% shorter. Their width, top edge and saved platform choices carry over. The two limited designs keep their original dimensions.

### Set passenger stops

In **Railway Dashboard → Routes**, open the list of stops, hover over a platform and select the pencil. Click the **PID** button above the destination field to cycle through the three settings. The choice applies to this visit on this route. A second visit to the same platform can have a different setting. Old routes open with normal stops.

| Route entry | What passengers see |
| --- | --- |
| Normal | The platform appears as a destination and shows departures. |
| Pick-up only · blue P | Earlier Metro boards grey out this stop. Legacy boards show a dash. Passengers here see the onward service. |
| Drop-off only · gold D | Earlier boards show this as a valid destination. Here, the service shows **Not Taking Suburban Passengers** without a time or countdown. The clock and other services remain visible. |
| Route marker | A gold rail guides the train through a particular track without adding a passenger stop. |

The three platform settings only change passenger information. The train still stops and opens its doors, and players can board or leave. For example, on a Traralgon service with **Pick-up only** at South Yarra, the board at Southern Cross greys out South Yarra. The return service can have **Drop-off only** at South Yarra instead. Set each direction explicitly.

To insert a station, add it to the end, clear the search field, hover over its row and use **↑** or **↓**. Hold **Shift** to move directly to the beginning or end. The destination and passenger setting move with the visit. Markers have their own arrows. Keep them between two platform stops to save the route. After changing the order or track path, check any per-stop times in MAGIC and regenerate the depot route. A change to the PID setting alone takes effect without regeneration.

### Hang a PID

**Under a ceiling** hold the PID and right-click the underside of a full block. The top of the case lines up with the ceiling, even on two-block displays. You can also build the ceiling over an existing board. The bolts adjust when you change the blocks above. Full glass blocks and double slabs work. Half slabs leave the fixings off. This also works on the five standard MTR passenger displays.

The ten Metro and Legacy Metro boards fit the following supports in **Railway Facilities**. Each arm needs three clear blocks side by side below the bar. Leave one row for a limited display or two for a full display.

| Support | Space | Placement |
| --- | --- | --- |
| Metro PID Pole | 4 wide × 5 high | Face along the arm and place the foot at one end. |
| Metro PID Double-Arm Pole | 7 wide × 5 high | Face along the arms and place the foot in the middle. Each side reaches three blocks from the post. |
| Metro PID Wall Arm | 4 out from the wall × 1 high | Click a solid vertical face at beam height. The backplate sits against the wall. |

Stand on the side you want to read, hold a PID and right-click the chosen arm. On an island platform you can hang a different board from each arm. Use the brush on either screen to select its platforms independently. A double-sided PID shows the same information on its two faces.

For a flush wall display, place a single-sided board against the wall at its bottom centre. To add a support to an existing board, align the middle of its arm with the block above the top centre of the board. A pole foot sits two blocks to the side of the display centre and four below the beam. The foot adjusts to Victorian paving, Metro Tunnel platforms and slabs. A full board on a pole leaves about 2.34 blocks of clearance on solid ground or 2.9 on Victorian paving.

Removing a display leaves the support in place. Removing the support, including the backing block of a wall arm, leaves attached displays and their settings intact. Existing two-legged frames still work in saved stations. Pick up the old frame and place it again to install the double-arm pole. Leave three blocks clear on both sides of the foot before placing it.

The dark box-section steel, top beam and short suspended mounts draw on [the platform structure at East Camberwell](https://railgallery.wongm.com/melbourne-suburban-pids/H111_3390.jpg.html).

### Display sizes

| Display | Size | Main panel | Other departures |
| --- | --- | --- | --- |
| Metro Limited Platform PID | 3 × 1 | Up to 8 stations | 2 at right |
| Metro Platform PID | 3 × 2 | Up to 36 stations | 2 below |
| Metro Station PID | 3 × 2 | 4 individually assigned rows with platform numbers | — |
| Legacy Metro Limited Platform PID | 3 × 1 | Up to 18 stations | 3 at right |
| Legacy Metro Platform PID | 3 × 2 | Up to 30 stations | 2 below |

**Use a brush on any part** to select a platform. A platform board set to **Automatic** chooses the nearest train platform. A station board distributes its automatic rows among up to four platforms in platform order. Select a platform more than once to show successive departures. For example, choose **1, 1, 2, 2** for the next two services from each. An empty row keeps its place. The choices are saved with the display.

- Metro, legacy and standard MTR PIDs render up to 128 blocks away, twice the former range. The chunk containing the display must be loaded and visible.
- The live clock in the lower right shows hours, minutes and seconds on all five Victorian designs. **Scheduled** keeps the original timetable time. **Departing** counts down to the live estimate in whole minutes and changes to **NOW** at 20 seconds. For a 7:00 service running five minutes late, the board still shows 7:00 and counts down to 7:05.
- Platform boards start the list with the current station in a rectangle matching the dashboard route colour. The station counts towards the capacity above. A pick-up-only station is highlighted when you are there.
- The remaining entries follow the platform rails along the generated path. A station passed without a call is grey on Metro boards and a dash on legacy boards. A bypass without a platform rail contributes no station. A long list makes room for **Continues to** and the terminus.
- **Stopping All Stations** lists all stations as available destinations. **Limited Express** omits some intermediate stops as destinations. **Express** offers only the terminus. The pattern treats pick-up-only stops like express stops.
- During door closure, platform boards show **Stand Clear Train Departing** with a moving blue strip. Once the strip fills, the warning stays up until the next service or the no-departures message replaces it. Station boards keep their four departure rows. A drop-off-only service keeps **Not Taking Suburban Passengers** during the stop and door closure, with no scheduled time or countdown for that service.
- Where another route starts on the same train, the display uses its onward service. A train returning to the siding shows **Do not board**. The tall modern board uses **Arrival**, a crossed-out boarding pictogram and **This train is not taking passengers. Don't board this train.** A platform with no departures shows **No trains departing from this platform**.

### Non-stopping trains

When the next train is 30 seconds from entering the selected platform rail, a through movement triggers a yellow warning even if no passenger departures are listed.

> **STAND CLEAR**
>
> The next train does not stop. Please stand behind the yellow line.

The prediction follows the train's progress along its generated path. The warning stays up until the rear of the train clears the rail. A train on a bypass or an adjacent track leaves the board alone. Any scheduled stop, including pick-up only and drop-off only, counts as a stop.

Metro and legacy platform boards keep later departures and the clock visible. A Metro Station PID uses the first row assigned to the affected platform. Standard MTR PIDs show the warning on the first arrivals page for a single platform. Custom text-only signs and projectors keep their usual content. On multiplayer, update MTR on the server and all clients together so they share the same display packet format.

### Crafting displays

Each support starts with three iron ingots across the top of the crafting grid.

| Support | Middle row | Bottom row |
| --- | --- | --- |
| Wall arm | Iron bars on the left | Empty |
| Single-arm pole | Iron bars on the left | Grey concrete on the left |
| Double-arm pole | Iron ingot, iron bars, iron ingot | Grey concrete in the centre |

Combine a standard **Passenger Information Display System** (`mtr:pids_1`) with blue dye for a Metro limited platform board or black dye for the legacy version. Stack two matching limited boards vertically to make the taller version. Add paper to the tall modern platform board to make a station board. Put two matching single-sided boards side by side to make any double-sided version.
