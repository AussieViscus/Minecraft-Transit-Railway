# VicTrains on Fabric 1.20.1

This update targets the pause when several Metro trains appear together. It builds on the Infrastructure JAR from `1515f480`. The optimisations are in MTR. The supplied VicTrains Balance ZIP is unchanged. The separate bridge and tunnel changes are described below.

[Play files and installation](../../build/release/VicTrains-Performance/INSTALL.txt) · [Illustrated report](../../build/release/VicTrains-Performance/VicTrains-Performance.pdf) · [Explore frame measurements](../../build/release/VicTrains-Performance/index.html) · [Compare trains](../../build/release/VicTrains-Performance/Train-Comparison.html) · [Compare structures](../../build/release/VicTrains-Performance/Structure-Comparison.html) · [Measurements, source patch and checks](../../build/release/VicTrains-Performance/VicTrains-Evidence.zip)

The release links refer to the local build output. A fresh source checkout does not include compiled releases or test worlds.

## Getting started

1. Close Minecraft and back up the instance and the world. Extract the Play ZIP once if using it.
2. Move the previous base MTR JAR out of `mods`. Copy in `MTR-fabric-4.0.5+1.20.1-performance.jar`. Keep Fabric API, Cloth Config and your other dependencies. The mod still reports 4.0.5. Use Java 17.
3. Keep your current Balance pack, or put `MTR_VicTrains_RP-Balance.zip` in `resourcepacks` and enable it. Leave the pack zipped. Enable one VicTrains edition at a time. Changing from another edition is optional and can change what that edition provides.
4. With Balance, look for `Prepared 19 vehicles` in the client log. The Fabric build includes the optimised renderer. Approach the sidings from outside train range, leave, then return. The first approach includes work that will be cached on return.
5. For multiplayer construction, use the same build on clients and server. This is a Fabric 1.20.1 release. Other loaders and versions in the report are compatibility checks.

If startup memory is a problem, the client JVM argument `-Dmtr.disableVehiclePreload=true` disables fleet preparation after a restart. Remove it to restore preparation. Models can take longer to appear on demand. This is an option for comparison and constrained systems.

## Bridge and tunnel tool

In Creative, right-click in the air with the **VR Bridge & Tunnel Tool**, then choose a type.

* **Starting point > On ground** lets the bridge leave a bank. Choose **Concrete** piers, set the spacing and click **Use settings**. Click the lower rail node first and then the destination node. The rails define the path, rise and bend. A short or shallow approach may hide the first supports in the bank.
* **In air / on bridge** remains the default, including on older tools. A ground start seats the structure in the first bank. It stops cutting once both girders clear it. A later hill, block entity or non-terrain block can still stop construction. The game cannot distinguish placed stone or dirt from the same natural terrain. Protect valued earthworks by using the default or moving the starting node.
* **Concrete deck with concrete piers** gives each box girder a flared shaft and a thin, recessed bearing. The front and back follow the local grade of that girder on a curve. The old rectangular shelf is gone. Steel decks and trestles retain their shared crosshead. Existing bridges pick up the geometry when loaded.
* **Fitted bore** in Metro and City Loop brings the lining close to the overhead. Measured from the model datum, the outside crown is now 6 blocks high on new runs and the inside crown is 5.62. The contact wire stays at about 5.268. The upper fittings are closer to the roof than the contact wire. The separate mast and gantry options retain their original clearances.
* **Portal ends** now cover the unused fraction of the end cells. No extra block space is cut. This also covers diagonal edges where a rectangular extension would protrude into neighbouring blocks. Older fitted tunnels retain their existing outside shell to seal the old excavation and get the lower interior.

Sneak and right-click the structure twice within seven seconds to lift a run. The tool uses its recorded block data to undo construction. For a clean rollback, restore the backup with the previous JAR and pack selection. To keep subsequent edits, first lift new fitted tunnels and ground-start bridges with this build, then close the game and swap JARs. The old build cannot interpret the new settings.

## What changed in play

