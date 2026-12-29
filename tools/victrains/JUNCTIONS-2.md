# VicTrains | Junctions 2

[Open the offline player and in-game photos](../../build/release/Junctions-2/index.html) or [listen to the seven-car HCMT at 80 km/h](../../build/release/Junctions-2/HCMT-ATO-80.mp3).

## Install

1. Back up the world and close Minecraft. For multiplayer, update the server and each client together.
2. Replace the previous MTR JAR with **one** matching 4.0.5 build. On Quilt 0.29.1 with Fabric API for Minecraft 1.20.1, use the Fabric 1.20.1 JAR.

   | Minecraft | Fabric | Forge |
   | --- | --- | --- |
   | 1.20.1 | [Fabric 1.20.1](../../build/release/Junctions-2/MTR-fabric-4.0.5+1.20.1-junctions-2.jar) | [Forge 1.20.1](../../build/release/Junctions-2/MTR-forge-4.0.5+1.20.1-junctions-2.jar) |
   | 1.20.4 | [Fabric 1.20.4](../../build/release/Junctions-2/MTR-fabric-4.0.5+1.20.4-junctions-2.jar) | [Forge 1.20.4](../../build/release/Junctions-2/MTR-forge-4.0.5+1.20.4-junctions-2.jar) |

3. Put the [Junctions 2 resource pack ZIP](../../build/release/Junctions-2/MTR_VicTrains_RP-Junctions-2.zip) into each client's `resourcepacks` folder. Leave it zipped. Enable it and disable earlier VicTrains packs. Keep the old files outside the active folders for comparison.

Existing overheads keep their geometry and connections. Back up before using the new gantries. An older mod cannot load the four new block IDs. To test an older build, use a world copy from before the upgrade.

## Wire a crossover

The old tool stopped looking for a connecting rail after 144 blocks or 32 edges. On a longer crossing it could wire both main lines and miss the diagonal. Picking the diagonal separately could then try to put a new pole in an occupied cell.

In Creative, right-click the air with the **VR Overhead Wiring Tool** and reselect a side. For any two-track mode the button now names the **track you click**, shown in cyan. For **Single mast**, it still names the side carrying the mast. The tool uses the direction you face at the first click.

1. Face along the tracks. For two rows of poles choose **Two outside masts**. For a shared pole or a truss, choose **Shared centre mast** or **Signal gantry**.
2. Choose **Left** for the left rail or **Right** for the right rail.
3. Right-click two nodes on the **same through track**, one at each end of the crossover. Keep matching nodes on the other track, six blocks across. The five intervening blocks put the middle mast on block three.
4. For an existing run, select the support type already in place and repeat the survey. The tool reuses poles, adds the missing contact points and leaves neighbouring links in place. To add just the diagonal on a long crossing with outside masts, choose **Single mast** and select its two ends on opposite tracks. Each end needs a matching through-track node six blocks away.

When facing west on two east-west tracks, the southern track (larger Z) is on your left. For a 325-block return with outside masts, expect 36 masts, 34 through spans and 17 additional spans for the diagonal. The short final bay preserves the earlier pole locations.

### Limits and troubleshooting

- The automatic survey covers up to **2,048 blocks** along a through track, with extra allowance for a crossover's lateral travel. Long curves and complicated layouts can reach the 512 support-position, 128 crossover or 4,096 search-step limits first. Split a large job at matching rail nodes.
- The normal spacing is 20 blocks. It contracts on bends. Near a turnback the tool can leave a longer gap, use a second arm or suspend a wire from a gantry to clear the train.
- If a fork has several plausible paths, select the branch endpoints explicitly or split it into clear sections. For a six-block change of track, allow at least eight blocks of forward travel. Leave at least ten straight blocks between successive reverse curves without a change of direction.
- An occupied block, unsafe mast site or unsuitable curve can still prevent construction. Check the indicated site, including the full height of the structure. Move the selected endpoints beyond the junction if needed. Sneak and use the tool in the air to cancel a selection.

## Manually span three or four tracks

Search Creative for **Signal Gantry**. Use **VR Overhead** for power and signals or **VR Regional** for signals alone. Both families have separate 2-, 3- and 4-track blocks. Only the powered two-track gantry is in the automatic tool.

Face along the line. Place one block at the **left foot**, three blocks to the left of the first rail centre. The truss extends to your right and the other leg appears automatically. Count from the centre of the block you placed.

| Tracks | Rail centres from left foot | Far foot | Beam height |
   | --- | --- | --- | --- |
| 2 | 3, 9 | 12 | 9 |
| 3 | 3, 9, 15 | 18 | 9 |
| 4 | 3, 9, 15, 21 | 24 | 9 |

