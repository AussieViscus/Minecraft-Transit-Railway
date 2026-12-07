# Victorian trains resource pack

The pack in `resourcepacksforgpt/MTR_VicTrains_RP.zip` adds three separately
selectable VLocity carriages and adjusts the wheel spacing of Comeng, Siemens
Nexas, X'Trapolis and HCMT to MTR's default rails. Existing train IDs and body
dimensions are preserved.

## Using the pack

Use the updated MTR build from `devbranch_gpt_VLocityTrain`. Enable the pack,
search for **VLocity** in the siding selector, and add **Front, Middle, Rear**.
Repeat the complete sequence for 6, 9, 12, 15 or more cars. A three-car unit
occupies approximately 69.840 blocks; the existing siding-length rules apply.
There is a gangway between cars within a unit and a nose coupling between units.

All three cars reference the built-in `iet_diesel` sound profile. Exterior
boards show the service destination. Interior boards use `NEXT_STATION_VLINE`
to scroll `The next station is StationName`, then hold the station name still
at a scheduled station until departure. A stop at a signal does not count as a
station stop. Missing route data displays `Not in service`.

Cab boarding uses the normal matching depot key on a manual-enabled service,
or the creative driver key. The original detailed cab and closed partition are
retained, with continuous floor coverage allowing the player to walk through.
This uses existing MTR access behavior, without a separate cab permission system.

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
UVs and diffuse textures, including the authored cab, and simplifies only
repeated seat and bogie details. No Blender preferences are changed.

The source is metre-scale. The exporter converts its X-longitudinal/Z-up axes
to MTR's negative-Z-forward/Y-up physical axes. OBJ output includes the extra
180-degree Y rotation required by MTR's OBJ loader, so it aligns with the
Blockbench interaction models. Bogie widths use measured wheel tread
centres, not overall suspension-frame bounds. The VLocity source already has
narrow wheels and therefore needs a small outward calibration; the other four
fleets need inward scaling. Existing wheel diameters, wheelbases and vertical
coordinates are unchanged. The target is the default rail's **lateral spacing**;
this does not alter the differing heights of MTR's 2D and 3D rail models.

To generate Blender review images alongside an export:

```text
blender --background --factory-startup --disable-autoexec --python-exit-code 1 --python tools/victrains/export_vlocity.py -- --source "/path/to/source/Vline Sketchfab.blend" --output build/vlocity/pack/assets/mtr/vline_vlocity --previews build/vlocity/previews
```

## Validation

```text
python -B -m unittest discover -s tools/victrains -p "test_*.py"
python -B tools/victrains/test_integrate_vlocity.py --pack resourcepacksforgpt/MTR_VicTrains_RP.zip
python -B tools/victrains/validate_pack.py --pack build/vlocity/pack --base /path/to/original/MTR_VicTrains_RP.zip --repo . --report build/vlocity/validation.json
./gradlew fabric:test --tests org.mtr.mod.data.VLineDisplayStateTest -PminecraftVersion=1.20.1
```

Quote the complete `-PminecraftVersion=1.20.1` argument when using PowerShell.
Full builds also require the repository's normal `setupWebsiteFiles`, Angular
build, and Fabric/Forge `setupFiles` steps, as listed in `.github/workflows/build.yml`.
The existing `BlockbenchModelValidationTest.validate` rewrites built-in models;
run it on a disposable checkout rather than including it in a clean-tree check.

The pack validator checks resource references, OBJ groups/materials, interaction
parts, diesel assignments, display roles, formation lengths up to 15 cars, and
that the existing fleet differs from the original only in its bogie geometry.
The integration tests check the actual exported ZIP against MTR's coordinate
transforms, including door clearance, display faces, floors and reversed cars.
The display-state tests cover platform arrival, doors closing, departure,
manual platform stops, signal stops, reversal, loop routes and missing names.

In-game acceptance checks: inspect 3/6/9/12/15-car formations on straight and
curved track in both directions; verify door glazing moves with its doors,
transparent cab sightlines, displays, key boarding and cab-floor continuity;
compare acceleration/coasting/braking audio against Class 802 TPE diesel.
Check both normal and optimized renderers. Blender review images verify the
exported geometry and appearance but do not replace these gameplay checks.

## Provenance

VLocity model and textures: user-supplied Blender archive. The original cab's
instruments, seats, controls and partition are retained. Existing Victorian
pack attribution remains in its `readme.txt`. Added display housings and MTR
interaction definitions are generated by these tools. The output includes
`victrains-build.json` and the VLocity `export-report.json` with source hashes,
dimensions, triangle counts and gauge measurements.