These results compare the Infrastructure build with the supplied 1.20.1 build on an i9-13900K and RTX 4080. The four-siding copy contains 22 cars across 16 distinct designs. The three-siding copy has 19 cars across 13 designs. Both use the same Balance pack. The Fabric mod runs under Quilt 0.29.1 in the local Prism instance, so the desktop tests include that loader and Fabric Loader 0.20.1.

Each cell shows the original and updated medians across four matched pairs of fresh game launches, at 3840 × 2054 with 32 chunks of view distance. Each peak is the longest observed interval within that run. The vehicle peak and longest frame can occur at different times. Settled FPS excludes the first 1.5 seconds of the stationary hold.

| Entry | Peak frame (ms) | Peak vehicle rendering (ms) | Frames over 50 ms | Settled FPS |
| --- | ---: | ---: | ---: | ---: |
| Four sidings, Quilt | 192.5 → 137.5 | 151.7 → 62.8 | 3 → 3 | 98.3 → 124.8 |
| Three sidings, Quilt | 191.6 → 143.6 | 148.1 → 58.4 | 3.5 → 3 | 99.2 → 130.1 |
| Approach over 541 blocks, Quilt | 50.5 → 43.2 | 24.9 → 11.1 | 0.5 → 0 | 102.5 → 135.2 |
| Four sidings with brush, Quilt | 212.1 → 139.4 | 150.8 → 62.5 | 4 → 3.5 | 75.0 → 109.7 |
| Four sidings, Fabric Loader | 224.9 → 180.1 | 176.0 → 87.1 | 4 → 3 | 97.0 → 121.6 |

The worst frame was shorter in all 20 desktop pairs. Sudden entries can still hitch. For example, in the four-siding Quilt test the total time beyond 50 ms per slow frame, summed over the entry, fell from 264 to 182 ms. The count of frames over 100 ms stayed at two. With Fabric Loader, the median count over 100 ms rose from two to three while the same excess fell from 343 to 253 ms. The peaks on returning to the area were within 1 ms of each other in all five desktop comparisons. These small samples describe the tested machine. They cannot establish a guaranteed FPS gain.

**Older Metro pack.** In a separate 1200 × 680 four-siding test the median peak fell from 796 to 186 ms. Lookup of all 16 designs took 13.08 seconds on the original and 0.80 seconds on the update. This shifted work to startup. Median time to the title screen increased from 24.22 to 26.94 seconds. Entry windows last at least three seconds and extend to the end of the readiness phase. The 541-block tests also include travelling time. Model lookup does not measure when the last visible pixel is drawn.

**Remaining stalls.** Vehicle rendering took a median 78.2% of the longest frame in the original four-siding Quilt runs and 1.4% in the update. In a separate profiling session the updated longest frame included Flywheel shader compilation and linking. That session identifies one source of delay. The timed runs omit profiling, and other peaks can have different causes.

**All 27 scenarios.** Across 240 successful launches, each of the 27 median entry peaks fell. The whole-frame peak was lower in 111 of 120 pairs and higher in nine. The vehicle-rendering peak was lower in every pair. The count over 50 ms fell in 91 pairs, tied in 23 and rose in six. Median settled FPS improved in all scenarios. There were 167,422 frames in the entry measurements. All 480 process samples immediately before and after launches found no other game client. They cannot exclude every background task during a launch.

**Costs and limits.** Ten scenarios had a higher median return peak, by up to 4.25 ms. Time to title rose in 13 scenarios, by up to 2.78 seconds. Time to world rose in 14, by up to 3.38 seconds. Peak sampled title-screen heap rose in ten, by up to 663 MiB. This is heap in use at the sampled frames and includes garbage collection effects. It does not measure retained memory or total process memory. The evidence archive includes every timed pair, including regressions. Each scenario uses four or six pairs on the same machine. The hidden game windows used fast graphics, vsync off and the unlimited frame rate setting (260).

## Engineering notes

### First sight of a fleet