- Put a rail node below each working signal. Hang a VR head directly underneath the beam, use a pole, or fit an upward signal to the deck. The suspension on a powered gantry makes room for hanging heads.
- Use the tool on two powered supports to connect them. Mixed types work. A narrower support picks the nearest matching tracks. Manual connections are straight with a maximum of **64 blocks between feet** and eight neighbours per structure. Sneak on the second selection to remove the link.
- For shaped crossover wires, place the gantries at the survey positions and use the rail nodes. A powered truss can carry two extra registrations. Breaking a foot or a beam segment removes the assembly.
- All trains retain their original height, length, wheel spacing and passenger displays. Contact height is 5.268263 blocks above the rail-node base.

## Compare HCMT audio

Choose **HCMT** in the player and switch between **Updated** and **Previous** without losing your place. **Station run** includes doors, departure, cruise, manual takeover, braking and the final air release. **7-car cruise** is a separate stereo recording of the whole train in Minecraft. Both use original synthesised train sounds.

| Station run | Listen for |
| --- | --- |
| 0:12 | The opening whine changes into a smoother, pitched inverter sound. |
| 0:32 | Automatic speed hold begins at 80 km/h. The first two seconds are unpowered. |
| 0:43 | Taking manual control interrupts the third pickup while the train keeps rolling. |
| 0:59 | The revised inverter sound returns during regenerative braking. |
| 1:06 | The last brake tone settles around 918 Hz and decays into the air release. |

Only the HCMT adds motor sound during steady ATO cruise. It needs a positive, matching target speed, no power or brake demand, and an active route. It coasts for two seconds, applies the sound for two seconds and repeats on one clock for the train. A change in speed, target, power, braking, route activity or driving mode interrupts the cycle. Restoring steady ATO begins a fresh coast. The timing is an audio effect based on the requested cadence. It does not change vehicle physics or how ATO drives any train.

## References and verification

The original sound design used [HCMT traction](https://www.youtube.com/watch?v=m4CzRK4QvR4), [Springvale departures](https://www.youtube.com/watch?v=S0oRXZQuDpU&t=66s) and [the Malvern to Footscray ride](https://www.youtube.com/watch?v=DaGF2z5fuAk&t=1160s) as listening references. The exact two-second pattern follows the requested in-game behaviour. The [Victorian stanchion drawings](https://raildocs.wongm.com/overhead-stanchions/), [twin cantilevers](https://railgallery.wongm.com/overhead-line-electrification/F140_3538.jpg.html) and [portal suspension](https://railgallery.wongm.com/overhead-line-electrification/E117_7011.jpg.html) informed the models. The dimensions above apply to this Minecraft pack.

### What I tested

- Both Minecraft versions passed 312 Java tests each. Each of the four packaged JARs passed 97 direct checks. For each JAR, I compared 12,600 simulation ticks over six consists against the previous build. Speed, target speed, power, stopping point, manual control and distance travelled matched. Only the HCMT produced the cruise motor pulses.
- On Quilt 0.29.1 with Minecraft 1.20.1, I loaded the packaged Fabric JAR and ZIP with Fabric API, Cloth Config and MAGIC in a separate game directory. I copied the relevant terrain and rail data into disposable worlds. No player save is included in this release.
- At the 325-block junction the same-track survey and direct diagonal selection saved identical wires. All 36 original masts stayed in place, with 34 through spans, 17 diagonal spans and 16 added arms. The approach wires stayed connected. After restarting Minecraft, a second survey left the layout unchanged. In a separate test with clear ground, **Signal gantry** and **Left** produced 18 trusses and the same 51 spans.
- Fabric and Forge on 1.20.1 and 1.20.4 each ran 204 junction layouts and another 99 with consecutive crossovers or an additional track. At 2,048 blocks, all 208 masts, 309 spans and 102 arms persisted. I reopened the Fabric 1.20.1 test world under Quilt and checked these counts again, along with 14 signals on the four manual gantries and six simultaneous wire connections at a four-track scissors crossover.
- The resource pack passed 97 checks including 18 in Blender. The ZIP rebuilt byte for byte. Only the pack metadata and eight HCMT audio files differ from Junctions. In the stereo seven-car recording, the motor tone around 680 Hz increased by about 5.9 dB relative to rolling noise during pickup. The last tone continues for about half a second longer.
- The offline player can play all five fleets, export six recordings and switch HCMT versions at the same playback position. I checked the controls at desktop and mobile sizes.

The tests used integrated servers and local copies. They did not cover Realms, dedicated servers or every third-party mod. The offline clients logged authentication errors. The base mod also logged the pre-existing missing minecart sound and cargo loader and unloader loot table issues.

### Rebuild

From the repository root, run `python tools/victrains/build_sounds.py` with NumPy, SoundFile and FFmpeg with libvorbis available. The input is the preserved Overhead edition ZIP. Use `--ffmpeg` to specify the executable. Run `python tools/victrains/test_sounds.py -v` for the sound checks. The mod tests include `OverheadReachTest`, `OverheadJunctionTest`, `OverheadMeshTest` and `HcmtSpeedHoldTest`.

The [incremental source patch](../../build/release/Junctions-2/Junctions-2.patch) is relative to the previous Junctions source. [SHA-256 checksums](../../build/release/Junctions-2/SHA256.txt) cover the release files.