Balance already requested startup preparation through `assets/mtr/vehicle_preload.json`. Its old first-encounter cost included first use of render code, transforms, uploads and display work, even with parsed files in memory. Some older packs had to parse and upload the fleet during play. Those paths need different fixes.

* `VehiclePreloader` honours explicit lists. Only in the absence of a list can `LegacyVicTrainsPreload` match the known 19-car inventory and its texture layout. Empty and invalid lists cannot accidentally trigger the fallback. The normal on-demand path remains available for unrelated, modified and editor resources.
* The loading window keeps two cars in preparation. The texture manager owns texture decoding and GL resources. Concurrent requests for the same in-flight texture share the first completion. Eligible listed models share fixed bogies. Dynamic, conditional and independently animated parts retain separate state. Older unlisted models keep their on-demand mesh order.
* `VehicleModel`, `VehicleModelUpload` and `VehicleMesh` separate file reads and eligible CPU geometry work from GL upload. A visible fleet shares up to two reader threads. Incremental OBJ work checks a 3 ms budget **between complete groups**. One large group or a driver call can take longer. An editor can force completion. Dropped requests, reloads and pack switches cannot publish an obsolete model into the current generation.
* The client warms eligible buffers on title ticks and world passes. Reloads invalidate the relevant caches. Mesh disposal releases the associated vertex and index buffers. Removing the last reference can take time to show up in a driver's memory counter.

### Repeated work

* `RenderVehicles`, `PositionAndRotation` and `DynamicVehicleModel` reduce repeated lookups and construction of unused motion data for static parts. `DoorwayCache` and `PersistentVehicleData` avoid rebuilding temporary keys while retaining the full door and position inputs. Live tilt edits and direction changes must remain visible.
* `DynamicTextureCache`, `DisplayFonts`, `IDrawing` and the model properties reuse font and layout work and transfer eligible rasters in bulk. The fallback handles other image formats. Obsolete native images are released. Culling queues have bounded depth and a separate FIFO delivers requested textures.
* `FrameBatches`, the client rendering mixins and `OptimizedRendererWrapper` bound temporary storage, avoid duplicate graphics-state setup and retire skipped batches. Shadow passes remain distinct. A previously hidden batch must never be drawn on a later frame.
* `RailRenderGeometry`, `RailQuadBuffer`, `RailResource` and `StoredMatrixTransformations` avoid repeated two-sided rail work and reuse placement storage only after the draw callback. Light values, winding, normal direction and per-placement transforms stay independent. Optional MAGIC integration keeps its rail identity behaviour.

No changes were made to the core simulation, packet definitions, VR aspect rules, sound files or VicTrains artwork. A lower frame time can change which intermediate animation samples the user sees. Model readiness is a resource lookup and does not imply every pixel has already appeared on the screen.

### Save compatibility

The bridge tool stores its ground choice in bit 22, outside the existing spacing field. Saved spans keep the original settings in the low word, using bits 32 and 33 for compact fitted shells and ground starts. An older fitted span without the compact flag retains its original excavation. The position, ownership and stored terrain data remain attached to the original cells. Do not reopen new compact structures with an old reader without following the rollback procedure.

## Building and verification

Launch Gradle with JDK 21 for the repository build tools. Also make JDK 17 available to Gradle for the Minecraft 1.20.1 target. From a configured Windows checkout, run the following commands.

```powershell
.\gradlew.bat "-PminecraftVersion=1.20.1" :fabric:setupFiles
.\gradlew.bat "-PminecraftVersion=1.20.1" :fabric:test :fabric:remapJar
python -m unittest discover -s tools/victrains -p "test_*.py"
```

Use the remapped mod in `fabric/build/libs`. The artwork checks use the local pack sources. The VLocity geometry and display checks require Blender and the supplied model files. The packaged compatibility check also ran the Java tests in the intermediary namespace against the actual player JAR. The test-only observer is separate and should never go in a regular instance.

Regression coverage includes independent intersection tests against the generated girder, bearing and pier faces at all three detail levels, occupied end-cell coverage, bridge settings and terrain, door cache invalidation, mixed model parts, visible-model expiry, renderer queues, rotation, rail placement, language handling and signal routes. The illustrated report and offline explorer give the exact test conditions and limitations. The evidence archive includes the frame tables, per-test results and replay instructions. It deliberately excludes worlds, private coordinates and launcher files.

### What the compatibility checks establish

* The 362 tests in 73 Java test classes passed on Fabric 1.20.1, in a separate run against the remapped player JAR, and on the 1.20.4 compatibility build. Only the 1.20.1 JAR is supplied. The packaged run adapted one reflective field name in the test companion to Minecraft's runtime namespace. The server check reached settings initialisation. It did not start a multiplayer session.
* The verified archive retains all 1,449 previous MTR classes and all previous public and protected API members. All 285 core classes, 66 packet classes, 21 sound classes, the sound assets and the Balance ZIP matched the reference. The one changed asset of 4,113 adds six English tool strings. The 93 Python checks and 18 Blender checks passed.
* In the five-family Balance scene, 2,648 mesh parts, 2,596,370 indexed triangles and 1,550 material groups matched. Observed vertex and index storage fell from 68,675,508 to 62,587,692 bytes. The 70 observed Balance textures still occupied 729,003,064 bytes at the tested levels. Across 25 GPU captures including other editions, model expiry and pack changes, all 2,072 texture-level records matched the corresponding reference. Those totals describe observed model data. Neither is total VRAM.
* Independent launches differ in some material and triangle ordering. The comparison retains original hashes and also checks the vertex bytes and winding of each triangle before sorting the triangle digests per part. It then substitutes those surface digests into the actual vehicle submissions while retaining transform, material and lighting fields. The separate screenshot comparison exposes differences such as lamp shading. It does not assume identical compositing from the geometry checks.
* All 26 triangle comparisons and 79 of 80 draw comparisons matched after accounting for order. One recheck of the original under Bliss shaders differed on 660 of 4,002 calls at door closure. Buffer selections from the open state and translation changes up to 0.003126 blocks are consistent with an intermediate animation pose. The other two original and both updated closing captures agreed. The evidence retains the mismatch and includes a script to check the five captures.
* Of 95 main diagnostic launches including rechecks, 58 updated and 17 original completed. Nineteen original attempts hit the forced display timeout. Seven original scenarios never completed that check. Their earlier observations are marked as partial. The single interrupted font test is described below. These diagnostic runs are separate from the timed launches.
* All 41 VR signal types and extensions were enumerated across 84,480 registered states. All 31 captures shared the same geometry fingerprint. The full packed vertices also include texture coordinates. A check for a single value across all mod lists failed on both builds. The original gave three values across Fabric, Quilt and minimal Fabric. The updated build matched the original within each profile. The checker verifies each value separately. Signal aspect logic, routing, control and placement have their own tests.
* The forced panel stress test used 49 display pages, 8,578,800 pixels per set and two refreshes per launch. Three of four original launches hit the 35-second deadline. All four updated launches completed. Completed page sets matched. The repeated refresh is deliberately artificial and gives no estimate of how often a player would encounter the issue.
* One diagnostic stopped during startup when a damaged test font also reached Minecraft's native font loader. The disposable overlay was retired. Four separate checks simulated missing and unreadable resources only at the MTR display reader. Twelve page sets matched, including runs that toggled the font setting. This does not establish that arbitrary broken third-party fonts are safe for the game to load.
* Both the original and the earlier performance preview were used to create separate test structures. The release reopened each rising, paired bridge with 13 spans and 12 supports and retained all three legacy tunnel shells in each upgrade test. Screenshot comparisons are in the structure viewer. No player save is needed to review them.

To verify the archive, extract it to a short writable path and run `python -B verify.py` there with Python 3.10 or later. The checker uses the standard library. It verifies the manifest and regenerates the frame comparisons and model fingerprints offline. See `README.md` in the archive for the definitions and limitations of each test.
